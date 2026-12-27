package com.baris.screenshotvault.data.vault

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.core.vault.VaultHeader
import com.baris.screenshotvault.core.vault.VaultHeaderStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Written at once: losing it would lose the vault, and an attempt has to count even if the app is closed right after. */
class PrefsVaultHeader @Inject constructor(@ApplicationContext context: Context) : VaultHeaderStore {
    private val store = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    private fun bytes(name: String) = store.getString(name, null)?.let { Base64.decode(it, Base64.NO_WRAP) }

    private fun SharedPreferences.Editor.bytes(name: String, value: ByteArray?) =
        if (value == null) remove(name) else putString(name, Base64.encodeToString(value, Base64.NO_WRAP))

    override var header: VaultHeader?
        get() {
            val salt = bytes("salt") ?: return null
            val wrapped = bytes("wrapped") ?: return null
            val kind = SecretKind.entries.firstOrNull { it.name == store.getString("kind", null) } ?: return null
            return VaultHeader(kind, store.getInt("iterations", 0), salt, wrapped, bytes("biometricIv"), bytes("biometricKey"))
        }
        set(value) {
            val editor = store.edit()
            if (value == null) {
                editor.clear()
            } else {
                editor.putString("kind", value.kind.name).putInt("iterations", value.iterations)
                editor.bytes("salt", value.salt)
                editor.bytes("wrapped", value.wrapped)
                editor.bytes("biometricIv", value.biometricIv)
                editor.bytes("biometricKey", value.biometricKey)
            }
            check(editor.commit()) { "header not written" }
        }

    override var failures: Int
        get() = store.getInt("failures", 0)
        set(value) {
            store.edit().putInt("failures", value).commit()
        }

    override var waitingSince: Long
        get() = store.getLong("waitingSince", 0)
        set(value) {
            store.edit().putLong("waitingSince", value).commit()
        }
}
