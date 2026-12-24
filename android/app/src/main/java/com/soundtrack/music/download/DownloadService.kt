package com.soundtrack.music.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.soundtrack.music.MainActivity
import com.soundtrack.music.R
import com.soundtrack.music.SoundtrackApp
import com.soundtrack.music.data.model.DownloadEntry
import com.soundtrack.music.util.formatBytes
import com.soundtrack.music.util.formatSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Foreground anchor for active downloads; mirrors repository state into a progress notification. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collector: Job? = null
    private lateinit var repository: DownloadRepository

    override fun onCreate() {
        super.onCreate()
        repository = (application as SoundtrackApp).downloads
        startForeground(NOTIFICATION_ID, buildNotification(repository.entries.value))
        startCollector()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The system may reuse this instance after a previous stopSelf(); make sure every start
        // promotes us back to foreground within the 5 s window.
        val entries = repository.entries.value
        if (entries.any { it.isActive }) {
            runCatching { startForeground(NOTIFICATION_ID, buildNotification(entries)) }
        } else {
            stopSelf()
        }
        if (collector?.isActive != true) startCollector()
        return START_NOT_STICKY
    }

    private fun startCollector() {
        collector?.cancel()
        collector = scope.launch {
            repository.entries.collectLatest { entries ->
                val active = entries.filter { it.isActive }
                if (active.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collectLatest
                }
                val manager = getSystemService(NotificationManager::class.java)
                runCatching { manager.notify(NOTIFICATION_ID, buildNotification(entries)) }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        collector?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(entries: List<DownloadEntry>): Notification {
        val active = entries.filter { it.isActive }
        val first = active.firstOrNull()
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(if (active.size <= 1) "声轨 · 正在下载" else "声轨 · 正在下载 ${active.size} 首")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)

        if (first != null) {
            val pct = (first.progress * 100).toInt().coerceIn(0, 100)
            val detail = buildString {
                append(first.track.songName)
                append(" · ")
                if (first.total > 0) append("${formatBytes(first.downloaded)} / ${formatBytes(first.total)}") else append(formatBytes(first.downloaded))
                val speed = formatSpeed(first.speed)
                if (speed.isNotEmpty()) append(" · $speed")
            }
            builder.setContentText(detail)
            builder.setSubText("$pct%")
            if (first.total > 0) builder.setProgress(100, pct, false) else builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 2001

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW).apply {
                description = "下载进度与完成状态"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            }
        }
    }
}
