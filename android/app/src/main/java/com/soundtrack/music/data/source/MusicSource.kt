package com.soundtrack.music.data.source

import com.soundtrack.music.data.model.ResolvedAudio
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import org.json.JSONArray
import org.json.JSONObject

interface MusicSource {
    val id: SourceId
    suspend fun search(keyword: String, pageSize: Int = 8): List<Track>
    suspend fun resolve(track: Track, preferLossless: Boolean = true): ResolvedAudio?
    suspend fun lyric(track: Track): String
}

class SourceException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** One entry of a source's quality table, kept in Track.extra as JSON. */
data class RateOption(val formatType: String, val resourceType: String, val sizeBytes: Long) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("f", formatType)
        put("r", resourceType)
        put("s", sizeBytes)
    }

    companion object {
        fun listToJson(rates: List<RateOption>): String =
            JSONArray().apply { rates.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(raw: String?): List<RateOption> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val f = o.optString("f")
                    if (f.isBlank()) null else RateOption(f, o.optString("r"), o.optLong("s"))
                }
            }.getOrDefault(emptyList())
        }
    }
}

object JsonScan {
    private val AUDIO = Regex("""https?://[^\s"'\\<>]+?\.(flac|mp3|m4a|aac|ogg|wav|ape|opus)(\?[^\s"'\\<>]*)?""", RegexOption.IGNORE_CASE)

    /** Finds audio-looking URLs anywhere inside a JSON structure, FLAC first. */
    fun findAudioUrls(value: Any?): List<String> {
        val out = LinkedHashSet<String>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val keys = node.keys()
                    while (keys.hasNext()) walk(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
                is String -> if (node.startsWith("http")) {
                    if (AUDIO.containsMatchIn(node)) out.add(node)
                    else if (node.contains("music.126.net") || node.contains("kuwo.cn/resource")) out.add(node)
                }
            }
        }
        walk(value)
        return out.sortedByDescending { url ->
            when {
                url.contains(".flac", true) -> 3
                url.contains(".m4a", true) || url.contains(".aac", true) -> 2
                url.contains(".mp3", true) -> 1
                else -> 0
            }
        }
    }

    fun optString(o: JSONObject?, key: String): String? =
        o?.optString(key)?.takeIf { it.isNotBlank() && it != "null" }

    fun firstString(o: JSONObject?, vararg keys: String): String =
        keys.firstNotNullOfOrNull { optString(o, it) } ?: ""
}

/**
 * Quality badge derived from what was actually served rather than what was requested:
 * a lossless request that falls back to MP3 is never labelled SQ, and low-bitrate MP3s lose the badge.
 */
fun qualityLabelFor(ext: String, hint: String?, sizeBytes: Long = 0L, durationSec: Int = 0): String? =
    com.soundtrack.music.util.Quality.from(ext, hint, sizeBytes, durationSec)
