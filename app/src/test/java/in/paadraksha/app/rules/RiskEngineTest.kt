package `in`.paadraksha.app.rules

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.psychophysics.TestOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Every branch of the internal 0–3 grade (next-check interval) and its overrides. */
class RiskEngineTest {
    private val cfg = TestConfig.Default
    private val today = LocalDate.of(2026, 12, 14)
    private val normalNerve = 12.0
    private val lopsNerve = 31.0
    private val base = RiskInput(TestOutcome.OK, normalNerve, false, Answer.YES, toePulse = ToePulseResult.CAPTURED, photoDone = true, acceptedNerveTrials = 30)
    private fun decide(i: RiskInput) = RiskEngine.decide(i, cfg, today)

    @Test fun isolatedPhotoSignalRequiresReviewToday() {
        val d = decide(base.copy(photoFlag = true))
        assertEquals(Disposition.MONITOR, d.disposition)
        assertEquals(today, d.nextCheck)
        assertTrue(Action.WOUND_REFER_NOW in d.actions)
    }

    @Test fun photoCannotHideReferral() {
        assertEquals(Disposition.REFER_NOW, decide(base.copy(photoFlag=true, activeWound=true)).disposition)
        assertEquals(Disposition.REFER, decide(base.copy(photoFlag=true, thresholdLevel=lopsNerve)).disposition)
        assertEquals(Disposition.REFER, decide(base.copy(photoFlag=true, pulsesFelt=Answer.NO)).disposition)
    }

    @Test fun levelTableIsExhaustive() {
        for (l in listOf(false, true)) for (p in listOf(false, true)) for (d in listOf(false, true)) for (h in listOf(false, true)) {
            val expected = when {
                (l || p) && h -> 3
                (l && p) || ((l || p) && d) -> 2
                l || p -> 1
                else -> 0
            }
            assertEquals("l=$l p=$p d=$d h=$h", expected, RiskEngine.levelOf(l, p, d, h))
        }
    }

    @Test fun risk0() {
        val r = decide(base)
        assertEquals(0, r.level); assertFalse(r.levelIsMinimum)
        assertEquals(Disposition.ROUTINE, r.disposition)
        assertEquals(Finding.ABSENT, r.lops); assertEquals(Finding.ABSENT, r.pad)
        assertEquals(listOf(Action.DAILY_FOOT_CHECK), r.actions)
        assertEquals(today.plusMonths(12), r.nextCheck)
        assertEquals(Category.NORMAL, r.nerve.category)
    }

    @Test fun lopsOnlyIsRisk1() {
        val r = decide(base.copy(thresholdLevel = lopsNerve))
        assertEquals(1, r.level); assertEquals(Finding.PRESENT, r.lops)
        assertEquals(Disposition.REFER, r.disposition)
        assertTrue(Action.MONOFILAMENT_EXAM in r.actions)
        assertFalse(Action.PULSE_DOPPLER_CHECK in r.actions)
        assertEquals(today.plusMonths(6), r.nextCheck)
        assertEquals(Category.REFER, r.nerve.category)
    }

    @Test fun padOnlyIsRisk1() {
        val r = decide(base.copy(pulsesFelt = Answer.NO))
        assertEquals(1, r.level); assertEquals(Finding.PRESENT, r.pad)
        assertTrue(Action.PULSE_DOPPLER_CHECK in r.actions)
        assertFalse(Action.MONOFILAMENT_EXAM in r.actions)
    }

    /** The blood-flow finding comes from the worker's pulse check and from nothing else. */
    @Test fun bloodFlowFindingComesOnlyFromPulsesFelt() {
        assertEquals(Finding.PRESENT, decide(base.copy(pulsesFelt = Answer.NO)).pad)
        assertEquals(Finding.ABSENT, decide(base.copy(pulsesFelt = Answer.YES)).pad)
        assertEquals(Finding.UNKNOWN, decide(base.copy(pulsesFelt = Answer.NOT_SURE)).pad)
        assertEquals(Finding.UNKNOWN, decide(base.copy(pulsesFelt = null)).pad)
    }

    /** The exploratory toe pulse can only raise a result to Monitor: it never sets the blood-flow finding or Refer. */
    @Test fun toePulseOnlyRaisesToMonitor() {
        for (t in listOf(ToePulseResult.FLAT, ToePulseResult.ONE_SIDED)) {
            val r = decide(base.copy(toePulse = t))
            assertEquals(Finding.ABSENT, r.pad); assertEquals(0, r.level)
            assertEquals(Disposition.MONITOR, r.disposition)
            assertTrue(Action.PULSE_DOPPLER_CHECK in r.actions)
        }
        // A captured toe pulse never lowers a Refer.
        assertEquals(Disposition.REFER, decide(base.copy(pulsesFelt = Answer.NO)).disposition)
    }

    @Test fun pulsesNotFeltCountsAsPad() {
        val r = decide(base.copy(pulsesFelt = Answer.NO))
        assertEquals(Finding.PRESENT, r.pad); assertEquals(1, r.level)
    }

    @Test fun lopsPlusPadIsRisk2() {
        val r = decide(base.copy(thresholdLevel = lopsNerve, pulsesFelt = Answer.NO))
        assertEquals(2, r.level)
        assertTrue(Action.MONOFILAMENT_EXAM in r.actions && Action.PULSE_DOPPLER_CHECK in r.actions)
        assertEquals(today.plusMonths(3), r.nextCheck)
    }

    @Test fun lopsPlusDeformityIsRisk2() {
        val r = decide(base.copy(thresholdLevel = lopsNerve, deformities = setOf(Deformity.CLAW_HAMMER_TOES)))
        assertEquals(2, r.level); assertTrue(r.deformity)
        assertTrue(Action.FOOTWEAR_DEFORMITY_REVIEW in r.actions)
    }

    @Test fun padPlusDeformityIsRisk2() =
        assertEquals(2, decide(base.copy(pulsesFelt = Answer.NO, deformities = setOf(Deformity.CHARCOT))).level)

    @Test fun deformityAloneIsRisk0ButMonitor() {
        val r = decide(base.copy(deformities = setOf(Deformity.BUNION)))
        assertEquals(0, r.level); assertEquals(Disposition.MONITOR, r.disposition)
    }

    @Test fun lopsPlusUlcerIsRisk3() {
        val r = decide(base.copy(thresholdLevel = lopsNerve, pastUlcer = true))
        assertEquals(3, r.level); assertEquals(today.plusMonths(1), r.nextCheck)
    }

    @Test fun padPlusAmputationIsRisk3() = assertEquals(3, decide(base.copy(pulsesFelt = Answer.NO, pastAmputation = true)).level)

    @Test fun lopsPlusKidneyFailureIsRisk3() = assertEquals(3, decide(base.copy(thresholdLevel = lopsNerve, kidneyFailure = true)).level)

    @Test fun risk3BeatsRisk2() =
        assertEquals(3, decide(base.copy(thresholdLevel = lopsNerve, pulsesFelt = Answer.NO, deformities = setOf(Deformity.BUNION), kidneyFailure = true)).level)

    @Test fun historyWithoutLopsOrPadIsRisk0ButStillReferred() {
        val r = decide(base.copy(pastUlcer = true))
        assertEquals(0, r.level)
        assertEquals(Disposition.REFER, r.disposition)
    }

    @Test fun kidneyAloneIsRisk0Monitor() {
        val r = decide(base.copy(kidneyFailure = true))
        assertEquals(0, r.level); assertEquals(Disposition.MONITOR, r.disposition)
    }

    @Test fun activeWoundRefersNow() {
        val r = decide(base.copy(activeWound = true))
        assertEquals(Disposition.REFER_NOW, r.disposition)
        assertEquals(Action.WOUND_REFER_NOW, r.actions.first())
        assertEquals(today, r.nextCheck)
    }

    @Test fun borderlineNerveAtRisk0IsMonitor() {
        val r = decide(base.copy(thresholdLevel = 24.0))
        assertEquals(0, r.level); assertEquals(Finding.ABSENT, r.lops)
        assertEquals(Disposition.MONITOR, r.disposition)
        assertEquals(Category.MONITOR, r.nerve.category)
        assertEquals(today.plusMonths(3), r.nextCheck)
    }

    @Test fun nerveRepeatFirstAttempt() {
        val r = decide(base.copy(nerveOutcome = TestOutcome.UNRELIABLE, thresholdLevel = null))
        assertEquals(Finding.UNKNOWN, r.lops)
        assertEquals(Disposition.REPEAT, r.disposition)
        assertTrue(r.levelIsMinimum)
        assertTrue(Action.REPEAT_NERVE_TEST in r.actions)
        assertEquals(today, r.nextCheck)
    }

    @Test fun nerveFailedAfterRepeatNeedsMonofilament() {
        val r = decide(base.copy(nerveOutcome = TestOutcome.CANNOT_TEST, thresholdLevel = null, isRepeatAttempt = true))
        assertEquals(Finding.UNKNOWN, r.lops)
        assertEquals(Disposition.MONITOR, r.disposition)
        assertTrue(Action.MONOFILAMENT_EXAM in r.actions)
    }

    @Test fun unsurePulsesAreUnknownAndNeedAPulseCheck() {
        val r = decide(base.copy(pulsesFelt = Answer.NOT_SURE))
        assertEquals(Finding.UNKNOWN, r.pad)
        assertTrue(r.levelIsMinimum)
        assertEquals(Disposition.MONITOR, r.disposition)
        assertTrue(Action.PULSE_DOPPLER_CHECK in r.actions)
    }

    @Test fun pulsesNotAskedIsUnknown() {
        val r = decide(base.copy(pulsesFelt = null))
        assertEquals(Finding.UNKNOWN, r.pad)
        assertTrue(Action.PULSE_DOPPLER_CHECK in r.actions)
    }

    @Test fun lopsWithUnknownPadIsMinimumWhenItCouldRise() {
        val r = decide(base.copy(thresholdLevel = lopsNerve, pulsesFelt = Answer.NOT_SURE))
        assertEquals(1, r.level); assertTrue(r.levelIsMinimum)
        assertEquals(Disposition.REFER, r.disposition)
    }

    @Test fun symptomsWithNormalNerveAreMonitor() {
        val r = decide(base.copy(numbness = true))
        assertEquals(0, r.level); assertEquals(Disposition.MONITOR, r.disposition)
    }

    @Test fun dailyFootCheckIsAlwaysLast() {
        for (i in listOf(base, base.copy(activeWound = true), base.copy(thresholdLevel = lopsNerve, pastUlcer = true)))
            assertEquals(Action.DAILY_FOOT_CHECK, decide(i).actions.last())
    }

    @Test fun uncertainSymptomsNeedAssessment() {
        val d = decide(base.copy(symptomsUncertain = true))
        assertEquals(Status.MONITOR,d.status)
        assertTrue(d.incomplete && Action.MONOFILAMENT_EXAM in d.actions)
    }

    @Test fun repeatCannotHideAPulseReferralOrPhotoReview() {
        val retry = base.copy(nerveOutcome = TestOutcome.UNRELIABLE, thresholdLevel = null)
        assertEquals(Status.REFER, decide(retry.copy(pulsesFelt = Answer.NO)).status)
        assertEquals(Status.REFER, decide(retry.copy(pastUlcer = true)).status)
        val photo = decide(retry.copy(photoFlag = true))
        assertEquals(Status.MONITOR,photo.status)
        assertTrue(Action.WOUND_REFER_NOW in photo.actions && Action.REPEAT_NERVE_TEST in photo.actions)
    }

    @Test fun invalidThresholdIsNeverNormal() {
        for (bad in listOf(Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, -1.0)) {
            val d = decide(base.copy(thresholdLevel = bad))
            assertTrue(d.incomplete && d.status != Status.NORMAL)
        }
    }

    @Test fun completedBelowRangePreservesUnknownAndIndependentReferral() {
        val input = base.copy(thresholdLevel = -8.36, acceptedNerveTrials = 30)
        val d = decide(input)
        assertEquals(Status.MONITOR, d.status)
        assertTrue(d.incomplete && d.lops == Finding.UNKNOWN)
        assertTrue(Action.MONOFILAMENT_EXAM in d.actions && Action.REPEAT_NERVE_TEST !in d.actions)
        assertEquals(Disposition.REFER_NOW, decide(input.copy(activeWound = true)).disposition)
        assertEquals(Disposition.REPEAT, decide(input.copy(acceptedNerveTrials = 1)).disposition)
        assertEquals(Disposition.REPEAT, decide(input.copy(thresholdLevel = Double.NaN)).disposition)
    }
}
