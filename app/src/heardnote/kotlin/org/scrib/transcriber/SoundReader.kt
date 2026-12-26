package org.scrib.transcriber

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.CancellationException

// How loud a recording is, level by level, while it is still being listened to: a level is negative
// until it is known. The rough levels, a few for the whole recording, stand in for those.
internal class HeardWave(val levels: FloatArray, private val rough: FloatArray? = null) {
    // Grows as levels arrive, so that whoever draws them knows.
    var heard by mutableIntStateOf(0)

    fun guess(level: Int): Float {
        if (rough == null || rough.isEmpty()) return 0f
        val at = ((level + 0.5f) / levels.size * rough.size - 0.5f).coerceIn(0f, rough.size - 1f)
        val before = at.toInt()
        val after = minOf(before + 1, rough.size - 1)
        return rough[before] + (rough[after] - rough[before]) * (at - before)
    }
}

// Hands out blocks of a few seconds, always the one that is wanted first.
internal class BlockOrder(levels: Int) {
    private val taken = BooleanArray((levels + SIZE - 1) / SIZE)

    // The first block nobody has taken from here on, then the ones before. Negative when none is left.
    @Synchronized
    fun take(level: Int): Int {
        if (taken.isEmpty()) return -1
        val here = (level / SIZE).coerceIn(0, taken.size - 1)
        val block = (here until taken.size).firstOrNull { !taken[it] } ?: taken.indexOfFirst { !it }
        if (block >= 0) taken[block] = true
        return block
    }

    @Synchronized
    fun giveBack(block: Int) {
        taken[block] = false
    }

    // The audio can be a little shorter than it says.
    @Synchronized
    fun endedAt(block: Int) = taken.fill(true, block, taken.size)

    @Synchronized
    fun allTaken() = taken.all { it }

    companion object {
        const val SIZE = 100
    }
}

// Turns samples into levels, from the moment it is told and only inside its block.
internal class LevelMeter(private val levels: FloatArray) {
    private var startUs = 0L
    private var frames = 0L
    private var rate = 1
    private var block = 0 until levels.size

    val timeUs: Long get() = startUs + frames * 1_000_000 / rate

    fun only(levels: IntRange) {
        block = levels
    }

    fun startAt(us: Long) {
        startUs = us
        frames = 0
    }

    fun add(samples: FloatArray, count: Int, channels: Int, rate: Int) {
        this.rate = rate
        val total = count / channels
        var frame = 0
        while (frame < total) {
            val level = timeUs / LEVEL_US
            val end = (((level + 1) * LEVEL_US - startUs) * rate + 999_999) / 1_000_000 - frames
            val until = minOf(total.toLong(), frame + end.coerceAtLeast(1)).toInt()
            var peak = 0f
            for (i in frame * channels until until * channels) peak = maxOf(peak, abs(samples[i]))
            if (level < levels.size && level.toInt() in block) levels[level.toInt()] = maxOf(levels[level.toInt()], peak)
            frames += until - frame
            frame = until
        }
    }

    private companion object {
        const val LEVEL_US = WavSpool.LEVEL_MS * 1000
    }
}

internal object SoundReader {
    private const val WAIT_US = 5_000L
    private const val PATIENCE_NS = 20_000_000_000L
    private const val SHOW_EVERY_MS = 80L
    private const val MOST_READERS = 4

    fun <T> withDecoder(file: File, listen: (MediaExtractor, MediaCodec) -> T): T {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { extractor.setDataSource(it.fileDescriptor) }
            val track = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()
            return listen(extractor, codec)
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extractor.release()
        }
    }

    // Fills in the wave. The position, in milliseconds, is where it is needed first, and may change.
    // A decoder spends most of its time waiting for its turn, so several work side by side.
    fun read(file: File, wave: HeardWave, cancellation: CancellationToken, position: () -> Int) {
        val order = BlockOrder(wave.levels.size)
        val failure = AtomicReference<Throwable>()
        val readers = List((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, MOST_READERS)) {
            thread(name = "heardnote-wave") {
                runCatching { readBlocks(file, wave.levels, order, cancellation, position) }
                    .onFailure { failure.compareAndSet(null, it) }
            }
        }
        for (reader in readers) while (reader.isAlive) {
            reader.join(SHOW_EVERY_MS)
            wave.heard++
        }
        if (cancellation.isCancelled) throw CancellationException("Nobody is waiting for it any more")
        if (!order.allTaken()) throw failure.get() ?: IllegalStateException("Part of the audio was not read")
        for (i in wave.levels.indices) if (wave.levels[i] < 0f) wave.levels[i] = 0f
        wave.heard++
    }

    private fun readBlocks(
        file: File, levels: FloatArray, order: BlockOrder, cancellation: CancellationToken, position: () -> Int
    ) = withDecoder(file) { extractor, codec ->
        val meter = LevelMeter(levels)
        val info = MediaCodec.BufferInfo()
        var format = codec.outputFormat
        var samples = FloatArray(0)
        var ended = false
        var idle = false
        var progress = System.nanoTime()
        val take = {
            order.take((position() / WavSpool.LEVEL_MS).toInt())
                .also { meter.only(it * BlockOrder.SIZE until (it + 1) * BlockOrder.SIZE) }
        }
        fun jump(block: Int) {
            extractor.seekTo(block * BLOCK_US, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            meter.startAt(extractor.sampleTime.coerceAtLeast(0))
            ended = false
        }
        var block = take()
        try {
            if (block >= 0) jump(block)
            while (block >= 0) {
                if (cancellation.isCancelled) throw CancellationException("Nobody is waiting for it any more")
                check(System.nanoTime() - progress < PATIENCE_NS) { "The decoder takes too long" }
                val input = if (ended) -1 else codec.dequeueInputBuffer(0)
                if (input >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                    ended = size < 0
                    if (ended) codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    else codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
                val output = codec.dequeueOutputBuffer(info, if (idle) WAIT_US else 0)
                idle = input < 0 && output == MediaCodec.INFO_TRY_AGAIN_LATER
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = codec.outputFormat
                if (output < 0) continue
                progress = System.nanoTime()
                if (info.size > 0) {
                    val buffer = codec.getOutputBuffer(output)!!
                    buffer.position(info.offset).limit(info.offset + info.size)
                    val bytes = buffer.slice().order(ByteOrder.nativeOrder())
                    val count: Int
                    if (isFloat(format)) {
                        count = info.size / 4
                        if (samples.size < count) samples = FloatArray(count)
                        bytes.asFloatBuffer().get(samples, 0, count)
                    } else {
                        count = info.size / 2
                        if (samples.size < count) samples = FloatArray(count)
                        val shorts = bytes.asShortBuffer()
                        for (i in 0 until count) samples[i] = shorts.get(i) / 32768f
                    }
                    meter.add(samples, count, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT), format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
                }
                codec.releaseOutputBuffer(output, false)
                val over = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                if (!over && meter.timeUs < (block + 1) * BLOCK_US) continue
                if (over) order.endedAt(block)
                val done = block
                block = take()
                if (block >= 0 && (over || block != done + 1)) {
                    codec.flush()
                    jump(block)
                }
            }
        } catch (e: Throwable) {
            if (block >= 0) order.giveBack(block)
            throw e
        }
    }

    fun isFloat(format: MediaFormat) = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
        format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT

    private const val BLOCK_US = BlockOrder.SIZE * WavSpool.LEVEL_MS * 1000
}
