package org.scrib.transcriber

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

// Keeps a recording playing with the screen off or another app open, with its controls on the lock
// screen. The player itself belongs to the screen of the recording. Main thread only.
class PlaybackService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { end() }
    private lateinit var session: MediaSession

    // Unplugged headphones must not leave the recording playing out loud.
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            current?.pause()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.heardnote_playing), NotificationManager.IMPORTANCE_LOW)
        )
        session = MediaSession(this, "heardnote").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { current?.let { if (!it.playing) it.toggle() } }
                override fun onPause() { current?.pause() }
                override fun onStop() { current?.pause(); end() }
                override fun onSeekTo(pos: Long) { current?.seek(pos.toInt()) }
            }, main)
            isActive = true
        }
        // Only the system sends it, and it does so to receivers that are not exported too.
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugged, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(unplugged, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PLAY -> current?.let { if (!it.playing) it.toggle() }
            PAUSE -> current?.pause()
        }
        // Android demands a notification of whoever was started, even with nothing left to play.
        show(current)
        if (current == null) end()
        return START_NOT_STICKY
    }

    private fun show(player: RecordingPlayer?) {
        val playing = player?.playing == true
        // The name of the recording stays off the lock screen.
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, getString(R.string.app_name))
                .putLong(MediaMetadata.METADATA_KEY_DURATION, player?.duration?.toLong() ?: 0L)
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP
                )
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    player?.position?.toLong() ?: 0L, player?.speed ?: 1f
                )
                .build()
        )
        val notification = notification(playing)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(ID, notification)
        }
        // While it is paused it can go on from the lock screen, but not forever.
        main.removeCallbacks(giveUp)
        if (!playing) main.postDelayed(giveUp, PAUSED_MS)
    }

    private fun notification(playing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, ID, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val toggle = PendingIntent.getService(
            this, ID, Intent(this, PlaybackService::class.java).setAction(if (playing) PAUSE else PLAY),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_heardnote_play)
            .setContentTitle(getString(R.string.app_name))
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, if (playing) R.drawable.ic_heardnote_pause else R.drawable.ic_heardnote_play),
                    getString(if (playing) R.string.heardnote_pause else R.string.heardnote_play), toggle
                ).build()
            )
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0))
            .build()
    }

    private fun end() {
        if (instance === this) instance = null
        main.removeCallbacks(giveUp)
        session.isActive = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        current?.pause()
        end()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        main.removeCallbacks(giveUp)
        unregisterReceiver(unplugged)
        session.release()
        super.onDestroy()
    }

    internal companion object {
        private const val ID = 5
        private const val CHANNEL = "playback"
        private const val PAUSED_MS = 10 * 60_000L
        private const val PLAY = "org.scrib.transcriber.PLAY_RECORDING"
        private const val PAUSE = "org.scrib.transcriber.PAUSE_PLAYBACK"
        private var instance: PlaybackService? = null

        // The one that is playing or was the last to play.
        private var current: RecordingPlayer? = null

        fun changed(context: Context, player: RecordingPlayer) {
            if (player.playing) {
                current = player
                val running = instance
                if (running != null) running.show(player)
                // Without it the recording still plays while the app is open.
                else runCatching { context.startForegroundService(Intent(context, PlaybackService::class.java)) }
            } else if (current === player) {
                if (player.finished) {
                    current = null
                    instance?.end()
                } else instance?.show(player)
            }
        }
    }
}
