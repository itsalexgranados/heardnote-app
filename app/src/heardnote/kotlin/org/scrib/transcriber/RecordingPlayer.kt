package org.scrib.transcriber

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

// The clock of the player corrects itself by a few milliseconds, which must not shake the wave.
internal fun steadyPosition(shown: Int, heard: Int): Int = if (heard in shown - 300 until shown) shown else heard

// Main thread only.
internal class RecordingPlayer(context: Context, file: File) : AutoCloseable {

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) pause() }
        .build()
    private var player: MediaPlayer? = null

    var position by mutableStateOf(0)
        private set
    var duration by mutableStateOf(0)
        private set
    var playing by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var speed by mutableStateOf(1f)
        private set

    // Playback stops here instead of at the end, until the next time it starts.
    private var stopAt: Int? = null

    init {
        val media = MediaPlayer()
        player = media
        try {
            media.setAudioAttributes(attributes)
            media.setOnCompletionListener {
                playing = false
                position = duration
                audio?.abandonAudioFocusRequest(focus)
            }
            media.setOnErrorListener { _, _, _ -> fail(); true }
            media.setDataSource(file.path)
            // A local file: preparing only reads its header.
            media.prepare()
            duration = media.duration.coerceAtLeast(0)
        } catch (e: Exception) {
            fail()
        }
    }

    fun toggle() {
        if (playing) pause() else playFrom(if (position >= duration) 0 else position)
    }

    fun playFrom(positionMs: Int, until: Int? = null) {
        val media = player ?: return
        // Seeking to where it already is makes the start stutter.
        if (positionMs != position) seek(positionMs)
        if (audio?.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) return
        stopAt = until
        runCatching {
            // Setting them starts the player too, already in the right mode.
            media.playbackParams = params()
            media.start()
        }.onSuccess { playing = true }.onFailure { fail() }
    }

    fun changeSpeed(value: Float) {
        speed = value
        // Setting it on a paused player would start it.
        if (playing) runCatching { player?.let { it.playbackParams = params() } }
    }

    // Android hands long recordings over to a chip whose clock is only set right after some seconds,
    // and then the position jumps back. It does not do so when the pitch is not exactly 1, and this
    // one is close enough for the sound to stay untouched.
    private fun params() = PlaybackParams().setSpeed(speed).setPitch(1.00005f)

    fun seek(positionMs: Int) {
        val target = positionMs.coerceIn(0, duration)
        position = target
        runCatching { player?.seekTo(target.toLong(), MediaPlayer.SEEK_CLOSEST) }.onFailure { fail() }
    }

    fun pause() {
        if (!playing) return
        playing = false
        runCatching { player?.pause() }.onFailure { fail() }
        audio?.abandonAudioFocusRequest(focus)
    }

    fun tick() {
        if (!playing) return
        runCatching { player?.currentPosition }.getOrNull()?.let { position = steadyPosition(position, it) }
        stopAt?.let {
            if (position >= it) {
                pause()
                seek(it)
            }
        }
    }

    private fun fail() {
        failed = true
        close()
    }

    override fun close() {
        playing = false
        player?.let { runCatching { it.release() } }
        player = null
        audio?.abandonAudioFocusRequest(focus)
    }
}
