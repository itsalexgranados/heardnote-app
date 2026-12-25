package org.scrib.transcriber

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.util.UUID

// An edit is the list of stretches of the original that are kept, in order. The original is never
// touched, so undoing is going back to the previous list.

// What is left after keeping only from..to of the edited audio, or everything but that.
internal fun editSpans(kept: List<AudioRange>, from: Long, to: Long, remove: Boolean): List<AudioRange> {
    val result = ArrayList<AudioRange>()
    var at = 0L
    for (span in kept) {
        val length = span.endMs - span.startMs
        val start = (from - at).coerceIn(0L, length)
        val end = (to - at).coerceIn(0L, length)
        fun add(a: Long, b: Long) {
            if (b > a) result += AudioRange(span.startMs + a, span.startMs + b)
        }
        if (remove) {
            add(0L, start)
            add(end, length)
        } else {
            add(start, end)
        }
        at += length
    }
    return result
}

// Exact is false when a sentence without word timings was cut, and its text may not match the audio.
internal class EditedText(val segments: List<TranscriptSegment>, val exact: Boolean)

internal fun editText(segments: List<TranscriptSegment>, kept: List<AudioRange>): EditedText {
    val last = kept.lastOrNull()?.endMs ?: return EditedText(emptyList(), true)
    var exact = true
    fun covered(from: Long, to: Long): Long =
        kept.sumOf { (minOf(to, it.endMs) - maxOf(from, it.startMs)).coerceAtLeast(0L) }
    fun moved(ms: Long): Long = kept.sumOf { (minOf(ms, it.endMs) - it.startMs).coerceAtLeast(0L) }
    fun isKept(ms: Long) = kept.any { ms >= it.startMs && ms < it.endMs }
    fun move(word: TranscriptWord) = word.copy(startMs = moved(word.startMs), endMs = moved(word.endMs))
    val result = segments.mapNotNull { segment ->
        val from = segment.startMs.coerceAtLeast(0L)
        val to = segment.endMs.coerceAtLeast(from + 1L)
        val left = covered(from, to)
        val shifted = segment.copy(startMs = moved(from), endMs = moved(to), words = segment.words.map(::move))
        when {
            left == 0L -> null
            left == to - from -> shifted
            segment.words.isNotEmpty() -> {
                val words = segment.words.filter { isKept((it.startMs + it.endMs) / 2) }
                when (words.size) {
                    0 -> null
                    segment.words.size -> shifted
                    else -> shifted.copy(text = joinWords(words), words = words.map(::move))
                }
            }
            // Models can round the end of the last sentence past the end of the audio.
            to > last && to - last < ROUNDING_MS && left == last - from -> shifted
            else -> {
                exact = false
                if (left * 2 >= to - from) shifted else null
            }
        }
    }
    return EditedText(result, exact)
}

// A segment opens with a space, because the plain text is the segments one after another.
private fun joinWords(words: List<TranscriptWord>): String =
    " " + words.joinToString(" ") { it.text.trim() }.trim()

private const val ROUNDING_MS = 500L

internal object AudioEdit {
    private const val PLAIN_DIR = "plain-audio"
    private const val EDIT_DIR = "edited-audio"
    private const val COPY_BYTES = 64 * 1024

    // The audio as one of our own recordings: itself, or a decoded copy of a compressed
    // file.
    fun plain(context: Context, audio: File, cancellation: CancellationToken): File {
        if (WavSpool.isPlain(audio)) return audio
        val folder = File(context.cacheDir, PLAIN_DIR).apply { mkdirs() }
        val version = "${audio.path}|${audio.length()}|${audio.lastModified()}"
        val target = File(folder, UUID.nameUUIDFromBytes(version.toByteArray()).toString() + ".wav")
        if (target.isFile) return target
        folder.listFiles()?.forEach { it.delete() }
        // A name of its own, so that a cancelled attempt can't write over the one that follows it.
        val spool = WavSpool(File(folder, UUID.randomUUID().toString() + ".wav" + WavSpool.PART_SUFFIX))
        try {
            ParcelFileDescriptor.open(audio, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                AudioDecoder.decodeToPcm16kMono(pfd, cancellation, context.cacheDir).use { decoded ->
                    val samples = decoded.samples.duplicate().order(ByteOrder.nativeOrder())
                    samples.position(0)
                    val floats = samples.asFloatBuffer()
                    val bytes = ByteArray(COPY_BYTES)
                    var at = 0
                    while (at < decoded.sampleCount) {
                        val count = minOf(COPY_BYTES / 2, decoded.sampleCount - at)
                        for (i in 0 until count) {
                            val sample = (floats.get(at + i) * 32767f).coerceIn(-32768f, 32767f).toInt()
                            bytes[i * 2] = sample.toByte()
                            bytes[i * 2 + 1] = (sample shr 8).toByte()
                        }
                        spool.write(bytes, count * 2)
                        at += count
                    }
                }
            }
            val file = spool.finish()
            return if (file.renameTo(target)) target else file
        } catch (e: Throwable) {
            spool.discard()
            throw e
        }
    }

    // Nobody needs the copy once the editor is closed.
    fun clearPlain(context: Context) {
        File(context.cacheDir, PLAIN_DIR).listFiles()?.forEach { it.delete() }
    }

    fun render(source: File, part: File, kept: List<AudioRange>): File {
        val spool = WavSpool(part)
        try {
            RandomAccessFile(source, "r").use { input ->
                val buffer = ByteArray(COPY_BYTES)
                for (span in kept) {
                    input.seek(WavSpool.offsetOf(span.startMs))
                    var left = WavSpool.offsetOf(span.endMs) - WavSpool.offsetOf(span.startMs)
                    while (left > 0) {
                        val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                        if (count <= 0) break
                        spool.write(buffer, count)
                        left -= count
                    }
                }
            }
            return spool.finish()
        } catch (e: Throwable) {
            spool.discard()
            throw e
        }
    }

    // A version to listen to while editing.
    fun preview(context: Context, source: File, kept: List<AudioRange>): File {
        val folder = File(context.cacheDir, EDIT_DIR).apply { mkdirs() }
        return render(source, File(folder, UUID.randomUUID().toString() + ".wav" + WavSpool.PART_SUFFIX), kept)
    }

    fun clearPreviews(context: Context, except: File? = null) {
        File(context.cacheDir, EDIT_DIR).listFiles()?.forEach { if (it != except) it.delete() }
    }

    class Saved(val id: String, val exact: Boolean)

    // Saves the edit as another recording; the one it comes from is never touched.
    fun save(context: Context, entry: TranscriptHistory.Entry, source: File, kept: List<AudioRange>): Saved? {
        val now = System.currentTimeMillis()
        val title = context.getString(
            R.string.heardnote_edited_title,
            entry.title ?: entry.fileName.removeSuffix("." + entry.audio.orEmpty().substringAfterLast('.'))
        )
        val audio = RecordingLibrary.keepRecording(
            context, render(source, RecordingLibrary.newPart(context), kept), null, title, now, !entry.isRecording
        )
        val text = editText(entry.segments, kept)
        // A text with no timings can't follow the cut; it is kept as it was.
        val timed = entry.segments.isNotEmpty()
        val saved = entry.copy(
            id = UUID.randomUUID().toString(),
            savedAtMs = now,
            title = title,
            favorite = false,
            audio = audio,
            segments = text.segments,
            text = if (timed) text.segments.paragraphs() else entry.text
        )
        if (!TranscriptHistory.write(context, saved)) {
            RecordingLibrary.delete(context, audio)
            return null
        }
        TranscriptionRun.historyChanged()
        return Saved(saved.id, text.exact && (timed || entry.text.isBlank()))
    }
}
