package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveLevelsTest {

    @Test
    fun thereIsOneLevelForEachTenthOfASecond() {
        val meter = LiveMeter()
        listOf(40L, 90L, 130L, 390L, 400L).forEachIndexed { i, now -> meter.heard((i + 1) / 10f, now) }
        assertEquals(listOf(0.3f, 0.4f, 0.4f, 0.5f), (0..3).map(meter::level))
        assertEquals(400L, meter.recordedMs)
    }

    @Test
    fun whatIsNotKnownIsSilence() {
        val meter = LiveMeter()
        meter.heard(0.5f, 200)
        assertEquals(0f, meter.level(-1), 0f)
        assertEquals(0f, meter.level(2), 0f)
    }

    @Test
    fun aPausedTakeStandsStill() {
        val meter = LiveMeter()
        meter.heard(0.2f, 150)
        meter.heard(0.9f, 150)
        assertEquals(0.2f, meter.level(0), 0f)
        assertEquals(0f, meter.level(1), 0f)
    }

    @Test
    fun onlyTheVisiblePartIsKept() {
        val meter = LiveMeter()
        for (tenth in 1..1000) meter.heard(tenth / 1000f, tenth * 100L)
        assertEquals(1f, meter.level(999), 0f)
        assertEquals((1000 - LIVE_LEVELS + 1) / 1000f, meter.level(1000 - LIVE_LEVELS), 0f)
        assertEquals(0f, meter.level(1000 - LIVE_LEVELS - 1), 0f)
    }

    @Test
    fun aLongGapFillsTheWave() {
        val meter = LiveMeter()
        meter.heard(0.4f, 60_000)
        assertEquals(0.4f, meter.level(599), 0f)
    }

    @Test
    fun theWaveMovesEvenlyWhileTheRecordedTimeComesInSteps() {
        var shown = 0.0
        val steps = (1..600).map { frame ->
            val time = frame * 16.7
            val before = shown
            shown = glide(shown, (time / 120).toInt() * 120.0, 16.7)
            shown - before
        }
        // Every frame moves close to its own length: no stops and no jumps.
        steps.forEach { assertEquals(16.7, it, 2.5) }
        assertEquals(600 * 16.7, shown, 130.0)
    }

    @Test
    fun aLongGapIsJumpedOver() {
        assertEquals(60_000.0, glide(100.0, 60_000.0, 16.7), 0.0)
    }
}
