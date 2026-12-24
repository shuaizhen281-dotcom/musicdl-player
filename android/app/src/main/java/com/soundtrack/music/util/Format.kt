package com.soundtrack.music.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    val h = m / 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m % 60, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

fun formatDurationSec(sec: Int): String = if (sec <= 0) "--:--" else formatDuration(sec * 1000L)

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / 1048576.0
    return if (mb >= 100) String.format(Locale.US, "%.0f MB", mb)
    else String.format(Locale.US, "%.2f MB", mb)
}

fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0) return ""
    val kb = bytesPerSec / 1024.0
    return if (kb >= 1024) String.format(Locale.US, "%.1f MB/s", kb / 1024)
    else String.format(Locale.US, "%.0f KB/s", kb)
}

fun formatRelativeTime(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0) return ""
    val diff = (now - millis).coerceAtLeast(0)
    val min = diff / 60000
    val hour = diff / 3600000
    val day = diff / 86400000
    return when {
        min < 1 -> "刚刚"
        min < 60 -> "$min 分钟前"
        hour < 24 -> "$hour 小时前"
        day < 7 -> "$day 天前"
        else -> SimpleDateFormat("M月d日", Locale.CHINA).format(Date(millis))
    }
}

fun sanitizeFileName(name: String): String {
    val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.')
    return cleaned.take(110).ifBlank { "soundtrack" }
}

/** Strip control characters, collapse whitespace and fall back when the value is effectively empty. */
fun legalize(raw: String?, fallback: String = ""): String {
    if (raw == null) return fallback
    val unescaped = raw
        .replace("&nbsp;", " ", ignoreCase = true)
        .replace("&amp;", "&", ignoreCase = true)
        .replace("&quot;", "\"", ignoreCase = true)
        .replace("&#39;", "'")
        .replace("&apos;", "'", ignoreCase = true)
        .replace("&lt;", "<", ignoreCase = true)
        .replace("&gt;", ">", ignoreCase = true)
    val sb = StringBuilder(unescaped.length)
    for (ch in unescaped) {
        if (ch == '\u0000' || ch == '\u200b' || ch == '\ufeff') continue
        if (ch.isISOControl()) {
            if (ch == '\n' || ch == '\t') sb.append(' ')
            continue
        }
        sb.append(ch)
    }
    val out = sb.toString().replace(Regex("\\s+"), " ").trim()
    return out.ifBlank { fallback }
}
