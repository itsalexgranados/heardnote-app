package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveLevelsTest {

    @Test
    fun silenceKeepsAddingBars() {
        assertEquals(listOf(0f, 0f), liveLevels(listOf(0f), 100, 200, 0f))
    }

    @Test
    fun thereIsOneBarForEachTenthOfASecond() {
        var levels = emptyList<Float>()
        var before = 0L
        for (now in listOf(40L, 90L, 130L, 390L, 400L)) {
            levels = liveLevels(levels, before, now, 0.5f)
            before = now
        }
        assertEquals(4, levels.size)
    }

    @Test
    fun aPausedTakeStandsStill() {
        assertEquals(listOf(0.2f), liveLevels(listOf(0.2f), 150, 150, 0.9f))
    }

    @Test
    fun onlyTheVisiblePartIsKept() {
        assertEquals(LIVE_LEVELS + 4, liveLevels(emptyList(), 0, 60_000, 0f).size)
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
