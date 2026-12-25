package org.scrib.transcriber

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// The stretches of a recording where something can be heard. What counts as silence depends on how
// quiet the recording gets, within limits: a steady loud sound is not silence.
internal fun soundSpans(levels: FloatArray, levelMs: Long = WavSpool.LEVEL_MS): List<AudioRange> {
    if (levels.isEmpty()) return emptyList()
    val quiet = levels.sortedArray()[levels.size / 5]
    val threshold = (quiet * 3f).coerceIn(0.012f, 0.05f)
    val spans = ArrayList<AudioRange>()
    var at = 0
    while (at < levels.size) {
        if (levels[at] < threshold) {
            at++
            continue
        }
        val from = at
        while (at < levels.size && levels[at] >= threshold) at++
        spans += AudioRange(from * levelMs, at * levelMs)
    }
    // A knock or a click on its own is not worth a mark, nor is a pause too short to be seen.
    val gap = maxOf(800L, levels.size * levelMs / 80)
    val joined = ArrayList<AudioRange>()
    for (span in spans) {
        val last = joined.lastOrNull()
        if (last != null && span.startMs - last.endMs < gap) {
            joined[joined.lastIndex] = AudioRange(last.startMs, span.endMs)
        } else {
            joined += span
        }
    }
    return joined.filter { it.endMs - it.startMs >= 300L }
}

// Listening to a whole recording takes a moment, so it is done once and only for those on screen.
internal object SoundLines {
    private const val DIR = "sound-lines"
    private const val LONGEST_DECODED_MS = 60 * 60_000L
    private val lines = ConcurrentHashMap<String, List<AudioRange>>()
    private val turn = Mutex()

    fun known(audio: String?): List<AudioRange>? = audio?.let(lines::get)

    // Null when the audio can't be listened to.
    suspend fun of(context: Context, audio: String, length: Long, cancellation: CancellationToken): List<AudioRange>? =
        withContext(Dispatchers.IO) {
            turn.withLock {
                known(audio) ?: runCatching { find(context, audio, length, cancellation) }.getOrNull()
                    ?.also { lines[audio] = it }
            }
        }

    private fun find(context: Context, audio: String, length: Long, cancellation: CancellationToken): List<AudioRange>? {
        val file = RecordingLibrary.file(context, audio) ?: return null
        val version = "${file.path}|${file.length()}|${file.lastModified()}"
        val kept = File(
            File(context.cacheDir, DIR).apply { mkdirs() }, UUID.nameUUIDFromBytes(version.toByteArray()).toString()
        )
        if (kept.isFile) runCatching {
            return kept.readLines().filter { it.isNotEmpty() }
                .map { line -> line.split(' ').let { AudioRange(it[0].toLong(), it[1].toLong()) } }
        }
        val levels = when {
            WavSpool.isPlain(file) -> WavSpool.levels(file)
            length > LONGEST_DECODED_MS -> return null
            else -> decodedLevels(context, file, cancellation)
        }
        return soundSpans(levels).also { spans ->
            kept.writeText(spans.joinToString("\n") { "${it.startMs} ${it.endMs}" })
        }
    }

    private fun decodedLevels(context: Context, file: File, cancellation: CancellationToken): FloatArray =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            AudioDecoder.decodeToPcm16kMono(pfd, cancellation, context.cacheDir).use { decoded ->
                val samples = decoded.samples.duplicate().order(ByteOrder.nativeOrder())
                samples.position(0)
                val floats = samples.asFloatBuffer()
                val each = (16 * WavSpool.LEVEL_MS).toInt()
                FloatArray(decoded.sampleCount / each) { bar ->
                    var peak = 0f
                    for (i in bar * each until (bar + 1) * each) peak = maxOf(peak, abs(floats.get(i)))
                    peak
                }
            }
        }
}

// After Google Recorder: where there is sound and where there is silence, along the whole recording.
@Composable
internal fun SoundLine(entry: TranscriptHistory.Entry, length: Long) {
    val audio = entry.audio ?: return
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var spans by remember(audio) { mutableStateOf(SoundLines.known(audio)) }
    val cancellation = remember(audio) { CancellationToken() }
    DisposableEffect(cancellation) { onDispose { cancellation.cancel() } }
    LaunchedEffect(audio, length > 0) {
        if (spans == null && length > 0) {
            spans = SoundLines.of(context, audio, length, cancellation) ?: speechSpans(entry.segments)
        }
    }
    val silence = cs.onSurfaceVariant.copy(alpha = 0.35f)
    Canvas(Modifier.fillMaxWidth().padding(top = 14.dp).height(4.dp).clip(CircleShape)) {
        val gap = 2.dp.toPx()
        var x = 0f
        fun piece(to: Float, sound: Boolean) {
            if (to > x) drawRect(if (sound) cs.primary else silence, Offset(x, 0f), Size(to - x, size.height))
            x = maxOf(x, to + gap)
        }
        if (length > 0) spans?.forEach {
            val from = (size.width * it.startMs / length).coerceIn(0f, size.width)
            val to = (size.width * it.endMs / length).coerceIn(from, size.width)
            if (from - gap > x) piece(from - gap, sound = false)
            // The last fraction of a second is not measured; it goes with what comes before.
            piece(if (size.width - to < gap * 2) size.width else maxOf(to, x + gap), sound = true)
        }
        if (x < size.width) piece(size.width, sound = false)
    }
}
