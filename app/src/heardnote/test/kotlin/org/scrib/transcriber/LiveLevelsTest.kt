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
}
