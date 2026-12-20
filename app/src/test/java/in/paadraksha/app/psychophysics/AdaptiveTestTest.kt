package `in`.paadraksha.app.psychophysics

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.sensing.TrialVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/** Simulated observers with known thresholds drive the real AdaptiveTest/QUEST code. */
class AdaptiveTestTest {
    private val config = TestConfig.Default

    private class Observer(val threshold: Double, val falseAlarm: Double = 0.02, val slope: Double = 0.55, val lapse: Double = 0.03, val guessAll: Double? = null) {
        fun responds(level: Int?, r: Random): Boolean {
            guessAll?.let { return r.nextDouble() < it }
            if (level == null) return r.nextDouble() < falseAlarm
            val p = falseAlarm + (1 - falseAlarm - lapse) / (1 + exp(-slope * (level - threshold)))
            return r.nextDouble() < p
        }
    }

    private fun simulate(obs: Observer, seed: Int, cfg: TestConfig = config, movedProb: Double = 0.0): AdaptiveTest {
        val r = Random(seed)
        val t = AdaptiveTest(cfg, Random(seed + 1000))
        var guard = 0
        while (true) {
            val spec = t.next() ?: break
            val verdict = if (r.nextDouble() < movedProb) TrialVerdict.MOVED else TrialVerdict.OK
            val resp = if (obs.responds(spec.level, r)) Response.FELT else Response.NOT_FELT
            t.submit(spec, resp, verdict)
            check(++guard < 500) { "runaway test" }
        }
        return t
    }

    @Test fun convergesToKnownThresholds() {
        for (true_ in listOf(8.0, 15.0, 22.0, 30.0)) {
            val errors = (0 until 60).map { s -> simulate(Observer(true_), s).result().thresholdLevel - true_ }
            val mae = errors.map { abs(it) }.average()
            val within4 = errors.count { abs(it) <= 4.0 } / errors.size.toDouble()
            assertTrue("threshold $true_: mean abs error $mae", mae <= 2.5)
            assertTrue("threshold $true_: only ${within4 * 100}% within 4 levels", within4 >= 0.85)
        }
    }

    @Test fun reliableObserverIsMostlyOk() {
        val ok = (0 until 60).count { simulate(Observer(15.0), it).result().outcome == TestOutcome.OK }
        assertTrue("only $ok/60 OK", ok >= 54)
    }

    @Test fun guessingObserverIsFlaggedUnreliable() {
        // Taps on half of all trials regardless of the buzz.
        val flagged = (0 until 100).count { simulate(Observer(15.0, guessAll = 0.5), it).result().outcome == TestOutcome.UNRELIABLE }
        assertTrue("only $flagged/100 flagged", flagged >= 85)
    }

    @Test fun stopsBetweenMinAndMaxTrials() {
        repeat(40) { s ->
            val r = simulate(Observer(18.0), s).result()
            assertTrue(r.acceptedTrials in config.minTrials..config.maxTrials)
        }
    }

    @Test fun stopsEarlyWhenIntervalIsNarrow() {
        // A very consistent observer (steep, no lapses) lets the 95% interval shrink before maxTrials.
        val cfg = config.copy(psychometricSlope = 2.0, lapseRate = 0.01)
        val early = (0 until 30).count { s ->
            simulate(Observer(15.0, falseAlarm = 0.0, slope = 2.0, lapse = 0.0), s, cfg).result().acceptedTrials < cfg.maxTrials
        }
        assertTrue("only $early/30 stopped early", early >= 20)
    }

    @Test fun stopRuleUsesIntervalWidth() {
        val t = simulate(Observer(15.0), 3)
        val r = t.result()
        assertTrue(r.acceptedTrials == config.maxTrials || (r.ci95High - r.ci95Low) <= config.ci95MaxWidthLevels + 1e-9)
    }

    @Test fun blankTrialsAreAbout15To20Percent() {
        val plan = AdaptiveTest.planBlanks(config, Random(7))
        val frac = plan.size.toDouble() / config.maxTrials
        assertTrue("fraction $frac", frac in 0.13..0.22)
        assertTrue(plan.none { it < 2 })
        assertTrue(plan.none { (it + 1) in plan })
        assertTrue(plan.count { it < config.minTrials } >= 3)
    }

    @Test fun movementRepeatsDoNotCountAndTooManyMeansCannotTest() {
        val r = simulate(Observer(15.0), 1, movedProb = 0.9).result()
        assertEquals(TestOutcome.CANNOT_TEST, r.outcome)
    }

    @Test fun occasionalMovementIsRepeatedButTestCompletes() {
        val r = simulate(Observer(15.0), 2, movedProb = 0.1).result()
        assertTrue(r.repeats > 0)
        assertEquals(TestOutcome.OK, r.outcome)
    }

    @Test fun practiceTrialComesFirstAndDoesNotCount() {
        val t = AdaptiveTest(config, Random(1), practiceLevel = 30)
        val p = t.next()!!
        assertTrue(p.isPractice)
        t.submit(p, Response.FELT, TrialVerdict.OK)
        assertEquals(0, t.accepted)
        assertTrue(!t.next()!!.isPractice)
    }

    @Test fun demoModeRunsTwelveTrials() {
        val r = simulate(Observer(15.0), 5, TestConfig.Demo).result()
        assertEquals(12, r.acceptedTrials)
        assertTrue(r.blankTrials >= 2)
    }

    @Test fun responseClassifierTiming() {
        val on = 1_000_000_000L
        fun ms(v: Long) = on + v * 1_000_000L
        assertEquals(Response.TOO_FAST, ResponseClassifier.classify(on, ms(100), null, config))
        assertEquals(Response.FELT, ResponseClassifier.classify(on, ms(150), null, config))
        assertEquals(Response.FELT, ResponseClassifier.classify(on, ms(1900), null, config))
        assertEquals(Response.NOT_FELT, ResponseClassifier.classify(on, ms(2500), null, config))
        assertEquals(Response.NOT_FELT, ResponseClassifier.classify(on, null, null, config))
        assertEquals(Response.TOO_FAST, ResponseClassifier.classify(on, ms(400), on - 50_000_000L, config))
    }

    @Test fun tooFastResponseIsRepeated() {
        val t = AdaptiveTest(config, Random(1))
        val s = t.next()!!
        assertEquals(TrialFeedback.REPEAT_TOO_FAST, t.submit(s, Response.TOO_FAST, TrialVerdict.OK))
        val again = t.next()!!
        assertEquals(s.position, again.position)
        assertEquals(2, again.attempt)
        assertEquals(0, t.accepted)
    }

    @Test fun finishedTestReturnsNull() {
        val t = simulate(Observer(10.0), 9)
        assertNull(t.next())
    }
}
