package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SameFolderTest {
    private fun entry(id: String, audio: String?, text: String = "", favorite: Boolean = false) = TranscriptHistory.Entry(
        id = id, savedAtMs = 1, fileName = "a.m4a", modelName = null, text = text, segments = emptyList(),
        audio = audio, favorite = favorite
    )

    @Test
    fun capitalsDoNotMakeAnotherFolder() {
        assertEquals(placeOf("/storage/emulated/0/Documents/Voice Notes"), placeOf("/storage/emulated/0/Documents/Voice notes"))
        assertNotEquals(placeOf("/a/Voice Notes"), placeOf("/a/Voice Notes 2"))
    }

    @Test
    fun aFolderIsNamedAsItWasCreated() {
        val folders = mapOf("" to arrayOf("Music", "Documents"), "Documents" to arrayOf("Voice notes"))
        assertEquals("Documents/Voice notes/New", asWritten("Documents/Voice Notes/New") { folders[it] })
        assertEquals("Documents/Voice Notes", asWritten("Documents/Voice Notes") { null })
    }

    @Test
    fun theSameFileShowsOnceWithItsText() {
        val entries = listOf(
            entry("1", "/d/Voice Notes/a.m4a", favorite = true), entry("2", "/d/Voice notes/a.m4a", text = "Hola"),
            entry("3", "/d/Voice notes/b.m4a"), entry("4", null, text = "x"), entry("5", null, text = "y")
        )
        assertEquals(listOf("2", "3", "4", "5"), withoutTwins(entries).map { it.id })
    }

    @Test
    fun entriesThatShareOnePathStay() {
        val entries = listOf(entry("1", "/d/a.m4a", text = "one"), entry("2", "/d/a.m4a", text = "two"))
        assertTrue(withoutTwins(entries) === entries)
    }

    @Test
    fun aTranscribedFileIsKnownWhateverItsCapitals() {
        assertTrue(entry("1", "/d/Voice notes/transcribed Audios/a.m4a").isTranscribed)
    }
}
