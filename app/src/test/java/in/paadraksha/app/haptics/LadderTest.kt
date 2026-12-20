package `in`.paadraksha.app.haptics

import `in`.paadraksha.app.config.TestConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Duty-cycle ladder building on synthetic energy curves. */
class LadderTest {
    private val floor = 0.002
    private val cands = LadderBuilder.candidates()

    private fun measured(f: (DutyPattern) -> Double) = cands.map { MeasuredPattern(it, f(it)) }

    private fun assertStrictlyIncreasing(l: List<MeasuredPattern>) {
        for (i in 1 until l.size) assertTrue("step $i", l[i].energyRise > l[i - 1].energyRise)
    }

    @Test fun candidatesAreValid() {
        assertTrue(cands.size >= 25)
        assertTrue(cands.all { it.onMs >= 2 })
        assertTrue(cands.any { it.isContinuous })
    }

    @Test fun monotonicCurveGivesFullLadder() {
        val l = LadderBuilder.build(measured { 0.001 + 0.2 * it.duty * it.duty }, floor)
        assertStrictlyIncreasing(l)
        assertTrue("size ${l.size}", l.size >= 12)
        assertEquals(DutyPattern(450, 0), l.last().pattern)
    }

    @Test fun flatCurveCollapsesToOneLevel() {
        val l = LadderBuilder.build(measured { 0.05 }, floor)
        assertEquals(1, l.size)
    }

    @Test fun belowNoiseFloorIsDropped() {
        val l = LadderBuilder.build(measured { if (it.duty < 0.3) 0.0005 else 0.01 + it.duty * 0.1 }, floor)
        assertTrue(l.all { it.energyRise >= floor })
        assertTrue(l.none { it.pattern.duty < 0.3 })
    }

    @Test fun nonMonotonicCurveIsReorderedAndDeduplicated() {
        // Energy that goes up and down with duty (e.g. motor resonance effects).
        val l = LadderBuilder.build(measured { 0.01 + 0.05 * kotlin.math.abs(kotlin.math.sin(it.duty * 7)) + it.onMs * 1e-5 }, floor)
        assertStrictlyIncreasing(l)
        for (i in 1 until l.size) assertTrue(l[i].energyRise >= l[i - 1].energyRise * 1.05)
    }

    @Test fun tooFewLevelsIsLimited() {
        // Only three distinct energy plateaus.
        val l = LadderBuilder.build(measured { if (it.duty < 0.3) 0.01 else if (it.duty < 0.7) 0.02 else 0.04 }, floor)
        val ladder = DutyCycleLadder(l, TestConfig.Default.minFullLadderLevels)
        assertEquals(3, ladder.count)
        assertTrue(ladder.limited)
    }

    @Test fun capsAtMaxLevels() {
        val many = (1..100).map { MeasuredPattern(DutyPattern(it, 100), 0.01 * Math.pow(1.1, it.toDouble())) }
        val l = LadderBuilder.build(many, floor, maxLevels = 40)
        assertTrue(l.size <= 40)
        assertStrictlyIncreasing(l)
        assertEquals(many.last(), l.last())
    }

    @Test fun dutyWaveformMatchesEnvelope() {
        val w = BuzzWaveform.dutyCycle(DutyPattern(4, 16), 450)
        assertEquals(450L, w.totalMs)
        assertTrue(w.amplitudes.all { it == 0 || it == 255 })
        assertEquals(255, w.amplitudes.first())
        val on = w.timings.indices.filter { w.amplitudes[it] == 255 }.sumOf { w.timings[it] }
        assertEquals(0.2, on / 450.0, 0.02)
        assertEquals(450L, BuzzWaveform.dutyCycle(DutyPattern(450, 0), 450).totalMs)
    }

    @Test fun configRescalesForShortLadder() {
        val c = TestConfig.Default.forLadder(14)
        assertEquals(14, c.levelCount)
        assertEquals(TestConfig.Default.priorMeanLevel * 13 / 39, c.priorMeanLevel, 1e-9)
        assertEquals(39.0, TestConfig.Default.toStandardLevel(13.0, 14), 1e-9)
        assertEquals(20.0, TestConfig.Default.toStandardLevel(20.0, 40), 1e-9)
    }
}
