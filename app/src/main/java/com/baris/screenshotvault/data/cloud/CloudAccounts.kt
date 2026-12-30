package com.baris.screenshotvault.data.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Encrypts a text with a key that only this app on this device has, and that cannot be read out. */
class DeviceSeal(private val alias: String) {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(alias, null) as SecretKey?)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    fun close(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    /** Null if it was closed on another device, or its key is gone. */
    fun open(sealed: String): String? = try {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV)) }
        String(cipher.doFinal(bytes, IV, bytes.size - IV))
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

internal fun writeAccounts(accounts: List<CloudAccount>): String = JSONArray(
    accounts.map {
        JSONObject().put("provider", it.provider.name).put("id", it.id).put("name", it.name).put("token", it.token).put("url", it.url)
            .put("isAutomatic", it.isAutomatic).put("isExpired", it.isExpired)
    },
).toString()

internal fun readAccounts(stored: String): List<CloudAccount> = try {
    val all = JSONArray(stored)
    (0 until all.length()).map { all.getJSONObject(it) }.mapNotNull { one ->
        val provider = CloudProvider.entries.firstOrNull { it.name == one.optString("provider") } ?: return@mapNotNull null
        CloudAccount(
            provider, one.getString("id"), one.optString("name"), one.optString("token"), one.optString("url"), one.optBoolean("isAutomatic"), one.optBoolean("isExpired"),
        )
    }
} catch (_: JSONException) {
    emptyList()
}

/** The user's connected accounts. Kept encrypted, on this device only, and never part of a backup. */
@Singleton
class CloudAccounts @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("cloud-accounts", Context.MODE_PRIVATE)
    private val seal = DeviceSeal("cloud-accounts")
    private val mutableAll = MutableStateFlow(read())
    val all: StateFlow<List<CloudAccount>> = mutableAll.asStateFlow()

    private fun read(): List<CloudAccount> = prefs.getString(NAME, null)?.let(seal::open)?.let(::readAccounts).orEmpty()

    fun find(key: String): CloudAccount? = all.value.firstOrNull { it.key == key }

    /** Adds [account] or takes the place of the one with the same key, whose choices are kept. */
    @Synchronized
    fun connect(account: CloudAccount) {
        val old = find(account.key)
        store(all.value.filter { it.key != account.key } + account.copy(isAutomatic = old?.isAutomatic ?: account.isAutomatic, isExpired = false))
    }

    @Synchronized
    fun change(key: String, change: (CloudAccount) -> CloudAccount) = store(all.value.map { if (it.key == key) change(it) else it })

    @Synchronized
    fun forget(key: String) = store(all.value.filter { it.key != key })

    private fun store(accounts: List<CloudAccount>) {
        prefs.edit().putString(NAME, seal.close(writeAccounts(accounts))).commit()
        mutableAll.value = accounts
    }

    private companion object {
        const val NAME = "accounts"
    }
}
