package `in`.paadraksha.app.rules

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.psychophysics.TestOutcome
import `in`.paadraksha.app.vision.BurstReview
import `in`.paadraksha.app.vision.SkinFrame
import `in`.paadraksha.app.vision.WoundClassifier
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ScreeningBoundaryTest {
    private val ready = RiskInput(TestOutcome.OK, 12.0, false, Answer.YES,
        toePulse = ToePulseResult.CAPTURED, acceptedNerveTrials = 30)
    private fun decide(i: RiskInput) = RiskEngine.decide(i, TestConfig.Default, LocalDate.of(2026,12,20))

    @Test fun positiveControlRequiresExplicitPhotoAndTrials() {
        assertEquals(Status.NORMAL, decide(ready.copy(photoDone = true)).status)
        assertTrue(decide(ready).incomplete)
        assertNotEquals(Status.NORMAL, decide(ready).status)
        assertNotEquals(Status.NORMAL, decide(ready.copy(photoDone = true, acceptedNerveTrials = 0)).status)
    }

    @Test fun incompleteOrConcerningEvidenceCannotClearEitherAttempt() {
        val valid = ready.copy(photoDone = true)
        val cases = listOf(ready, valid.copy(photoFlag = true), valid.copy(pulsesFelt = Answer.NOT_SURE),
            valid.copy(pulsesFelt = null), valid.copy(nerveOutcome = null),
            valid.copy(nerveOutcome = TestOutcome.CANNOT_TEST), valid.copy(nerveOutcome = TestOutcome.UNRELIABLE),
            valid.copy(thresholdLevel = null), valid.copy(thresholdLevel = Double.NaN),
            valid.copy(thresholdLevel = -0.1), valid.copy(acceptedNerveTrials = 0)) +
            listOf(ToePulseResult.WARNING, ToePulseResult.ONE_SIDED, ToePulseResult.FLAT,
                ToePulseResult.CANNOT_READ, ToePulseResult.NOT_DONE).map { valid.copy(toePulse = it) }
        for (input in cases) for (repeat in listOf(false,true)) {
            val i = input.copy(isRepeatAttempt = repeat)
            assertNotEquals(i.toString(), Status.NORMAL, decide(i).status)
            assertEquals(Status.REFER, decide(i.copy(pastUlcer = true)).status)
            assertEquals(Status.REFER, decide(i.copy(pulsesFelt = Answer.NO)).status)
            assertEquals(Disposition.REFER_NOW, decide(i.copy(activeWound = true)).disposition)
        }
    }

    @Test fun unstablePhotoCannotVoteClear() {
        val stable = SkinFrame(WoundClassifier.Result(0.1f, false, false), null)
        val frames = MutableList(5) { stable }
        assertEquals(false, BurstReview.decide(frames)?.reading?.flagged)
        frames[4] = stable.copy(model = stable.model.copy(edgeSensitive = true))
        assertNull(BurstReview.decide(frames))
    }
}
