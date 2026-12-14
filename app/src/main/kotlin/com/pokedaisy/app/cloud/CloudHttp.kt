package com.pokedaisy.app.cloud

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/** One HTTP request CLOUD SYNC makes. [body] or [stream] (a ROM upload's chunks) is what goes out. */
class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
)

class HttpResponse(val code: Int, val headers: Map<String, String>, val body: ByteArray) {
    val text get() = body.decodeToString()
    fun json(): JSONObject = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    val ok get() = code in 200..299
}

/** How requests leave the app: [UrlTransport] for real, a fake in the tests. Throws [IOException] when offline. */
fun interface HttpTransport {
    fun send(request: HttpRequest, download: OutputStream?): HttpResponse
}

/**
 * Plain HttpURLConnection, like the app's other clients. With [download] the body streams there instead of memory
 * (a ROM). Never logs a header or body: they carry tokens. [always] goes on every request under its own headers
 * (CloudOrigin's package and certificate).
 */
class UrlTransport(
    private val connectMs: Int = 8_000,
    private val readMs: Int = 15_000,
    private val always: Map<String, String> = emptyMap(),
) : HttpTransport {
    override fun send(request: HttpRequest, download: OutputStream?): HttpResponse {
        val c = URL(request.url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = request.method
            c.connectTimeout = connectMs
            c.readTimeout = readMs
            c.instanceFollowRedirects = false
            c.useCaches = false
            always.forEach { (k, v) -> c.setRequestProperty(k, v) }
            request.headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (request.body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(request.body.size)
                c.outputStream.use { it.write(request.body) }
            }
            val code = c.responseCode
            val headers = c.headerFields.filterKeys { it != null }.mapValues { it.value.joinToString(",") }
            val input: InputStream? = if (code in 200..299) c.inputStream else c.errorStream
            val body = if (download != null && code in 200..299) {
                input?.use { it.copyTo(download, 64 * 1024) }
                ByteArray(0)
            } else input?.use { it.readBytes() } ?: ByteArray(0)
            return HttpResponse(code, headers, body)
        } finally {
            c.disconnect()
        }
    }
}

/** Why a cloud call didn't do what it was asked, in the words the screens show. */
class CloudException(
    val reason: Reason,
    message: String = reason.name,
    cause: Throwable? = null,
    /** A callable function's own short words for a refusal ("no such code", "moved: offered"), never data or tokens. */
    val said: String? = null,
) : Exception(message, cause) {
    enum class Reason {
        /** No connection, a timeout, a server error: try again later. */
        OFFLINE,
        /** Not signed in, or the sign-in can't be renewed. */
        SIGNED_OUT,
        /** The account isn't (or is no longer) on the invite list. */
        NOT_INVITED,
        /** The owner paused the cloud (the kill switch). */
        PAUSED,
        /** This device was removed from the account. */
        REVOKED,
        /** A limit: too many devices, games, a file too big, writing too often. */
        LIMIT,
        /** The account's cloud space is used up (its maxBytes). */
        FULL,
        /** The account's plan ran out (the Free tier's days): its saves stay readable, nothing new goes up. */
        PLAN_ENDED,
        /** Refused for another reason the app can't do anything about. */
        REFUSED,
    }
}
