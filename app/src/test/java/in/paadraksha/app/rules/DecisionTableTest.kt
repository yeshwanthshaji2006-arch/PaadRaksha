package `in`.paadraksha.app.rules

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.psychophysics.TestOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The full decision table: nerve (ok / reduced / can't test / unreliable, first try and after a
 * repeat) x camera toe pulse (ok / flat / one-sided / can't test) x photo (clear / mark / skipped).
 * Every cell is checked against an expected result written out independently of RiskEngine.
 * Foot pulses felt by the worker, no history, no foot shape changes.
 */
class DecisionTableTest {
    private val cfg = TestConfig.Default
    private val today = LocalDate.of(2026, 12, 17)

    enum class Nerve { OK, REDUCED, CANT_TEST, CANT_TEST_AFTER_REPEAT, UNRELIABLE, UNRELIABLE_AFTER_REPEAT }
    enum class Pulse(val r: ToePulseResult) { OK(ToePulseResult.CAPTURED), FLAT(ToePulseResult.FLAT), ONE_SIDED(ToePulseResult.ONE_SIDED), CANT_TEST(ToePulseResult.CANNOT_READ), SKIPPED(ToePulseResult.NOT_DONE) }
    enum class Photo { CLEAR, MARK, SKIPPED }

    /** null = "repeat the test", not a result. */
    private fun expected(n: Nerve, p: Pulse, ph: Photo): Status? = when {
        ph == Photo.MARK -> Status.REFER
        n == Nerve.CANT_TEST || n == Nerve.UNRELIABLE -> null
        n == Nerve.REDUCED -> Status.REFER
        n == Nerve.OK && p == Pulse.OK && ph == Photo.CLEAR -> Status.NORMAL
        else -> Status.MONITOR
    }

    private fun decide(n: Nerve, p: Pulse, ph: Photo): RiskDecision {
        val (outcome, level, repeat) = when (n) {
            Nerve.OK -> Triple(TestOutcome.OK, 12.0, false)
            Nerve.REDUCED -> Triple(TestOutcome.OK, 33.0, false)
            Nerve.CANT_TEST -> Triple(TestOutcome.CANNOT_TEST, null, false)
            Nerve.CANT_TEST_AFTER_REPEAT -> Triple(TestOutcome.CANNOT_TEST, null, true)
            Nerve.UNRELIABLE -> Triple(TestOutcome.UNRELIABLE, null, false)
            Nerve.UNRELIABLE_AFTER_REPEAT -> Triple(TestOutcome.UNRELIABLE, null, true)
        }
        return RiskEngine.decide(
            RiskInput(
                nerveOutcome = outcome, acceptedNerveTrials = 30, thresholdLevel = level, isRepeatAttempt = repeat, pulsesFelt = Answer.YES,
                activeWound = ph == Photo.MARK, toePulse = p.r, photoDone = ph != Photo.SKIPPED,
            ),
            cfg, today,
        )
    }

    @Test fun everyCellMatchesTheTable() {
        var cells = 0
        for (n in Nerve.entries) for (p in Pulse.entries) for (ph in Photo.entries) {
            val r = decide(n, p, ph)
            assertEquals("nerve=$n pulse=$p photo=$ph", expected(n, p, ph), r.status)
            cells++
        }
        assertEquals(6 * 5 * 3, cells)
    }

    @Test fun cantTestNeverBecomesNormal() {
        for (n in Nerve.entries) for (p in Pulse.entries) for (ph in Photo.entries) {
            val anyMissing = n != Nerve.OK && n != Nerve.REDUCED || p == Pulse.CANT_TEST || p == Pulse.SKIPPED || ph == Photo.SKIPPED
            if (anyMissing) assertNotEquals("nerve=$n pulse=$p photo=$ph", Status.NORMAL, decide(n, p, ph).status)
        }
    }

    @Test fun flatOrOneSidedPulseNeverNormalAndAsksForPulseCheck() {
        for (n in Nerve.entries) for (p in listOf(Pulse.FLAT, Pulse.ONE_SIDED)) for (ph in Photo.entries) {
            val r = decide(n, p, ph)
            assertNotEquals("nerve=$n pulse=$p photo=$ph", Status.NORMAL, r.status)
            assertTrue("nerve=$n pulse=$p photo=$ph", Action.PULSE_DOPPLER_CHECK in r.actions || r.status == null)
        }
    }

    @Test fun unreliableNerveTestAsksToRepeatThenMonitors() {
        val first = decide(Nerve.UNRELIABLE, Pulse.OK, Photo.CLEAR)
        assertEquals(Disposition.REPEAT, first.disposition); assertEquals(null, first.status)
        assertEquals(Status.MONITOR, decide(Nerve.UNRELIABLE_AFTER_REPEAT, Pulse.OK, Photo.CLEAR).status)
    }

    /** False alarms above 20 % of blank trials make the nerve test UNRELIABLE (TestConfig default). */
    @Test fun falseAlarmLimitIsTwentyPercent() = assertEquals(0.20, cfg.falseAlarmUnreliable, 1e-9)

    @Test fun markAlwaysRefersToday() {
        for (n in Nerve.entries) for (p in Pulse.entries) {
            val r = decide(n, p, Photo.MARK)
            assertEquals(Disposition.REFER_NOW, r.disposition); assertEquals(today, r.nextCheck)
            assertEquals(Action.WOUND_REFER_NOW, r.actions.first())
        }
    }

    @Test fun safetyLinesAlwaysPresent() {
        for (n in Nerve.entries) for (p in Pulse.entries) for (ph in Photo.entries) {
            val r = decide(n, p, ph)
            assertEquals(Action.DAILY_FOOT_CHECK, r.actions.last())
            if (r.status == Status.REFER && n == Nerve.REDUCED) assertTrue(Action.MONOFILAMENT_EXAM in r.actions)
        }
    }
}
