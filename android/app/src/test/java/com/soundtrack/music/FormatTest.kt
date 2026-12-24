package com.soundtrack.music

import com.soundtrack.music.data.model.ResolvedAudio
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.data.source.AudioProbe
import com.soundtrack.music.data.source.JsonScan
import com.soundtrack.music.data.source.RateOption
import com.soundtrack.music.util.formatBytes
import com.soundtrack.music.util.formatDuration
import com.soundtrack.music.util.formatDurationSec
import com.soundtrack.music.util.formatSpeed
import com.soundtrack.music.util.legalize
import com.soundtrack.music.util.sanitizeFileName
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {

    @Test
    fun durationFormatting() {
        assertEquals("--:--", formatDuration(0))
        assertEquals("0:05", formatDuration(5_000))
        assertEquals("3:07", formatDuration(187_000))
        assertEquals("1:02:03", formatDuration(3_723_000))
        assertEquals("--:--", formatDurationSec(0))
        assertEquals("4:15", formatDurationSec(255))
    }

    @Test
    fun bytesAndSpeedFormatting() {
        assertEquals("0 MB", formatBytes(0))
        assertEquals("1.50 MB", formatBytes(1_572_864))
        assertEquals("120 MB", formatBytes(120L * 1024 * 1024))
        assertEquals("", formatSpeed(0))
        assertEquals("512 KB/s", formatSpeed(512 * 1024L))
        assertEquals("1.5 MB/s", formatSpeed(1536 * 1024L))
    }

    @Test
    fun fileNameSanitizing() {
        assertEquals("周杰伦 - 晴天", sanitizeFileName("周杰伦/晴天".replace("/", " - ")))
        assertEquals("a b c d", sanitizeFileName("a/b\\c:d"))
        assertEquals("soundtrack", sanitizeFileName("   "))
        assertEquals("x", sanitizeFileName("..x.."))
        assertTrue(sanitizeFileName("a".repeat(300)).length <= 110)
    }

    @Test
    fun legalizeStripsControlChars() {
        assertEquals("hello world", legalize("  hello\u0000\n\tworld  ", "fb"))
        assertEquals("fb", legalize(null, "fb"))
        assertEquals("fb", legalize(" \u200B ", "fb"))
        assertEquals("A & B (Live)", legalize("A &amp; B&nbsp;(Live)"))
    }

    @Test
    fun trackRoundTripsJson() {
        val track = Track(
            id = "Kuwo:228908",
            source = SourceId.KUWO,
            songName = "晴天",
            singers = "周杰伦",
            album = "叶惠美",
            durationSec = 269,
            coverUrl = "https://example.com/a.jpg",
            refId = "228908",
            qualityHint = "SQ",
            extra = mapOf("rates" to "[]"),
        )
        val restored = Track.fromJson(JSONObject(track.toJson().toString()))
        assertEquals(track, restored)
        assertNull(Track.fromJson(JSONObject("{\"id\":\"x\",\"source\":\"Unknown\"}")))
    }

    @Test
    fun rateOptionsRoundTrip() {
        val raw = RateOption.listToJson(listOf(RateOption("SQ", "E", 30_000_000), RateOption("PQ", "2", 4_000_000)))
        val back = RateOption.listFromJson(raw)
        assertEquals(2, back.size)
        assertEquals("SQ", back[0].formatType)
        assertEquals(30_000_000L, back[0].sizeBytes)
        assertTrue(RateOption.listFromJson("garbage").isEmpty())
    }

    @Test
    fun jsonScanPrefersLosslessAndRejectsNonAudio() {
        val obj = JSONObject(
            "{\"a\":{\"url\":\"http://m801.music.126.net/x.mp3?abc=1\"},\"b\":[\"https://cdn.example.com/y.flac?x=2\"],\"c\":\"https://example.com/page.html\",\"d\":\"https://other.cn/a.m4a\"}",
        )
        val urls = JsonScan.findAudioUrls(obj)
        assertEquals("https://cdn.example.com/y.flac?x=2", urls.first())
        assertEquals(3, urls.size)
        assertEquals("mp3", AudioProbe.extFromUrl("http://x/y.MP3?token=1"))
        assertEquals("flac", AudioProbe.extFromUrl("https://x/y.flac"))
        assertNull(AudioProbe.extFromUrl("https://x/page.html"))
    }

    @Test
    fun resolvedAudioStoresHeaders() {
        val audio = ResolvedAudio(
            url = "https://cdn.example.com/a.flac",
            ext = "flac",
            sizeBytes = 25_000_000,
            qualityLabel = "SQ",
            durationSec = 240,
            headers = mapOf("Referer" to "https://y.qq.com/"),
        )
        assertEquals("SQ", audio.qualityLabel)
        assertEquals("https://y.qq.com/", audio.headers["Referer"])
    }
}
