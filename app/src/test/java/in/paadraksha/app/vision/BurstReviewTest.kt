package `in`.paadraksha.app.vision

import org.junit.Assert.*
import org.junit.Test

class BurstReviewTest {
    private val mark = Patch(.3f,.4f,.4f,.5f)
    private val high = SkinFrame(WoundClassifier.checkedResult(.94f),mark)
    private val low = SkinFrame(WoundClassifier.checkedResult(.1f),null)

    @Test fun modelAloneNeverFlags() {
        val modelOnly = high.copy(patch = null)
        assertFalse(BurstReview.decide(List(5) { modelOnly })!!.reading.flagged)
        assertFalse(BurstReview.decide(List(5) { low })!!.reading.flagged)
    }
    @Test fun repeatedExtremeDisagreementNeverCallsClearOrMarks() {
        val extreme = SkinFrame(WoundClassifier.checkedResult(.999f),null)
        assertNull(BurstReview.decide(List(4) { extreme } + low))
        assertNull(BurstReview.decide(List(5) { extreme }))
    }
    @Test fun fourMatchingFramesUseCorrectImage() {
        val vote = BurstReview.decide(listOf(low) + List(4) { high })!!
        assertTrue(vote.reading.flagged)
        assertTrue(vote.index in 1..4)
    }
    @Test fun incompleteDisplacedOrUnconfirmedRequestsRetake() {
        for (n in 1..3) assertNull(BurstReview.decide(List(n) { high } + List(5-n) { low }))
        assertNull(BurstReview.decide(List(4) { low }))
        assertNull(BurstReview.decide(List(5) { low.copy(patch = mark) }))
        assertNull(BurstReview.decide(List(3) { high } + List(2) { high.copy(patch = mark.copy(top=.8f)) }))
    }
    @Test fun scatteredPixelsCannotPassAsSole() {
        val px = IntArray(10000) { if ((it % 100 + it / 100) % 2 == 0) 0xffbe8c6e.toInt() else 0xff444444.toInt() }
        assertEquals(PhotoQuality.Problem.NO_SOLE, PhotoQuality.check(px,100,100).problem)
    }
}
