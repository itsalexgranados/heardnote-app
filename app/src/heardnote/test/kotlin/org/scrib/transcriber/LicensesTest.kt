package org.scrib.transcriber

import androidx.compose.ui.text.SpanStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicensesTest {
    private val root = File("..").canonicalFile

    private fun text(file: File) = file.readText().replace("\r\n", "\n").trim()

    private fun shown(name: String) = text(File(root, "app/src/heardnote/assets/licenses/$name"))

    @Test
    fun theTextsInTheAppAreTheOnesOfTheCode() {
        assertEquals(text(File(root, "LICENSE")), shown("heardnote.txt"))
        assertEquals(text(File(root, "transcribe.cpp/LICENSE")), shown("transcribe.cpp.txt"))
        assertEquals(text(File(root, "transcribe.cpp/ggml/LICENSE")), shown("ggml.txt"))
        assertEquals(text(File(root, "transcribe.cpp/src/third_party/miniz/LICENSE")), shown("miniz.txt"))
    }

    @Test
    fun everyPartHasItsTextAndNoneIsLeftOver() {
        val used = (Licenses.APP + Licenses.LIBRARIES).map { it.file }.toSet()
        assertEquals(used, File(root, "app/src/heardnote/assets/licenses").list()!!.toSet())
        used.forEach { assertTrue(it, Licenses.paragraphs(shown(it)).size > 2) }
    }

    @Test
    fun theDocumentListsTheSameModels() {
        val document = text(File(root, "THIRD_PARTY_LICENSES.md"))
        Licenses.MODELS.forEach {
            val line = document.lines().single { line -> line.startsWith("| [${it.name}](${it.page})") }
            val (by, license) = it.by.split(", ", limit = 2)
            assertTrue(it.name, by in line && "[$license]" in line)
        }
    }

    @Test
    fun paragraphsKeepEveryWord() {
        val words = Regex("\\s+")
        val whole = shown("heardnote.txt")
        assertEquals(whole.split(words), Licenses.paragraphs(whole).joinToString("\n").trim().split(words))
    }

    @Test
    fun onlyWrappedLinesAreJoined() {
        val holders = Licenses.paragraphs(shown("miniz.txt")).first()
        assertEquals(2, holders.lines().size)
        assertEquals(1, Licenses.paragraphs(shown("ggml.txt")).last().lines().size)
    }

    @Test
    fun theHighlightedPartTakesItsPlace() {
        assertEquals("You made 3 today", withStyledPart("You made %1\$s today", "3", SpanStyle()).text)
        assertEquals("By Alex", withStyledPart("By %1\$s", "Alex", SpanStyle()).text)
    }
}
