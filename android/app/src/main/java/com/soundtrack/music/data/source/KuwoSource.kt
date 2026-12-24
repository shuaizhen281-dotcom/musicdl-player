package com.soundtrack.music.data.source

import com.soundtrack.music.data.model.ResolvedAudio
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.data.source.crypto.KuwoCrypto
import com.soundtrack.music.util.LyricParser
import com.soundtrack.music.util.legalize
import okio.ByteString.Companion.decodeBase64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.zip.Inflater

/**
 * Kuwo search plus a small provider chain (haitangw / nxinxz) and the official
 * mobi.s MP3 fallback. Lyrics use the legacy newlyric protocol (xor + zlib + gb18030).
 */
class KuwoSource : MusicSource {
    override val id = SourceId.KUWO

    private val UA = MiguSource.UA

    private val searchHeaders = mapOf(
        "User-Agent" to UA,
        "Accept" to "application/json, text/plain, */*",
        "Referer" to "https://www.kuwo.cn/",
    )

    private val playHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://www.kuwo.cn/",
    )

    private val lyricHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://www.kuwo.cn/",
    )

    override suspend fun search(keyword: String, pageSize: Int): List<Track> {
        val url = Http.buildUrl(
            "http://www.kuwo.cn/search/searchMusicBykeyWord",
            listOf(
                "client" to "kt",
                "ft" to "music",
                "strategy" to "2012",
                "vipver" to "1",
                "pn" to "1",
                "rn" to pageSize.toString(),
                "all" to keyword,
                "encoding" to "utf8",
            ),
        )
        val json = Http.getJson(url, searchHeaders) ?: throw SourceException("酷我搜索失败")
        val list = json.optJSONArray("abslist") ?: return emptyList()
        val out = ArrayList<Track>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val rid = JsonScan.optString(o, "MUSICRID")?.removePrefix("MUSIC_") ?: continue
            val cover = (JsonScan.optString(o, "hts_MVPIC")
                ?: JsonScan.optString(o, "web_albumpic_short")?.let { if (it.startsWith("http")) it else "https://img4.kuwo.cn/wmvpic/$it" }
                ?: "").replace("http://", "https://")
            out.add(
                Track(
                    id = "kuwo:$rid",
                    source = id,
                    songName = legalize(JsonScan.firstString(o, "SONGNAME", "NAME"), "未知歌曲"),
                    singers = legalize(JsonScan.firstString(o, "ARTIST", "AARTIST"), "未知艺人"),
                    album = legalize(JsonScan.firstString(o, "ALBUM")),
                    durationSec = JsonScan.firstString(o, "DURATION").toIntOrNull() ?: 0,
                    coverUrl = cover,
                    refId = rid,
                    qualityHint = null,
                ),
            )
        }
        return out
    }

    override suspend fun resolve(track: Track, preferLossless: Boolean): ResolvedAudio? {
        val rid = track.refId
        val levels = if (preferLossless) listOf("lossless", "exhigh", "standard") else listOf("standard", "exhigh")
        for (level in levels) {
            for (provider in PROVIDERS) {
                val url = runCatching {
                    Http.getJson(provider(rid, level), playHeaders)
                        ?.optJSONObject("data")?.optString("url")
                        ?.takeIf { it.startsWith("http") }
                }.getOrNull() ?: continue
                val probed = AudioProbe.probe(url, playHeaders, track.durationSec) ?: continue
                return ResolvedAudio(
                    url = probed.url,
                    ext = probed.ext,
                    sizeBytes = probed.sizeBytes,
                    qualityLabel = qualityLabelFor(probed.ext, if (level == "lossless") "SQ" else if (level == "exhigh") "HQ" else null, probed.sizeBytes, track.durationSec),
                    durationSec = probed.durationSec,
                    headers = playHeaders,
                )
            }
        }
        return resolveOfficial(rid, track.durationSec)
    }

    private suspend fun resolveOfficial(rid: String, durationSec: Int): ResolvedAudio? {
        val query = "user=0&corp=kuwo&source=kwplayer_ar_5.1.0.0_B_jiakong_vh.apk" +
            "&p2p=1&type=convert_url2&sig=0&format=mp3&rid=$rid"
        val encoded = runCatching { URLEncoder.encode(KuwoCrypto.encryptQuery(query), "UTF-8") }.getOrNull() ?: return null
        val text = Http.getText("http://mobi.kuwo.cn/mobi.s?f=kuwo&q=$encoded", mapOf("User-Agent" to "okhttp/3.10.0"))
            ?: return null
        val direct = Regex("""url=(https?://[^\s$"]+)""").find(text)?.groupValues?.get(1) ?: return null
        val probed = AudioProbe.probe(direct, mapOf("User-Agent" to "okhttp/3.10.0"), durationSec) ?: return null
        return ResolvedAudio(
            url = probed.url,
            ext = probed.ext,
            sizeBytes = probed.sizeBytes,
            qualityLabel = qualityLabelFor(probed.ext, null, probed.sizeBytes, durationSec),
            durationSec = probed.durationSec,
            headers = mapOf("User-Agent" to "okhttp/3.10.0"),
        )
    }

    override suspend fun lyric(track: Track): String {
        val params = runCatching { URLEncoder.encode(KuwoCrypto.lyricParams(track.refId), "UTF-8") }.getOrNull() ?: return ""
        val url = "http://newlyric.kuwo.cn/newlyric.lrc?$params"
        val raw = runCatching {
            Http.get(url, lyricHeaders).use { if (it.isSuccessful) it.body?.bytes() else null }
        }.getOrNull() ?: return ""
        if (raw.size < 10 || raw.copyOfRange(0, 10).toString(Charsets.ISO_8859_1) != "tp=content") return ""
        val headerEnd = indexOf(raw, "\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        if (headerEnd < 0) return ""
        val inflated = runCatching { inflate(raw.copyOfRange(headerEnd + 4, raw.size)) }.getOrNull() ?: return ""
        val text = runCatching {
            val base64Text = inflated.toString(Charsets.UTF_8)
            val cipher = base64Text.trim().decodeBase64()?.toByteArray() ?: return ""
            val plain = KuwoCrypto.xor(cipher, KuwoCrypto.SECRET_KEY_LYRIC.toByteArray(Charsets.UTF_8))
            String(plain, charset("GB18030"))
        }.getOrNull() ?: return ""
        return LyricParser.cleanLrc(convertRawLrc(text))
    }

    private fun indexOf(data: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || data.size < needle.size) return -1
        outer@ for (i in 0..data.size - needle.size) {
            for (j in needle.indices) if (data[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private fun inflate(data: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        try {
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else out.write(buffer, 0, n)
            }
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }

    private val rxLine = Regex("""^\[(\d{2}:\d{2}\.\d{3})](.*)$""")
    private val rxWord = Regex("""<(-?\d+),(-?\d+)>([^<]*)""")
    private val rxZh = Regex("""[\u4e00-\u9fa5]""")

    /** Turns Kuwo's word-timed raw lyrics into ordinary LRC lines. */
    fun convertRawLrc(raw: String): String {
        val lines = raw.split(Regex("\\r\\n|\\r|\\n"))
        val out = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val m = rxLine.find(line)
            if (m == null) {
                out.add(line)
                i++
                continue
            }
            val ts = m.groupValues[1]
            val payload = m.groupValues[2]
            if (payload.replace("<0,0>", "").isBlank()) {
                i++
                continue
            }
            if (payload.startsWith("<0,0>") && rxZh.containsMatchIn(payload)) {
                i++
                continue
            }
            val words = rxWord.findAll(payload).toList()
            val lyric = if (words.isNotEmpty()) words.joinToString("") { it.groupValues[3] }
            else payload.replace("<0,0>", "").trim()
            var translation = ""
            if (i + 1 < lines.size) {
                val nm = rxLine.find(lines[i + 1])
                val nextPayload = nm?.groupValues?.get(2)
                if (nextPayload != null && nextPayload.startsWith("<0,0>") && rxZh.containsMatchIn(nextPayload)) {
                    translation = nextPayload.replace("<0,0>", "").trim()
                    i++
                }
            }
            out.add("[$ts]$lyric")
            if (translation.isNotEmpty()) out.add("[$ts]$translation")
            i++
        }
        return out.joinToString("\n")
    }

    companion object {
        private val PROVIDERS: List<(String, String) -> String> = listOf(
            { rid, level -> "https://musicapi.haitangw.net/music/kw.php?id=$rid&level=$level&type=json" },
            { rid, level -> "http://music.nxinxz.com/kw.php?id=$rid&level=$level&type=json" },
        )
    }
}
