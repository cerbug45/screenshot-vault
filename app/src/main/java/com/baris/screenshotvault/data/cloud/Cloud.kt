package com.baris.screenshotvault.data.cloud

import androidx.annotation.StringRes
import com.baris.screenshotvault.R
import java.io.InputStream

/** Where the user can have an account of their own. Stored by name. [app] is the provider's own app, whose icon is shown if it is installed. */
enum class CloudProvider(@StringRes val label: Int, val app: String?) {
    GOOGLE_DRIVE(R.string.cloud_google_drive, "com.google.android.apps.docs"),
    ONEDRIVE(R.string.cloud_onedrive, "com.microsoft.skydrive"),
    DROPBOX(R.string.cloud_dropbox, "com.dropbox.android"),

    /** Nextcloud, ownCloud, Yandex Disk, pCloud, Koofr, a NAS at home: anything that speaks WebDAV. */
    WEBDAV(R.string.cloud_webdav, null),
}

/**
 * An account of the user, connected on this device. [id] is what the provider knows it by, [name] what the user does. [token]
 * is what lets the app in: it is only ever kept encrypted and never leaves the device except to the provider itself.
 */
data class CloudAccount(
    val provider: CloudProvider,
    val id: String,
    val name: String,
    val token: String = "",
    /** The address, for WebDAV. */
    val url: String = "",
    /** New images are uploaded by themselves. */
    val isAutomatic: Boolean = false,
    /** The provider no longer lets the app in; the user has to sign in again. */
    val isExpired: Boolean = false,
) {
    /** Names the account in the database. */
    val key: String get() = "$provider:$id"

    override fun toString() = "CloudAccount($provider)"
}

/** Why something could not be uploaded. Stored by name. */
enum class CloudError(@StringRes val label: Int) {
    /** No connection, or the provider is busy: goes on by itself later. */
    OFFLINE(R.string.cloud_error_offline),
    SIGN_IN(R.string.cloud_error_sign_in),
    FULL(R.string.cloud_error_full),
    IMAGE(R.string.cloud_error_image),
    REFUSED(R.string.cloud_error_refused),
}

class CloudException(val error: CloudError, message: String? = null, cause: Throwable? = null, val waitSeconds: Long? = null) : Exception(message ?: error.name, cause)

/** A file as it is in the cloud. [hash] is the provider's own kind of checksum, if it tells one. */
data class RemoteFile(val id: String, val name: String, val size: Long, val hash: String? = null)

/** What is uploaded. [modified] is when the image is from, 0 if that is not known. [open] may be called more than once. */
class LocalFile(val name: String, val mimeType: String, val size: Long, val modified: Long = 0, val open: () -> InputStream)

/** Room in the account in bytes. [total] is null if there is no limit. */
data class CloudRoom(val used: Long, val total: Long?)

/**
 * The few things this app does in a cloud, always inside a folder of its own. Nothing is ever deleted or changed there. Every
 * function throws [CloudException].
 */
interface CloudClient {
    /** Who is signed in: the provider's id and a name to show. */
    suspend fun who(): Pair<String, String>

    suspend fun room(): CloudRoom? = null

    /** The folder called [name] inside this app's folder, made if it is not there. */
    suspend fun folder(name: String): String

    suspend fun files(folder: String): List<RemoteFile>

    /** Gives back the file as the provider has stored it. */
    suspend fun upload(folder: String, file: LocalFile): RemoteFile

    /** The checksum the provider would give [input], or null if it gives none. */
    fun hash(input: InputStream): String? = null
}

object CloudNames {
    /** This app's folder in every cloud. */
    const val ROOT = "Screenshot Vault"
    private const val MOST = 100

    /** What no provider refuses as the name of a folder or a file. */
    fun clean(name: String, otherwise: String = ROOT): String =
        name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").replace(Regex(" +"), " ").trim().trimEnd('.').trimStart('~').take(MOST).trim().ifEmpty { otherwise }

    /** [name], or with a number if [taken] has it already. */
    fun free(name: String, taken: Set<String>): String {
        if (name.lowercase() !in taken) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        return generateSequence(2) { it + 1 }.map { "${name.take(dot)} ($it)${name.drop(dot)}" }.first { it.lowercase() !in taken }
    }
}
