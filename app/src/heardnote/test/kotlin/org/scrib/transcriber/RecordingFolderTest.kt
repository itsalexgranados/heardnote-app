package org.scrib.transcriber

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecordingFolderTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val primary = File("/storage/emulated/0")

    @Test
    fun aPickedFolderHasAPath() {
        assertEquals(File(primary, "Documents/Voice Notes"), folderPath("primary:Documents/Voice Notes", primary))
        assertEquals(File(primary, "Documents/Notes"), folderPath("home:Notes", primary))
        assertEquals(File("/storage/12AB-34CD/Audio"), folderPath("12AB-34CD:Audio", primary))
        assertEquals(primary, folderPath("primary:", primary))
    }

    @Test
    fun aFolderOutsideThePhoneHasNone() {
        assertNull(folderPath("something", primary))
        assertNull(folderPath("../etc:x", primary))
    }

    @Test
    fun recordingsAndTranscribedFilesHaveTheirOwnList() {
        fun lists(audio: String?, imported: Boolean) = TranscriptHistory.Entry(
            "id", 0L, "name", null, "text", emptyList(), audio = audio, imported = imported
        ).let { it.isRecording to it.isTranscribed }
        val notes = "/storage/emulated/0/Documents/Voice Notes"
        assertEquals(true to false, lists("$notes/a.m4a", false))
        assertEquals(false to true, lists("$notes/$TRANSCRIBED/a.m4a", true))
        // Found by a new installation, before anything is known about it.
        assertEquals(false to true, lists("$notes/$TRANSCRIBED/a.m4a", false))
        assertEquals(true to true, lists("$notes/a.m4a", true))
        assertEquals(false to true, lists(null, true))
        assertEquals(true to false, lists(null, false))
        assertEquals(false to true, lists("inside.m4a", true))
    }

    @Test
    fun aTitleBecomesAFileName() {
        assertEquals("Reunión 10-30 lunes", safeName(" Reunión 10:30 / lunes. "))
        assertEquals("a b", safeName("a\nb"))
        assertEquals("etc", safeName("../etc"))
        assertNull(safeName(" ... "))
        assertNull(safeName(null))
        assertEquals(80, safeName("x".repeat(300))!!.length)
    }

    @Test
    fun aNameInUseGetsANumber() {
        val folder = temporary.root
        assertEquals("Nota.wav", freeName(folder, "Nota", "wav"))
        File(folder, "Nota.wav").createNewFile()
        File(folder, "Nota (2).wav").createNewFile()
        assertEquals("Nota (3).wav", freeName(folder, "Nota", "wav"))
        assertEquals("Nota.m4a", freeName(folder, "Nota", "m4a"))
    }

    @Test
    fun aCopyKeepsTheExtensionOfItsName() {
        assertEquals("m4a", RecordingFolder.audioExtension("Clase de hoy.M4A"))
        assertEquals("opus", RecordingFolder.audioExtension("PTT-20261225-WA0001.opus"))
        for (name in listOf(null, "audio", "clip.mp4", "nota.")) assertEquals(null, RecordingFolder.audioExtension(name))
    }
}
