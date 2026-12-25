package org.scrib.transcriber

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlinx.coroutines.CancellationException

// How loud a long recording is at a number of moments spread over it. Listening to a few instants
// takes a fraction of a second, and for a line of thick bars it tells as much as the whole.
internal object SoundSampler {
    private const val MOMENTS = SOUND_BARS * 4

    // About a tenth of a second in the usual formats, plus the first ones, which are not trusted.
    private const val PACKETS = 5
    private const val WAIT_US = 2_000L
    private const val USUAL_PACKET_US = 20_000L
    private const val LONGEST_PACKET_US = 120_000L
    private const val PATIENCE_NS = 20_000_000_000L

    fun levels(file: File, lengthMs: Long, cancellation: CancellationToken): FloatArray {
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
            return listen(extractor, codec, lengthMs * 1000, cancellation)
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extractor.release()
        }
    }

    // Some decoders work out their own times and lose count after a jump, so they are told that the
    // moments follow one another without a gap, and it is remembered where each one began.
    private fun listen(extractor: MediaExtractor, codec: MediaCodec, lengthUs: Long, cancellation: CancellationToken): FloatArray {
        val levels = FloatArray(MOMENTS)
        val starts = LongArray(MOMENTS) { Long.MAX_VALUE }
        val heard = IntArray(MOMENTS)
        val info = MediaCodec.BufferInfo()
        val deadline = System.nanoTime() + PATIENCE_NS
        var clock = 0L
        var packetUs = USUAL_PACKET_US
        var feeding = -1
        var packets = PACKETS
        var hearing = 0
        var float = false
        var idle = false
        while (true) {
            if (cancellation.isCancelled) throw CancellationException("Nobody is waiting for it any more")
            check(System.nanoTime() < deadline) { "The decoder takes too long" }
            val input = if (feeding < MOMENTS) codec.dequeueInputBuffer(0) else -1
            if (input >= 0) {
                val buffer = codec.getInputBuffer(input)!!
                var size = if (packets < PACKETS) extractor.readSampleData(buffer, 0) else -1
                // The next moment that has something to hear.
                while (size < 0 && ++feeding < MOMENTS) {
                    extractor.seekTo(lengthUs * feeding / MOMENTS, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    packets = 0
                    size = extractor.readSampleData(buffer, 0)
                    starts[feeding] = clock
                }
                if (size < 0) {
                    codec.queueInputBuffer(input, 0, 0, clock, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                } else {
                    codec.queueInputBuffer(input, 0, size, clock, 0)
                    packets++
                    val at = extractor.sampleTime
                    if (extractor.advance()) (extractor.sampleTime - at).let { if (it in 1..LONGEST_PACKET_US) packetUs = it }
                    clock += packetUs
                }
            }
            val output = codec.dequeueOutputBuffer(info, if (idle) WAIT_US else 0)
            idle = input < 0 && output == MediaCodec.INFO_TRY_AGAIN_LATER
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = codec.outputFormat
                float = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            }
            if (output < 0) continue
            if (info.size > 0) {
                // Half a packet of margin for what the decoder rounds.
                while (hearing + 1 < MOMENTS && info.presentationTimeUs + packetUs / 2 >= starts[hearing + 1]) hearing++
                val peak = peak(codec.getOutputBuffer(output)!!, info, float)
                // A decoder blends the first packet after a jump with what came before the jump.
                levels[hearing] = if (heard[hearing]++ < 2) peak else maxOf(levels[hearing], peak)
            }
            codec.releaseOutputBuffer(output, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return levels
        }
    }

    private fun peak(buffer: ByteBuffer, info: MediaCodec.BufferInfo, float: Boolean): Float {
        buffer.position(info.offset).limit(info.offset + info.size)
        val samples = buffer.slice().order(ByteOrder.nativeOrder())
        var peak = 0f
        if (float) samples.asFloatBuffer().let { while (it.hasRemaining()) peak = maxOf(peak, abs(it.get())) }
        else samples.asShortBuffer().let { while (it.hasRemaining()) peak = maxOf(peak, abs(it.get() / 32768f)) }
        return peak
    }
}
