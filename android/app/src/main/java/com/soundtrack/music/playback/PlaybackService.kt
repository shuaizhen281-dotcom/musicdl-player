package com.soundtrack.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.soundtrack.music.MainActivity
import com.soundtrack.music.R
import com.soundtrack.music.SoundtrackApp

/**
 * Hosts the MediaSession. Media3 posts and updates the media notification and moves the service
 * in/out of the foreground when playback starts/stops, as long as a MediaController is connected
 * (see PlaybackEngine.ensureController).
 *
 * The play queue lives in [PlaybackEngine], while ExoPlayer's own playlist only ever holds the
 * current item. ExoPlayer therefore never advertises "seek to next/previous", so the notification
 * builds its own previous / play-pause / next buttons: previous & next are custom session commands
 * routed to the engine, and headset / Bluetooth skip keys are intercepted the same way.
 */
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val engine = (application as SoundtrackApp).playback

        setMediaNotificationProvider(SoundtrackNotificationProvider(this))

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Lets the notification / lock-screen artwork load from http(s) covers as well.
        val bitmapLoader = DataSourceBitmapLoader(this)
        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(CMD_PREVIOUS)
                    .add(CMD_NEXT)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    ACTION_PREVIOUS -> engine.previous()
                    ACTION_NEXT -> engine.next()
                    else -> return super.onCustomCommand(session, controller, customCommand, args)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onPlayerCommandRequest(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                playerCommand: Int,
            ): Int {
                // Headset / Bluetooth / system controls send player commands; map them onto the engine queue.
                when (playerCommand) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    -> {
                        engine.next()
                        return SessionResult.RESULT_SUCCESS
                    }
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    -> {
                        engine.previous()
                        return SessionResult.RESULT_SUCCESS
                    }
                }
                return super.onPlayerCommandRequest(session, controller, playerCommand)
            }
        }

        mediaSession = MediaSession.Builder(this, engine.player)
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(bitmapLoader)
            .setCallback(callback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = (application as SoundtrackApp).playback.player
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    /** Always offers previous, play/pause and next, independent of ExoPlayer's single-item playlist. */
    private class SoundtrackNotificationProvider(context: Context) : DefaultMediaNotificationProvider(context) {
        override fun getMediaButtons(
            session: MediaSession,
            availablePlayerCommands: Player.Commands,
            customLayout: ImmutableList<CommandButton>,
            showPauseButton: Boolean,
        ): ImmutableList<CommandButton> {
            return ImmutableList.of(
                CommandButton.Builder(CommandButton.ICON_PREVIOUS)
                    .setSessionCommand(CMD_PREVIOUS)
                    .setDisplayName("上一首")
                    .setSlots(CommandButton.SLOT_BACK)
                    .setExtras(compactIndex(0))
                    .build(),
                CommandButton.Builder(if (showPauseButton) CommandButton.ICON_PAUSE else CommandButton.ICON_PLAY)
                    .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
                    .setDisplayName(if (showPauseButton) "暂停" else "播放")
                    .setSlots(CommandButton.SLOT_CENTRAL)
                    .setExtras(compactIndex(1))
                    .build(),
                CommandButton.Builder(CommandButton.ICON_NEXT)
                    .setSessionCommand(CMD_NEXT)
                    .setDisplayName("下一首")
                    .setSlots(CommandButton.SLOT_FORWARD)
                    .setExtras(compactIndex(2))
                    .build(),
            )
        }

        private fun compactIndex(index: Int): Bundle = Bundle().apply {
            putInt(COMMAND_KEY_COMPACT_VIEW_INDEX, index)
        }
    }

    companion object {
        const val ACTION_PREVIOUS = "com.soundtrack.music.action.PREVIOUS"
        const val ACTION_NEXT = "com.soundtrack.music.action.NEXT"
        val CMD_PREVIOUS = SessionCommand(ACTION_PREVIOUS, Bundle.EMPTY)
        val CMD_NEXT = SessionCommand(ACTION_NEXT, Bundle.EMPTY)
    }
}
