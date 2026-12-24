package com.soundtrack.music.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.soundtrack.music.data.model.DownloadEntry
import com.soundtrack.music.data.model.DownloadStatus
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.data.repo.LibraryStore
import com.soundtrack.music.data.repo.MusicRepository
import com.soundtrack.music.data.repo.SettingsStore
import com.soundtrack.music.data.source.Http
import com.soundtrack.music.util.formatSpeed
import com.soundtrack.music.util.sanitizeFileName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Streams resolved audio into Music/声轨 via MediaStore (API 29+) or the public
 * Music folder (API 24-28). Progress lives in [entries] for the UI and notification.
 */
class DownloadRepository(
    private val context: Context,
    private val repository: MusicRepository,
    private val library: LibraryStore,
    private val settings: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _entries = MutableStateFlow(library.downloads.value)
    val entries: StateFlow<List<DownloadEntry>> = _entries.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private val calls = ConcurrentHashMap<String, Call>()
    private val lock = Any()

    fun enqueue(track: Track) {
        synchronized(lock) {
            val existing = _entries.value.firstOrNull { it.track.id == track.id }
            if (existing != null && (existing.isActive || existing.status == DownloadStatus.DONE)) return
        }
        upsert(DownloadEntry(track = track, status = DownloadStatus.QUEUED, createdAt = System.currentTimeMillis()))
        val job = scope.launch { runDownload(track) }
        jobs[track.id] = job
        job.invokeOnCompletion { jobs.remove(track.id, job) }
    }

    fun retry(trackId: String) {
        val entry = _entries.value.firstOrNull { it.track.id == trackId } ?: return
        if (entry.isActive) return
        enqueue(entry.track)
    }

    fun cancel(trackId: String) {
        calls[trackId]?.cancel()
        jobs[trackId]?.cancel()
    }

    fun remove(trackId: String) {
        val entry = _entries.value.firstOrNull { it.track.id == trackId } ?: return
        if (entry.isActive) return
        upsert(entry.copy(status = DownloadStatus.CANCELED), remove = true)
        library.saveDownloads(library.downloads.value.filterNot { it.track.id == trackId })
    }

    fun hasActive(): Boolean = _entries.value.any { it.isActive }

    private fun upsert(entry: DownloadEntry, remove: Boolean = false) {
        synchronized(lock) {
            val list = _entries.value.toMutableList()
            list.removeAll { it.track.id == entry.track.id }
            if (!remove) {
                if (entry.status == DownloadStatus.DONE) list.add(0, entry) else list.add(0, entry)
            }
            _entries.value = list
        }
    }

    private suspend fun runDownload(track: Track) {
        update(track.id) { it.copy(status = DownloadStatus.RUNNING, progress = 0f, downloaded = 0L, error = null) }
        var sink: Sink? = null
        try {
            val resolved = repository.resolve(track, settings.preferLossless.value, force = true)
                ?: throw IOException("无法解析下载地址")
            val ext = resolved.ext.ifBlank { "mp3" }.lowercase(Locale.US)
            val request = Request.Builder()
                .url(resolved.url)
                .header("Accept", "*/*")
                .apply { resolved.headers.forEach { (k, v) -> header(k, v) } }
                .build()
            val call = Http.downloadClient.newCall(request)
            calls[track.id] = call
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("服务器返回 ${resp.code}")
                val body = resp.body ?: throw IOException("下载响应为空")
                val total = body.contentLength().takeIf { it > 0 } ?: resolved.sizeBytes
                val target = openSink(track, ext)
                sink = target
                update(track.id) {
                    it.copy(
                        ext = ext,
                        total = total,
                        progress = if (total > 0) 0f else 0f,
                        speed = 0L,
                        downloaded = 0L,
                    )
                }
                body.byteStream().use { input ->
                    target.stream.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var downloaded = 0L
                        var lastBytes = 0L
                        var lastTime = System.currentTimeMillis()
                        while (true) {
                            if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                                throw CancellationException("cancelled")
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastTime >= 350L || (total > 0 && downloaded >= total)) {
                                val speed = if (now > lastTime) (downloaded - lastBytes) * 1000L / (now - lastTime) else 0L
                                lastBytes = downloaded
                                lastTime = now
                                update(track.id) {
                                    it.copy(
                                        downloaded = downloaded,
                                        total = if (total > 0) total else downloaded,
                                        progress = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 0.999f) else 0f,
                                        speed = speed,
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }
                finalizeSink(target, ok = true)
                sink = null
                update(track.id) {
                    it.copy(
                        status = DownloadStatus.DONE,
                        progress = 1f,
                        downloaded = it.downloaded.coerceAtLeast(total),
                        total = it.total.coerceAtLeast(total),
                        speed = 0L,
                        savedUri = target.uriString,
                        savedPath = target.displayPath,
                        fileName = target.fileName,
                        ext = ext,
                        completedAt = System.currentTimeMillis(),
                    )
                }
                val done = _entries.value.firstOrNull { it.track.id == track.id }
                if (done != null) {
                    val persisted = listOf(done) + library.downloads.value.filterNot { it.track.id == track.id }
                    library.saveDownloads(persisted)
                }
            }
        } catch (e: CancellationException) {
            val partial = sink
            if (partial != null) runCatching { finalizeSink(partial, ok = false) }
            update(track.id) {
                it.copy(status = DownloadStatus.CANCELED, speed = 0L, error = "已取消", progress = 0f, downloaded = 0L)
            }
            throw e
        } catch (e: Exception) {
            val partial = sink
            if (partial != null) runCatching { finalizeSink(partial, ok = false) }
            update(track.id) {
                it.copy(status = DownloadStatus.FAILED, speed = 0L, error = friendlyError(e))
            }
        } finally {
            calls.remove(track.id)
            jobs.remove(track.id)
        }
    }

    private fun update(trackId: String, transform: (DownloadEntry) -> DownloadEntry) {
        synchronized(lock) {
            val list = _entries.value.map { if (it.track.id == trackId) transform(it) else it }
            _entries.value = list
        }
    }

    private fun friendlyError(e: Exception): String = when (e) {
        is IOException -> e.message?.takeIf { it.isNotBlank() } ?: "网络错误"
        else -> "下载失败"
    }

    private class Sink(
        val stream: OutputStream,
        val uri: Uri?,
        val file: File?,
        val uriString: String,
        val displayPath: String,
        val fileName: String,
    )

    private fun openSink(track: Track, ext: String): Sink {
        val base = sanitizeFileName(listOf(track.singers, track.songName).filter { it.isNotBlank() }.joinToString(" - "))
        val mime = mimeFor(ext)
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fileName = "$base.$ext"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/声轨")
                put(MediaStore.Audio.Media.TITLE, track.songName)
                put(MediaStore.Audio.Media.ARTIST, track.singers)
                put(MediaStore.Audio.Media.ALBUM, track.album)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: throw IOException("无法在音乐目录创建文件")
            val stream = resolver.openOutputStream(uri, "w") ?: throw IOException("无法写入音乐目录")
            return Sink(stream, uri, null, uri.toString(), "Music/声轨/$fileName", fileName)
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "声轨")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建 Music/声轨 目录")
        var file = File(dir, "$base.$ext")
        if (file.exists()) file = File(dir, "${base}_${System.currentTimeMillis() % 100000}.$ext")
        val stream = FileOutputStream(file)
        return Sink(stream, null, file, Uri.fromFile(file).toString(), file.absolutePath, file.name)
    }

    private fun finalizeSink(sink: Sink, ok: Boolean) {
        runCatching { sink.stream.close() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = sink.uri ?: return
            if (ok) {
                val values = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                runCatching { context.contentResolver.update(uri, values, null, null) }
            } else {
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        } else {
            val file = sink.file ?: return
            if (ok) runCatching { MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeFor(sink.fileName.substringAfterLast('.', "mp3"))), null) }
            else runCatching { file.delete() }
        }
    }

    private fun mimeFor(ext: String): String = when (ext.lowercase(Locale.US)) {
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "audio/mpeg"
    }
}
