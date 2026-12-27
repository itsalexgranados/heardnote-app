package org.scrib.transcriber

import android.content.Context
import android.os.PowerManager

// Keeps the phone working with the screen off for as long as there is something to transcribe. The
// time limit is only there in case nobody lets go.
internal class Awake(context: Context) : AutoCloseable {
    private val lock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "heardnote:transcribing")
        .apply { setReferenceCounted(false) }

    fun hold(): Awake = apply { lock.acquire(LONGEST_MS) }

    override fun close() {
        if (lock.isHeld) lock.release()
    }

    private companion object {
        const val LONGEST_MS = 6 * 60 * 60_000L
    }
}
