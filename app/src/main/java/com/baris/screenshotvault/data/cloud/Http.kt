package com.baris.screenshotvault.data.cloud

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONException
import org.json.JSONObject

internal class Answer(val code: Int, val text: String, private val headers: okhttp3.Headers) {
    val isOk get() = code in 200..299
    fun header(name: String): String? = headers[name]

    fun json(): JSONObject = try {
        JSONObject(text)
    } catch (e: JSONException) {
        throw CloudException(CloudError.REFUSED, "No answer that could be read", e)
    }
}

/** Plain requests. Addresses, bodies and headers are never logged. */
internal object Http {
    val JSON = "application/json; charset=utf-8".toMediaType()

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
            // An access key must not follow to another address or to one without encryption.
            .followSslRedirects(false).build()
    }

    suspend fun send(request: Request): Answer = try {
        client.newCall(request).await().use { Answer(it.code, it.body?.string().orEmpty(), it.headers) }
    } catch (e: IOException) {
        throw CloudException(CloudError.OFFLINE, "No connection", e)
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) = continuation.resume(response) { _, _, _ -> response.close() }
        })
    }

    fun json(of: JSONObject): RequestBody = of.toString().toRequestBody(JSON)

    /** Part of a file, read from its start each time it is sent. */
    fun body(file: LocalFile, from: Long = 0, length: Long = file.size, type: String = file.mimeType): RequestBody = object : RequestBody() {
        override fun contentType() = type.toMediaType()
        override fun contentLength() = length

        override fun writeTo(sink: BufferedSink) {
            file.open().use { input ->
                var skipped = 0L
                while (skipped < from) {
                    val step = input.skip(from - skipped)
                    if (step > 0) skipped += step else if (input.read() < 0) throw IOException("The file has become shorter") else skipped++
                }
                val buffer = ByteArray(64 * 1024)
                var left = length
                while (left > 0) {
                    val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (read < 0) throw IOException("The file has become shorter")
                    sink.write(buffer, 0, read)
                    left -= read
                }
            }
        }
    }

    /** What an answer that is no success means, where all providers agree. */
    fun failure(answer: Answer): CloudException {
        val wait = answer.header("Retry-After")?.toLongOrNull()
        return when (answer.code) {
            401 -> CloudException(CloudError.SIGN_IN)
            408, 429, in 500..506, in 508..599 -> CloudException(CloudError.OFFLINE, "Busy: ${answer.code}", waitSeconds = wait)
            507 -> CloudException(CloudError.FULL)
            else -> CloudException(CloudError.REFUSED, "Refused: ${answer.code}")
        }
    }
}
