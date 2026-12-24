package com.soundtrack.music.data.model

import org.json.JSONArray
import org.json.JSONObject

enum class SourceId(
    val key: String,
    val label: String,
    val clientName: String,
    val timeoutMs: Long,
    val description: String,
) {
    MIGU("Migu", "咪咕", "MiguMusicClient", 15_000, "咪咕音乐 · 官方接口 + 无损"),
    KUWO("Kuwo", "酷我", "KuwoMusicClient", 15_000, "酷我音乐 · 无损解析 + 官方 MP3"),
    NETEASE("Netease", "网易云", "NeteaseMusicClient", 12_000, "网易云音乐 · eapi 官方接口"),
    QQ("QQ", "QQ音乐", "QQMusicClient", 15_000, "QQ 音乐 · CgiGetVkey + 无损兜底");

    companion object {
        fun fromKey(key: String): SourceId? = entries.firstOrNull { it.key == key }
    }
}

data class Track(
    val id: String,
    val source: SourceId,
    val songName: String,
    val singers: String,
    val album: String = "",
    val durationSec: Int = 0,
    val coverUrl: String = "",
    val refId: String,
    val qualityHint: String? = null,
    val extra: Map<String, String> = emptyMap(),
) {
    val sourceLabel: String get() = source.label

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("source", source.key)
        put("songName", songName)
        put("singers", singers)
        put("album", album)
        put("durationSec", durationSec)
        put("coverUrl", coverUrl)
        put("refId", refId)
        put("qualityHint", qualityHint ?: JSONObject.NULL)
        put("extra", JSONObject().apply { extra.forEach { (k, v) -> put(k, v) } })
    }

    companion object {
        fun fromJson(o: JSONObject?): Track? {
            if (o == null) return null
            val source = SourceId.fromKey(o.optString("source")) ?: return null
            val id = o.optString("id")
            if (id.isBlank()) return null
            val extra = LinkedHashMap<String, String>()
            o.optJSONObject("extra")?.let { e ->
                val keys = e.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = e.optString(k)
                    if (v.isNotEmpty() && v != "null") extra[k] = v
                }
            }
            val qh = o.optString("qualityHint")
            return Track(
                id = id,
                source = source,
                songName = o.optString("songName"),
                singers = o.optString("singers"),
                album = o.optString("album"),
                durationSec = o.optInt("durationSec"),
                coverUrl = o.optString("coverUrl"),
                refId = o.optString("refId"),
                qualityHint = qh.takeIf { it.isNotBlank() && it != "null" },
                extra = extra,
            )
        }

        fun listToJson(list: List<Track>): JSONArray = JSONArray().apply { list.forEach { put(it.toJson()) } }

        fun listFromJson(arr: JSONArray?): List<Track> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { fromJson(arr.optJSONObject(it)) }
        }
    }
}

data class ResolvedAudio(
    val url: String,
    val ext: String,
    val sizeBytes: Long,
    val qualityLabel: String?,
    val durationSec: Int,
    val headers: Map<String, String>,
)

data class LyricLine(val timeMs: Long, val text: String)

data class HistoryEntry(val track: Track, val playedAt: Long) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("track", track.toJson())
        put("playedAt", playedAt)
    }

    companion object {
        fun fromJson(o: JSONObject?): HistoryEntry? {
            if (o == null) return null
            val t = Track.fromJson(o.optJSONObject("track")) ?: return null
            return HistoryEntry(t, o.optLong("playedAt"))
        }
    }
}

enum class DownloadStatus { QUEUED, RUNNING, DONE, FAILED, CANCELED }

data class DownloadEntry(
    val track: Track,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val downloaded: Long = 0L,
    val total: Long = 0L,
    val speed: Long = 0L,
    val error: String? = null,
    val savedUri: String = "",
    val savedPath: String = "",
    val fileName: String = "",
    val ext: String = "",
    val createdAt: Long = 0L,
    val completedAt: Long = 0L,
) {
    val isActive: Boolean get() = status == DownloadStatus.QUEUED || status == DownloadStatus.RUNNING

    fun toDoneJson(): JSONObject = JSONObject().apply {
        put("track", track.toJson())
        put("status", status.name)
        put("progress", 1f)
        put("downloaded", downloaded)
        put("total", total)
        put("savedUri", savedUri)
        put("savedPath", savedPath)
        put("fileName", fileName)
        put("ext", ext)
        put("createdAt", createdAt)
        put("completedAt", completedAt)
        put("qualityLabel", "")
    }

    companion object {
        fun fromDoneJson(o: JSONObject?): DownloadEntry? {
            if (o == null) return null
            val t = Track.fromJson(o.optJSONObject("track")) ?: return null
            return DownloadEntry(
                track = t,
                status = DownloadStatus.DONE,
                progress = 1f,
                downloaded = o.optLong("downloaded"),
                total = o.optLong("total"),
                savedUri = o.optString("savedUri"),
                savedPath = o.optString("savedPath"),
                fileName = o.optString("fileName"),
                ext = o.optString("ext"),
                createdAt = o.optLong("createdAt"),
                completedAt = o.optLong("completedAt"),
            )
        }
    }
}
