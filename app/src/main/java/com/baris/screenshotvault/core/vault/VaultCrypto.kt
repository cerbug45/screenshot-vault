package com.baris.screenshotvault.core.vault

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The secret did not fit, or the data was changed. Says nothing about which. */
class WrongKeyException : GeneralSecurityException("wrong key")

/** The primitives everything encrypted in this app is made of: AES-256-GCM and PBKDF2 with HMAC-SHA-512. */
object VaultCrypto {
    const val KEY_BYTES = 32
    const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128

    /** What OWASP recommends for PBKDF2 with SHA-512. Stored next to the salt, so that it can be raised later. */
    const val ITERATIONS = 210_000

    /** Refuses headers that ask for next to nothing or for minutes of work. */
    val ALLOWED_ITERATIONS = 100_000..5_000_000

    private val random = SecureRandom()

    fun random(bytes: Int) = ByteArray(bytes).also(random::nextBytes)

    /** Slow on purpose. [secret] is left to the caller to wipe. */
    fun stretch(secret: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(secret, salt, iterations, KEY_BYTES * 8)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** A key of its own for each purpose, so that no two uses ever share a nonce. */
    fun derive(key: ByteArray, purpose: String): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(purpose.toByteArray())

    /** Nonce, then ciphertext with its tag. [context] is not secret, but has to be the same when opening. */
    fun seal(key: ByteArray, plain: ByteArray, context: String): ByteArray {
        val nonce = random(NONCE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(context.toByteArray())
        return nonce + cipher.doFinal(plain)
    }

    /** Throws [WrongKeyException] if anything about it is not as it was sealed. */
    fun open(key: ByteArray, sealed: ByteArray, context: String): ByteArray {
        if (sealed.size < NONCE_BYTES + TAG_BITS / 8) throw WrongKeyException()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
            cipher.updateAAD(context.toByteArray())
            return cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
        } catch (_: GeneralSecurityException) {
            throw WrongKeyException()
        }
    }
}
