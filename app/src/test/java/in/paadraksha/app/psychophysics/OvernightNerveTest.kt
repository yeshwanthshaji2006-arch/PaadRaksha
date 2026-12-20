package `in`.paadraksha.app.psychophysics

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.sensing.TrialVerdict
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class OvernightNerveTest {
    private val base = TestConfig.Default

    @Test fun deterministicObserversAcrossLadders() {
        for (levels in listOf(4, 7, 12, 40)) for (seed in 0..7) for (kind in 0..4) {
            val cfg = base.forLadder(levels)
            val observer = Random(500 + seed)
            val run = AdaptiveTest(cfg, Random(seed), practiceLevel = levels / 2)
            var presentations = 0
            while (true) {
                val spec = run.next() ?: break
                assertTrue(++presentations <= cfg.maxTrials + cfg.maxTotalRepeats + 3)
                val level = spec.level
                val felt = when (kind) {
                    0 -> level != null
                    1 -> false
                    2 -> level != null && level >= levels / 2
                    3 -> true
                    else -> observer.nextBoolean()
                }
                run.submit(spec, if (felt) Response.FELT else Response.NOT_FELT, TrialVerdict.OK)
                if (spec.isPractice) assertEquals(0, run.accepted)
            }
            val r = run.result()
            assertTrue(r.thresholdLevel.isFinite())
            assertTrue(r.acceptedTrials in cfg.minTrials..cfg.maxTrials)
            assertTrue(r.blankTrials > 0)
            assertNull(run.next())
            when (kind) {
                0 -> { assertEquals(TestOutcome.OK, r.outcome); assertTrue(r.thresholdLevel < 0) }
                1 -> assertTrue(base.toStandardLevel(r.thresholdLevel, levels) > base.referAboveLevel)
                2 -> assertEquals(TestOutcome.OK, r.outcome)
                3 -> assertEquals(TestOutcome.UNRELIABLE, r.outcome)
            }
        }
    }

    @Test fun badQualityTerminatesWithoutThresholdClaim() {
        for (verdict in TrialVerdict.entries) {
            val run = AdaptiveTest(base, Random(94))
            var n = 0
            while (true) {
                val spec = run.next() ?: break
                assertTrue(++n <= base.maxTotalRepeats + 1)
                run.submit(spec, if (verdict == TrialVerdict.OK) Response.TOO_FAST else Response.FELT, verdict)
            }
            assertEquals(TestOutcome.CANNOT_TEST, run.result().outcome)
            assertEquals(0, run.accepted)
        }
    }

    @Test fun firstTapWinsAndDelayedTapCannotCount() {
        val t = 9_000_000_000L
        fun classify(vararg ms: Long) = ResponseClassifier.classify(t,
            ms.filter { it >= 0 }.minOrNull()?.let { t + it * 1_000_000L },
            ms.filter { it < 0 }.minOrNull()?.let { t + it * 1_000_000L }, base)
        assertEquals(Response.TOO_FAST, classify(-2, 350))
        assertEquals(Response.TOO_FAST, classify(base.tooFastMs - 1, 400))
        assertEquals(Response.FELT, classify(base.tooFastMs, 450))
        assertEquals(Response.FELT, classify(base.responseWindowMs))
        assertEquals(Response.NOT_FELT, classify(base.responseWindowMs + 1))
        assertEquals(Response.NOT_FELT, classify())
    }
}
