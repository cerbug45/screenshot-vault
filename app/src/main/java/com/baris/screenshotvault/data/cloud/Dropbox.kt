package com.baris.screenshotvault.data.cloud

import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Dropbox with an app that only has a folder of its own, "Apps / <name of the app>". A folder is known by its path. */
internal class Dropbox(
    private val api: String = "https://api.dropboxapi.com/2",
    private val content: String = "https://content.dropboxapi.com/2",
    private val token: suspend () -> String,
) : CloudClient {
    private suspend fun ask(request: Request.Builder): Answer = Http.send(request.header("Authorization", "Bearer ${token()}").build())

    private suspend fun call(path: String, about: JSONObject): Answer = ask(Request.Builder().url("$api/$path").post(Http.json(about)))

    private fun failure(answer: Answer): CloudException {
        val summary = runCatching { answer.json().getString("error_summary") }.getOrDefault("")
        return when {
            "insufficient_space" in summary -> CloudException(CloudError.FULL)
            "expired_access_token" in summary || "invalid_access_token" in summary || "missing_scope" in summary -> CloudException(CloudError.SIGN_IN)
            "too_many" in summary -> CloudException(CloudError.OFFLINE, "Too many requests", waitSeconds = answer.header("Retry-After")?.toLongOrNull() ?: 5)
            else -> Http.failure(answer)
        }
    }

    private fun Answer.orThrow(): Answer = also { if (!isOk) throw failure(this) }

    override suspend fun who(): Pair<String, String> {
        val user = ask(Request.Builder().url("$api/users/get_current_account").post(ByteArray(0).toRequestBody())).orThrow().json()
        return user.getString("account_id") to user.optString("email")
    }

    override suspend fun room(): CloudRoom {
        val space = ask(Request.Builder().url("$api/users/get_space_usage").post(ByteArray(0).toRequestBody())).orThrow().json()
        return CloudRoom(space.optLong("used"), space.optJSONObject("allocation")?.optLong("allocated", -1)?.takeIf { it > 0 })
    }

    override suspend fun folder(name: String): String {
        val path = "/$name"
        val made = call("files/create_folder_v2", JSONObject().put("path", path).put("autorename", false))
        if (!made.isOk && "path/conflict/folder" !in made.text) throw failure(made)
        return path
    }

    override suspend fun files(folder: String): List<RemoteFile> {
        val all = mutableListOf<RemoteFile>()
        var page = call("files/list_folder", JSONObject().put("path", folder).put("limit", 1000)).orThrow().json()
        while (true) {
            val files = page.getJSONArray("entries")
            (0 until files.length()).map { files.getJSONObject(it) }.filter { it.optString(".tag") == "file" }.mapTo(all, ::read)
            if (!page.optBoolean("has_more")) return all
            page = call("files/list_folder/continue", JSONObject().put("cursor", page.getString("cursor"))).orThrow().json()
        }
    }

    private fun read(file: JSONObject) =
        RemoteFile(file.getString("id"), file.optString("name"), file.optLong("size", -1), file.optString("content_hash").ifEmpty { null })

    override suspend fun upload(folder: String, file: LocalFile): RemoteFile {
        val about = JSONObject().put("path", "$folder/${file.name}").put("mode", "add").put("autorename", true).put("mute", true)
        // To the second: Dropbox refuses fractions.
        if (file.modified > 0) about.put("client_modified", Instant.ofEpochSecond(file.modified / 1000).toString())
        return read(
            ask(
                Request.Builder().url("$content/files/upload").header("Dropbox-API-Arg", plain(about.toString())).post(Http.body(file, type = "application/octet-stream")),
            ).orThrow().json(),
        )
    }

    /** A header may only hold plain letters. */
    private fun plain(text: String): String = buildString { text.forEach { if (it.code in 32..126) append(it) else append("\\u%04x".format(it.code)) } }

    /** Dropbox takes the checksum of each 4 MB, and then the checksum of all of those. */
    override fun hash(input: InputStream): String {
        val whole = MessageDigest.getInstance("SHA-256")
        val part = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var inPart = 0
        while (true) {
            val read = input.read(buffer, 0, minOf(buffer.size, PART - inPart))
            if (read < 0) break
            part.update(buffer, 0, read)
            inPart += read
            if (inPart == PART) {
                whole.update(part.digest())
                inPart = 0
            }
        }
        if (inPart > 0) whole.update(part.digest())
        return whole.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val PART = 4 * 1024 * 1024
    }
}
