package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.core.vault.VaultEntry
import com.baris.screenshotvault.core.vault.WrongKeyException
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.vault.AndroidDeviceKeys
import com.baris.screenshotvault.data.vault.PrefsVaultHeader
import com.baris.screenshotvault.data.vault.UnlockResult
import com.baris.screenshotvault.data.vault.Vault
import com.baris.screenshotvault.data.vault.VaultState
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The vault with the platform's own cryptography, keystore, preferences and database. */
@RunWith(AndroidJUnit4::class)
class VaultDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    private val folder = File(context.cacheDir, "vault-test")
    private var time = 1_000_000L

    private fun vault() = Vault(database.vaultDao(), PrefsVaultHeader(context), AndroidDeviceKeys(), AndroidImageStore(context), folder) { time }

    @After
    fun clean() = runBlocking {
        vault().destroy()
        folder.deleteRecursively()
        database.close()
    }

    @Test
    fun whatIsPutInComesBackAfterARestart() = runBlocking {
        val vault = vault()
        assertEquals(VaultState.NOT_SET, vault.state.value)
        vault.create("246810".toCharArray(), SecretKind.PIN)
        vault.add(VaultEntry(kind = SensitiveKind.IBAN, title = "Hesap", value = "TR33 0006", createdAt = 1))
        val stored = database.vaultDao().all().single().payload
        assertFalse("TR33" in String(stored, Charsets.ISO_8859_1))

        val again = vault()
        assertEquals(VaultState.LOCKED, again.state.value)
        assertTrue(again.unlock("111111".toCharArray()) is UnlockResult.Refused)
        assertEquals(UnlockResult.Opened, again.unlock("246810".toCharArray()))
        assertEquals("TR33 0006", again.entries.first().single().value)
        again.close()
        assertTrue(again.entries.first().isEmpty())
    }

    @Test
    fun theDeviceKeyRefusesWhatItDidNotWrap() {
        val keys = AndroidDeviceKeys()
        val wrapped = keys.wrap(byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), AndroidDeviceKeys().unwrap(wrapped))
        wrapped[wrapped.size - 1] = (wrapped.last() + 1).toByte()
        assertThrows(WrongKeyException::class.java) { keys.unwrap(wrapped) }
    }
}
