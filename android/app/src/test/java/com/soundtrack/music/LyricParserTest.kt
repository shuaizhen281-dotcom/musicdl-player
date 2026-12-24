package com.soundtrack.music

import com.soundtrack.music.data.model.LyricLine
import com.soundtrack.music.util.LyricParser
import com.soundtrack.music.util.Quality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricParserTest {

    @Test
    fun parsesStandardLrcSortedAndCleaned() {
        val raw = "\uFEFF[ti:测试]\n[00:10.50]第二句\n[00:02.00]第一句\n[00:02.00]翻译\n"
        val lines = LyricParser.parse(raw)
        assertEquals(listOf(2000L, 10_500L), lines.map { it.timeMs })
        assertEquals("第一句\n翻译", lines[0].text)
        assertEquals("第二句", lines[1].text)
    }

    @Test
    fun handlesMultipleTimestampsAndFractionLengths() {
        val lines = LyricParser.parse("[00:01]A\n[00:02.5]B\n[00:03.25][00:04.125]C\n")
        assertEquals(listOf(1000L, 2500L, 3250L, 4125L), lines.map { it.timeMs })
        assertEquals(listOf("A", "B", "C", "C"), lines.map { it.text })
    }

    @Test
    fun appliesOffsetAndIgnoresMetadata() {
        val lines = LyricParser.parse("[offset:500]\n[ar:歌手]\n[00:01.00]Hello\n[00:02.00]\n")
        assertEquals(1, lines.size)
        assertEquals(500L, lines.single().timeMs)
    }

    @Test
    fun plainTextBecomesSingleUntimedLine() {
        val lines = LyricParser.parse("纯音乐，请欣赏\n没有时间轴")
        assertEquals(1, lines.size)
        assertEquals(-1L, lines.single().timeMs)
        assertEquals("纯音乐，请欣赏\n没有时间轴", lines.single().text)
        assertTrue(LyricParser.parse("").isEmpty())
        assertTrue(LyricParser.parse("NULL").isEmpty())
    }

    @Test
    fun currentIndexFindsLatestStartedLine() {
        val lines = listOf(LyricLine(1000, "a"), LyricLine(3000, "b"), LyricLine(5000, "c"))
        assertEquals(-1, LyricParser.currentIndex(lines, 500))
        assertEquals(0, LyricParser.currentIndex(lines, 1000))
        assertEquals(0, LyricParser.currentIndex(lines, 2900))
        assertEquals(1, LyricParser.currentIndex(lines, 2999)) // 80 ms early tolerance
        assertEquals(1, LyricParser.currentIndex(lines, 3000))
        assertEquals(2, LyricParser.currentIndex(lines, 9000))
        assertEquals(-1, LyricParser.currentIndex(listOf(LyricLine(-1, "plain")), 5000))
    }

    @Test
    fun cleanLrcStripsBomAndPureTimestampLines() {
        val raw = "\uFEFF[00:01.00]\r\n[00:02.00]Hello\r\n[01:02:03.50]\n[00:03.00]\n"
        assertEquals("[00:02.00]Hello", LyricParser.cleanLrc(raw))
    }

    @Test
    fun qualityBadgeFollowsFormatAndBitrate() {
        assertEquals("SQ", Quality.from("flac", "HQ", 0, 200))
        assertEquals("SQ", Quality.from("wav", null, 0, 0))
        assertNull(Quality.from("mp3", "HQ", 3_000_000, 100)) // 240 kbps, not HQ
        assertEquals("HQ", Quality.from("mp3", "SQ", 10_000_000, 240)) // 333 kbps
        assertEquals("HQ", Quality.from("m4a", "HQ", 0, 0))
        assertNull(Quality.from("mp3", null, 3_000_000, 100)) // 240 kbps with no hint
        assertEquals("HQ", Quality.from("mp3", "SQ", 0, 0)) // lossless requested, platform served lossy
        assertNull(Quality.from("mp3", null, 0, 0))
    }
}
