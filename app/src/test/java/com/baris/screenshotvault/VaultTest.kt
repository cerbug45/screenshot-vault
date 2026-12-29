package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.VaultDao
import com.baris.screenshotvault.core.database.VaultItemEntity
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.vault.Attempts
import com.baris.screenshotvault.core.vault.DamagedStreamException
import com.baris.screenshotvault.core.vault.DeviceKeys
import com.baris.screenshotvault.core.vault.OpeningStream
import com.baris.screenshotvault.core.vault.SealingStream
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.core.vault.VaultCrypto
import com.baris.screenshotvault.core.vault.VaultEntry
import com.baris.screenshotvault.core.vault.VaultHeader
import com.baris.screenshotvault.core.vault.VaultHeaderStore
import com.baris.screenshotvault.core.vault.WrongKeyException
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.vault.UnlockResult
import com.baris.screenshotvault.data.vault.Vault
import com.baris.screenshotvault.data.vault.VaultState
import com.baris.screenshotvault.domain.model.Screenshot
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.Random
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultTest {
    private class Items : VaultDao {
        val rows = MutableStateFlow<List<VaultItemEntity>>(emptyList())
        override fun observeAll(): Flow<List<VaultItemEntity>> = rows
        override suspend fun all() = rows.value
        override suspend fun add(item: VaultItemEntity): Long {
            val id = (rows.value.maxOfOrNull { it.id } ?: 0) + 1
            rows.value += VaultItemEntity(id, item.payload, item.createdAt)
            return id
        }
        override suspend fun change(id: Long, payload: ByteArray) { rows.value = rows.value.map { if (it.id == id) VaultItemEntity(id, payload, it.createdAt) else it } }
        override suspend fun delete(id: Long) { rows.value = rows.value.filter { it.id != id } }
        override suspend fun hashOf(id: Long): String? = null
        override suspend fun imageWith(hash: String): Long? = null
        override suspend fun deleteAll() { rows.value = emptyList() }
    }

    private class Header : VaultHeaderStore {
        override var header: VaultHeader? = null
        override var failures = 0
        override var waitingSince = 0L
    }

    private class Device : DeviceKeys {
        private var key = VaultCrypto.random(32)
        private var biometric: ByteArray? = null
        override fun wrap(data: ByteArray) = VaultCrypto.seal(key, data, "device")
        override fun unwrap(data: ByteArray) = VaultCrypto.open(key, data, "device")
        override fun newBiometricCipher(): Cipher {
            biometric = VaultCrypto.random(32)
            return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(biometric!!, "AES")) }
        }
        override fun biometricCipher(iv: ByteArray) = biometric?.let { Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(it, "AES"), GCMParameterSpec(128, iv)) } }
        override fun deleteBiometricKey() { biometric = null }
    }

    private val items = Items()
    private val header = Header()
    private val device = Device()
    private val directory: File = Files.createTempDirectory("vault").toFile()
    private val picture = ByteArray(200_000).also { Random(1).nextBytes(it) }
    private var time = 1_000_000L

    /** Only [ImageStore.read] is used; anything else fails. */
    private val images = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ImageStore::class.java)) { _, method, arguments ->
        check(method.name == "read")
        @Suppress("UNCHECKED_CAST")
        (arguments[1] as (InputStream) -> Unit)(picture.inputStream())
    } as ImageStore

    private fun vault(keys: DeviceKeys = device) = Vault(items, header, keys, images, directory) { time }

    @After
    fun clean() { directory.deleteRecursively() }

    private fun entry(title: String = "Kart", value: String = "4242 4242 4242 4242") = VaultEntry(kind = SensitiveKind.CARD, title = title, value = value, note = "not", createdAt = 5)

    @Test
    fun entriesAreOnlyThereWhileOpen() = runBlocking {
        val vault = vault()
        assertEquals(VaultState.NOT_SET, vault.state.value)
        vault.create("123456".toCharArray(), SecretKind.PIN)
        vault.add(entry())
        assertEquals(listOf("Kart"), vault.entries.first().map { it.title })
        // Neither the value nor the kind can be read from what is stored.
        val stored = String(items.rows.value.single().payload, Charsets.ISO_8859_1)
        assertFalse("4242" in stored || "CARD" in stored || "Kart" in stored)

        vault.close()
        assertEquals(VaultState.LOCKED, vault.state.value)
        assertTrue(vault.entries.first().isEmpty())
        // A new process knows the vault from its header alone.
        val again = vault()
        assertEquals(VaultState.LOCKED, again.state.value)
        assertEquals(UnlockResult.Opened, again.unlock("123456".toCharArray()))
        assertEquals("4242 4242 4242 4242", again.entries.first().single().value)
    }

    @Test
    fun wrongSecretsWaitLongerAndLonger() = runBlocking {
        val vault = vault()
        vault.create("123456".toCharArray(), SecretKind.PIN)
        vault.close()
        repeat(4) { assertEquals(UnlockResult.Refused(0), vault.unlock("000000".toCharArray())) }
        assertEquals(UnlockResult.Refused(30_000), vault.unlock("000000".toCharArray()))
        // Not even the right one is tried before the time is up, nor after the app was restarted.
        time += 29_000
        assertEquals(UnlockResult.Refused(1_000), vault().unlock("123456".toCharArray()))
        time += 1_000
        assertEquals(UnlockResult.Opened, vault().unlock("123456".toCharArray()))
        assertEquals(0, header.failures)
    }

    @Test
    fun restartingTheDeviceDoesNotShortenTheWait() {
        header.failures = 6
        header.waitingSince = 900_000
        assertEquals(60_000, Attempts.remaining(header, 10))
        assertEquals(59_990, Attempts.remaining(header, 20))
        assertEquals(3_600_000, Attempts.pause(100))
    }

    @Test
    fun theSecretCanBeChangedWithTheOldOne() = runBlocking {
        val vault = vault()
        vault.create("123456".toCharArray(), SecretKind.PIN)
        vault.add(entry())
        assertFalse(vault.changeSecret("999999".toCharArray(), "yeni parola".toCharArray(), SecretKind.PASSWORD))
        assertTrue(vault.changeSecret("123456".toCharArray(), "yeni parola".toCharArray(), SecretKind.PASSWORD))
        vault.close()
        assertEquals(UnlockResult.Refused(0), vault.unlock("123456".toCharArray()))
        assertEquals(UnlockResult.Opened, vault.unlock("yeni parola".toCharArray()))
        assertEquals(1, vault.entries.first().size)
    }

    @Test
    fun copiedFilesAreUselessOnAnotherDevice() = runBlocking {
        vault().create("123456".toCharArray(), SecretKind.PIN)
        assertEquals(UnlockResult.Refused(0), vault(Device()).unlock("123456".toCharArray()))
    }

    @Test
    fun aFingerprintOpensItUntilItIsTurnedOff() = runBlocking {
        val vault = vault()
        vault.create("123456".toCharArray(), SecretKind.PIN)
        vault.add(entry())
        vault.enableBiometrics(vault.cipherForSetup())
        vault.close()
        assertTrue(vault.unlock(vault.cipherForUnlock()!!))
        assertEquals(1, vault.entries.first().size)
        vault.disableBiometrics()
        assertNull(vault.cipherForUnlock())
        assertFalse(vault.hasBiometrics)
        assertEquals(UnlockResult.Opened, vault.unlock("123456".toCharArray()))
    }

    @Test
    fun anImageIsSealedAndComesBackTheSame() = runBlocking {
        val vault = vault()
        vault.create("123456".toCharArray(), SecretKind.PIN)
        vault.takeIn(Screenshot(id = 1, uri = "content://a", displayName = "kimlik.png", mimeType = "image/png", dateAdded = 1, dateModified = 1, width = 2, height = 3, fileSize = 200_000, isFavorite = false, text = "yazı"))
        val entry = vault.entries.first().single()
        val image = entry.image!!
        val file = File(directory, image.file)
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains(String(picture, 0, 64, Charsets.ISO_8859_1)))
        assertArrayEquals(picture, vault.open(image).use { it.readBytes() })
        assertEquals("yazı", image.text)
        assertEquals(listOf(image.file), directory.list()!!.toList())
        vault.delete(entry)
        assertEquals(0, directory.list()!!.size)
    }

    @Test
    fun destroyingLeavesNothingBehind() = runBlocking {
        val vault = vault()
        vault.create("123456".toCharArray(), SecretKind.PIN)
        vault.add(entry())
        vault.destroy()
        assertEquals(VaultState.NOT_SET, vault.state.value)
        assertTrue(items.rows.value.isEmpty())
        assertNull(header.header)
    }

    // The building blocks

    @Test
    fun changedDataIsRefused() {
        val key = VaultCrypto.random(32)
        val sealed = VaultCrypto.seal(key, byteArrayOf(1, 2, 3), "a")
        assertArrayEquals(byteArrayOf(1, 2, 3), VaultCrypto.open(key, sealed, "a"))
        assertThrows(WrongKeyException::class.java) { VaultCrypto.open(key, sealed, "b") }
        assertThrows(WrongKeyException::class.java) { VaultCrypto.open(VaultCrypto.random(32), sealed, "a") }
        assertThrows(WrongKeyException::class.java) { VaultCrypto.open(key, sealed.also { it[it.size - 1] = (it.last() + 1).toByte() }, "a") }
        assertThrows(WrongKeyException::class.java) { VaultCrypto.open(key, ByteArray(3), "a") }
    }

    private fun seal(plain: ByteArray, key: ByteArray) = ByteArrayOutputStream().also { out -> SealingStream(out, key).use { it.write(plain) } }.toByteArray()

    @Test
    fun streamsOfAnyLengthComeBackAndNoPartCanBeMissing() {
        val key = VaultCrypto.random(32)
        val block = 64 * 1024
        listOf(0, 1, block - 1, block, block + 1, block * 3).forEach { size ->
            val plain = ByteArray(size).also { Random(size.toLong()).nextBytes(it) }
            val sealed = seal(plain, key)
            assertArrayEquals("$size", plain, OpeningStream(sealed.inputStream(), key).use { it.readBytes() })
            if (size > block) {
                val whole = block + 16
                // Cut off exactly between two blocks, which no single block would notice.
                assertThrows(DamagedStreamException::class.java) { OpeningStream(sealed.copyOf(whole).inputStream(), key).use { it.readBytes() } }
                val swapped = sealed.copyOfRange(whole, minOf(whole * 2, sealed.size)) + sealed.copyOf(whole)
                assertThrows(DamagedStreamException::class.java) { OpeningStream(swapped.inputStream(), key).use { it.readBytes() } }
            }
        }
        assertThrows(DamagedStreamException::class.java) { OpeningStream(ByteArray(0).inputStream(), key).use { it.readBytes() } }
    }

    @Test
    fun weakSecretsAreNotAccepted() {
        assertFalse(SecretKind.PIN.accepts("12345"))
        assertFalse(SecretKind.PIN.accepts("12345a"))
        assertTrue(SecretKind.PIN.accepts("123456"))
        assertFalse(SecretKind.PASSWORD.accepts("kisa"))
        assertTrue(SecretKind.PASSWORD.accepts("uzun parola"))
    }

    @Test
    fun guessingTheOldSecretOfAnOpenVaultIsSlowedDownToo() = runBlocking {
        val vault = vault()
        vault.create("246813".toCharArray(), SecretKind.PIN)
        repeat(5) { assertFalse(vault.changeSecret("999999".toCharArray(), "135790".toCharArray(), SecretKind.PIN)) }
        assertFalse("the right one has to wait as well", vault.changeSecret("246813".toCharArray(), "135790".toCharArray(), SecretKind.PIN))
        assertTrue(vault.waitLeft() > 0)
    }

    @Test
    fun whatAnyoneWouldTryFirstCannotBeChosen() {
        listOf("111111", "123456", "987654", "121212", "123123", "010203", "311299", "19991231", "24122026").forEach {
            assertTrue(it, SecretKind.PIN.isWeak(it))
        }
        listOf("482915", "739164", "80417395").forEach { assertFalse(it, SecretKind.PIN.isWeak(it)) }
        listOf("password1", "Passwort12", "abcdefgh", "aaaaaaaa", "abcabcabc", "qwerty123").forEach { assertTrue(it, SecretKind.PASSWORD.isWeak(it)) }
        listOf("mavi kapı 7 kedi", "Tr0mbone-lake", "yeni parola").forEach { assertFalse(it, SecretKind.PASSWORD.isWeak(it)) }
    }
}
