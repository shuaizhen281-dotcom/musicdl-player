package com.soundtrack.music.data.repo

import com.soundtrack.music.data.model.ResolvedAudio
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.data.source.KuwoSource
import com.soundtrack.music.data.source.MiguSource
import com.soundtrack.music.data.source.MusicSource
import com.soundtrack.music.data.source.NeteaseSource
import com.soundtrack.music.data.source.QqSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface SearchUpdate {
    data class Started(val source: SourceId) : SearchUpdate
    data class Success(val source: SourceId, val tracks: List<Track>) : SearchUpdate
    data class Failed(val source: SourceId, val message: String) : SearchUpdate
}

/** Fans a keyword out to every enabled source concurrently and merges lazy URL resolution. */
class MusicRepository(private val settings: SettingsStore) {
    private val sources: Map<SourceId, MusicSource> = mapOf(
        SourceId.MIGU to MiguSource(),
        SourceId.KUWO to KuwoSource(),
        SourceId.NETEASE to NeteaseSource(),
        SourceId.QQ to QqSource(),
    )

    private data class CachedAudio(val audio: ResolvedAudio, val fetchedAt: Long)
    private data class CachedLyric(val text: String, val fetchedAt: Long)

    private val audioCache = ConcurrentHashMap<String, CachedAudio>()
    private val lyricCache = ConcurrentHashMap<String, CachedLyric>()

    fun search(keyword: String, enabled: Set<SourceId>, pageSize: Int = 8): Flow<SearchUpdate> = channelFlow {
        val query = keyword.trim()
        if (query.isEmpty()) return@channelFlow
        val ordered = SourceId.entries.filter { it in enabled }
        for (sourceId in ordered) {
            launch(Dispatchers.IO) {
                send(SearchUpdate.Started(sourceId))
                try {
                    val source = sources.getValue(sourceId)
                    val tracks = withTimeout(sourceId.timeoutMs) { source.search(query, pageSize) }
                    send(SearchUpdate.Success(sourceId, tracks))
                } catch (e: TimeoutCancellationException) {
                    send(SearchUpdate.Failed(sourceId, "请求超时"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    send(SearchUpdate.Failed(sourceId, "连接失败"))
                }
            }
        }
    }

    suspend fun resolve(track: Track, preferLossless: Boolean, force: Boolean = false): ResolvedAudio? {
        val cached = audioCache[track.id]
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAt < AUDIO_TTL_MS) return cached.audio
        val audio = sources[track.source]?.resolve(track, preferLossless) ?: return null
        audioCache[track.id] = CachedAudio(audio, now)
        return audio
    }

    fun peekCached(trackId: String): ResolvedAudio? {
        val cached = audioCache[trackId] ?: return null
        if (System.currentTimeMillis() - cached.fetchedAt >= AUDIO_TTL_MS) return null
        return cached.audio
    }

    suspend fun lyric(track: Track): String {
        val cached = lyricCache[track.id]
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.fetchedAt < LYRIC_TTL_MS) return cached.text
        val text = runCatching { sources[track.source]?.lyric(track).orEmpty() }.getOrDefault("")
        if (text.isNotBlank()) lyricCache[track.id] = CachedLyric(text, now)
        return text
    }

    companion object {
        private val AUDIO_TTL_MS = TimeUnit.MINUTES.toMillis(12)
        private val LYRIC_TTL_MS = TimeUnit.MINUTES.toMillis(60)
    }
}
