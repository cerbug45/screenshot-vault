package com.baris.screenshotvault.data.cloud

import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Google Drive with the narrowest permission there is (`drive.file`): the app sees what it has put there itself and nothing
 * else. [token] gives an access key that is valid now.
 */
internal class GoogleDrive(private val base: String = "https://www.googleapis.com", private val token: suspend () -> String) : CloudClient {
    private suspend fun send(request: Request.Builder): Answer {
        val answer = Http.send(request.header("Authorization", "Bearer ${token()}").build())
        if (answer.isOk) return answer
        val reason = runCatching { answer.json().getJSONObject("error").getJSONArray("errors").getJSONObject(0).getString("reason") }.getOrNull()
        throw when (reason) {
            "storageQuotaExceeded" -> CloudException(CloudError.FULL)
            "userRateLimitExceeded", "rateLimitExceeded" -> CloudException(CloudError.OFFLINE, "Too many requests", waitSeconds = 10)
            "insufficientPermissions" -> CloudException(CloudError.SIGN_IN)
            else -> Http.failure(answer)
        }
    }

    override suspend fun who(): Pair<String, String> {
        val user = send(Request.Builder().url("$base/drive/v3/about?fields=user(emailAddress,displayName,permissionId)")).json().getJSONObject("user")
        val mail = user.optString("emailAddress")
        return user.optString("permissionId").ifEmpty { mail } to mail.ifEmpty { user.optString("displayName") }
    }

    override suspend fun room(): CloudRoom {
        val quota = send(Request.Builder().url("$base/drive/v3/about?fields=storageQuota(limit,usage)")).json().getJSONObject("storageQuota")
        return CloudRoom(quota.optString("usage").toLongOrNull() ?: 0, quota.optString("limit").toLongOrNull())
    }

    override suspend fun folder(name: String): String = child(child("root", CloudNames.ROOT), name)

    private suspend fun child(parent: String, name: String): String {
        val query = "mimeType='$FOLDER' and trashed=false and '$parent' in parents and name='${name.replace("\\", "\\\\").replace("'", "\\'")}'"
        val url = "$base/drive/v3/files".toHttpUrl().newBuilder().addQueryParameter("q", query).addQueryParameter("fields", "files(id)").build()
        val found = send(Request.Builder().url(url)).json().getJSONArray("files")
        if (found.length() > 0) return found.getJSONObject(0).getString("id")
        val folder = JSONObject().put("name", name).put("mimeType", FOLDER).put("parents", JSONArray().put(parent))
        return send(Request.Builder().url("$base/drive/v3/files?fields=id").post(Http.json(folder))).json().getString("id")
    }

    override suspend fun files(folder: String): List<RemoteFile> {
        val all = mutableListOf<RemoteFile>()
        var page: String? = null
        do {
            val url = "$base/drive/v3/files".toHttpUrl().newBuilder().addQueryParameter("q", "'$folder' in parents and trashed=false")
                .addQueryParameter("fields", "nextPageToken,files(id,name,size,md5Checksum)").addQueryParameter("pageSize", "1000")
                .apply { page?.let { addQueryParameter("pageToken", it) } }.build()
            val answer = send(Request.Builder().url(url)).json()
            val files = answer.getJSONArray("files")
            (0 until files.length()).mapTo(all) { read(files.getJSONObject(it)) }
            page = answer.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
        return all
    }

    private fun read(file: JSONObject) =
        RemoteFile(file.getString("id"), file.optString("name"), file.optString("size").toLongOrNull() ?: -1, file.optString("md5Checksum").ifEmpty { null })

    override suspend fun upload(folder: String, file: LocalFile): RemoteFile {
        val about = JSONObject().put("name", file.name).put("mimeType", file.mimeType).put("parents", JSONArray().put(folder))
        if (file.modified > 0) about.put("modifiedTime", Instant.ofEpochMilli(file.modified).toString())
        val started = send(
            Request.Builder().url("$base/upload/drive/v3/files?uploadType=resumable&fields=id,name,size,md5Checksum").post(Http.json(about))
                .header("X-Upload-Content-Type", file.mimeType).header("X-Upload-Content-Length", "${file.size}"),
        )
        val place = started.header("Location") ?: throw CloudException(CloudError.REFUSED, "No place to upload to")
        return read(send(Request.Builder().url(place).put(Http.body(file))).json())
    }

    override fun hash(input: InputStream): String {
        val digest = MessageDigest.getInstance("MD5")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return digest.digest().joinToString("") { "%02x".format(it) }
            digest.update(buffer, 0, read)
        }
    }

    private companion object {
        const val FOLDER = "application/vnd.google-apps.folder"
    }
}
