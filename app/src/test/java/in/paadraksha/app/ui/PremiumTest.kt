package `in`.paadraksha.app.ui

import `in`.paadraksha.app.Draft
import `in`.paadraksha.app.canRestoreDraft
import `in`.paadraksha.app.rules.Answer
import org.junit.Assert.*
import org.junit.Test

class PremiumTest {
    @Test fun timeoutThenLateCallbackCannotCompleteRetry() {
        val requests = CaptureRequests()
        val first = requests.start()
        assertTrue(requests.finish(first))
        val retry = requests.start()
        assertFalse(requests.finish(first))
        assertTrue(requests.finish(retry))
        assertFalse(requests.finish(retry))
    }

    @Test fun disposedCaptureCannotReturnData() {
        val requests = CaptureRequests()
        val first = requests.start()
        requests.invalidate()
        assertFalse(requests.finish(first))
    }

    @Test fun resultRequiresSameProcessAfterRecreation() {
        assertTrue(canRestoreDraft("same", "same"))
        assertFalse(canRestoreDraft(null, "new"))
        assertFalse(canRestoreDraft("old", "new"))
    }

    @Test fun manualPulseDoesNotErasePhotoWarning() {
        for (value in Answer.entries) {
            val draft = QuestionMapping.apply(Draft(photoEdgeSensitive = true), mapOf(Question.PULSES to value), emptySet())
            assertEquals(value, draft.pulsesFelt)
            assertTrue(draft.photoEdgeSensitive)
        }
        assertFalse(Draft().photoEdgeSensitive)
    }
}
