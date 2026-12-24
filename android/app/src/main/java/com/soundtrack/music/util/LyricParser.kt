package com.soundtrack.music.util

import com.soundtrack.music.data.model.LyricLine
import java.util.Locale
import java.util.regex.Pattern

/**
 * LRC → timeline. Supports multiple timestamps per line, [mm:ss.xx] fractions and [offset:ms],
 * merges lines that share the same timestamp (e.g. original + translation).
 */
object LyricParser {
    private val TAG = Pattern.compile("\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val OFFSET = Pattern.compile("\\[offset:\\s*([+-]?\\d+)]", Pattern.CASE_INSENSITIVE)

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank() || raw == "NULL") return emptyList()
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        var offsetMs = 0L
        OFFSET.matcher(text).let { m -> if (m.find()) offsetMs = m.group(1)?.toLongOrNull() ?: 0L }

        val buckets = LinkedHashMap<Long, StringBuilder>()
        val plain = StringBuilder()
        for (lineRaw in text.split('\n')) {
            val line = lineRaw.trim().trim('\uFEFF', '\u200B', '\u200C', '\u200D', '\u2060', '\u00A0')
            if (line.isEmpty()) continue
            val matcher = TAG.matcher(line)
            val times = ArrayList<Long>()
            var end = 0
            while (matcher.find()) {
                val mm = matcher.group(1)?.toIntOrNull() ?: 0
                val ss = matcher.group(2)?.toIntOrNull() ?: 0
                val fracRaw = matcher.group(3)
                val fracMs = when (fracRaw?.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                times.add((mm * 60_000L + ss * 1000L + fracMs - offsetMs).coerceAtLeast(0L))
                end = matcher.end()
            }
            val content = line.substring(end).trim()
            if (times.isEmpty()) {
                // metadata tags like [ti:...] are ignored; untagged text is kept as plain lyrics
                val tagLike = line.startsWith("[") && line.endsWith("]") && line.contains(":")
                if (!tagLike && line.isNotEmpty()) {
                    if (plain.isNotEmpty()) plain.append('\n')
                    plain.append(line)
                }
                continue
            }
            if (content.isEmpty()) continue
            for (t in times) {
                val sb = buckets[t]
                if (sb == null) buckets[t] = StringBuilder(content) else sb.append('\n').append(content)
            }
        }
        if (buckets.isEmpty()) {
            return if (plain.isBlank()) emptyList() else listOf(LyricLine(-1L, plain.toString()))
        }
        return buckets.entries.sortedBy { it.key }.map { LyricLine(it.key, it.value.toString()) }
    }

    /** Returns the index of the last line whose timestamp <= positionMs, or -1. */
    fun currentIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val t = lines[mid].timeMs
            if (t >= 0 && t <= positionMs + 80) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    /** Strip BOM / zero-width characters and pure-timestamp lines, mirroring musicdl.cleanlrc. */
    fun cleanLrc(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val s = raw.replace(Regex("\\r\\n?"), "\n")
        val pureTs = Regex("\\[(\\d{2}:)?\\d{2}:\\d{2}(\\.\\d{1,3})?]")
        return s.split('\n').map { it.trim { c -> c.isWhitespace() || c == '\uFEFF' || c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\u2060' || c == '\u00A0' } }
            .filter { it.isNotEmpty() && !pureTs.matches(it) }
            .joinToString("\n")
    }
}

/** Quality badge helper shared by UI and tests. */
object Quality {
    fun from(ext: String, qualityHint: String?, sizeBytes: Long, durationSec: Int): String? {
        val e = ext.lowercase(Locale.US)
        if (e == "flac" || e == "wav" || e == "ape" || e == "alac") return "SQ"
        if (e == "mp3" || e == "m4a" || e == "aac" || e == "ogg") {
            val kbps = if (sizeBytes > 0 && durationSec > 0) sizeBytes * 8.0 / durationSec / 1000.0 else 0.0
            if (kbps >= 250.0) return "HQ"
            if (qualityHint == "SQ") return "HQ" // lossless was requested but the platform served a lossy file
            if (kbps > 0.0 && kbps < 250.0) return null
            return when (qualityHint) {
                "HQ" -> "HQ"
                else -> null
            }
        }
        return null
    }
}
