package com.soundtrack.music.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.soundtrack.music.data.model.DownloadEntry
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.data.repo.LibraryStore
import com.soundtrack.music.data.repo.MusicRepository
import com.soundtrack.music.data.repo.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Everything about the player that changes at track/state boundaries (no high-frequency position). */
data class PlayerState(
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isResolving: Boolean = false,
    val queue: List<Track> = emptyList(),
    val queueIndex: Int = -1,
    val repeatMode: Int = 0, // 0 off, 1 all, 2 one
    val shuffle: Boolean = false,
    val error: String? = null,
    val resolvedExt: String? = null,
    val resolvedQuality: String? = null,
    val isLocal: Boolean = false,
)

/** High-frequency playback position, kept separate so UI only recomposes the progress/lyrics leaves. */
data class PlaybackProgress(
    val trackId: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

/**
 * Single ExoPlayer driving playback. Tracks resolve their URL right before playback,
 * so the queue can mix sources freely; an expired URL is re-resolved once on error.
 *
 * A [MediaController] is kept connected to [PlaybackService]: this is what makes Media3 register
 * the session, post the media notification and promote the service to foreground (without it a
 * startForegroundService() call would time out and crash), and it also feeds the next track's
 * URL into the cache so transitions stay gapless and never drop the foreground state.
 */
class PlaybackEngine(
    private val context: Context,
    private val repository: MusicRepository,
    private val settings: SettingsStore,
    private val library: LibraryStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private val httpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)

    private val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private val _state = MutableStateFlow(PlayerState(queue = library.queue.value))
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private var queue: List<Track> = library.queue.value
    private var queueIndex: Int = -1
    private var playJob: Job? = null
    private var prefetchJob: Job? = null
    private var retriedTrackId: String? = null
    private var localEntry: DownloadEntry? = null

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
                if (playbackState == Player.STATE_ENDED) handleEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = _state.value.current ?: return
                if (retriedTrackId != track.id && !_state.value.isLocal) {
                    retriedTrackId = track.id
                    playJob?.cancel()
                    playJob = scope.launch {
                        _state.update { it.copy(isResolving = true, error = null) }
                        resolveAndPlay(track, force = true)
                    }
                } else {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            isResolving = false,
                            error = "播放失败，链接可能已失效，请稍后重试",
                        )
                    }
                }
            }
        })

        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                val st = _state.value
                val current = st.current ?: continue
                val position = player.currentPosition.coerceAtLeast(0L)
                val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: _progress.value.durationMs
                val previous = _progress.value
                if (previous.trackId != current.id || previous.positionMs != position || previous.durationMs != duration) {
                    _progress.value = PlaybackProgress(current.id, position, duration)
                }
                // Switch a beat before the last frame so ExoPlayer never parks in STATE_ENDED between
                // tracks; that keeps the Media3 notification continuously in the foreground.
                if (st.isPlaying && !st.isLocal && duration > 4000L && st.repeatMode != 2 &&
                    position >= duration - SWITCH_LEAD_MS && nextIndexFor(st) >= 0
                ) {
                    advance(auto = true)
                }
            }
        }

        // Bind early so the session is registered and ready before the first tap on play.
        ensureController()
    }

    // ------------------------------------------------------------ MediaSession connection

    /**
     * Keeps a controller connected to [PlaybackService]. Media3 only adds the session, shows the
     * media notification and calls startForeground() while a controller is connected; if the
     * service was stopped while paused in the background, calling this again reconnects it.
     */
    private fun ensureController() {
        val existing = controller
        if (existing != null && existing.isConnected) return
        val pending = controllerFuture
        if (pending != null && !pending.isDone) return

        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val listener = object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
                if (this@PlaybackEngine.controller === controller) {
                    this@PlaybackEngine.controller = null
                    this@PlaybackEngine.controllerFuture = null
                    runCatching { controller.release() }
                }
            }
        }
        val future = MediaController.Builder(context, token).setListener(listener).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val connected = future.get()
                    if (connected.isConnected && controller == null) {
                        controller = connected
                    } else if (!connected.isConnected) {
                        connected.release()
                    }
                }
            },
            mainExecutor,
        )
    }

    // ------------------------------------------------------------ public controls

    fun play(track: Track, contextQueue: List<Track>? = null) {
        val nextQueue = when {
            contextQueue != null && contextQueue.any { it.id == track.id } -> contextQueue
            queue.any { it.id == track.id } -> queue
            else -> listOf(track)
        }
        val index = nextQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        startTrack(track, index, nextQueue)
    }

    fun playQueueIndex(index: Int) {
        val q = queue
        val track = q.getOrNull(index) ?: return
        startTrack(track, index, q)
    }

    fun playQueue() {
        if (queue.isEmpty()) return
        playQueueIndex(0)
    }

    fun playLocal(entry: DownloadEntry) {
        val uri = entry.savedUri.ifBlank { return }
        playJob?.cancel()
        prefetchJob?.cancel()
        retriedTrackId = null
        localEntry = entry
        queue = listOf(entry.track)
        queueIndex = 0
        library.addHistory(entry.track)
        _progress.value = PlaybackProgress(entry.track.id, 0L, entry.track.durationSec * 1000L)
        _state.update {
            it.copy(
                current = entry.track,
                queue = queue,
                queueIndex = 0,
                isResolving = false,
                isBuffering = true,
                isPlaying = false,
                isLocal = true,
                error = null,
                resolvedExt = entry.ext.ifBlank { null },
                resolvedQuality = null,
            )
        }
        httpFactory.setDefaultRequestProperties(emptyMap())
        ensureController()
        player.setMediaItem(
            MediaItem.Builder()
                .setUri(Uri.parse(uri))
                .setMediaMetadata(metadata(entry.track))
                .build(),
        )
        player.prepare()
        player.play()
    }

    fun toggle() {
        val current = _state.value.current ?: return
        when {
            player.isPlaying -> player.pause()
            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0)
                player.play()
            }
            player.mediaItemCount == 0 -> {
                if (_state.value.isLocal) {
                    localEntry?.let { playLocal(it) }
                } else {
                    startTrack(current, queueIndex.coerceAtLeast(0), queue.ifEmpty { listOf(current) })
                }
            }
            else -> {
                retriedTrackId = null
                ensureController()
                player.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val duration = _progress.value.durationMs
        val target = if (duration > 0) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        if (player.mediaItemCount > 0) player.seekTo(target)
        _progress.update { if (it.trackId == _state.value.current?.id) it.copy(positionMs = target) else it }
    }

    fun next() = advance(auto = false)

    fun previous() {
        if (_state.value.current == null) return
        if (_progress.value.positionMs > 3000L) {
            seekTo(0)
            return
        }
        stepBack()
    }

    private fun stepBack() {
        if (queue.isEmpty()) return
        var target = queueIndex - 1
        if (target < 0) {
            if (_state.value.repeatMode == 1) target = queue.lastIndex else return
        }
        startTrack(queue[target], target, queue)
    }

    fun cycleRepeat() {
        _state.update { it.copy(repeatMode = (it.repeatMode + 1) % 3) }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffle = !it.shuffle) }
    }

    fun addNext(track: Track) {
        if (track.id == _state.value.current?.id) return
        val q = queue.toMutableList()
        q.removeAll { it.id == track.id }
        val currentId = _state.value.current?.id
        val insertAt = if (currentId == null) 0 else (q.indexOfFirst { it.id == currentId } + 1).coerceIn(0, q.size)
        q.add(insertAt, track)
        queue = q
        queueIndex = if (currentId != null) q.indexOfFirst { it.id == currentId } else queueIndex
        library.setQueue(q)
        _state.update { it.copy(queue = q, queueIndex = queueIndex) }
        if (insertAt == queueIndex + 1) prefetchNext()
    }

    fun addToQueue(track: Track) {
        if (queue.any { it.id == track.id }) return
        val q = queue + track
        queue = q
        library.setQueue(q)
        _state.update { it.copy(queue = q, queueIndex = queueIndex) }
        if (queueIndex == q.lastIndex - 1) prefetchNext()
    }

    fun removeFromQueue(index: Int) {
        if (index !in queue.indices) return
        val currentId = _state.value.current?.id
        if (queue[index].id == currentId) return
        val q = queue.toMutableList()
        q.removeAt(index)
        queue = q
        queueIndex = if (currentId != null) q.indexOfFirst { it.id == currentId } else -1
        library.setQueue(q)
        _state.update { it.copy(queue = q, queueIndex = queueIndex) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    // ------------------------------------------------------------ internals

    private fun startTrack(track: Track, index: Int, nextQueue: List<Track>) {
        playJob?.cancel()
        prefetchJob?.cancel()
        queue = nextQueue
        queueIndex = index
        retriedTrackId = null
        localEntry = null
        library.setQueue(queue)
        library.addHistory(track)
        _progress.value = PlaybackProgress(track.id, 0L, track.durationSec * 1000L)
        _state.update {
            it.copy(
                current = track,
                queue = queue,
                queueIndex = index,
                isResolving = true,
                isPlaying = false,
                isBuffering = false,
                isLocal = false,
                error = null,
                resolvedExt = null,
                resolvedQuality = track.qualityHint,
            )
        }
        ensureController()
        prefetchNext()
        playJob = scope.launch { resolveAndPlay(track, force = false) }
    }

    /** Warms the URL cache for the upcoming track so the switch is instant. */
    private fun prefetchNext() {
        prefetchJob?.cancel()
        val st = _state.value
        if (st.shuffle) return
        val nextIndex = when {
            queueIndex + 1 < queue.size -> queueIndex + 1
            st.repeatMode == 1 -> 0
            else -> -1
        }
        if (nextIndex < 0) return
        val next = queue.getOrNull(nextIndex) ?: return
        if (next.id == st.current?.id) return
        prefetchJob = scope.launch {
            try {
                repository.resolve(next, settings.preferLossless.value, force = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Prefetch is best effort; the real switch resolves again if needed.
            }
        }
    }

    private suspend fun resolveAndPlay(track: Track, force: Boolean) {
        if (_state.value.current?.id != track.id) return
        val resolved = try {
            repository.resolve(track, settings.preferLossless.value, force)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (_state.value.current?.id != track.id) return
        if (resolved == null) {
            _state.update {
                it.copy(
                    isResolving = false,
                    isPlaying = false,
                    isBuffering = false,
                    error = "暂时无法解析《${track.songName}》的播放地址，试试其他音源",
                )
            }
            return
        }
        httpFactory.setDefaultRequestProperties(resolved.headers)
        ensureController()
        _state.update {
            it.copy(
                isResolving = false,
                resolvedExt = resolved.ext,
                resolvedQuality = resolved.qualityLabel ?: it.resolvedQuality,
            )
        }
        if (resolved.ext.isNotBlank()) {
            _progress.update {
                if (it.trackId == track.id && it.durationMs <= 0) it.copy(durationMs = resolved.durationSec * 1000L) else it
            }
        }
        player.setMediaItem(
            MediaItem.Builder()
                .setUri(resolved.url)
                .setMediaMetadata(metadata(track))
                .build(),
        )
        player.prepare()
        player.play()
    }

    private fun metadata(track: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(track.songName)
        .setArtist(track.singers)
        .setAlbumTitle(track.album.ifBlank { track.source.label })
        .apply {
            if (track.coverUrl.startsWith("http")) setArtworkUri(Uri.parse(track.coverUrl))
        }
        .build()

    private fun handleEnded() {
        val st = _state.value
        if (st.current == null) return
        if (st.repeatMode == 2) {
            player.seekTo(0)
            player.play()
            return
        }
        advance(auto = true)
    }

    private fun nextIndexFor(st: PlayerState): Int = when {
        st.shuffle && queue.size > 1 -> {
            var candidate = Random.nextInt(queue.size)
            if (candidate == queueIndex) candidate = (candidate + 1) % queue.size
            candidate
        }
        queueIndex + 1 < queue.size -> queueIndex + 1
        st.repeatMode == 1 -> 0
        else -> -1
    }

    private fun advance(auto: Boolean) {
        val st = _state.value
        if (queue.isEmpty()) return
        val nextIndex = nextIndexFor(st)
        if (nextIndex < 0) {
            if (auto) {
                _state.update { it.copy(isPlaying = false, isBuffering = false) }
                _progress.update { it.copy(positionMs = it.durationMs) }
            }
            return
        }
        startTrack(queue[nextIndex], nextIndex, queue)
    }

    companion object {
        private const val TICK_MS = 250L
        private const val SWITCH_LEAD_MS = 400L
    }
}
