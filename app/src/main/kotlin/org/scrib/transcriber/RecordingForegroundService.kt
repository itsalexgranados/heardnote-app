package org.scrib.transcriber

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.opentranscribe.api.ErrorType
import org.opentranscribe.api.ITranscriptionCallback
import org.opentranscribe.api.StreamRequest
import org.opentranscribe.api.TranscriptionError
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Date

// The service owns the take, not the activity. Only the in-app Record button can start it.
class RecordingForegroundService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var take: Take? = null
    private var inForeground = false
    private var reserved = false

    private class Take(val name: String, val model: String?) {
        lateinit var spool: WavSpool
        var encoding: LiveEncoding? = null
        var stream: AudioStream? = null
        var capture: MicrophoneStream? = null
        var stopping = false
        var interrupted = false
        var paused = false
        @Volatile var title: String? = null
        var text = ""
        @Volatile var level = 0f
        val segments = mutableListOf<TranscriptSegment>()

        // The recording ends twice: when its audio is safe in the history and when its text is
        // ready. Either can come first, because a failed transcription does not stop the take.
        @Volatile var entry: TranscriptHistory.Entry? = null
        @Volatile var discarded = false
        @Volatile var transcribed = false
        var outcome: Pair<String, String?>? = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (take == null) begin()
            STOP -> finish()
            PAUSE -> pause(true)
            RESUME -> pause(false)
            else -> if (take == null) shutDown()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.recording), NotificationManager.IMPORTANCE_LOW)
            )
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(ID, notification(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(ID, notification(null))
            }
            inForeground = true
            // While the model is busy with a file there is no text during the take, only audio.
            reserved = TranscriptionRun.reserveLiveRecording()
            val current = Take(
                newName(),
                ModelManager.activeDisplayName(this)
            )
            take = current
            current.spool = WavSpool(RecordingLibrary.newPart(this))
            // Without it the recording is compressed when it is saved.
            current.encoding = runCatching { LiveEncoding(current.spool, RecordingLibrary.newEncoded(this)) }.getOrNull()
            mutableState.value = RecordingUi(0, emptyList(), live = true)
            // Without a model there is still a recording to make; its text can come later.
            if (reserved && !ModelManager.transcribeAfterStop(this)) runCatching { transcribe(current) }
            mutableState.value = mutableState.value?.copy(transcribing = current.stream != null)
            val capture = MicrophoneStream(
                this,
                current.spool,
                onLevel = { level -> current.level = level },
                onFailure = { main.post {
                    if (take === current && !current.stopping) {
                        current.interrupted = true
                        finish()
                    }
                } },
                onClosed = { keep(current) }
            )
            if (!capture.start()) error("The microphone is not available")
            current.capture = capture
            poll(current)
        } catch (e: Exception) {
            abort()
            Toast.makeText(this, R.string.record_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun transcribe(current: Take) {
        val request = StreamRequest().apply {
            sampleRate = MicrophoneStream.SAMPLE_RATE
            channels = 1
            languageHint = ModelManager.language(this@RecordingForegroundService)
        }
        val stream = TranscriptionEngine.get(this).openRecordingStream(request, report(current))
        current.stream = stream
        stream.reportTimestamps = true
        val reader = current.spool.reader()
        stream.start()
        Thread({ reader.use { feed(current, it, stream) } }, "heardnote-feed").start()
    }

    // The day and the time, the way the phone writes them.
    private fun newName(): String {
        val locale = resources.configuration.locales[0]
        val day = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale).format(Date())
        val time = DateFormat.getTimeFormat(this).format(Date()).replace('\u202f', ' ')
        return getString(R.string.record_name, day, time)
    }

    // The model reads the recording at its own pace, however far behind the microphone it falls.
    private fun feed(current: Take, reader: WavSpool.Reader, stream: AudioStream) {
        val buffer = ByteArray(FEED_BYTES)
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            while (true) {
                if (current.transcribed || current.discarded) return
                try {
                    stream.write(buffer, count)
                    break
                } catch (e: IllegalStateException) {
                    // Still busy with what it already has: nothing was taken, so offer it again.
                }
            }
        }
        stream.endOfStream()
    }

    // On the microphone thread, right after the last sample.
    private fun keep(current: Take) {
        if (current.discarded) {
            current.encoding?.discard()
            current.spool.discard()
            return
        }
        val entry = runCatching {
            val audio = RecordingLibrary.keepRecording(this, current.spool.finish(), current.encoding, current.title ?: current.name)
            TranscriptHistory.saveRecording(this, current.name, audio, System.currentTimeMillis(), current.title)
        }.getOrNull()
        current.entry = entry
        TranscriptionRun.historyChanged()
        main.post {
            if (take === current) {
                mutableState.value = mutableState.value?.copy(historyId = entry?.id)
                settleWhenReady(current)
            }
        }
    }

    private fun settleWhenReady(current: Take) {
        val entry = current.entry ?: return
        if (current.stream == null) {
            release()
            TranscriptionRun.startRecording(this, entry)
            shutDown()
            return
        }
        current.outcome?.let { (text, error) -> settle(current, text, error) }
    }

    private fun poll(current: Take) {
        if (take !== current || current.stopping) return
        val previous = mutableState.value ?: return
        val elapsed = current.spool.recordedMs
        mutableState.value = previous.copy(
            elapsedMs = elapsed,
            levels = liveLevels(previous.levels, previous.elapsedMs, elapsed, current.level)
        )
        main.postDelayed({ poll(current) }, 100L)
    }

    private fun pause(paused: Boolean) {
        val current = take ?: return
        if (current.stopping || current.paused == paused) return
        current.paused = paused
        current.capture?.setPaused(paused)
        mutableState.value = mutableState.value?.copy(paused = paused)
        getSystemService(NotificationManager::class.java).notify(ID, notification(current))
    }

    private fun title(title: String) {
        val current = take ?: return
        current.title = title.trim().ifBlank { null }
        mutableState.value = mutableState.value?.copy(title = current.title)
    }

    private fun finish() {
        val current = take ?: return
        if (current.stopping) return
        current.stopping = true
        mutableState.value = mutableState.value?.copy(
            elapsedMs = current.spool.recordedMs,
            finishing = true
        )
        current.capture?.stop()
        getSystemService(NotificationManager::class.java).notify(ID, notification(current))
    }

    private fun report(current: Take) = object : ITranscriptionCallback.Stub() {
        override fun onTranscriptionProgress(text: String?) {
            main.post {
                if (take === current && text != null) {
                    current.text = text
                    mutableState.value = mutableState.value?.copy(text = text)
                }
            }
        }

        override fun onTranscriptionSegment(startMs: Long, endMs: Long, text: String?) {
            main.post {
                if (take === current && !text.isNullOrBlank()) {
                    current.segments.add(TranscriptSegment(startMs, endMs, text))
                }
            }
        }

        override fun onTranscriptionResult(text: String?) {
            main.post {
                if (take === current) {
                    current.transcribed = true
                    current.outcome = text.orEmpty() to
                        if (current.interrupted) getString(R.string.record_failed) else null
                    settleWhenReady(current)
                }
            }
        }

        override fun onTranscriptionError(error: TranscriptionError?) {
            main.post {
                if (take === current) {
                    // Only the text is lost: the take goes on until the user stops it.
                    current.transcribed = true
                    current.outcome = current.text to when (error?.type) {
                        ErrorType.MODEL_NOT_AVAILABLE -> getString(R.string.needs_model)
                        else -> error?.message?.ifBlank { null } ?: getString(R.string.transcribe_failed)
                    }
                    settleWhenReady(current)
                }
            }
        }
    }

    private fun settle(current: Take, text: String, error: String?) {
        current.capture?.stop()
        take = null
        main.removeCallbacksAndMessages(null)
        mutableState.value = null
        TranscriptionRun.publishLiveRecording(
            this,
            TranscribeUi(
                fileName = current.name,
                text = text.ifBlank { if (error == null) getString(R.string.transcribe_no_speech) else "" },
                running = false,
                error = error,
                modelName = current.model,
                segments = current.segments.toList(),
                historyId = current.entry?.id,
                live = true
            ),
            keep = text.isNotBlank()
        )
        releaseReservation()
        shutDown()
    }

    private fun release() {
        take = null
        main.removeCallbacksAndMessages(null)
        mutableState.value = null
        releaseReservation()
    }

    private fun drop(keepAudio: Boolean) {
        val current = take
        if (current != null) {
            current.discarded = !keepAudio
            current.transcribed = true
            // The microphone thread keeps or deletes the file; without one it is done here.
            current.capture?.stop() ?: runCatching {
                current.encoding?.discard()
                current.spool.discard()
            }
            current.stream?.cancel()
        }
        release()
    }

    // Cancelling throws away a take in progress. Once it has been stopped the audio is already a
    // recording, and cancelling only gives up waiting for its text.
    private fun abort() {
        drop(keepAudio = take?.stopping == true)
        shutDown()
    }

    private fun releaseReservation() {
        if (reserved) {
            TranscriptionRun.releaseLiveRecording()
            reserved = false
        }
    }

    private fun shutDown() {
        if (inForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Leaving for another app keeps recording; explicitly dismissing Scrib ends the take.
        finish()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        drop(keepAudio = true)
        instance = null
        super.onDestroy()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    private fun notification(current: Take?): Notification {
        val finishing = current?.stopping == true
        val paused = current?.paused == true
        val open = PendingIntent.getActivity(
            this, ID, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(
                when {
                    finishing -> R.string.notif_transcribing
                    paused -> R.string.heardnote_paused
                    else -> R.string.recording
                }
            ))
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (!finishing) {
            builder.addAction(
                if (paused) action(R.string.heardnote_resume, RESUME) else action(R.string.heardnote_pause, PAUSE)
            )
            builder.addAction(action(R.string.action_save, STOP))
        }
        return builder.build()
    }

    private fun action(label: Int, action: String): Notification.Action = Notification.Action.Builder(
        null, getString(label),
        PendingIntent.getService(
            this, ID, Intent(this, RecordingForegroundService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE
        )
    ).build()

    companion object {
        private const val ID = 2
        private const val CHANNEL = "live_recording"
        private const val FEED_BYTES = 3200
        private const val START = "org.scrib.transcriber.START_RECORDING"
        private const val PAUSE = "org.scrib.transcriber.PAUSE_RECORDING"
        private const val RESUME = "org.scrib.transcriber.RESUME_RECORDING"
        private const val STOP = "org.scrib.transcriber.STOP_RECORDING"
        private val mutableState = MutableStateFlow<RecordingUi?>(null)
        val state: StateFlow<RecordingUi?> = mutableState
        private var instance: RecordingForegroundService? = null

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, RecordingForegroundService::class.java).setAction(START))
            } catch (e: IllegalStateException) {
                Toast.makeText(context, R.string.record_failed, Toast.LENGTH_SHORT).show()
            } catch (e: SecurityException) {
                Toast.makeText(context, R.string.record_failed, Toast.LENGTH_SHORT).show()
            }
        }

        fun stop() { instance?.finish() }
        fun setPaused(paused: Boolean) { instance?.pause(paused) }
        fun rename(title: String) { instance?.title(title) }
        fun cancel() { instance?.abort() }
    }
}
