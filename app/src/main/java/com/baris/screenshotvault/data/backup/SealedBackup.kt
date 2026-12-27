package com.baris.screenshotvault.data.backup

import com.baris.screenshotvault.core.vault.OpeningStream
import com.baris.screenshotvault.core.vault.SealingStream
import com.baris.screenshotvault.core.vault.VaultCrypto
import com.baris.screenshotvault.core.vault.WrongKeyException
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * An encrypted backup: a short header and then the ZIP, sealed block by block with a key made for this file alone. The
 * header holds that key, sealed with the stretched password. Nothing else about the contents can be read without it.
 */
internal object SealedBackup {
    private val MAGIC = "SCRNVLT1".toByteArray()
    private const val KEY = "backup-key-1"
    private const val MAX_KEY = 256

    fun isSealed(start: ByteArray) = start.size >= MAGIC.size && start.copyOf(MAGIC.size).contentEquals(MAGIC)

    /** How much [isSealed] has to see. */
    val headBytes: Int get() = MAGIC.size

    /** What is written to the result ends up sealed in [output]. It has to be closed, which closes [output] too. */
    fun sealing(output: OutputStream, password: CharArray): OutputStream {
        val key = VaultCrypto.random(VaultCrypto.KEY_BYTES)
        val salt = VaultCrypto.random(VaultCrypto.SALT_BYTES)
        val stretched = VaultCrypto.stretch(password, salt, VaultCrypto.ITERATIONS)
        val sealed = VaultCrypto.seal(stretched, key, KEY)
        stretched.fill(0)
        DataOutputStream(output).run {
            write(MAGIC)
            writeInt(VaultCrypto.ITERATIONS)
            write(salt)
            writeInt(sealed.size)
            write(sealed)
            flush()
        }
        return SealingStream(output, key)
    }

    /** Throws a [BackupException]: PASSWORD if it does not fit, INVALID if this is no such file. */
    fun opening(input: InputStream, password: CharArray): InputStream {
        val header = DataInputStream(input)
        try {
            val magic = ByteArray(MAGIC.size).also(header::readFully)
            if (!isSealed(magic)) throw BackupException(BackupError.INVALID)
            val iterations = header.readInt()
            val salt = ByteArray(VaultCrypto.SALT_BYTES).also(header::readFully)
            val size = header.readInt()
            if (iterations !in VaultCrypto.ALLOWED_ITERATIONS || size !in 1..MAX_KEY) throw BackupException(BackupError.INVALID)
            val sealed = ByteArray(size).also(header::readFully)
            val stretched = VaultCrypto.stretch(password, salt, iterations)
            val key = try {
                VaultCrypto.open(stretched, sealed, KEY)
            } catch (_: WrongKeyException) {
                throw BackupException(BackupError.PASSWORD)
            } finally {
                stretched.fill(0)
            }
            return OpeningStream(input, key)
        } catch (_: EOFException) {
            throw BackupException(BackupError.INVALID)
        }
    }
}
