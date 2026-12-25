package org.scrib.transcriber

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WavSpoolTest {

    @get:Rule val folder = TemporaryFolder()

    private fun part() = File(folder.root, "take.wav.part")

    private fun dataSize(file: File) =
        ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).getInt(40)

    @Test
    fun finishedRecordingIsAWavWithTheRightSize() {
        val spool = WavSpool(part())
        spool.write(ByteArray(32_000) { it.toByte() }, 32_000)
        val file = spool.finish()
        assertEquals("take.wav", file.name)
        assertFalse(part().exists())
        assertEquals(32_000, dataSize(file))
        assertEquals(1_000L, WavSpool.durationMs(file))
        assertEquals(file, spool.finish())
    }

    @Test
    fun slowReaderGetsEverythingEvenAfterTheFileIsRenamed() {
        val audio = ByteArray(50_000) { (it * 7).toByte() }
        val spool = WavSpool(part())
        val read = java.io.ByteArrayOutputStream()
        val reader = spool.reader()
        val worker = thread {
            reader.use {
                val buffer = ByteArray(3_200)
                while (true) {
                    val count = it.read(buffer)
                    if (count < 0) break
                    read.write(buffer, 0, count)
                    Thread.sleep(5)
                }
            }
        }
        audio.toList().chunked(1_000).forEach { spool.write(it.toByteArray(), it.size) }
        // Windows can't rename a file that is still open; Android can, which is where this runs.
        runCatching { spool.finish() }
        worker.join(10_000)
        assertFalse(worker.isAlive)
        assertArrayEquals(audio, read.toByteArray())
    }

    @Test
    fun interruptedRecordingIsRepairedFromWhatReachedTheDisk() {
        WavSpool(part()).write(ByteArray(16_001), 16_001)
        val copy = File(folder.root, "crash.wav.part")
        part().copyTo(copy)
        assertEquals(0, dataSize(copy))
        val repaired = WavSpool.repair(copy)
        assertEquals("crash.wav", repaired.name)
        assertEquals(16_000, dataSize(repaired))
        assertEquals(500L, WavSpool.durationMs(repaired))
    }

    @Test
    fun levelsFollowTheSound() {
        val spool = WavSpool(part())
        spool.write(ByteArray(3_200), 3_200)
        val loud = ByteBuffer.allocate(3_200).order(ByteOrder.LITTLE_ENDIAN)
        repeat(1_600) { loud.putShort(16_384) }
        spool.write(loud.array(), 3_200)
        val file = spool.finish()
        assertTrue(WavSpool.isPlain(file))
        val levels = WavSpool.levels(file)
        assertEquals(2, levels.size)
        assertEquals(0f, levels[0], 0f)
        assertEquals(0.5f, levels[1], 0.01f)
    }

    @Test
    fun discardLeavesNothing() {
        val spool = WavSpool(part())
        spool.write(ByteArray(100), 100)
        spool.discard()
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test
    fun theSpokenSegmentIsTheLastOneStarted() {
        val segments = listOf(TranscriptSegment(500, 1_000, "a"), TranscriptSegment(2_000, 3_000, "b"))
        assertEquals(-1, segmentAt(segments, 100))
        assertEquals(0, segmentAt(segments, 1_500))
        assertEquals(1, segmentAt(segments, 9_000))
        assertEquals(-1, segmentAt(listOf(TranscriptSegment(-1, -1, "x")), 10))
    }

    @Test
    fun clockShowsHoursOnlyWhenNeeded() {
        assertEquals("1:05", playbackClock(65_000))
        assertEquals("1:01:01", playbackClock(3_661_000))
    }
}
