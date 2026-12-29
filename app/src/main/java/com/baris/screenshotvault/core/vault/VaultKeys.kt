package com.baris.screenshotvault.core.vault

import javax.crypto.Cipher

/** Keys that never leave the device's secure hardware. Behind an interface so that the vault can be tested without it. */
interface DeviceKeys {
    /** Bound to this device: a copy of the app's files is useless without it. */
    fun wrap(data: ByteArray): ByteArray

    /** Throws [WrongKeyException] if this device did not wrap it. */
    fun unwrap(data: ByteArray): ByteArray

    /** A cipher that only works after the person has shown a fingerprint or face. Replaces the key of an earlier one. */
    fun newBiometricCipher(): Cipher

    /** Null if the key is gone, as after a new fingerprint has been added to the device. */
    fun biometricCipher(iv: ByteArray): Cipher?

    fun deleteBiometricKey()
}

/** What the person proves themselves with. */
enum class SecretKind {
    PIN, PASSWORD;

    fun accepts(secret: String) = if (this == PIN) secret.length in 6..12 && secret.all { it in '0'..'9' } else secret.length in 8..128

    /** What anyone would try first. Only asked when a secret is chosen: an old one must go on opening its vault. */
    fun isWeak(secret: String): Boolean {
        val plain = secret.lowercase()
        if (plain.toSet().size <= 2) return true
        // 123456, 654321, 2468.. and abcdefgh: always the same step to the next.
        if (plain.zipWithNext { a, b -> b - a }.toSet().size == 1) return true
        // 121212, 123123, abcabcabc.
        if ((1..plain.length / 2).any { plain.length % it == 0 && plain == plain.take(it).repeat(plain.length / it) }) return true
        return if (this == PIN) isDate(plain) else common.any { plain.startsWith(it) && plain.length - it.length <= 4 }
    }

    private fun isDate(digits: String): Boolean {
        fun day(at: Int) = digits.substring(at, at + 2).toInt() in 1..31
        fun month(at: Int) = digits.substring(at, at + 2).toInt() in 1..12
        fun year(at: Int) = digits.substring(at, at + 4).toInt() in 1900..2099
        return when (digits.length) {
            6 -> day(0) && month(2) || month(0) && day(2) || month(2) && day(4)
            8 -> (day(0) && month(2) || month(0) && day(2)) && year(4) || year(0) && month(4) && day(6)
            else -> false
        }
    }

    private companion object {
        val common = listOf("password", "passwort", "motdepasse", "contraseña", "senha", "parola", "sifre", "şifre", "qwerty", "qwertz", "azerty", "iloveyou", "welcome", "admin", "letmein", "12345678")
    }
}

/** How the vault's key is locked away. Everything here may be read by anyone without giving anything away. */
class VaultHeader(
    val kind: SecretKind,
    val iterations: Int,
    val salt: ByteArray,
    /** The vault's key, sealed with the stretched secret and then wrapped by the device. */
    val wrapped: ByteArray,
    val biometricIv: ByteArray? = null,
    val biometricKey: ByteArray? = null,
)

/** Keeps the header and counts wrong attempts, across restarts. */
interface VaultHeaderStore {
    var header: VaultHeader?
    var failures: Int

    /** When the present waiting time began, on a clock that starts at zero with the device. */
    var waitingSince: Long
}

/** Longer and longer pauses after wrong attempts. Nothing is ever deleted because of them. */
object Attempts {
    private const val FREE = 5

    fun pause(failures: Int): Long = if (failures < FREE) 0 else minOf(30_000L shl minOf(failures - FREE, 7), 3_600_000L)

    /** What is left of the pause. After a restart of the device, whose clock then begins anew, it starts again. */
    fun remaining(store: VaultHeaderStore, now: Long): Long {
        val pause = pause(store.failures)
        if (pause == 0L) return 0
        if (now < store.waitingSince) store.waitingSince = now
        return (store.waitingSince + pause - now).coerceAtLeast(0)
    }
}
