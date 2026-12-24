package com.soundtrack.music.data.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Shared HTTP plumbing: short timeouts, no surprise retries, JSON helpers. */
object Http {
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val FORM = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(9, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(26, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val probeClient: OkHttpClient = client.newBuilder()
        .callTimeout(9, TimeUnit.SECONDS)
        .build()

    /** No overall call timeout: long audio downloads must be allowed to finish. */
    val downloadClient: OkHttpClient = client.newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun buildUrl(base: String, params: List<Pair<String, String>>): String {
        val builder = base.toHttpUrlOrNull()?.newBuilder() ?: return base
        for ((key, value) in params) builder.addQueryParameter(key, value)
        return builder.build().toString()
    }

    private fun request(url: String, headers: Map<String, String>): Request =
        Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()

    suspend fun execute(request: Request, probe: Boolean = false): Response = withContext(Dispatchers.IO) {
        (if (probe) probeClient else client).newCall(request).execute()
    }

    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): Response =
        execute(request(url, headers))

    suspend fun getText(url: String, headers: Map<String, String> = emptyMap()): String? = runCatching {
        get(url, headers).use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject? {
        val text = getText(url, headers) ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    suspend fun postForm(url: String, form: List<Pair<String, String>>, headers: Map<String, String> = emptyMap()): Response {
        val body = form.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }.toRequestBody(FORM)
        val req = Request.Builder().url(url).post(body).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return execute(req)
    }

    suspend fun postFormJson(url: String, form: List<Pair<String, String>>, headers: Map<String, String> = emptyMap()): JSONObject? = runCatching {
        postForm(url, form, headers).use { if (it.isSuccessful) JSONObject(it.body?.string().orEmpty()) else null }
    }.getOrNull()

    suspend fun postText(url: String, body: String, headers: Map<String, String> = emptyMap(), json: Boolean = true): String? = runCatching {
        val req = Request.Builder().url(url).post(body.toRequestBody(if (json) JSON else FORM))
            .apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        execute(req).use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    suspend fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): JSONObject? {
        val text = postText(url, body, headers, json = true) ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    suspend fun postBody(url: String, body: RequestBody, headers: Map<String, String> = emptyMap()): Response {
        val req = Request.Builder().url(url).post(body).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return execute(req)
    }

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
}

data class AudioProbeResult(
    val url: String,
    val ext: String,
    val sizeBytes: Long,
    val contentType: String,
    val durationSec: Int,
)

object AudioProbe {
    val AUDIO_EXTS = setOf("mp3", "flac", "m4a", "aac", "ogg", "wav", "ape", "opus", "wma")

    /**
     * Asks for the first two bytes, reads only headers, then closes the body.
     * Rejects HTML error pages and links that do not look like audio.
     */
    suspend fun probe(url: String, headers: Map<String, String> = emptyMap(), fallbackDurationSec: Int = 0): AudioProbeResult? {
        if (!url.startsWith("http")) return null
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-1")
            .header("Accept", "*/*")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        return runCatching {
            Http.execute(request, probe = true).use { resp ->
                if (!resp.isSuccessful && resp.code != 206) return@use null
                val contentType = (resp.header("Content-Type") ?: "").lowercase(Locale.US)
                if (contentType.contains("text/html") || contentType.contains("application/json")) return@use null
                var total = 0L
                resp.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()?.let { total = it }
                if (total <= 0) resp.header("Content-Length")?.toLongOrNull()?.let { total = it }
                val finalUrl = resp.request.url.toString()
                val ext = extFromUrl(finalUrl)
                    ?: extFromContentType(contentType)
                    ?: if (url.contains(".flac", true)) "flac" else "mp3"
                if (ext !in AUDIO_EXTS) return@use null
                if (contentType.isNotEmpty() && !contentType.startsWith("audio/") &&
                    !contentType.contains("octet-stream") && !contentType.contains("ogg") &&
                    !contentType.contains("mpegurl")
                ) return@use null
                AudioProbeResult(
                    url = finalUrl,
                    ext = ext,
                    sizeBytes = total,
                    contentType = contentType,
                    durationSec = fallbackDurationSec,
                )
            }
        }.getOrNull()
    }

    fun extFromUrl(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#')
        val name = path.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.takeIf { it in AUDIO_EXTS }
    }

    private fun extFromContentType(contentType: String): String? = when {
        contentType.contains("flac") -> "flac"
        contentType.contains("mpeg") || contentType.contains("mp3") -> "mp3"
        contentType.contains("mp4") || contentType.contains("m4a") || contentType.contains("aac") -> "m4a"
        contentType.contains("ogg") -> "ogg"
        contentType.contains("wav") -> "wav"
        else -> null
    }
}
