package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class RunClockTest {
    private val running = TranscribeUi("sample.wav", "", true, null)

    @Test fun theStageFollowsTheAudioAndTheText() {
        assertEquals(RunStage.Preparing, running.runStage())
        assertEquals(RunStage.Transcribing, running.copy(audioPrepared = true).runStage())
        assertEquals(RunStage.Transcribing, running.copy(percent = 0).runStage())
        assertEquals(RunStage.Transcribing, running.copy(text = "Hello").runStage())
    }

    @Test fun clockPadsMinutesAndKeepsHours() {
        assertEquals("01:24", formatRunClock(84_999, Locale.US))
        assertEquals("1:02:03", formatRunClock(3_723_000, Locale.US))
        assertEquals("00:00", formatRunClock(-1, Locale.US))
    }
}
