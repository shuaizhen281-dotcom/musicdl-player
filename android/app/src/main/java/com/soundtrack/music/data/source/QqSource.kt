package com.soundtrack.music.data.source

import com.soundtrack.music.data.model.ResolvedAudio
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.util.LyricParser
import com.soundtrack.music.util.legalize
import org.json.JSONArray
import org.json.JSONObject
import okio.ByteString.Companion.decodeBase64
import kotlin.random.Random

/**
 * QQ Music mobile search (musicu.fcg). Unpaid songs return an empty official purl,
 * so playback uses a short chain of public resolvers first and CgiGetVkey last.
 */
class QqSource : MusicSource {
    override val id = SourceId.QQ

    private val UA = MiguSource.UA
    private val endpoint = "https://u.y.qq.com/cgi-bin/musicu.fcg"
    private val musicDomain = "https://isure.stream.qqmusic.qq.com/"
    private val qimei = "6c9d3cd110abca9b16311cee10001e717614"

    private val searchHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://y.qq.com/",
        "Content-Type" to "application/json",
    )

    private val playHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://y.qq.com/",
    )

    private val lyricHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://y.qq.com/portal/player.html",
    )

    override suspend fun search(keyword: String, pageSize: Int): List<Track> {
        val param = JSONObject().apply {
            put("searchid", randomSearchId())
            put("query", keyword)
            put("search_type", 0)
            put("num_per_page", pageSize)
            put("page_num", 1)
            put("highlight", 1)
            put("grp", 1)
        }
        val payload = JSONObject().apply {
            put("comm", common("11"))
            put(
                "music.search.SearchCgiService.DoSearchForQQMusicMobile",
                JSONObject().apply {
                    put("module", "music.search.SearchCgiService")
                    put("method", "DoSearchForQQMusicMobile")
                    put("param", param)
                },
            )
        }
        val json = Http.postJson(endpoint, payload.toString(), searchHeaders) ?: throw SourceException("QQ 搜索失败")
        val body = json.optJSONObject("music.search.SearchCgiService.DoSearchForQQMusicMobile")
            ?.optJSONObject("data")?.optJSONObject("body") ?: return emptyList()
        val songs = body.optJSONArray("item_song") ?: return emptyList()
        val out = ArrayList<Track>(songs.length())
        for (i in 0 until songs.length()) {
            val o = songs.optJSONObject(i) ?: continue
            val mid = JsonScan.optString(o, "mid") ?: JsonScan.optString(o, "songmid") ?: continue
            val albumObj = o.optJSONObject("album")
            val albumMid = albumObj?.optString("mid").orEmpty()
            val singers = o.optJSONArray("singer")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
            }?.joinToString(", ").orEmpty().ifBlank { "未知艺人" }
            val payPlay = o.optJSONObject("pay")?.optInt("pay_play") ?: 0
            out.add(
                Track(
                    id = "qq:$mid",
                    source = id,
                    songName = legalize(JsonScan.firstString(o, "title", "songname", "name"), "未知歌曲"),
                    singers = legalize(singers),
                    album = legalize(albumObj?.optString("title") ?: JsonScan.optString(o, "albumname") ?: ""),
                    durationSec = JsonScan.firstString(o, "interval").toIntOrNull() ?: 0,
                    coverUrl = if (albumMid.isBlank()) "" else "https://y.gtimg.cn/music/photo_new/T002R800x800M000$albumMid.jpg",
                    refId = mid,
                    qualityHint = if (payPlay == 0) "SQ" else null,
                    extra = buildMap {
                        put("albumMid", albumMid)
                        put("payPlay", payPlay.toString())
                    },
                ),
            )
        }
        return out
    }

    override suspend fun resolve(track: Track, preferLossless: Boolean): ResolvedAudio? {
        val mid = track.refId
        val qualities = if (preferLossless) listOf(10, 8, 6, 4) else listOf(8, 6, 4)
        for (quality in qualities) {
            val url = runCatching {
                Http.getJson("https://api.vkeys.cn/music/tencent/song/link?mid=$mid&quality=$quality", playHeaders)
                    ?.optJSONObject("data")?.optString("url")?.takeIf { it.startsWith("http") }
            }.getOrNull() ?: continue
            val probed = AudioProbe.probe(url, playHeaders, track.durationSec) ?: continue
            return ResolvedAudio(
                url = probed.url,
                ext = probed.ext,
                sizeBytes = probed.sizeBytes,
                qualityLabel = qualityLabelFor(probed.ext, if (quality >= 10) "SQ" else "HQ", probed.sizeBytes, track.durationSec),
                durationSec = probed.durationSec,
                headers = playHeaders,
            )
        }
        // hk0cc and xunhuisi expose several quality fields; scan for any audio URL.
        val scanners = listOf(
            "https://api.hk0.cc/api/qqmusic?mid=$mid",
            "https://api.xunhuisi.store/API/QQMusic/Song.php?mid=$mid&type=json",
            "https://cyapi.top/API/qq_music.php?apikey=1ffdf5733f5d538760e63d7e46ba17438d9f7b9dfc18c51be1109386fd74c3a1&type=json&mid=$mid&quality=lossless",
        )
        for (scanUrl in scanners) {
            val json = runCatching { Http.getJson(scanUrl, playHeaders) }.getOrNull() ?: continue
            for (candidate in JsonScan.findAudioUrls(json)) {
                val probed = AudioProbe.probe(candidate, playHeaders, track.durationSec) ?: continue
                return ResolvedAudio(
                    url = probed.url,
                    ext = probed.ext,
                    sizeBytes = probed.sizeBytes,
                    qualityLabel = qualityLabelFor(probed.ext, "HQ", probed.sizeBytes, track.durationSec),
                    durationSec = probed.durationSec,
                    headers = playHeaders,
                )
            }
        }
        return officialResolve(mid, track.durationSec)
    }

    private suspend fun officialResolve(mid: String, durationSec: Int): ResolvedAudio? {
        val filenames = listOf(
            "Q000${mid}${mid}.flac",
            "F000${mid}${mid}.flac",
            "M800${mid}${mid}.mp3",
            "M500${mid}${mid}.mp3",
            "C600${mid}${mid}.m4a",
        )
        for (filename in filenames) {
            val param = JSONObject().apply {
                put("filename", JSONArray().put(filename))
                put("guid", (1..10).map { Random.nextInt(10) }.joinToString(""))
                put("songmid", JSONArray().put(mid))
                put("songtype", JSONArray().put(0))
            }
            val payload = JSONObject().apply {
                put("comm", common("19"))
                put(
                    "music.vkey.GetVkey.UrlGetVkey",
                    JSONObject().apply {
                        put("module", "music.vkey.GetVkey")
                        put("method", "UrlGetVkey")
                        put("param", param)
                    },
                )
            }
            val json = runCatching { Http.postJson(endpoint, payload.toString(), searchHeaders) }.getOrNull() ?: continue
            val purl = json.optJSONObject("music.vkey.GetVkey.UrlGetVkey")
                ?.optJSONObject("data")?.optJSONArray("midurlinfo")?.optJSONObject(0)
                ?.optString("purl").orEmpty()
            if (purl.isBlank()) continue
            val full = if (purl.startsWith("http")) purl else musicDomain + purl.trimStart('/')
            val probed = AudioProbe.probe(full, playHeaders, durationSec) ?: continue
            return ResolvedAudio(
                url = probed.url,
                ext = probed.ext,
                sizeBytes = probed.sizeBytes,
                qualityLabel = qualityLabelFor(probed.ext, "HQ", probed.sizeBytes, durationSec),
                durationSec = probed.durationSec,
                headers = playHeaders,
            )
        }
        return null
    }

    override suspend fun lyric(track: Track): String {
        val url = Http.buildUrl(
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg",
            listOf(
                "songmid" to track.refId,
                "g_tk" to "5381",
                "loginUin" to "0",
                "hostUin" to "0",
                "format" to "json",
                "inCharset" to "utf8",
                "outCharset" to "utf-8",
                "platform" to "yqq",
            ),
        )
        val json = Http.getJson(url, lyricHeaders) ?: return ""
        val lyric = decodeBase64(json.optString("lyric"))
        val trans = decodeBase64(json.optString("trans"))
        if (lyric.isBlank() && trans.isBlank()) return ""
        return LyricParser.cleanLrc(listOf(lyric, trans).filter { it.isNotBlank() }.joinToString("\n"))
    }

    private fun decodeBase64(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching { raw.trim().decodeBase64()?.string(Charsets.UTF_8).orEmpty() }.getOrDefault("")
    }

    private fun common(ct: String): JSONObject = JSONObject().apply {
        put("cv", 13020508)
        put("v", 13020508)
        put("QIMEI36", qimei)
        put("ct", ct)
        put("tmeAppID", "qqmusic")
        put("format", "json")
        put("inCharset", "utf-8")
        put("outCharset", "utf-8")
        put("uid", "3931641530")
    }

    private fun randomSearchId(): String {
        val a = Random.nextLong(1, 21) * 18014398509481984L
        val b = Random.nextLong(0, 4194305) * 4294967296L
        val c = System.currentTimeMillis() % 86400000L
        return (a + b + c).toString()
    }
}
