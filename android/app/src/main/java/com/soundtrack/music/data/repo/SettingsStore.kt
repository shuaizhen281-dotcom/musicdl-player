package com.soundtrack.music.data.repo

import android.content.Context
import com.soundtrack.music.data.model.SourceId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("soundtrack_settings", Context.MODE_PRIVATE)

    private val _enabledSources = MutableStateFlow(loadSources())
    val enabledSources: StateFlow<Set<SourceId>> = _enabledSources.asStateFlow()

    private val _preferLossless = MutableStateFlow(prefs.getBoolean(KEY_LOSSLESS, true))
    val preferLossless: StateFlow<Boolean> = _preferLossless.asStateFlow()

    private val _immersivePlayer = MutableStateFlow(prefs.getBoolean(KEY_IMMERSIVE, true))
    val immersivePlayer: StateFlow<Boolean> = _immersivePlayer.asStateFlow()

    private val _recentSearches = MutableStateFlow(loadRecent())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private fun loadSources(): Set<SourceId> {
        val raw = prefs.getStringSet(KEY_SOURCES, null)
        if (raw == null) return setOf(SourceId.MIGU)
        return raw.mapNotNull { SourceId.fromKey(it) }.toSet()
    }

    private fun loadRecent(): List<String> {
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    /** Flips one source and returns whether it is now enabled. */
    fun toggleSource(id: SourceId): Boolean {
        val current = _enabledSources.value
        val next = if (id in current) current - id else current + id
        _enabledSources.value = next
        prefs.edit().putStringSet(KEY_SOURCES, next.map { it.key }.toSet()).apply()
        return id in next
    }

    fun setSourceEnabled(id: SourceId, enabled: Boolean) {
        val current = _enabledSources.value
        val next = if (enabled) current + id else current - id
        if (next == current) return
        _enabledSources.value = next
        prefs.edit().putStringSet(KEY_SOURCES, next.map { it.key }.toSet()).apply()
    }

    fun setPreferLossless(value: Boolean) {
        _preferLossless.value = value
        prefs.edit().putBoolean(KEY_LOSSLESS, value).apply()
    }

    fun setImmersivePlayer(value: Boolean) {
        _immersivePlayer.value = value
        prefs.edit().putBoolean(KEY_IMMERSIVE, value).apply()
    }

    fun addRecentSearch(keyword: String) {
        val k = keyword.trim()
        if (k.isEmpty()) return
        val next = (listOf(k) + _recentSearches.value.filterNot { it.equals(k, ignoreCase = true) }).take(8)
        _recentSearches.value = next
        saveRecent(next)
    }

    fun removeRecentSearch(keyword: String) {
        val next = _recentSearches.value.filterNot { it == keyword }
        _recentSearches.value = next
        saveRecent(next)
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        saveRecent(emptyList())
    }

    private fun saveRecent(list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENT, arr.toString()).apply()
    }

    companion object {
        private const val KEY_SOURCES = "enabled_sources"
        private const val KEY_LOSSLESS = "prefer_lossless"
        private const val KEY_IMMERSIVE = "immersive_player"
        private const val KEY_RECENT = "recent_searches"
    }
}
