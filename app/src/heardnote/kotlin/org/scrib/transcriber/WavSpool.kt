package org.scrib.transcriber

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

// Anything that takes 16-bit PCM from the microphone.
fun interface MicrophoneSink {
    fun write(pcm: ByteArray, length: Int)
}

// The recording itself: 16 kHz mono PCM written to disk as it is captured. The transcription reads
// from here instead of from the microphone, so a slow or failing model can never cost any audio.
// The file keeps the .part suffix until it is finished; one left behind belongs to a process that
// died while recording, and RecordingLibrary.recover turns it into a normal recording.
class WavSpool(private val part: File) : MicrophoneSink {

    private val lock = Object()
    private val out = RandomAccessFile(part, "rw")

    // Guarded by lock.
    private var written = 0L
    private var finished = false

    init {
        out.setLength(0)
        out.write(header(0))
    }

    // What has been recorded so far, without the pauses.
    val recordedMs: Long get() = synchronized(lock) { written } * 1000L / BYTES_PER_SECOND

    override fun write(pcm: ByteArray, length: Int) {
        synchronized(lock) {
            if (finished) return
            out.write(pcm, 0, length)
            written += length
            lock.notifyAll()
        }
    }

    // Closes the recording and gives it its final name. Safe to call more than once.
    fun finish(): File {
        val target = finalFile(part)
        synchronized(lock) {
            if (finished) return target
            finished = true
            lock.notifyAll()
            try {
                out.seek(0)
                out.write(header(written))
            } finally {
                out.close()
            }
        }
        if (!part.renameTo(target)) throw IOException("Couldn't name the recording $target")
        return target
    }

    fun discard() {
        synchronized(lock) {
            finished = true
            lock.notifyAll()
            runCatching { out.close() }
        }
        part.delete()
        finalFile(part).delete()
    }

    // Open it before the recording ends, because finishing renames the file.
    fun reader() = Reader(RandomAccessFile(part, "r"))

    inner class Reader(private val input: RandomAccessFile) : AutoCloseable {
        private var position = 0L

        // Waits for audio that has not been captured yet; -1 once the recording is finished and
        // everything in it has been read.
        fun read(buffer: ByteArray): Int {
            val available = synchronized(lock) {
                while (position >= written && !finished) lock.wait()
                written - position
            }
            if (available <= 0L) return -1
            input.seek(HEADER_BYTES + position)
            val count = input.read(buffer, 0, minOf(available, buffer.size.toLong()).toInt())
            if (count > 0) position += count
            return count
        }

        override fun close() = input.close()
    }

    companion object {
        const val HEADER_BYTES = 44L
        const val PART_SUFFIX = ".part"
        const val LEVEL_MS = 100L
        private const val SAMPLE_RATE = 16_000
        private const val BYTES_PER_SECOND = SAMPLE_RATE * 2L

        fun finalFile(part: File) = File(part.path.removeSuffix(PART_SUFFIX))

        fun durationMs(file: File): Long =
            (file.length() - HEADER_BYTES).coerceAtLeast(0L) * 1000L / BYTES_PER_SECOND

        // Rebuilds the sizes in the header from what actually reached the disk.
        fun repair(part: File): File {
            RandomAccessFile(part, "rw").use {
                val data = (it.length() - HEADER_BYTES).coerceAtLeast(0L) / 2L * 2L
                it.setLength(HEADER_BYTES + data)
                it.seek(0)
                it.write(header(data))
            }
            val target = finalFile(part)
            if (part != target && !part.renameTo(target)) throw IOException("Couldn't name the recording $target")
            return target
        }

        // Where a moment of the recording is in its file, always at the start of a sample.
        fun offsetOf(ms: Long): Long = HEADER_BYTES + ms * BYTES_PER_SECOND / 1000L / 2L * 2L

        // Whether a file is laid out like our own recordings. An imported WAV can be anything else.
        fun isPlain(file: File): Boolean {
            if (file.extension != "wav" || file.length() < HEADER_BYTES) return false
            val start = ByteArray(HEADER_BYTES.toInt())
            RandomAccessFile(file, "r").use { it.readFully(start) }
            val fields = ByteBuffer.wrap(start).order(ByteOrder.LITTLE_ENDIAN)
            return fields.getShort(20).toInt() == 1 && fields.getShort(22).toInt() == 1 &&
                fields.getInt(24) == SAMPLE_RATE && fields.getShort(34).toInt() == 16 &&
                String(start, 36, 4, Charsets.US_ASCII) == "data" &&
                (fields.getInt(40).toLong() and 0xFFFFFFFFL) == file.length() - HEADER_BYTES
        }

        // One level, 0..1, for every LEVEL_MS of a plain recording.
        fun levels(file: File): FloatArray {
            val bytes = ByteArray((BYTES_PER_SECOND * LEVEL_MS / 1000L).toInt())
            val levels = FloatArray(((file.length() - HEADER_BYTES).coerceAtLeast(0L) / bytes.size).toInt())
            file.inputStream().buffered(1 shl 16).use { raw ->
                val input = java.io.DataInputStream(raw)
                input.readFully(ByteArray(HEADER_BYTES.toInt()))
                for (bar in levels.indices) {
                    input.readFully(bytes)
                    var peak = 0
                    for (i in 0 until bytes.size - 1 step 2) {
                        val sample = (bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8)
                        peak = maxOf(peak, abs(sample.toShort().toInt()))
                    }
                    levels[bar] = (peak / 32767f).coerceAtMost(1f)
                }
            }
            return levels
        }

        private fun header(dataBytes: Long): ByteArray =
            ByteBuffer.allocate(HEADER_BYTES.toInt()).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray(Charsets.US_ASCII))
                .putInt((dataBytes + HEADER_BYTES - 8L).toInt())
                .put("WAVEfmt ".toByteArray(Charsets.US_ASCII))
                .putInt(16)
                .putShort(1)
                .putShort(1)
                .putInt(SAMPLE_RATE)
                .putInt(BYTES_PER_SECOND.toInt())
                .putShort(2)
                .putShort(16)
                .put("data".toByteArray(Charsets.US_ASCII))
                .putInt(dataBytes.toInt())
                .array()
    }
}
