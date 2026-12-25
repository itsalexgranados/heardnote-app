package org.scrib.transcriber

import android.content.Context
import android.os.ParcelFileDescriptor
import org.opentranscribe.api.ITranscriptionCallback
import org.opentranscribe.api.StreamRequest
import org.opentranscribe.api.TranscriptionError

interface TranscriptionEngine {

    // With a range, an engine that honors it decodes only [startMs, endMs) and returns segment
    // timestamps in ORIGINAL file time; an engine that ignores the range returns whole-file audio
    // and the run layer filters its output — which stays correct, only slower.
    fun transcribeToSegments(
        audio: ParcelFileDescriptor,
        languageHint: String?,
        cancellation: CancellationToken,
        onProgress: (Int) -> Unit = {},
        onPartial: (String) -> Unit,
        onAudioReady: () -> Unit = {},
        range: AudioRange? = null
    ): List<TranscriptSegment>

    // The caller starts the returned stream and feeds it PCM as it is captured.
    fun openRecordingStream(request: StreamRequest?, callback: ITranscriptionCallback): AudioStream

    // Hands the model's native memory back until the next request needs it. Blocks while a
    // transcription is running, so it does not belong on the main thread.
    fun releaseModel()

    companion object {

        fun releaseAll() {
            runCatching { LocalModelsPlugins.plugin?.releaseModels() }
        }

        fun get(context: Context): TranscriptionEngine =
            LocalModelsPlugins.plugin?.engine(context.applicationContext)
                ?: throw ModelNotAvailableException("No engine is set up")
    }
}

class CancelledException : RuntimeException()

class ModelNotAvailableException(message: String? = null) : RuntimeException(message)

class DecodeException(message: String) : RuntimeException(message)

// Decoding ended before the source did: codec failure, converter failure, a stall. Carries how
// much audio made it through and what the container promised, so the run can say where it
// stopped instead of presenting a silent cutoff as a complete transcription.
class DecodeStoppedException(val decodedMs: Long, val totalMs: Long, cause: Throwable?) : RuntimeException(decodeStoppedMessage(decodedMs, totalMs), cause)

private fun decodeStoppedMessage(decodedMs: Long, totalMs: Long): String {
    val decoded = elapsedOf(decodedMs)
    return if (totalMs > 0L) {
        "Audio decoding stopped at $decoded of ${elapsedOf(totalMs)}"
    } else {
        "Audio decoding stopped at $decoded"
    }
}

fun elapsedOf(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

fun transcriptionError(type: Byte, message: String? = null): TranscriptionError {
    val error = TranscriptionError()
    error.type = type
    error.message = message
    return error
}
