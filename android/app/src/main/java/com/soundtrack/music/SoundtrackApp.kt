package com.soundtrack.music

import android.app.Application
import com.soundtrack.music.data.repo.LibraryStore
import com.soundtrack.music.data.repo.MusicRepository
import com.soundtrack.music.data.repo.SettingsStore
import com.soundtrack.music.download.DownloadRepository
import com.soundtrack.music.download.DownloadService
import com.soundtrack.music.playback.PlaybackEngine

class SoundtrackApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var library: LibraryStore
        private set
    lateinit var repository: MusicRepository
        private set
    lateinit var playback: PlaybackEngine
        private set
    lateinit var downloads: DownloadRepository
        private set

    override fun onCreate() {
        CrashLogger.install(this)
        super.onCreate()
        settings = SettingsStore(this)
        library = LibraryStore(this)
        repository = MusicRepository(settings)
        // Construct into a local first: the engine binds PlaybackService in its constructor,
        // and the service reads `playback` back from this Application instance.
        val engine = PlaybackEngine(this, repository, settings, library)
        playback = engine
        downloads = DownloadRepository(this, repository, library, settings)
        DownloadService.createChannel(this)
    }
}
