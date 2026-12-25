package org.scrib.transcriber

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundLineTest {

    private fun levels(vararg parts: Pair<Int, Float>) =
        parts.flatMap { (count, level) -> List(count) { level } }.toFloatArray()

    @Test
    fun soundStandsOutFromSilence() {
        val bars = soundBars(levels(20 to 0.004f, 30 to 0.3f, 30 to 0.004f, 20 to 0.05f), 10)
        assertEquals(listOf(2, 3, 4, 8, 9), bars.indices.filter { bars[it] > 0f })
        assertEquals(1f, bars[3], 0.001f)
        assertTrue(bars[8] < bars[3])
    }

    @Test
    fun backgroundNoiseIsSilence() {
        val bars = soundBars(levels(30 to 0.012f, 10 to 0.2f, 30 to 0.012f), 7)
        assertEquals(listOf(3), bars.indices.filter { bars[it] > 0f })
    }

    @Test
    fun steadySoundIsNotSilence() {
        assertTrue(soundBars(levels(50 to 0.4f), 10).all { it == 1f })
        assertTrue(soundBars(levels(50 to 0.003f), 10).all { it == 0f })
    }

    @Test
    fun quietOrNonstopSpeechIsNotSilence() {
        // Somebody far from the phone, with a pause.
        assertEquals(8, soundBars(levels(40 to 0.009f, 10 to 0.001f), 10).count { it > 0f })
        // Somebody who hardly stops to breathe.
        assertTrue(soundBars(FloatArray(200) { if (it % 10 == 0) 0.004f else if (it % 3 == 0) 0.02f else 0.05f }, 10).all { it > 0f })
    }

    @Test
    fun shortOrEmptyRecordingsStillFillTheLine() {
        assertEquals(SOUND_BARS, soundBars(levels(3 to 0.4f)).size)
        assertArrayEquals(FloatArray(10), soundBars(FloatArray(0), 10), 0f)
    }

    @Test
    fun levelsSurviveBeingKept() {
        val levels = floatArrayOf(0f, 0.004f, 0.05f, 0.5f, 1f)
        assertArrayEquals(levels, unpackLevels(packLevels(levels)), 0.005f)
    }

    @Test
    fun speechMarksWhereSomebodyTalks() {
        val bars = speechBars(listOf(TranscriptSegment(2_000, 4_000, "Hola", false)), 10_000, 10)
        assertEquals(listOf(2, 3), bars.indices.filter { bars[it] > 0f })
    }
}
