package com.baris.screenshotvault.data.vault

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import com.baris.screenshotvault.core.vault.DeviceKeys
import com.baris.screenshotvault.core.vault.WrongKeyException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

private const val STORE = "AndroidKeyStore"
private const val DEVICE_KEY = "vault-device"
private const val BIOMETRIC_KEY = "vault-biometric"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_BYTES = 12

/** Keys in the Android Keystore. Their bytes are never visible to the app, and they go when the app is uninstalled. */
class AndroidDeviceKeys @Inject constructor() : DeviceKeys {
    private val store get() = KeyStore.getInstance(STORE).apply { load(null) }

    private fun key(name: String) = store.getKey(name, null) as SecretKey?

    private fun create(name: String, biometric: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (biometric) {
            spec.setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
            // Asked for on each use. Before Android 11 that is the default.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec.build()) }.generateKey()
    }

    override fun wrap(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The keystore insists on choosing the nonce itself.
        cipher.init(Cipher.ENCRYPT_MODE, key(DEVICE_KEY) ?: create(DEVICE_KEY, biometric = false))
        return cipher.iv + cipher.doFinal(data)
    }

    override fun unwrap(data: ByteArray): ByteArray {
        val key = key(DEVICE_KEY) ?: throw WrongKeyException()
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, IV_BYTES))
            return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
        } catch (_: GeneralSecurityException) {
            throw WrongKeyException()
        }
    }

    override fun newBiometricCipher(): Cipher {
        deleteBiometricKey()
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, create(BIOMETRIC_KEY, biometric = true)) }
    }

    override fun biometricCipher(iv: ByteArray): Cipher? {
        val key = key(BIOMETRIC_KEY) ?: return null
        return try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            null
        }
    }

    override fun deleteBiometricKey() = store.deleteEntry(BIOMETRIC_KEY)
}
