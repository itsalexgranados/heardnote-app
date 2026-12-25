package org.scrib.transcriber

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID

// The audio behind the history: every recording and a copy of every imported audio file. The
// history entry owns its file, and TranscriptHistory deletes both together.
object RecordingLibrary {

    private const val LOG_TAG = "RecordingLibrary"
    private const val DIR = "recordings"

    // Shorter than this there is nothing worth recovering.
    private const val MIN_RECOVERED_MS = 500L

    fun newPart(context: Context): File =
        File(dir(context), UUID.randomUUID().toString() + ".wav" + WavSpool.PART_SUFFIX)

    fun file(context: Context, name: String?): File? =
        name?.let { File(dir(context), it) }?.takeIf { it.isFile }

    fun delete(context: Context, name: String?) {
        file(context, name)?.delete()
    }

    // The permission to read a shared file ends with the visit, so playing it later needs a copy.
    // Videos stay out: they are large and only their sound matters here.
    fun import(context: Context, uri: Uri): String? {
        var target: File? = null
        return try {
            val type = context.contentResolver.getType(uri) ?: return null
            if (!type.startsWith("audio/") && type != "application/ogg") return null
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "audio"
            val input = context.contentResolver.openInputStream(uri) ?: return null
            val copy = File(dir(context), "${UUID.randomUUID()}.$extension")
            target = copy
            input.use { source -> copy.outputStream().use { source.copyTo(it) } }
            copy.name
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Couldn't keep the imported audio", e)
            target?.delete()
            null
        }
    }

    // Only call this while nothing is being recorded.
    fun recover(context: Context) {
        val left = dir(context).listFiles { file -> file.name.endsWith(WavSpool.PART_SUFFIX) }
        left?.forEach { part ->
            try {
                if (WavSpool.durationMs(part) < MIN_RECOVERED_MS) {
                    part.delete()
                } else {
                    val recordedAt = part.lastModified()
                    val audio = WavSpool.repair(part)
                    TranscriptHistory.saveRecording(
                        context, context.getString(R.string.grabadora_recovered), audio.name, recordedAt
                    )
                }
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Couldn't recover ${part.name}", e)
            }
        }
    }

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }
}
