package com.soundtrack.music.data.source

import com.soundtrack.music.data.model.ResolvedAudio
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.data.source.crypto.EapiCrypto
import com.soundtrack.music.util.LyricParser
import com.soundtrack.music.util.legalize
import org.json.JSONObject
import kotlin.random.Random

/**
 * Netease cloud search plus the official eapi player endpoint.
 * The eapi URL is signed with AES-128-ECB (see EapiCrypto) and needs the public
 * anonymous MUSIC_U cookie; haitangw is the short-timeout fallback.
 */
class NeteaseSource : MusicSource {
    override val id = SourceId.NETEASE

    private val UA = MiguSource.UA
    private val eapiUrl = "https://interface3.music.163.com/eapi/song/enhance/player/url/v1"
    private val musicU = "1eb9ce22024bb666e99b6743b2222f29ef64a9e88fda0fd5754714b900a5d70d993166e004087dd3b95085f6a85b059f5e9aba41e3f2646e3cebdbec0317df58c119e5"

    private val searchHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://music.163.com/",
        "Cookie" to "os=pc; appver=8.7.01; osver=; deviceId=pyncm!",
    )

    private val eapiHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://music.163.com/",
        "Content-Type" to "application/x-www-form-urlencoded",
        "Cookie" to "MUSIC_U=$musicU; os=pc; appver=; osver=; deviceId=pyncm!",
    )

    private val playHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://music.163.com/",
    )

    override suspend fun search(keyword: String, pageSize: Int): List<Track> {
        val json = Http.postFormJson(
            "https://music.163.com/api/cloudsearch/pc",
            listOf(
                "s" to keyword,
                "type" to "1",
                "limit" to pageSize.toString(),
                "offset" to "0",
            ),
            searchHeaders,
        ) ?: throw SourceException("网易云搜索失败")
        val songs = json.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val out = ArrayList<Track>(songs.length())
        for (i in 0 until songs.length()) {
            val o = songs.optJSONObject(i) ?: continue
            val songId = JsonScan.firstString(o, "id")
            if (songId.isBlank()) continue
            val singers = o.optJSONArray("ar")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
            }?.joinToString(", ").orEmpty()
                .ifBlank {
                    o.optJSONArray("artists")?.let { arr ->
                        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
                    }?.joinToString(", ").orEmpty()
                }
            val albumObj = o.optJSONObject("al") ?: o.optJSONObject("album")
            val cover = (albumObj?.optString("picUrl") ?: "").replace("http://", "https://")
            val durationMs = o.optLong("dt").takeIf { it > 0 } ?: o.optLong("duration")
            out.add(
                Track(
                    id = "netease:$songId",
                    source = id,
                    songName = legalize(JsonScan.firstString(o, "name"), "未知歌曲"),
                    singers = legalize(singers, "未知艺人"),
                    album = legalize(albumObj?.optString("name") ?: ""),
                    durationSec = (durationMs / 1000).toInt(),
                    coverUrl = cover,
                    refId = songId,
                    qualityHint = null,
                ),
            )
        }
        return out
    }

    override suspend fun resolve(track: Track, preferLossless: Boolean): ResolvedAudio? {
        val levels = if (preferLossless) LEVELS else LEVELS.reversed()
        for (level in levels) {
            val url = officialUrl(track.refId, level) ?: continue
            val probed = AudioProbe.probe(url, playHeaders, track.durationSec) ?: continue
            return ResolvedAudio(
                url = probed.url,
                ext = probed.ext,
                sizeBytes = probed.sizeBytes,
                qualityLabel = qualityLabelFor(probed.ext, if (level in setOf("jymaster", "hires", "lossless")) "SQ" else "HQ", probed.sizeBytes, track.durationSec),
                durationSec = probed.durationSec,
                headers = playHeaders,
            )
        }
        for (level in listOf("lossless", "exhigh")) {
            val url = runCatching {
                Http.getJson(
                    "https://musicapi.haitangw.net/music/wy.php?id=${track.refId}&level=$level&type=json",
                    playHeaders,
                )?.optJSONObject("data")?.optString("url")?.takeIf { it.startsWith("http") }
            }.getOrNull() ?: continue
            val probed = AudioProbe.probe(url, playHeaders, track.durationSec) ?: continue
            return ResolvedAudio(
                url = probed.url,
                ext = probed.ext,
                sizeBytes = probed.sizeBytes,
                qualityLabel = qualityLabelFor(probed.ext, if (level == "lossless") "SQ" else "HQ", probed.sizeBytes, track.durationSec),
                durationSec = probed.durationSec,
                headers = playHeaders,
            )
        }
        return null
    }

    private suspend fun officialUrl(songId: String, level: String): String? {
        val requestId = (1..32).map { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")
        val header = JSONObject().apply {
            put("os", "pc")
            put("appver", "")
            put("osver", "")
            put("deviceId", "pyncm!")
            put("requestId", requestId)
        }.toString()
        val payload = JSONObject().apply {
            put("ids", org.json.JSONArray().put(songId.toLongOrNull() ?: songId))
            put("level", level)
            put("encodeType", "flac")
            put("header", header)
        }
        val encrypted = EapiCrypto.encryptParams(eapiUrl, payload.toString())
        val json = Http.postFormJson(eapiUrl, listOf("params" to encrypted), eapiHeaders) ?: return null
        val data = json.optJSONArray("data") ?: return null
        val first = data.optJSONObject(0) ?: return null
        val url = JsonScan.optString(first, "url") ?: return null
        return url.takeIf { it.startsWith("http") }
    }

    override suspend fun lyric(track: Track): String {
        val json = Http.postFormJson(
            "https://interface3.music.163.com/api/song/lyric",
            listOf(
                "id" to track.refId,
                "cp" to "false",
                "tv" to "0",
                "lv" to "0",
                "rv" to "0",
                "kv" to "0",
                "yv" to "0",
                "ytv" to "0",
                "yrv" to "0",
            ),
            playHeaders,
        ) ?: return ""
        val lrc = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
        val trans = json.optJSONObject("tlyric")?.optString("lyric").orEmpty()
        if (lrc.isBlank() && trans.isBlank()) return ""
        return LyricParser.cleanLrc(listOf(lrc, trans).filter { it.isNotBlank() }.joinToString("\n"))
    }

    companion object {
        private val LEVELS = listOf("jymaster", "hires", "lossless", "exhigh", "standard")
    }
}
