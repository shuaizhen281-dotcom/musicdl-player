package com.soundtrack.music.data.repo

import android.content.Context
import com.soundtrack.music.data.model.DownloadEntry
import com.soundtrack.music.data.model.HistoryEntry
import com.soundtrack.music.data.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** JSON-in-SharedPreferences persistence for queue, play history and finished downloads. */
class LibraryStore(context: Context) {
    private val prefs = context.getSharedPreferences("soundtrack_library", Context.MODE_PRIVATE)

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _queue = MutableStateFlow(loadQueue())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _downloads = MutableStateFlow(loadDownloads())
    val downloads: StateFlow<List<DownloadEntry>> = _downloads.asStateFlow()

    private fun loadHistory(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { HistoryEntry.fromJson(arr.optJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private fun loadQueue(): List<Track> = runCatching {
        Track.listFromJson(JSONArray(prefs.getString(KEY_QUEUE, "[]") ?: "[]"))
    }.getOrDefault(emptyList())

    private fun loadDownloads(): List<DownloadEntry> {
        val raw = prefs.getString(KEY_DOWNLOADS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { DownloadEntry.fromDoneJson(arr.optJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun addHistory(track: Track) {
        val next = listOf(HistoryEntry(track, System.currentTimeMillis())) +
            _history.value.filterNot { it.track.id == track.id }
        val trimmed = next.take(MAX_HISTORY)
        _history.value = trimmed
        val arr = JSONArray()
        trimmed.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    @Synchronized
    fun removeHistory(trackId: String) {
        val next = _history.value.filterNot { it.track.id == trackId }
        _history.value = next
        val arr = JSONArray()
        next.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    @Synchronized
    fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    @Synchronized
    fun setQueue(queue: List<Track>) {
        _queue.value = queue
        prefs.edit().putString(KEY_QUEUE, Track.listToJson(queue).toString()).apply()
    }

    @Synchronized
    fun saveDownloads(done: List<DownloadEntry>) {
        val arr = JSONArray()
        done.forEach { arr.put(it.toDoneJson()) }
        _downloads.value = done
        prefs.edit().putString(KEY_DOWNLOADS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_HISTORY = "history"
        private const val KEY_QUEUE = "queue"
        private const val KEY_DOWNLOADS = "downloads"
        private const val MAX_HISTORY = 60
    }
}
