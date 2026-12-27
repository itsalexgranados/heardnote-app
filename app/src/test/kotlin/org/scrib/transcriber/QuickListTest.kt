package org.scrib.transcriber

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickListTest {
    private val entry = TranscriptHistory.Entry(
        id = "a", savedAtMs = 5L, fileName = "Reunión.m4a", modelName = "Parakeet", text = "ñ".repeat(900),
        segments = listOf(TranscriptSegment(0, 10, "ñ")), title = null, audio = "/x/Reunión.m4a", favorite = true, unread = true
    )

    @Test
    fun keepsWhatARowShows() {
        val bars = FloatArray(SOUND_BARS) { if (it % 2 == 0) 0f else 1f }
        val other = entry.copy(id = "b", modelName = null, text = "", audio = null, title = "T", imported = true)
        val rows = QuickList.unpack(QuickList.pack(listOf(QuickList.Row(entry, 803_000L, bars), QuickList.Row(other, null, null))))!!
        assertEquals(entry.copy(text = "ñ".repeat(200), segments = emptyList(), partial = true), rows[0].entry)
        assertEquals(803_000L, rows[0].length)
        assertArrayEquals(bars, rows[0].bars!!, 0f)
        assertEquals(other.copy(segments = emptyList(), partial = true), rows[1].entry)
        assertNull(rows[1].length)
        assertNull(rows[1].bars)
    }

    @Test
    fun ignoresWhatItDoesNotUnderstand() {
        assertNull(QuickList.unpack(byteArrayOf(0, 0, 0, 99, 0, 0, 0, 1)))
        val cut = QuickList.pack(listOf(QuickList.Row(entry, 1L, null))).copyOf(40)
        assertTrue(runCatching { QuickList.unpack(cut) }.isFailure)
    }

    @Test
    fun theWaveOnlyGoesBackWhenItIsTold() {
        assertEquals(1040, steadyPosition(1000, 1040))
        assertEquals(1000, steadyPosition(1000, 960))
        assertEquals(200, steadyPosition(5000, 200))
    }
}
