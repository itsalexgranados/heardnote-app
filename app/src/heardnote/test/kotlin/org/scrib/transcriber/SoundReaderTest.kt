package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundReaderTest {

    @Test
    fun whatIsBeingPlayedComesFirst() {
        val order = BlockOrder(5 * BlockOrder.SIZE - 10)
        val heard = generateSequence { order.take(2 * BlockOrder.SIZE + 7).takeIf { it >= 0 } }.toList()
        assertEquals(listOf(2, 3, 4, 0, 1), heard)
        assertTrue(order.allTaken())
    }

    @Test
    fun aBlockThatFailedIsLeftForAnother() {
        val order = BlockOrder(2 * BlockOrder.SIZE)
        assertEquals(0, order.take(0))
        assertEquals(1, order.take(0))
        order.giveBack(0)
        assertTrue(!order.allTaken())
        assertEquals(0, order.take(BlockOrder.SIZE))
    }

    @Test
    fun anAudioShorterThanItSaysStillEnds() {
        val order = BlockOrder(4 * BlockOrder.SIZE)
        order.endedAt(order.take(2 * BlockOrder.SIZE))
        assertEquals(0, order.take(3 * BlockOrder.SIZE))
        assertEquals(1, order.take(3 * BlockOrder.SIZE))
        assertEquals(-1, order.take(0))
        assertEquals(-1, BlockOrder(0).take(0))
    }

    @Test
    fun nothingIsWrittenOutsideTheBlock() {
        val levels = FloatArray(20) { -1f }
        val meter = LevelMeter(levels)
        meter.only(5..9)
        meter.startAt(300_000)
        meter.add(FloatArray(16_000) { 0.5f }, 16_000, 1, 16_000)
        assertEquals((5..9).toList(), levels.indices.filter { levels[it] >= 0f })
    }

    @Test
    fun samplesLandOnTheirLevel() {
        for ((rate, channels) in listOf(16_000 to 1, 44_100 to 2, 48_000 to 1)) {
            val levels = FloatArray(40) { -1f }
            val meter = LevelMeter(levels)
            meter.startAt(1_000_000)
            // Two seconds, loud only from 1.5 s to 2 s of the recording, in pieces of an odd size.
            val sound = FloatArray(rate * 2 * channels) { if (it / channels in rate / 2 until rate) 0.5f else 0.01f }
            val piece = 1_153 * channels
            for (from in sound.indices step piece) {
                val part = sound.copyOfRange(from, minOf(from + piece, sound.size))
                meter.add(part, part.size, channels, rate)
            }
            assertTrue(levels.take(10).all { it < 0f })
            assertEquals((15..19).toList(), levels.indices.filter { levels[it] == 0.5f })
            assertTrue(levels.slice(20..29).all { it == 0.01f })
            assertEquals(3_000_000L, meter.timeUs)
        }
    }

    @Test
    fun namesAreShownWithoutTheKindOfFile() {
        assertEquals("9 Dec at 09-59", withoutExtension("9 Dec at 09-59.m4a"))
        assertEquals("clip", withoutExtension("clip.MP4"))
        assertEquals("Version 2.5", withoutExtension("Version 2.5"))
        assertEquals("26 Dec at 00:41", withoutExtension("26 Dec at 00:41"))
        assertEquals("26 Dec at 00-41", safeName("26 Dec at 00:41"))
    }

    @Test
    fun theRoughLevelsStandInForTheRest() {
        val wave = HeardWave(FloatArray(100) { -1f }, floatArrayOf(0.1f, 0.5f))
        assertEquals(0.1f, wave.guess(0), 0.001f)
        assertEquals(0.5f, wave.guess(99), 0.001f)
        assertEquals(0.3f, wave.guess(50), 0.01f)
        assertEquals(0f, HeardWave(FloatArray(3)).guess(1), 0f)
    }
}
