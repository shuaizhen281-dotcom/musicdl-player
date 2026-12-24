package com.soundtrack.music.data.source

import com.soundtrack.music.data.model.ResolvedAudio
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.util.LyricParser
import com.soundtrack.music.util.legalize
import org.json.JSONArray
import org.json.JSONObject

/**
 * Migu official web/app endpoints, ported from musicdl 2.14.2.
 * Search and listen-url need the Android client headers; listen-url may be signed.
 */
class MiguSource : MusicSource {
    override val id = SourceId.MIGU

    private val key = "Jk8qzuePiJ1qE3mDYhLQ3T73DtDoAhLP".toByteArray(Charsets.UTF_8)
    private val magic = byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0x01)

    private val searchHeaders = mapOf(
        "User-Agent" to UA,
        "Accept" to "application/json, text/plain, */*",
        "Origin" to "https://h5.nf.migu.cn",
        "Referer" to "https://h5.nf.migu.cn/",
        "ua" to "Android_migu",
        "version" to "6.8.8",
        "channel" to "014021I",
        "subchannel" to "014021I",
    )

    private val listenHeaders = searchHeaders + mapOf(
        "Content-Type" to "application/json;charset=UTF-8",
        "birth" to "h5page",
        "signature" to "1",
    )

    private val lyricHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://y.migu.cn/",
    )

    private val playHeaders = mapOf(
        "User-Agent" to UA,
        "Referer" to "https://music.migu.cn/",
    )

    override suspend fun search(keyword: String, pageSize: Int): List<Track> {
        val url = Http.buildUrl(
            "https://c.musicapp.migu.cn/v1.0/content/search_all.do",
            listOf(
                "text" to keyword,
                "pageNo" to "1",
                "pageSize" to pageSize.toString(),
                "isCopyright" to "1",
                "sort" to "1",
                "searchSwitch" to """{"song":1,"album":0,"singer":0,"tagSong":1,"mvSong":0,"bestShow":1}""",
            ),
        )
        val resp = Http.get(url, searchHeaders)
        if (!resp.isSuccessful) throw SourceException("咪咕搜索 ${resp.code}")
        val raw = resp.body?.bytes() ?: throw SourceException("咪咕搜索无响应")
        val text = decrypt(raw, resp.header("signature") == "1")
        val json = runCatching { JSONObject(text) }.getOrElse { throw SourceException("咪咕返回格式异常") }
        val root = json.optJSONObject("songResultData") ?: return emptyList()
        val items = ArrayList<JSONObject>()
        val result = root.optJSONArray("result")
        if (result != null) {
            for (i in 0 until result.length()) {
                val node = result.optJSONObject(i) ?: continue
                if (JsonScan.optString(node, "contentId") != null) items.add(node)
                else node.optJSONArray("songList")?.let { list ->
                    for (j in 0 until list.length()) list.optJSONObject(j)?.let(items::add)
                }
            }
        }
        root.optJSONArray("songList")?.let { list ->
            for (i in 0 until list.length()) list.optJSONObject(i)?.let(items::add)
        }
        return items.take(pageSize).mapNotNull(::parseTrack)
    }

    private fun parseTrack(o: JSONObject): Track? {
        val contentId = JsonScan.optString(o, "contentId") ?: return null
        val copyrightId = JsonScan.optString(o, "copyrightId") ?: return null
        val name = legalize(JsonScan.firstString(o, "name", "songName"), "未知歌曲")
        val singers = o.optJSONArray("singers")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
        }?.joinToString(", ").orEmpty()
            .ifBlank { legalize(JsonScan.firstString(o, "singerName", "artist"), "未知艺人") }

        val album = JsonScan.optString(o, "album")
            ?: o.optJSONArray("albums")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
                    .joinToString(", ")
            }.orEmpty()

        val cover = o.optJSONArray("imgItems")?.let { arr ->
            if (arr.length() == 0) null else arr.optJSONObject(arr.length() - 1)?.optString("img")
        }?.takeIf { it.isNotBlank() }
            ?: JsonScan.optString(o, "img3") ?: JsonScan.optString(o, "img2") ?: JsonScan.optString(o, "img1") ?: ""

        val rates = ArrayList<RateOption>()
        for (field in listOf("rateFormats", "newRateFormats", "audioFormats")) {
            val arr = o.optJSONArray(field) ?: continue
            for (i in 0 until arr.length()) {
                val rate = arr.optJSONObject(i) ?: continue
                val format = rate.optString("formatType")
                val resource = rate.optString("resourceType")
                if (format.isBlank() || resource.isBlank() || format == "Z3D") continue
                val size = parseSize(
                    rate.optString("size").ifBlank { rate.optString("androidSize") }
                        .ifBlank { rate.optString("iosSize") }.ifBlank { rate.optString("isize") },
                )
                rates.add(RateOption(format, resource, size))
            }
        }
        val deduped = rates.distinctBy { it.formatType to it.resourceType }.sortedByDescending { it.sizeBytes }
        val hint = when {
            deduped.any { it.formatType == "SQ" || it.formatType == "ZQ" } -> "SQ"
            deduped.any { it.formatType == "HQ" } -> "HQ"
            else -> null
        }
        val duration = JsonScan.optString(o, "duration")?.toIntOrNull() ?: 0
        val lyricUrl = JsonScan.optString(o, "lyricUrl") ?: ""

        return Track(
            id = "migu:$contentId",
            source = id,
            songName = name,
            singers = singers,
            album = album,
            durationSec = duration,
            coverUrl = cover,
            refId = contentId,
            qualityHint = hint,
            extra = buildMap {
                put("copyrightId", copyrightId)
                put("rates", RateOption.listToJson(deduped))
                if (lyricUrl.isNotBlank()) put("lyricUrl", lyricUrl)
            },
        )
    }

    private fun parseSize(raw: String): Long {
        val text = raw.trim().removeSuffix("MB").removeSuffix("mb").trim()
        val number = text.toDoubleOrNull() ?: return 0L
        return if (raw.contains("MB", true)) (number * 1024 * 1024).toLong() else number.toLong()
    }

    private fun decrypt(raw: ByteArray, signature: Boolean): String {
        val isMagic = raw.size > 4 && raw[0] == magic[0] && raw[1] == magic[1] && raw[2] == magic[2]
        if (!signature && !isMagic) return raw.toString(Charsets.UTF_8)
        if (raw.size <= 4) return ""
        val seed = raw[3].toInt() and 0xFF
        val out = ByteArray(raw.size - 4)
        for (i in out.indices) {
            out[i] = ((raw[i + 4].toInt() and 0xFF) + seed - (key[i % key.size].toInt() and 0xFF) and 0xFF).toByte()
        }
        return out.toString(Charsets.UTF_8)
    }

    override suspend fun resolve(track: Track, preferLossless: Boolean): ResolvedAudio? {
        val copyrightId = track.extra["copyrightId"] ?: return null
        var rates = RateOption.listFromJson(track.extra["rates"])
        if (rates.isEmpty()) {
            rates = listOf(RateOption("SQ", "E", 0), RateOption("HQ", "2", 0), RateOption("PQ", "2", 0))
        }
        if (!preferLossless) {
            rates = rates.sortedBy { if (it.formatType == "PQ") 0 else 1 }
        } else {
            rates = rates.sortedByDescending { it.sizeBytes }
        }
        for (rate in rates) {
            val direct = fetchListenUrl(track.refId, copyrightId, rate.formatType, rate.resourceType)
            val candidate = direct ?: fallbackListenUrl(track.refId, copyrightId, rate.formatType, rate.resourceType)
            if (candidate.isNullOrBlank()) continue
            val probed = AudioProbe.probe(candidate, playHeaders, track.durationSec) ?: continue
            val label = qualityLabelFor(probed.ext, if (rate.formatType == "SQ" || rate.formatType == "ZQ") "SQ" else "HQ", probed.sizeBytes, track.durationSec)
            return ResolvedAudio(
                url = probed.url,
                ext = probed.ext,
                sizeBytes = probed.sizeBytes,
                qualityLabel = label,
                durationSec = probed.durationSec,
                headers = playHeaders,
            )
        }
        return null
    }

    private suspend fun fetchListenUrl(contentId: String, copyrightId: String, tone: String, resource: String): String? {
        val url = Http.buildUrl(
            "https://c.musicapp.migu.cn/strategy/listen-url/h5/v2.4",
            listOf(
                "contentId" to contentId,
                "copyrightId" to copyrightId,
                "resourceType" to resource,
                "netType" to "01",
                "toneFlag" to tone,
                "scene" to "",
                "lowerQualityContentId" to contentId,
            ),
        )
        val resp = runCatching { Http.get(url, listenHeaders) }.getOrNull() ?: return null
        val raw = runCatching { resp.body?.bytes() }.getOrNull() ?: return null
        val text = runCatching { decrypt(raw, resp.header("signature") == "1") }.getOrNull() ?: return null
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val data = json.optJSONObject("data") ?: return null
        val direct = JsonScan.optString(data, "url") ?: return null
        return direct.replace("/MP3_128_16_Stero/", "/MP3_320_16_Stero/")
    }

    private fun fallbackListenUrl(contentId: String, copyrightId: String, tone: String, resource: String): String =
        "https://app.pd.nf.migu.cn/MIGUM3.0/v1.0/content/sub/listenSong.do?channel=mx" +
            "&copyrightId=$copyrightId&contentId=$contentId&toneFlag=$tone&resourceType=$resource" +
            "&userId=15548614588710179085069&netType=00"

    override suspend fun lyric(track: Track): String {
        val copyrightId = track.extra["copyrightId"] ?: return ""
        var url = track.extra["lyricUrl"].orEmpty()
        if (url.isBlank()) {
            val listen = Http.buildUrl(
                "https://app.c.nf.migu.cn/MIGUM3.0/strategy/pc/listen/v1.0",
                listOf(
                    "scene" to "",
                    "netType" to "01",
                    "resourceType" to "2",
                    "copyrightId" to copyrightId,
                    "contentId" to track.refId,
                    "toneFlag" to "PQ",
                ),
            )
            val json = runCatching { Http.getJson(listen, searchHeaders + mapOf("Referer" to "https://y.migu.cn/")) }.getOrNull()
            url = json?.optJSONObject("data")?.optString("lrcUrl").orEmpty()
        }
        if (url.isBlank()) return ""
        val raw = Http.getText(url, lyricHeaders) ?: return ""
        return LyricParser.cleanLrc(raw)
    }

    companion object {
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/148.0.0.0 Safari/537.36"
    }
}
