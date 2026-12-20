package `in`.paadraksha.app.vision

import `in`.paadraksha.app.Draft
import org.junit.Assert.*
import org.junit.Test

class PhotoReviewTest {
    private val clear = WoundClassifier.Result(.12f, false, false)
    private val mark = WoundClassifier.Result(.88f, true, true)

    @Test fun mixedRetakesPreserveFlagAndScoreInBothOrders() {
        for (pair in listOf(mark to clear, clear to mark)) {
            val d = Draft().recordPhoto(pair.first).recordPhoto(pair.second)
            assertTrue(d.photoConflict && d.photoEdgeSensitive)
            assertEquals(true, d.woundFlag)
            assertEquals(mark.score, d.woundScore)
        }
    }

    @Test fun repeatedClearCannotEraseDisagreement() {
        val d = Draft().recordPhoto(mark).recordPhoto(clear).recordPhoto(clear)
        assertTrue(d.photoConflict)
        assertEquals(true, d.woundFlag)
    }

    @Test fun agreementDoesNotCreateAConflict() {
        for (r in listOf(clear, mark)) {
            val d = Draft().recordPhoto(r).recordPhoto(r)
            assertFalse(d.photoConflict)
            assertEquals(r.flagged, d.woundFlag)
        }
    }

    @Test fun newDraftHasNoPreviousReading() {
        val d = Draft()
        assertNull(d.woundFlag)
        assertNull(d.woundScore)
        assertFalse(d.photoConflict || d.photoEdgeSensitive)
    }
}
