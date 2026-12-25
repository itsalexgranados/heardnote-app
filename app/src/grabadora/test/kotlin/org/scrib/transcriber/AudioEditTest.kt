package org.scrib.transcriber

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioEditTest {

    @get:Rule val folder = TemporaryFolder()

    private val whole = listOf(AudioRange(0, 10_000))

    private fun word(from: Long, to: Long, text: String) = TranscriptWord(from, to, text)

    @Test
    fun cropKeepsOnlyTheSelection() {
        assertEquals(listOf(AudioRange(2_000, 5_000)), editSpans(whole, 2_000, 5_000, remove = false))
    }

    @Test
    fun removeLeavesBothSides() {
        assertEquals(
            listOf(AudioRange(0, 2_000), AudioRange(5_000, 10_000)), editSpans(whole, 2_000, 5_000, remove = true)
        )
        assertEquals(listOf(AudioRange(5_000, 10_000)), editSpans(whole, 0, 5_000, remove = true))
        assertTrue(editSpans(whole, 0, 10_000, remove = true).isEmpty())
    }

    @Test
    fun laterCutsCountOnTheAudioAlreadyEdited() {
        val once = editSpans(whole, 2_000, 5_000, remove = true)
        // 1..3 s of what is left: the last second before the hole and the first one after it.
        assertEquals(listOf(AudioRange(1_000, 2_000), AudioRange(5_000, 6_000)), editSpans(once, 1_000, 3_000, remove = false))
        assertEquals(listOf(AudioRange(0, 1_000), AudioRange(6_000, 10_000)), editSpans(once, 1_000, 3_000, remove = true))
    }

    @Test
    fun textFollowsTheAudio() {
        val segments = listOf(
            TranscriptSegment(0, 2_000, "one"), TranscriptSegment(2_500, 4_500, " two"), TranscriptSegment(6_000, 8_000, " three")
        )
        val edited = editText(segments, editSpans(whole, 2_000, 5_000, remove = true))
        assertTrue(edited.exact)
        assertEquals(listOf("one", " three"), edited.segments.map { it.text })
        assertEquals(3_000L, edited.segments[1].startMs)
        assertEquals(5_000L, edited.segments[1].endMs)
    }

    @Test
    fun aCutSentenceKeepsTheWordsStillHeard() {
        val segment = TranscriptSegment(
            1_000, 5_000, "a b c d",
            words = listOf(word(1_000, 2_000, "a"), word(2_000, 3_000, "b"), word(3_000, 4_000, "c"), word(4_000, 5_000, "d"))
        )
        val edited = editText(listOf(segment), editSpans(whole, 2_000, 4_000, remove = true))
        assertTrue(edited.exact)
        assertEquals(" a d", edited.segments.single().text)
        assertEquals(listOf(1_000L, 2_000L), edited.segments.single().words.map { it.startMs })
        assertEquals(3_000L, edited.segments.single().endMs)
    }

    @Test
    fun aCutSentenceWithoutWordTimesIsReported() {
        val edited = editText(listOf(TranscriptSegment(0, 4_000, "x")), listOf(AudioRange(0, 3_000)))
        assertFalse(edited.exact)
        assertEquals(3_000L, edited.segments.single().endMs)
        assertTrue(editText(listOf(TranscriptSegment(0, 4_000, "x")), listOf(AudioRange(0, 1_000))).segments.isEmpty())
    }

    @Test
    fun renderedAudioIsExactlyWhatWasKept() {
        val audio = ByteArray(320_000) { (it / 32).toByte() }
        val spool = WavSpool(File(folder.root, "a.wav.part"))
        spool.write(audio, audio.size)
        val source = spool.finish()
        val result = AudioEdit.render(source, File(folder.root, "b.wav.part"), editSpans(whole, 1_000, 9_000, remove = true))
        assertEquals(2_000L, WavSpool.durationMs(result))
        val kept = audio.copyOfRange(0, 32_000) + audio.copyOfRange(288_000, 320_000)
        assertArrayEquals(kept, result.readBytes().drop(WavSpool.HEADER_BYTES.toInt()).toByteArray())
        assertEquals(320_044L, source.length())
    }

    @Test
    fun searchFindsEveryPlaceInOrder() {
        val lines = listOf("La reunión y la Reunion", "nada", "otra REUNIÓN")
        assertEquals(
            listOf(TextMatch(0, 3, 10), TextMatch(0, 16, 23), TextMatch(2, 5, 12)), findInLines(lines, " reunion ")
        )
        assertTrue(findInLines(lines, "  ").isEmpty())
    }

    @Test
    fun closeSentencesAreOneStretchOfSpeech() {
        val segments = listOf(
            TranscriptSegment(0, 1_000, "a"), TranscriptSegment(1_500, 3_000, "b"), TranscriptSegment(6_000, 7_000, "c"),
            TranscriptSegment(-1, -1, "d")
        )
        assertEquals(listOf(AudioRange(0, 3_000), AudioRange(6_000, 7_000)), speechSpans(segments))
    }
}
