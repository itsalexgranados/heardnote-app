package org.scrib.transcriber

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

// A speech model takes up to a gigabyte of memory. It stays for a while in case there is more to
// transcribe, and leaves soon once the app is out of sight: Android stops apps in the background,
// and a longer wait might never end.
internal object IdleModel {
    private const val VISIBLE_SECONDS = 60L
    private const val HIDDEN_SECONDS = 5L

    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "heardnote-idle").apply { isDaemon = true }
    }
    private var visible = false
    private var pending: ScheduledFuture<*>? = null

    @Synchronized
    fun shown(now: Boolean) {
        visible = now
        idle()
    }

    // Call it whenever a transcription ends. One that starts in the meantime is left alone.
    @Synchronized
    fun idle() {
        pending?.cancel(false)
        pending = worker.schedule({
            if (!TranscriptionRun.running) TranscriptionEngine.releaseAll()
        }, if (visible) VISIBLE_SECONDS else HIDDEN_SECONDS, TimeUnit.SECONDS)
    }
}
