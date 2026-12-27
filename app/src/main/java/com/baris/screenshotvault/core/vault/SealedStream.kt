package com.baris.screenshotvault.core.vault

import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The data was cut short, put in another order or changed. */
class DamagedStreamException : IOException("damaged")

/*
 * Large files are sealed in blocks, so that nothing is handed out before it has been checked and memory stays small.
 * Every block has its number and whether it is the last one in its nonce: blocks cannot be swapped, repeated or left out,
 * and an end that is missing is noticed. The key must be used for one stream only.
 */
private const val BLOCK = 64 * 1024
private const val TAG = 16

private fun blockCipher(mode: Int, key: SecretKeySpec, index: Long, last: Boolean): Cipher {
    val nonce = ByteBuffer.allocate(12).putLong(index).putInt(if (last) 1 else 0).array()
    return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(TAG * 8, nonce)) }
}

/** Has to be closed for the end to be written. Closing does not mean success: after an error the file must be dropped. */
class SealingStream(output: OutputStream, key: ByteArray) : FilterOutputStream(output) {
    private val key = SecretKeySpec(key, "AES")
    private val block = ByteArray(BLOCK)
    private var filled = 0
    private var index = 0L
    private var closed = false

    override fun write(byte: Int) = write(byteArrayOf(byte.toByte()), 0, 1)

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        var from = offset
        var left = length
        while (left > 0) {
            // A full block is only written once more follows, so that the last one is never empty but for an empty file.
            if (filled == BLOCK) writeBlock(last = false)
            val count = minOf(left, BLOCK - filled)
            System.arraycopy(bytes, from, block, filled, count)
            filled += count
            from += count
            left -= count
        }
    }

    private fun writeBlock(last: Boolean) {
        out.write(blockCipher(Cipher.ENCRYPT_MODE, key, index++, last).doFinal(block, 0, filled))
        filled = 0
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            writeBlock(last = true)
            out.flush()
        } finally {
            block.fill(0)
            out.close()
        }
    }
}

/** Throws [DamagedStreamException] instead of returning anything that has not been checked. */
class OpeningStream(private val input: InputStream, key: ByteArray) : InputStream() {
    private val key = SecretKeySpec(key, "AES")
    private val sealed = ByteArray(BLOCK + TAG)
    private var held = input.fill(sealed)
    private var plain = ByteArray(0)
    private var position = 0
    private var index = 0L
    private var ended = false

    private fun InputStream.fill(buffer: ByteArray): Int {
        var count = 0
        while (count < buffer.size) {
            val read = read(buffer, count, buffer.size - count)
            if (read < 0) break
            count += read
        }
        return count
    }

    private fun advance(): Boolean {
        if (ended) return false
        val next = ByteArray(sealed.size)
        val following = if (held == sealed.size) input.fill(next) else 0
        val last = following == 0
        // Too short to hold even a tag. Some providers answer that with an error of another kind.
        if (held < TAG) throw DamagedStreamException()
        try {
            plain = blockCipher(Cipher.DECRYPT_MODE, key, index++, last).doFinal(sealed, 0, held)
        } catch (_: GeneralSecurityException) {
            throw DamagedStreamException()
        }
        position = 0
        ended = last
        System.arraycopy(next, 0, sealed, 0, following)
        held = following
        return true
    }

    override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 255 }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (position == plain.size) if (!advance()) return -1
        val count = minOf(length, plain.size - position)
        System.arraycopy(plain, position, bytes, offset, count)
        position += count
        return count
    }

    override fun close() {
        plain.fill(0)
        input.close()
    }
}
