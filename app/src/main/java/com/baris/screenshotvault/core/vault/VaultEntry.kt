package com.baris.screenshotvault.core.vault

import com.baris.screenshotvault.core.insight.SensitiveKind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** An image that lives in the vault. [file] names the sealed file, [key] is made for it alone. */
class VaultImage(val file: String, val key: ByteArray, val mimeType: String, val width: Int, val height: Int, val size: Long, val hash: String, val text: String)

/**
 * One entry of the vault. [sourceHash] and [sourceId] lead back to the image in the archive it was read from; the hash
 * still does so after a restore, when the id has changed.
 */
data class VaultEntry(
    val id: Long = 0,
    val kind: SensitiveKind,
    val title: String,
    val value: String,
    val note: String = "",
    val sourceId: Long? = null,
    val sourceHash: String? = null,
    val image: VaultImage? = null,
    val createdAt: Long,
) {
    /** Never the contents: this may end up in an error report. */
    override fun toString() = "VaultEntry($id)"

    fun write(): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { out ->
            out.writeByte(FORMAT)
            out.text(kind.name)
            out.text(title)
            out.text(value)
            out.text(note)
            out.writeLong(sourceId ?: 0)
            out.text(sourceHash.orEmpty())
            out.writeLong(createdAt)
            out.writeBoolean(image != null)
            image?.let {
                out.text(it.file)
                out.writeInt(it.key.size)
                out.write(it.key)
                out.text(it.mimeType)
                out.writeInt(it.width)
                out.writeInt(it.height)
                out.writeLong(it.size)
                out.text(it.hash)
                out.text(it.text)
            }
        }
    }.toByteArray()

    companion object {
        private const val FORMAT = 1

        // writeUTF stops at 64 KB, which the text of a long screenshot can exceed.
        private fun DataOutputStream.text(text: String) = text.toByteArray().let {
            writeInt(it.size)
            write(it)
        }

        private fun DataInputStream.bytes(): ByteArray {
            val size = readInt()
            require(size in 0..available())
            return ByteArray(size).also(::readFully)
        }

        private fun DataInputStream.text() = String(bytes())

        /** Throws if the bytes are not an entry; they have been checked against changes before. */
        fun read(id: Long, bytes: ByteArray): VaultEntry = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readByte().toInt() == FORMAT)
            val kind = input.text()
            VaultEntry(
                id, SensitiveKind.entries.firstOrNull { it.name == kind } ?: SensitiveKind.OTHER, input.text(), input.text(), input.text(),
                input.readLong().takeIf { it > 0 }, input.text().ifEmpty { null }, createdAt = input.readLong(),
                image = if (!input.readBoolean()) null else VaultImage(
                    input.text(), input.bytes(), input.text(), input.readInt(), input.readInt(), input.readLong(), input.text(), input.text(),
                ),
            )
        }
    }
}
