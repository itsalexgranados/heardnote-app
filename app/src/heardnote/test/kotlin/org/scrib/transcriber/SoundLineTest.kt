package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundLineTest {

    private fun levels(vararg parts: Pair<Int, Float>) =
        parts.flatMap { (count, level) -> List(count) { level } }.toFloatArray()

    @Test
    fun soundStandsOutFromSilence() {
        assertEquals(
            listOf(AudioRange(2_000, 5_000), AudioRange(8_000, 10_000)),
            soundSpans(levels(20 to 0.004f, 30 to 0.3f, 30 to 0.004f, 20 to 0.05f))
        )
    }

    @Test
    fun shortPausesAreJoinedAndClicksLeftOut() {
        assertEquals(
            listOf(AudioRange(3_000, 5_500)),
            soundSpans(levels(10 to 0f, 1 to 0.9f, 19 to 0f, 10 to 0.2f, 5 to 0f, 10 to 0.2f, 45 to 0f))
        )
    }

    @Test
    fun backgroundNoiseIsSilence() {
        assertEquals(listOf(AudioRange(3_000, 4_000)), soundSpans(levels(30 to 0.012f, 10 to 0.2f, 30 to 0.012f)))
    }

    @Test
    fun steadySoundIsNotSilence() {
        assertEquals(listOf(AudioRange(0, 5_000)), soundSpans(levels(50 to 0.4f)))
        assertEquals(emptyList<AudioRange>(), soundSpans(levels(50 to 0.003f)))
        assertEquals(emptyList<AudioRange>(), soundSpans(FloatArray(0)))
    }
}
