package com.soundtrack.music.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soundtrack.music.SoundtrackApp
import com.soundtrack.music.data.model.DownloadEntry
import com.soundtrack.music.data.model.DownloadStatus
import com.soundtrack.music.data.model.HistoryEntry
import com.soundtrack.music.data.model.LyricLine
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.data.repo.SearchUpdate
import com.soundtrack.music.download.DownloadService
import com.soundtrack.music.util.LyricParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SourceUiState(
    val loading: Boolean = false,
    val done: Boolean = false,
    val count: Int = 0,
    val error: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val activeKeyword: String = "",
    val running: Boolean = false,
    val searched: Boolean = false,
    val sources: Map<SourceId, SourceUiState> = emptyMap(),
    val results: Map<SourceId, List<Track>> = emptyMap(),
) {
    /** Round-robin merge so the best of every source sits near the top. */
    val allTracks: List<Track>
        get() {
            val lists = SourceId.entries.mapNotNull { id ->
                results[id]?.takeIf { it.isNotEmpty() }
            }
            val max = lists.maxOfOrNull { it.size } ?: 0
            val out = ArrayList<Track>()
            for (i in 0 until max) for (list in lists) list.getOrNull(i)?.let(out::add)
            return out
        }

    val totalCount: Int get() = results.values.sumOf { it.size }
}

data class LyricUiState(
    val trackId: String? = null,
    val loading: Boolean = false,
    val lines: List<LyricLine> = emptyList(),
    val failed: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SoundtrackApp

    val settings = app.settings
    val library = app.library
    val playback = app.playback
    val downloads = app.downloads

    val playerState = playback.state
    val progress = playback.progress
    val enabledSources = settings.enabledSources
    val preferLossless = settings.preferLossless
    val immersivePlayer = settings.immersivePlayer
    val recentSearches = settings.recentSearches
    val history = library.history
    val downloadEntries = downloads.entries

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    private val _lyrics = MutableStateFlow(LyricUiState())
    val lyrics: StateFlow<LyricUiState> = _lyrics.asStateFlow()

    private var searchJob: Job? = null
    private var lyricJob: Job? = null

    fun updateQuery(value: String) {
        _query.value = value
    }

    fun submitSearch(keyword: String = _query.value) {
        val q = keyword.trim()
        if (q.isEmpty()) return
        _query.value = q
        searchJob?.cancel()
        val enabled = enabledSources.value
        settings.addRecentSearch(q)
        if (enabled.isEmpty()) {
            _search.value = SearchUiState(query = q, activeKeyword = q, searched = true, running = false)
            return
        }
        _search.value = SearchUiState(
            query = q,
            activeKeyword = q,
            running = true,
            searched = true,
            sources = enabled.associateWith { SourceUiState(loading = true) },
        )
        searchJob = viewModelScope.launch {
            app.repository.search(q, enabled, PAGE_SIZE).collect { update ->
                when (update) {
                    is SearchUpdate.Started -> _search.update { st ->
                        st.copy(sources = st.sources + (update.source to SourceUiState(loading = true)))
                    }
                    is SearchUpdate.Success -> _search.update { st ->
                        st.copy(
                            results = st.results + (update.source to update.tracks),
                            sources = st.sources + (update.source to SourceUiState(done = true, count = update.tracks.size)),
                        )
                    }
                    is SearchUpdate.Failed -> _search.update { st ->
                        st.copy(sources = st.sources + (update.source to SourceUiState(done = true, error = update.message)))
                    }
                }
            }
            _search.update { it.copy(running = false) }
        }
    }

    fun toggleSource(id: SourceId) {
        settings.toggleSource(id)
        val current = _search.value
        if (current.activeKeyword.isNotEmpty()) submitSearch(current.activeKeyword)
    }

    fun setSourceEnabled(id: SourceId, enabled: Boolean) {
        val was = id in enabledSources.value
        settings.setSourceEnabled(id, enabled)
        val current = _search.value
        if (was != enabled && current.activeKeyword.isNotEmpty()) submitSearch(current.activeKeyword)
    }

    fun setPreferLossless(value: Boolean) {
        settings.setPreferLossless(value)
    }

    fun setImmersivePlayer(value: Boolean) {
        settings.setImmersivePlayer(value)
    }

    fun removeRecent(keyword: String) = settings.removeRecentSearch(keyword)

    fun clearRecent() = settings.clearRecentSearches()

    // ---- playback ----

    fun play(track: Track) {
        val ctx = _search.value.allTracks
        playback.play(track, ctx.takeIf { it.any { t -> t.id == track.id } })
    }

    fun playAll() {
        val tracks = _search.value.allTracks
        if (tracks.isNotEmpty()) playback.play(tracks.first(), tracks)
    }

    fun playFromHistory(entry: HistoryEntry) {
        val q = history.value.map { it.track }
        playback.play(entry.track, q.takeIf { it.any { t -> t.id == entry.track.id } })
    }

    fun removeHistory(trackId: String) = library.removeHistory(trackId)

    fun clearHistory() = library.clearHistory()

    fun loadLyrics(track: Track, force: Boolean = false) {
        val current = _lyrics.value
        if (!force && current.trackId == track.id && (current.loading || current.lines.isNotEmpty())) return
        lyricJob?.cancel()
        _lyrics.value = LyricUiState(trackId = track.id, loading = true)
        lyricJob = viewModelScope.launch {
            val raw = app.repository.lyric(track)
            val lines = LyricParser.parse(raw)
            if (_lyrics.value.trackId == track.id) {
                _lyrics.value = LyricUiState(trackId = track.id, loading = false, lines = lines, failed = lines.isEmpty())
            }
        }
    }

    // ---- downloads ----

    fun download(track: Track) {
        val existing = downloadEntries.value.firstOrNull { it.track.id == track.id }
        if (existing != null && (existing.isActive || existing.status == DownloadStatus.DONE)) {
            if (existing.isActive) DownloadService.start(getApplication())
            return
        }
        downloads.enqueue(track)
        DownloadService.start(getApplication())
    }

    fun retryDownload(trackId: String) {
        downloads.retry(trackId)
        DownloadService.start(getApplication())
    }

    fun cancelDownload(trackId: String) = downloads.cancel(trackId)

    fun removeDownload(trackId: String) = downloads.remove(trackId)

    fun playDownloaded(entry: DownloadEntry) = playback.playLocal(entry)

    companion object {
        const val PAGE_SIZE = 8
    }
}
