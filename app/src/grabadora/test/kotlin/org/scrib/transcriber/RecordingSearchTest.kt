package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingSearchTest {
    private fun entry(id: String, text: String, title: String? = null) =
        TranscriptHistory.Entry(id, 0L, "Grabación $id", null, text, emptyList(), title)

    private val search = RecordingSearch(
        listOf(
            entry("1", "Mañana tengo una reunión a las diez", "Marketing"),
            entry("2", "Comprar leche, pan y naranjas"),
            entry("3", "")
        )
    )

    private fun ids(query: String) = search.find(query).map { it.id }

    @Test fun ignoresAccentsAndCase() {
        assertEquals(listOf("1"), ids("REUNION"))
        assertEquals(listOf("1"), ids("manana"))
        assertEquals(listOf("2", "3"), ids("grabacion"))
    }

    @Test fun needsEveryWordInNameOrText() {
        assertEquals(listOf("1"), ids("marketing diez"))
        assertTrue(ids("marketing leche").isEmpty())
        assertEquals(listOf("2"), ids("  pan   leche "))
    }

    @Test fun blankQueryKeepsEverything() = assertEquals(listOf("1", "2", "3"), ids("  "))

    @Test fun foldingKeepsPositions() {
        val text = "Él dijo: «Ñandú» 🎙 ﬁn"
        assertEquals(text.length, foldForSearch(text).length)
        assertEquals("el dijo: «nandu»", foldForSearch(text).take(16))
    }

    @Test fun excerptSurroundsTheMatch() {
        val text = "palabra ".repeat(40) + "Reunión importante " + "relleno ".repeat(40)
        val excerpt = searchExcerpt(text, "reunion")!!
        assertTrue(excerpt, "Reunión importante" in excerpt)
        assertTrue(excerpt.startsWith("…palabra") && excerpt.endsWith("…"))
        assertEquals("Solo esto", searchExcerpt("Solo esto", "esto"))
        assertNull(searchExcerpt("Solo esto", "nada"))
    }

    @Test fun lengths() {
        assertEquals("8 s", lengthText(8_200))
        assertEquals("1 min", lengthText(60_000))
        assertEquals("42 min", lengthText(42 * 60_000L + 7_000))
        assertEquals("1 h", lengthText(3_600_000))
        assertEquals("1 h 12 min", lengthText(72 * 60_000L))
    }
}
