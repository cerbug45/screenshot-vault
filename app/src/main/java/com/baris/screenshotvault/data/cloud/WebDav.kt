package com.baris.screenshotvault.data.cloud

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Any server that speaks WebDAV. A folder is known by its address. The password is only sent over an encrypted connection; an
 * address without one is refused.
 */
internal class WebDav(address: String, private val user: String, private val password: String, private val allowPlain: Boolean = false) : CloudClient {
    private val base: HttpUrl = address.trim().trimEnd('/').toHttpUrlOrNull()?.takeIf { it.isHttps || allowPlain } ?: throw CloudException(CloudError.REFUSED, "No https address")

    private suspend fun ask(request: Request.Builder): Answer = Http.send(request.header("Authorization", Credentials.basic(user, password, Charsets.UTF_8)).build())

    private fun find(url: HttpUrl, depth: Int) = Request.Builder().url(url).header("Depth", "$depth").method("PROPFIND", FIND.toRequestBody("application/xml; charset=utf-8".toMediaType()))

    private fun Answer.orThrow(): Answer = also { if (!isOk) throw Http.failure(this) }

    override suspend fun who(): Pair<String, String> {
        ask(find(base, 0)).orThrow()
        return "$user@${base.host}" to "$user · ${base.host}"
    }

    override suspend fun folder(name: String): String {
        val root = base.newBuilder().addPathSegment(CloudNames.ROOT).build()
        make(root)
        return root.newBuilder().addPathSegment(name).build().also { make(it) }.toString()
    }

    /** 405: it is there already. Some servers say 301 or 409 for that, so then the folder is looked at. */
    private suspend fun make(folder: HttpUrl) {
        val made = ask(Request.Builder().url(folder).method("MKCOL", null))
        if (made.isOk || made.code == 405) return
        if (made.code in setOf(301, 302, 409) && ask(find(folder, 0)).isOk) return
        throw Http.failure(made)
    }

    override suspend fun files(folder: String): List<RemoteFile> {
        val answer = ask(find(folder.toHttpUrlOrNull() ?: throw CloudException(CloudError.REFUSED), 1)).orThrow()
        return RESPONSE.findAll(answer.text).mapNotNull { match ->
            val part = match.value
            if (COLLECTION.containsMatchIn(part)) return@mapNotNull null
            val path = HREF.find(part)?.groupValues?.get(1)?.trim() ?: return@mapNotNull null
            val name = java.net.URLDecoder.decode(path.trimEnd('/').substringAfterLast('/').replace("&amp;", "&").replace("+", "%2B"), "UTF-8")
            RemoteFile("$folder/$name", name, LENGTH.find(part)?.groupValues?.get(1)?.trim()?.toLongOrNull() ?: -1)
        }.toList()
    }

    override suspend fun upload(folder: String, file: LocalFile): RemoteFile {
        val url = folder.toHttpUrlOrNull()?.newBuilder()?.addPathSegment(file.name)?.build() ?: throw CloudException(CloudError.REFUSED)
        // Never over a file that is there: names are chosen free beforehand, and this holds should one have come in between.
        val answer = ask(Request.Builder().url(url).header("If-None-Match", "*").put(Http.body(file)))
        if (answer.code == 412) throw CloudException(CloudError.OFFLINE, "The name is taken by now", waitSeconds = 0)
        answer.orThrow()
        // Nothing comes back, so the server is asked what it has.
        val stored = LENGTH.find(ask(find(url, 0)).orThrow().text)?.groupValues?.get(1)?.trim()?.toLongOrNull() ?: file.size
        return RemoteFile(url.toString(), file.name, stored)
    }

    private companion object {
        const val FIND = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:getcontentlength/><d:resourcetype/></d:prop></d:propfind>"""

        // Servers name the DAV namespace as they like: d:, D:, lp1: or not at all.
        val RESPONSE = Regex("""<(?:\w+:)?response[\s>].*?</(?:\w+:)?response>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val HREF = Regex("""<(?:\w+:)?href[^>]*>(.*?)</(?:\w+:)?href>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val LENGTH = Regex("""<(?:\w+:)?getcontentlength[^>]*>(.*?)</(?:\w+:)?getcontentlength>""", RegexOption.IGNORE_CASE)
        val COLLECTION = Regex("""<(?:\w+:)?collection\s*/?>""", RegexOption.IGNORE_CASE)
    }
}
