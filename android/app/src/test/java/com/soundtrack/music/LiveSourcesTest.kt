package com.soundtrack.music

import com.soundtrack.music.data.source.AudioProbe
import com.soundtrack.music.data.source.KuwoSource
import com.soundtrack.music.data.source.MiguSource
import com.soundtrack.music.data.source.MusicSource
import com.soundtrack.music.data.source.NeteaseSource
import com.soundtrack.music.data.source.QqSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * End-to-end network checks against the real providers (search -> resolve -> Range probe -> lyric).
 * Skipped unless SOUNDTRACK_LIVE=1, so normal builds stay offline-safe.
 */
class LiveSourcesTest {
    private fun requireLive() {
        assumeTrue("Set SOUNDTRACK_LIVE=1 to run live network tests", System.getenv("SOUNDTRACK_LIVE") == "1")
    }

    @Test
    fun miguLive() = runBlocking {
        requireLive()
        runLive(MiguSource())
    }

    @Test
    fun kuwoLive() = runBlocking {
        requireLive()
        runLive(KuwoSource())
    }

    @Test
    fun neteaseLive() = runBlocking {
        requireLive()
        runLive(NeteaseSource())
    }

    @Test
    fun qqLive() = runBlocking {
        requireLive()
        runLive(QqSource())
    }

    private suspend fun runLive(source: MusicSource, keyword: String = "晴天") {
        val tracks = source.search(keyword, 8)
        println("LIVE ${source.id} search=${tracks.size}")
        tracks.take(4).forEach {
            println("LIVE   row | ${it.songName} | ${it.singers} | ${it.album} | dur=${it.durationSec} | hint=${it.qualityHint} | ref=${it.refId} | cover=${it.coverUrl.take(70)}")
        }
        assertTrue("${source.id} search returned nothing", tracks.isNotEmpty())

        var resolvedCount = 0
        var probeCount = 0
        for (track in tracks.take(3)) {
            val resolved = runCatching { source.resolve(track, true) }.getOrNull()
            val probe = resolved?.let { AudioProbe.probe(it.url, it.headers, track.durationSec) }
            if (resolved != null) resolvedCount++
            if (probe != null) probeCount++
            println(
                "LIVE ${source.id} resolve | ${track.songName} | ext=${resolved?.ext} size=${resolved?.sizeBytes} " +
                    "q=${resolved?.qualityLabel} probe=${probe != null} pExt=${probe?.ext} ct=${probe?.contentType} url=${resolved?.url?.take(100)}",
            )
        }
        println("LIVE ${source.id} summary resolved=$resolvedCount/3 probed=$probeCount/3")
        assertTrue("${source.id} no track resolved", resolvedCount > 0)
        assertTrue("${source.id} no resolved URL passed probe", probeCount > 0)

        val lyric = runCatching { source.lyric(tracks.first()) }.getOrDefault("")
        println("LIVE ${source.id} lyric len=${lyric.length} head=${lyric.lineSequence().take(3).joinToString(" / ").take(120)}")
        assertNotNull(lyric)
    }
}
