package org.scrib.transcriber

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

// Turns our own 16 kHz mono PCM into AAC in an M4A file, about a quarter of the size.
internal object VoiceEncoder {
    private const val LOG_TAG = "VoiceEncoder"
    private const val SAMPLE_RATE = 16_000
    private const val BYTES_PER_SECOND = SAMPLE_RATE * 2L
    private const val BIT_RATE = 64_000
    const val BYTES_PER_MS = BIT_RATE / 8_000
    private const val WAIT_US = 10_000L
    private const val FRAME_US = 1024L * 1_000_000L / SAMPLE_RATE

    // Android's own encoder puts this much silence before the sound. It is left out, so that the text
    // keeps matching the audio and a copy of a copy doesn't start later every time.
    private const val DELAY_FRAMES = 2

    // What the end of the file may fall short of the audio that went in.
    private const val TOLERANCE_US = 200_000L

    // Reads until there is nothing left (a negative count) and returns how much audio went in.
    fun encode(target: File, read: (ByteArray) -> Int): Long {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        try {
            val out = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = out
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var track = -1
            var early = if (codec.name.endsWith(".aac.encoder")) DELAY_FRAMES else 0
            val delayUs = early * FRAME_US
            // Whether the end of the audio has come out.
            fun drain(waitUs: Long): Boolean {
                while (true) {
                    val index = codec.dequeueOutputBuffer(info, waitUs)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = out.addTrack(codec.outputFormat)
                        out.start()
                    } else if (index >= 0) {
                        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        val last = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        if (info.size > 0 && !config) {
                            info.presentationTimeUs -= delayUs
                            if (early > 0) early-- else out.writeSampleData(track, codec.getOutputBuffer(index)!!, info)
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (last) return true
                    } else return false
                }
            }
            val buffer = ByteArray(3200)
            var fed = 0L
            fun feed(from: Int, count: Int, flags: Int): Int {
                var index = codec.dequeueInputBuffer(WAIT_US)
                while (index < 0) {
                    drain(0L)
                    index = codec.dequeueInputBuffer(WAIT_US)
                }
                val input = codec.getInputBuffer(index)!!
                input.clear()
                val size = minOf(count, input.remaining() / 2 * 2)
                input.put(buffer, from, size)
                codec.queueInputBuffer(index, 0, size, fed * 1_000_000L / BYTES_PER_SECOND, flags)
                fed += size
                drain(0L)
                return size
            }
            while (true) {
                val count = read(buffer)
                if (count < 0) break
                var at = 0
                while (at < count) at += feed(at, count - at, 0)
            }
            feed(0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            finishDraining(::drain)
            // Stopping writes the index, without which the file is worth nothing.
            out.stop()
            return fed
        } finally {
            runCatching { muxer?.release() }
            runCatching { codec.release() }
        }
    }

    private fun finishDraining(drain: (Long) -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!drain(WAIT_US)) if (System.nanoTime() > deadline) throw IOException("The encoder never finished")
    }

    // Reads the file back from start to end: it has to hold as much audio as went in.
    fun isComplete(file: File, bytes: Long): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.path)
            extractor.selectTrack(0)
            var last = 0L
            while (extractor.sampleTime >= 0) {
                last = extractor.sampleTime
                extractor.advance()
            }
            last + FRAME_US + TOLERANCE_US >= bytes * 1_000_000L / BYTES_PER_SECOND
        } catch (e: Exception) {
            Log.w(LOG_TAG, "The compressed recording can't be read back", e)
            false
        } finally {
            extractor.release()
        }
    }

    // Null when it could not be done, and then the original has to stay.
    fun compress(wav: File, target: File): File? = compress(target, wav.length() - WavSpool.HEADER_BYTES) {
        wav.inputStream().buffered(1 shl 16).use { input ->
            input.skip(WavSpool.HEADER_BYTES)
            encode(target) { input.read(it) }
        }
    }

    fun compress(audio: DecodedAudio, target: File): File? {
        val samples = audio.samples.duplicate().order(ByteOrder.nativeOrder()).apply { rewind() }.asFloatBuffer()
        var left = audio.sampleCount
        return compress(target, left * 2L) {
            encode(target) { buffer ->
                val count = minOf(left, buffer.size / 2)
                for (i in 0 until count) {
                    val sample = (samples.get() * 32767f).toInt().coerceIn(-32768, 32767)
                    buffer[2 * i] = sample.toByte()
                    buffer[2 * i + 1] = (sample shr 8).toByte()
                }
                left -= count
                if (count == 0) -1 else count * 2
            }
        }
    }

    private fun compress(target: File, expected: Long, encode: () -> Long): File? {
        try {
            val bytes = encode()
            if (bytes == expected && isComplete(target, bytes)) return target
            Log.w(LOG_TAG, "The compressed recording is not complete")
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Couldn't compress the recording", e)
        }
        target.delete()
        return null
    }
}

// Compresses a recording while it is being made, so that saving it doesn't have to wait.
internal class LiveEncoding(spool: WavSpool, private val target: File) {
    private val reader = spool.reader()

    @Volatile
    private var discarded = false

    private val task = FutureTask {
        reader.use { input -> VoiceEncoder.encode(target) { if (discarded) -1 else input.read(it) } }
    }

    init {
        Thread({
            task.run()
            if (discarded) target.delete()
        }, "heardnote-encode").start()
    }

    // Call it once the recording is finished. Null when what came out can't be trusted.
    fun finish(wav: File): File? {
        val bytes = runCatching { task.get(60, TimeUnit.SECONDS) }.getOrNull()
        if (bytes != null && bytes == wav.length() - WavSpool.HEADER_BYTES && VoiceEncoder.isComplete(target, bytes)) return target
        discard()
        return null
    }

    fun discard() {
        discarded = true
        target.delete()
    }
}
