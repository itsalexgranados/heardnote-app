package org.scrib.transcriber

// What the screen draws of a take in progress. The microphone writes it and the screen looks at it
// when it needs to, so that a take nobody is watching costs nothing but its audio.
class LiveMeter {
    private val levels = FloatArray(LIVE_LEVELS)
    private var counted = 0

    // What has been recorded so far, without the pauses. Written last, once its levels are there.
    @Volatile
    var recordedMs = 0L
        private set

    // One level for each tenth of a second recorded since the last time. Always the same thread.
    fun heard(level: Float, nowMs: Long) {
        val tenths = (nowMs / LIVE_LEVEL_MS).toInt()
        for (slot in maxOf(counted, tenths - LIVE_LEVELS) until tenths) levels[slot % LIVE_LEVELS] = level
        counted = tenths
        recordedMs = nowMs
    }

    // How loud a tenth of a second was; silence for what is not known, or no longer.
    fun level(slot: Int): Float {
        val known = (recordedMs / LIVE_LEVEL_MS).toInt()
        return if (slot < 0 || slot >= known || slot < known - LIVE_LEVELS) 0f else levels[slot % LIVE_LEVELS]
    }
}

internal const val LIVE_LEVEL_MS = 100

// Enough for a tablet on its side.
internal const val LIVE_LEVELS = 128
