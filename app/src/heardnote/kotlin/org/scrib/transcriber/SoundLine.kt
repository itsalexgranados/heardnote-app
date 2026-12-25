package org.scrib.transcriber

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal const val SOUND_BARS = 40

// A recording in a few bars, 0..1 and zero where nothing can be heard. What counts as silence depends
// on how quiet the recording gets, within limits: a steady loud sound is not silence.
internal fun soundBars(levels: FloatArray, count: Int = SOUND_BARS): FloatArray {
    if (levels.isEmpty()) return FloatArray(count)
    // The pauses, and not the quieter part of the speech, which would hide somebody who never stops.
    val quiet = levels.sortedArray()[levels.size / 20]
    val threshold = (quiet * 3f).coerceIn(0.005f, 0.03f)
    // The mean and not the peak: over half a minute there is nearly always one loud moment.
    val means = FloatArray(count) { bar ->
        val from = (levels.size.toLong() * bar / count).toInt()
        val to = maxOf(from + 1, (levels.size.toLong() * (bar + 1) / count).toInt())
        var sum = 0f
        for (i in from until to) sum += levels[i]
        sum / (to - from)
    }
    val loudest = means.max()
    return FloatArray(count) { if (means[it] < threshold) 0f else sqrt(means[it] / loudest) }
}

// For audio that can't be listened to, the sentences tell at least where somebody speaks.
internal fun speechBars(segments: List<TranscriptSegment>, length: Long, count: Int = SOUND_BARS): FloatArray {
    val spans = speechSpans(segments)
    return FloatArray(count) { bar ->
        val from = length * bar / count
        val to = length * (bar + 1) / count
        if (spans.any { it.startMs < to && it.endMs > from }) 0.6f else 0f
    }
}

// Listening to a whole recording takes a moment, so it is done once and what was heard is kept.
internal object SoundLines {
    // Named anew when what is kept changes: the first version could hold only the start of an audio.
    private const val DIR = "sound-levels-2"
    private const val FIRST_DIR = "sound-levels"
    private const val LONGEST_DECODED_MS = 60 * 60_000L
    private const val SAMPLED_FROM_MS = 30_000L
    private val lines = ConcurrentHashMap<String, FloatArray>()
    private val turn = Semaphore(2)
    private var tidied = false

    fun known(audio: String?): FloatArray? = audio?.let(lines::get)

    // Null when the audio can't be listened to.
    suspend fun of(context: Context, audio: String, length: Long, cancellation: CancellationToken): FloatArray? =
        withContext(Dispatchers.IO) {
            turn.withPermit {
                known(audio) ?: runCatching {
                    RecordingLibrary.file(context, audio)?.let { file ->
                        val levels = kept(store(context, file)) ?: sampled(context, file, length, cancellation)
                            ?: if (length > LONGEST_DECODED_MS) null else levels(context, file, cancellation)
                        levels?.let { soundBars(it) }
                    }
                }.getOrNull()?.also { lines[audio] = it }
            }
        }

    // Null for the audio that is heard whole: what is short or not compressed takes no time.
    private fun sampled(context: Context, file: File, length: Long, cancellation: CancellationToken): FloatArray? {
        if (length < SAMPLED_FROM_MS || WavSpool.isPlain(file)) return null
        val store = store(context, file).let { File(it.path + "-bars") }
        return kept(store) ?: try {
            SoundSampler.levels(file, length, cancellation).also { levels -> runCatching { store.writeBytes(packLevels(levels)) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    fun levels(context: Context, file: File, cancellation: CancellationToken): FloatArray {
        kept(store(context, file))?.let { return it }
        val levels = if (WavSpool.isPlain(file)) WavSpool.levels(file) else decodedLevels(context, file, cancellation)
        remember(context, file, levels)
        return levels
    }

    // One byte each; the square root leaves more of them for quiet sounds.
    fun remember(context: Context, file: File, levels: FloatArray) {
        runCatching { store(context, file).writeBytes(packLevels(levels)) }
    }

    private fun kept(store: File): FloatArray? =
        runCatching { store.takeIf { it.isFile }?.readBytes()?.let(::unpackLevels) }.getOrNull()

    private fun store(context: Context, file: File): File {
        if (!tidied) {
            tidied = true
            File(context.cacheDir, FIRST_DIR).deleteRecursively()
        }
        val version = "${file.path}|${file.length()}|${file.lastModified()}"
        return File(
            File(context.cacheDir, DIR).apply { mkdirs() }, UUID.nameUUIDFromBytes(version.toByteArray()).toString()
        )
    }

    private fun decodedLevels(context: Context, file: File, cancellation: CancellationToken): FloatArray =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            decodeWhole(pfd, cancellation, context.cacheDir).use { decoded ->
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

// The decoder gives back what it had when it is cancelled, which would pass for the whole audio.
internal fun decodeWhole(pfd: ParcelFileDescriptor, cancellation: CancellationToken, scratchDir: File): DecodedAudio {
    val decoded = AudioDecoder.decodeToPcm16kMono(pfd, cancellation, scratchDir)
    if (!cancellation.isCancelled) return decoded
    decoded.close()
    throw CancellationException("Nobody is waiting for it any more")
}

internal fun packLevels(levels: FloatArray) =
    ByteArray(levels.size) { (sqrt(levels[it].coerceIn(0f, 1f)) * 255f).roundToInt().toByte() }

internal fun unpackLevels(bytes: ByteArray) =
    FloatArray(bytes.size) { ((bytes[it].toInt() and 0xFF) / 255f).let { root -> root * root } }

// The recording at a glance: thick bars, as in the app's icon, and dots where there is silence.
@Composable
internal fun SoundLine(entry: TranscriptHistory.Entry, length: Long, modifier: Modifier = Modifier) {
    val audio = entry.audio ?: return
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var bars by remember(audio) { mutableStateOf(SoundLines.known(audio)) }
    val cancellation = remember(audio) { CancellationToken() }
    DisposableEffect(cancellation) { onDispose { cancellation.cancel() } }
    LaunchedEffect(audio, length > 0) {
        if (bars == null && length > 0) {
            bars = SoundLines.of(context, audio, length, cancellation) ?: speechBars(entry.segments, length)
        }
    }
    Canvas(modifier.fillMaxWidth().height(26.dp)) {
        val pitch = size.width / SOUND_BARS
        val thick = pitch * 0.62f
        // Not known yet, which must not look like silence.
        if (bars == null) {
            drawLine(cs.outlineVariant, Offset(pitch / 2, center.y), Offset(size.width - pitch / 2, center.y), 1.dp.toPx())
            return@Canvas
        }
        for (i in 0 until SOUND_BARS) {
            val level = bars?.getOrNull(i) ?: 0f
            val x = pitch * (i + 0.5f)
            val half = (size.height - thick) / 2 * level
            drawLine(
                if (level > 0f) cs.primary else cs.outlineVariant,
                Offset(x, center.y - half), Offset(x, center.y + half), if (level > 0f) thick else thick * 0.6f, StrokeCap.Round
            )
        }
    }
}
