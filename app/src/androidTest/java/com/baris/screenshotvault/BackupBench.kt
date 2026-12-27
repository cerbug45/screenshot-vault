package com.baris.screenshotvault

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.vault.DeviceKeys
import com.baris.screenshotvault.core.vault.VaultCrypto
import com.baris.screenshotvault.core.vault.VaultHeader
import com.baris.screenshotvault.core.vault.VaultHeaderStore
import com.baris.screenshotvault.data.backup.BackupManager
import com.baris.screenshotvault.data.backup.ExtrasStore
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.insight.InsightStamps
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.data.reminder.ReminderAlarm
import com.baris.screenshotvault.data.reminder.ReminderCenter
import com.baris.screenshotvault.data.reminder.ReminderNotifier
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.vault.Vault
import java.io.File
import javax.crypto.Cipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** A device of its own for backup tests: a library and a vault, with nothing running behind the test. */
class BackupBench(private val context: Context, private val name: String) {
    init { context.deleteDatabase(name) }

    val database = Room.databaseBuilder<VaultDatabase>(context, name).setDriver(BundledSQLiteDriver()).addCallback(BuiltInCategories).build()
    val dao = database.screenshotDao()
    private val images = AndroidImageStore(context)
    val repository = DefaultScreenshotRepository(dao, images, object : OcrScheduler {
        override fun schedule() = Unit
    })

    val header = object : VaultHeaderStore {
        override var header: VaultHeader? = null
        override var failures = 0
        override var waitingSince = 0L
    }
    private val keys = object : DeviceKeys {
        private val key = VaultCrypto.random(VaultCrypto.KEY_BYTES)
        override fun wrap(data: ByteArray) = VaultCrypto.seal(key, data, "device")
        override fun unwrap(data: ByteArray) = VaultCrypto.open(key, data, "device")
        override fun newBiometricCipher(): Cipher = error("not here")
        override fun biometricCipher(iv: ByteArray): Cipher? = null
        override fun deleteBiometricKey() = Unit
    }
    val vaultFiles = File(context.cacheDir, "$name-vault")
    val vault = Vault(database.vaultDao(), header, keys, images, vaultFiles) { 1_000 }

    var alarm: Long? = null
    private val reminders = ReminderCenter(
        database.reminderDao(),
        object : ReminderAlarm {
            override fun set(at: Long) { alarm = at }
            override fun cancel() { alarm = null }
        },
        object : ReminderNotifier {
            override fun show(reminder: ReminderEntity) = Unit
            override fun dismiss(id: Long) = Unit
            override fun isAllowed() = false
        },
        InsightStamps(context),
    )

    /** Each one is what a newly started app would have. */
    fun manager() = BackupManager(
        context, dao, repository, ExtrasStore(database.backupDao(), dao), vault, reminders, CoroutineScope(Dispatchers.Default),
    )

    suspend fun ids() = dao.allUris().map { dao.findDuplicate(it, "")!!.id }

    suspend fun close() {
        ids().forEach { repository.delete(it) }
        vaultFiles.deleteRecursively()
        database.close()
        context.deleteDatabase(name)
    }
}
