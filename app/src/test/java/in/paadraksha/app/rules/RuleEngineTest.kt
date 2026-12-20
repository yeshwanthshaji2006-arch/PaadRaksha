package `in`.paadraksha.app.rules

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.psychophysics.TestOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Every branch of the fixed rule table. */
class RuleEngineTest {
    private val cfg = TestConfig.Default
    private val today = LocalDate.of(2026, 12, 14)
    private val base = RuleInput(TestOutcome.OK, 12.0, false, false, false, false, false, false)
    private fun decide(i: RuleInput) = RuleEngine.decide(i, cfg, today)

    @Test fun normal() {
        val d = decide(base)
        assertEquals(Category.NORMAL, d.category)
        assertEquals(today.plusMonths(12), d.nextCheck)
        assertFalse(d.needsClinicianExam)
    }

    @Test fun normalAtExactCutoff() = assertEquals(Category.NORMAL, decide(base.copy(thresholdLevel = cfg.normalMaxLevel)).category)

    @Test fun normalWithoutPhoto() = assertEquals(Category.NORMAL, decide(base.copy(woundFlag = null)).category)

    @Test fun borderlineIsMonitor() {
        val d = decide(base.copy(thresholdLevel = 24.0))
        assertEquals(Category.MONITOR, d.category)
        assertEquals(listOf(Reason.THRESHOLD_BORDERLINE), d.reasons)
        assertEquals(today.plusMonths(3), d.nextCheck)
        assertTrue(d.needsClinicianExam)
    }

    @Test fun referAtExactCutoffIsStillMonitor() = assertEquals(Category.MONITOR, decide(base.copy(thresholdLevel = cfg.referAboveLevel)).category)

    @Test fun highThresholdIsRefer() {
        val d = decide(base.copy(thresholdLevel = 31.0))
        assertEquals(Category.REFER, d.category)
        assertTrue(Reason.THRESHOLD_HIGH in d.reasons)
        assertEquals(today.plusDays(14), d.nextCheck)
        assertTrue(d.needsClinicianExam)
    }

    @Test fun thresholdAboveRangeIsRefer() = assertEquals(Category.REFER, decide(base.copy(thresholdLevel = 44.0)).category)

    @Test fun photoAloneMonitors() {
        val d = decide(base.copy(woundFlag = true))
        assertEquals(Category.MONITOR, d.category)
        assertEquals(listOf(Reason.WOUND_FLAG), d.reasons)
    }

    @Test fun pastUlcerIsRefer() = assertEquals(Category.REFER, decide(base.copy(pastUlcer = true)).category)

    @Test fun pastAmputationIsRefer() = assertEquals(Category.REFER, decide(base.copy(pastAmputation = true)).category)

    @Test fun referReasonsCombine() {
        val d = decide(base.copy(pastUlcer = true, woundFlag = true, thresholdLevel = 35.0))
        assertEquals(setOf(Reason.PAST_ULCER, Reason.WOUND_FLAG, Reason.THRESHOLD_HIGH), d.reasons.toSet())
    }

    @Test fun referWinsEvenWhenTestFailed() {
        val d = decide(base.copy(outcome = TestOutcome.CANNOT_TEST, thresholdLevel = null, pastAmputation = true))
        assertEquals(Category.REFER, d.category)
    }

    @Test fun unreliableFirstAttemptIsRepeat() {
        val d = decide(base.copy(outcome = TestOutcome.UNRELIABLE))
        assertEquals(Category.REPEAT, d.category)
        assertEquals(listOf(Reason.UNRELIABLE_FIRST), d.reasons)
        assertEquals(today, d.nextCheck)
    }

    @Test fun cannotTestFirstAttemptIsRepeat() {
        val d = decide(base.copy(outcome = TestOutcome.CANNOT_TEST))
        assertEquals(Category.REPEAT, d.category)
        assertEquals(listOf(Reason.CANNOT_TEST_FIRST), d.reasons)
    }

    @Test fun notRunIsRepeat() = assertEquals(Category.REPEAT, decide(base.copy(outcome = null, thresholdLevel = null)).category)

    @Test fun unreliableAfterRepeatIsMonitor() {
        val d = decide(base.copy(outcome = TestOutcome.UNRELIABLE, isRepeatAttempt = true))
        assertEquals(Category.MONITOR, d.category)
        assertEquals(listOf(Reason.UNRELIABLE_AFTER_REPEAT), d.reasons)
        assertTrue(d.needsClinicianExam)
    }

    @Test fun cannotTestAfterRepeatIsMonitor() {
        val d = decide(base.copy(outcome = TestOutcome.CANNOT_TEST, isRepeatAttempt = true))
        assertEquals(Category.MONITOR, d.category)
        assertEquals(listOf(Reason.CANNOT_TEST_AFTER_REPEAT), d.reasons)
    }

    @Test fun symptomsWithNormalThresholdIsMonitor() {
        assertEquals(Category.MONITOR, decide(base.copy(numbness = true)).category)
        val d = decide(base.copy(burning = true))
        assertEquals(Category.MONITOR, d.category)
        assertTrue(Reason.SYMPTOMS in d.reasons)
    }

    @Test fun symptomsDoNotLowerRefer() = assertEquals(Category.REFER, decide(base.copy(numbness = true, thresholdLevel = 33.0)).category)
}
