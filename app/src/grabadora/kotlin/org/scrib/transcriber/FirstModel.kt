package org.scrib.transcriber

import android.app.ActivityManager
import android.content.Context

// Which model a new user is offered. Parakeet needs over a gigabyte while it runs, so phones with
// little memory keep Scrib's own suggestion.
internal object FirstModel {
    const val PARAKEET = "parakeet-tdt-0.6b-v3-Q4_K_M.gguf"

    // Phones sold with 6 GB report somewhat less than that.
    private const val MIN_MEMORY_BYTES = 5_000_000_000L

    fun parakeetFits(context: Context): Boolean {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
        return info.totalMem >= MIN_MEMORY_BYTES
    }
}
