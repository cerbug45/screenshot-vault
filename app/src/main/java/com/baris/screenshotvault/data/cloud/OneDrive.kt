package com.baris.screenshotvault.data.cloud

import okhttp3.Request
import org.json.JSONObject

/** OneDrive through Microsoft Graph. The permission is for the app's own folder, "Apps / <name of the app>", and nothing else. */
internal class OneDrive(private val base: String = "https://graph.microsoft.com/v1.0", private val token: suspend () -> String) : CloudClient {
    private suspend fun ask(request: Request.Builder): Answer = Http.send(request.header("Authorization", "Bearer ${token()}").build())

    private suspend fun send(request: Request.Builder): Answer = ask(request).also { if (!it.isOk) throw failure(it) }

    private fun failure(answer: Answer): CloudException = when (runCatching { answer.json().getJSONObject("error").getString("code") }.getOrNull()) {
        "quotaLimitReached", "insufficientStorage" -> CloudException(CloudError.FULL)
        "activityLimitReached" -> CloudException(CloudError.OFFLINE, "Too many requests", waitSeconds = answer.header("Retry-After")?.toLongOrNull() ?: 10)
        "InvalidAuthenticationToken", "unauthenticated" -> CloudException(CloudError.SIGN_IN)
        else -> Http.failure(answer)
    }

    override suspend fun who(): Pair<String, String> {
        val user = send(Request.Builder().url("$base/me?\$select=id,displayName,userPrincipalName,mail")).json()
        val mail = user.optString("mail").ifEmpty { user.optString("userPrincipalName") }.takeIf { it != "null" }.orEmpty()
        return user.getString("id") to mail.ifEmpty { user.optString("displayName") }
    }

    override suspend fun folder(name: String): String {
        val folder = JSONObject().put("name", name).put("folder", JSONObject()).put("@microsoft.graph.conflictBehavior", "fail")
        val made = ask(Request.Builder().url("$base/me/drive/special/approot/children").post(Http.json(folder)))
        if (made.isOk) return made.json().getString("id")
        if (made.code != 409) throw failure(made)
        return send(Request.Builder().url("$base/me/drive/special/approot:/${encode(name)}")).json().getString("id")
    }

    override suspend fun files(folder: String): List<RemoteFile> {
        val all = mutableListOf<RemoteFile>()
        var next: String? = "$base/me/drive/items/$folder/children?\$select=id,name,size,file&\$top=200"
        while (next != null) {
            val page = send(Request.Builder().url(next)).json()
            val files = page.getJSONArray("value")
            (0 until files.length()).map { files.getJSONObject(it) }.filter { it.has("file") }.mapTo(all, ::read)
            next = page.optString("@odata.nextLink").ifEmpty { null }
        }
        return all
    }

    private fun read(file: JSONObject) = RemoteFile(file.getString("id"), file.optString("name"), file.optLong("size", -1))

    override suspend fun upload(folder: String, file: LocalFile): RemoteFile {
        val place = "$base/me/drive/items/$folder:/${encode(file.name)}:"
        if (file.size <= SMALL) {
            return read(send(Request.Builder().url("$place/content?@microsoft.graph.conflictBehavior=rename").put(Http.body(file))).json())
        }
        val about = JSONObject().put("item", JSONObject().put("@microsoft.graph.conflictBehavior", "rename"))
        val address = send(Request.Builder().url("$place/createUploadSession").post(Http.json(about))).json().getString("uploadUrl")
        var from = 0L
        while (true) {
            val length = minOf(PART, file.size - from)
            // This address is the permission itself and takes no key.
            val answer = Http.send(
                Request.Builder().url(address).header("Content-Range", "bytes $from-${from + length - 1}/${file.size}").put(Http.body(file, from, length, "application/octet-stream")).build(),
            )
            if (!answer.isOk) throw failure(answer)
            from += length
            if (from >= file.size) return read(answer.json())
        }
    }

    private fun encode(name: String): String = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    private companion object {
        const val SMALL = 4L * 1024 * 1024

        /** Has to be a multiple of 320 KiB. */
        const val PART = 24L * 320 * 1024
    }
}
