package com.baris.screenshotvault.data.vault

import android.content.Context
import android.os.SystemClock
import com.baris.screenshotvault.core.database.VaultDao
import com.baris.screenshotvault.core.database.VaultItemEntity
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.vault.Attempts
import com.baris.screenshotvault.core.vault.DeviceKeys
import com.baris.screenshotvault.core.vault.OpeningStream
import com.baris.screenshotvault.core.vault.SealingStream
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.core.vault.VaultCrypto
import com.baris.screenshotvault.core.vault.VaultEntry
import com.baris.screenshotvault.core.vault.VaultHeader
import com.baris.screenshotvault.core.vault.VaultHeaderStore
import com.baris.screenshotvault.core.vault.VaultImage
import com.baris.screenshotvault.core.vault.WrongKeyException
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.domain.model.Screenshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class VaultState { NOT_SET, LOCKED, OPEN }

sealed interface UnlockResult {
    data object Opened : UnlockResult

    /** [waitMs] is how long the next attempt has to wait, often not at all. */
    data class Refused(val waitMs: Long) : UnlockResult
}

/**
 * A vault on its way out of or into a device. [sealedKey] is its key, sealed with the user's secret; [files] are its sealed
 * images, only given on the way out.
 */
class VaultCopy(
    val kind: SecretKind,
    val iterations: Int,
    val salt: ByteArray,
    val sealedKey: ByteArray,
    val items: List<VaultItemEntity>,
    val files: List<File> = emptyList(),
)

/**
 * The private vault: texts and images sealed with a key that only exists in memory while the vault is open. That key is
 * random; what is stored of it is sealed with the user's PIN or password and wrapped by the device's own hardware.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class Vault internal constructor(
    private val dao: VaultDao,
    private val store: VaultHeaderStore,
    private val device: DeviceKeys,
    private val images: ImageStore,
    private val directory: File,
    private val now: () -> Long,
) {
    @Inject constructor(@ApplicationContext context: Context, dao: VaultDao, store: VaultHeaderStore, device: DeviceKeys, images: ImageStore) :
        this(dao, store, device, images, File(context.filesDir, "vault"), SystemClock::elapsedRealtime)

    private val lock = Mutex()

    /** Null while closed. */
    private val key = MutableStateFlow<ByteArray?>(null)
    private val mutableState = MutableStateFlow(if (store.header == null) VaultState.NOT_SET else VaultState.LOCKED)
    val state = mutableState.asStateFlow()

    val secretKind: SecretKind? get() = store.header?.kind
    val hasBiometrics: Boolean get() = store.header?.biometricKey != null

    /** The newest first; empty while the vault is closed. An entry that cannot be read is left out, not deleted. */
    val entries: Flow<List<VaultEntry>> = key.flatMapLatest { key ->
        if (key == null) flowOf(emptyList()) else dao.observeAll().map { rows -> rows.mapNotNull { read(key, it) }.sortedByDescending { it.createdAt } }
    }.flowOn(Dispatchers.Default)

    private fun read(key: ByteArray, row: VaultItemEntity): VaultEntry? = try {
        VaultEntry.read(row.id, VaultCrypto.open(VaultCrypto.derive(key, ITEMS), row.payload, ITEMS))
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    // Opening and closing

    suspend fun waitLeft(): Long = withContext(Dispatchers.IO) { Attempts.remaining(store, now()) }

    suspend fun create(secret: CharArray, kind: SecretKind) = withContext(Dispatchers.Default) {
        lock.withLock {
            check(store.header == null) { "there is a vault" }
            val fresh = VaultCrypto.random(VaultCrypto.KEY_BYTES)
            store.header = header(secret, kind, fresh)
            store.failures = 0
            opened(fresh)
        }
    }

    private fun header(secret: CharArray, kind: SecretKind, key: ByteArray): VaultHeader {
        val salt = VaultCrypto.random(VaultCrypto.SALT_BYTES)
        val stretched = VaultCrypto.stretch(secret, salt, VaultCrypto.ITERATIONS)
        val sealed = VaultCrypto.seal(stretched, key, KEY)
        stretched.fill(0)
        return VaultHeader(kind, VaultCrypto.ITERATIONS, salt, device.wrap(sealed))
    }

    private fun opened(fresh: ByteArray) {
        key.value = fresh
        mutableState.value = VaultState.OPEN
    }

    suspend fun unlock(secret: CharArray): UnlockResult = withContext(Dispatchers.Default) {
        lock.withLock {
            opened(attempt(secret) ?: return@withContext UnlockResult.Refused(Attempts.remaining(store, now())))
            UnlockResult.Opened
        }
    }

    /** The key, or null if [secret] is wrong or it is too soon to try again. */
    private fun attempt(secret: CharArray): ByteArray? {
        if (Attempts.remaining(store, now()) > 0) return null
        // Counted before it is tried, so that closing the app in between does not make an attempt free.
        store.failures++
        store.waitingSince = now()
        return try {
            keyFor(checkNotNull(store.header), secret).also { store.failures = 0 }
        } catch (_: WrongKeyException) {
            null
        }
    }

    private fun keyFor(header: VaultHeader, secret: CharArray): ByteArray {
        val stretched = VaultCrypto.stretch(secret, header.salt, header.iterations)
        try {
            return VaultCrypto.open(stretched, device.unwrap(header.wrapped), KEY)
        } finally {
            stretched.fill(0)
        }
    }

    /** Safe to call at any time. */
    fun close() {
        // Not wiped: work that has just begun may still be using the array. Nothing refers to it any longer.
        key.value = null
        if (mutableState.value == VaultState.OPEN) mutableState.value = VaultState.LOCKED
    }

    /** Only while open, so that whoever finds the phone unlocked cannot change it. */
    suspend fun changeSecret(old: CharArray, new: CharArray, kind: SecretKind): Boolean = withContext(Dispatchers.Default) {
        lock.withLock {
            val header = checkNotNull(store.header)
            val found = try {
                keyFor(header, old)
            } catch (_: WrongKeyException) {
                return@withContext false
            }
            val fresh = header(new, kind, found)
            store.header = VaultHeader(fresh.kind, fresh.iterations, fresh.salt, fresh.wrapped, header.biometricIv, header.biometricKey)
            true
        }
    }

    // Fingerprint and face

    fun cipherForSetup(): Cipher = device.newBiometricCipher()

    /** Null if the person has to use the PIN or password and set biometrics up again. */
    fun cipherForUnlock(): Cipher? = store.header?.biometricIv?.let(device::biometricCipher)

    /** [cipher] comes back from the system prompt, which has released it for one use. */
    suspend fun enableBiometrics(cipher: Cipher) = withContext(Dispatchers.Default) {
        lock.withLock {
            val header = checkNotNull(store.header)
            val sealed = cipher.doFinal(checkNotNull(key.value))
            store.header = VaultHeader(header.kind, header.iterations, header.salt, header.wrapped, cipher.iv, sealed)
        }
    }

    suspend fun disableBiometrics() = withContext(Dispatchers.Default) {
        lock.withLock {
            device.deleteBiometricKey()
            store.header?.let { store.header = VaultHeader(it.kind, it.iterations, it.salt, it.wrapped) }
        }
    }

    suspend fun unlock(cipher: Cipher): Boolean = withContext(Dispatchers.Default) {
        lock.withLock {
            val sealed = store.header?.biometricKey ?: return@withContext false
            try {
                opened(cipher.doFinal(sealed))
                store.failures = 0
                true
            } catch (_: GeneralSecurityException) {
                false
            }
        }
    }

    // Entries

    private fun openKey() = checkNotNull(key.value) { "vault is closed" }

    private fun seal(entry: VaultEntry) = openKey().let { VaultCrypto.seal(VaultCrypto.derive(it, ITEMS), entry.write(), ITEMS) }

    suspend fun add(entry: VaultEntry): Long = withContext(Dispatchers.Default) { dao.add(VaultItemEntity(payload = seal(entry), createdAt = entry.createdAt)) }

    suspend fun change(entry: VaultEntry) = withContext(Dispatchers.Default) { dao.change(entry.id, seal(entry)) }

    suspend fun delete(entry: VaultEntry) = withContext(Dispatchers.IO) {
        dao.delete(entry.id)
        entry.image?.let { File(directory, it.file).delete() }
        Unit
    }

    /** For someone who has forgotten the secret, and for starting over. */
    suspend fun destroy() = withContext(Dispatchers.IO) {
        lock.withLock {
            close()
            dao.deleteAll()
            directory.listFiles()?.forEach { it.delete() }
            device.deleteBiometricKey()
            store.header = null
            mutableState.value = VaultState.NOT_SET
        }
    }

    // Images

    /**
     * Puts a sealed copy of [item] into the vault and reads it back to be sure. The archive and the original are left as
     * they are; whoever calls this removes them afterwards, if that is what the user wants.
     */
    suspend fun takeIn(item: Screenshot): Long = withContext(Dispatchers.IO) {
        openKey()
        directory.mkdirs()
        val name = UUID.randomUUID().toString()
        val fileKey = VaultCrypto.random(VaultCrypto.KEY_BYTES)
        val temporary = File(directory, "$name.tmp")
        val target = File(directory, name)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            FileOutputStream(temporary).use { file ->
                SealingStream(KeepOpen(file), fileKey).use { sealed -> images.read(item.uri) { size = it.copyTo(sealed, digest) } }
                file.fd.sync()
            }
            val hash = digest.digest()
            val check = MessageDigest.getInstance("SHA-256")
            OpeningStream(temporary.inputStream(), fileKey).use { it.copyTo(null, check) }
            if (!check.digest().contentEquals(hash)) throw IOException("copy differs")
            if (!temporary.renameTo(target)) throw IOException("rename failed")
            val image = VaultImage(name, fileKey, item.mimeType, item.width, item.height, size, hash.hex(), item.text)
            add(VaultEntry(kind = SensitiveKind.OTHER, title = item.displayName, value = "", image = image, createdAt = System.currentTimeMillis()))
        } catch (e: Throwable) {
            target.delete()
            throw e
        } finally {
            temporary.delete()
        }
    }

    /** The image as it was, checked block by block. The caller closes it. */
    fun open(image: VaultImage): InputStream = OpeningStream(File(directory, image.file).also { require(it.parentFile == directory) }.inputStream(), image.key)

    /** Removes files no entry knows of, left behind by an interruption. Young ones may belong to work going on. */
    suspend fun removeOrphans(known: List<VaultEntry>) = withContext(Dispatchers.IO) {
        // With an unreadable entry it is not certain which files are still needed.
        if (dao.all().size != known.size) return@withContext
        val files = known.mapNotNull { it.image?.file }.toSet()
        directory.listFiles()?.filter { it.name !in files && System.currentTimeMillis() - it.lastModified() > DAY_MS }?.forEach { it.delete() }
    }

    // Backup

    /**
     * The vault in a form that can leave this device, without what ties it to the device. What is left is only as strong as
     * the secret, so it takes the secret to get it, and it belongs into an encrypted file. Null if the secret is refused.
     */
    suspend fun copyOut(secret: CharArray): VaultCopy? = withContext(Dispatchers.Default) {
        lock.withLock {
            val key = attempt(secret) ?: return@withContext null
            val header = checkNotNull(store.header)
            val items = dao.all()
            val files = items.mapNotNull { read(key, it)?.image?.file }.map { File(directory, it) }
            VaultCopy(header.kind, header.iterations, header.salt, device.unwrap(header.wrapped), items, files)
        }
    }

    /** True if there is a vault here that [copy] cannot simply be added to, because it was made with another secret. */
    fun isOther(copy: VaultCopy): Boolean {
        val header = store.header ?: return false
        return try {
            !device.unwrap(header.wrapped).contentEquals(copy.sealedKey)
        } catch (_: WrongKeyException) {
            true
        }
    }

    /** [copy] sealed for the vault that is here. Null if one of the secrets is refused. */
    suspend fun convert(copy: VaultCopy, copySecret: CharArray, ownSecret: CharArray): VaultCopy? = withContext(Dispatchers.Default) {
        lock.withLock {
            val stretched = VaultCrypto.stretch(copySecret, copy.salt, copy.iterations)
            val from = try {
                VaultCrypto.open(stretched, copy.sealedKey, KEY)
            } catch (_: WrongKeyException) {
                return@withContext null
            } finally {
                stretched.fill(0)
            }
            val to = attempt(ownSecret) ?: return@withContext null
            val header = checkNotNull(store.header)
            val items = copy.items.map { row ->
                val plain = VaultCrypto.open(VaultCrypto.derive(from, ITEMS), row.payload, ITEMS)
                VaultItemEntity(payload = VaultCrypto.seal(VaultCrypto.derive(to, ITEMS), plain, ITEMS), createdAt = row.createdAt)
            }
            VaultCopy(header.kind, header.iterations, header.salt, device.unwrap(header.wrapped), items)
        }
    }

    /**
     * Adds a copy to the vault that is here, or makes it the vault if there is none. [files] are the sealed images by
     * name. [work] is the rest of a restore; it is handed what adds the entries and says how many were new, to be called in
     * its own transaction. If it fails, the vault is as it was. An entry that is here already, which its time tells, stays
     * as it is.
     */
    suspend fun <T> takeCopy(copy: VaultCopy, files: Map<String, (OutputStream) -> Unit>, work: suspend (addEntries: suspend () -> Int) -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            check(!isOther(copy)) { "sealed with another key" }
            directory.mkdirs()
            val created = ArrayList<File>()
            val isNew = store.header == null
            var done = false
            try {
                for ((name, write) in files) {
                    require(FILE_NAME.matches(name)) { "not a vault file" }
                    val target = File(directory, name)
                    if (target.exists()) continue
                    val temporary = File(directory, "$name.tmp")
                    try {
                        FileOutputStream(temporary).use { file ->
                            write(file)
                            file.fd.sync()
                        }
                        if (!temporary.renameTo(target)) throw IOException("rename failed")
                        created += target
                    } finally {
                        temporary.delete()
                    }
                }
                // Before the entries: without its key an entry would be lost, while a vault without entries can be filled again.
                if (isNew) store.header = VaultHeader(copy.kind, copy.iterations, copy.salt, device.wrap(copy.sealedKey))
                val result = work {
                    val here = dao.all().map { it.createdAt }.toSet()
                    val missing = copy.items.filter { it.createdAt !in here }
                    dao.addAll(missing.map { VaultItemEntity(payload = it.payload, createdAt = it.createdAt) })
                    missing.size
                }
                done = true
                if (isNew) {
                    store.failures = 0
                    mutableState.value = VaultState.LOCKED
                }
                result
            } finally {
                if (!done) {
                    created.forEach { it.delete() }
                    if (isNew) store.header = null
                }
            }
        }
    }

    private fun InputStream.copyTo(output: OutputStream?, digest: MessageDigest): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) return total
            digest.update(buffer, 0, count)
            output?.write(buffer, 0, count)
            total += count
        }
    }

    /** Lets the sealing stream finish without closing the file, which still has to be synced. */
    private class KeepOpen(output: OutputStream) : java.io.FilterOutputStream(output) {
        override fun write(bytes: ByteArray, offset: Int, length: Int) = out.write(bytes, offset, length)
        override fun close() = flush()
    }

    private companion object {
        const val ITEMS = "vault-items-1"
        const val KEY = "vault-key-1"
        const val DAY_MS = 86_400_000L

        /** What [takeIn] calls its files. A name from a backup must not lead anywhere else. */
        val FILE_NAME = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
        fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    }
}
