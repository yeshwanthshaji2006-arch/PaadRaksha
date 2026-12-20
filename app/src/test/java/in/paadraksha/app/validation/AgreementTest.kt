package `in`.paadraksha.app.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.math.sqrt

/** The agreement arithmetic, checked by hand, and the "not enough data" rule. Test values only; not measurements. */
class AgreementTest {

    @Test fun pulseRateNeedsFivePairs() {
        val four = Agreement.pulseRate(List(4) { 70.0 to 72.0 })
        assertEquals(4, four.n)
        assertNull(four.mae); assertNull(four.bias); assertNull(four.rmse); assertNull(four.loaLow); assertNull(four.loaHigh)
    }

    @Test fun pulseRateErrorsByHand() {
        // differences (app − reference): +2, −2, +4, 0, +1
        val r = Agreement.pulseRate(listOf(72.0 to 70.0, 68.0 to 70.0, 84.0 to 80.0, 60.0 to 60.0, 91.0 to 90.0))
        assertEquals(5, r.n)
        assertEquals(1.8, r.mae!!, 1e-9)
        assertEquals(1.0, r.bias!!, 1e-9)
        assertEquals(sqrt(25.0 / 5), r.rmse!!, 1e-9)
        // limits of agreement need ten pairs
        assertNull(r.loaLow); assertNull(r.loaHigh)
    }

    @Test fun limitsOfAgreementFromTenPairs() {
        val d = listOf(1.0, -1.0, 2.0, -2.0, 3.0, -3.0, 0.0, 0.0, 1.0, -1.0)
        val r = Agreement.pulseRate(d.map { (70.0 + it) to 70.0 })
        val sd = sqrt(d.sumOf { it * it } / 9)
        assertEquals(0.0, r.bias!!, 1e-9)
        assertEquals(-1.96 * sd, r.loaLow!!, 1e-9)
        assertEquals(1.96 * sd, r.loaHigh!!, 1e-9)
    }

    @Test fun classificationCountsAndMinimums() {
        // 6 reference-positive (5 caught), 4 reference-negative (3 correct)
        val pairs = List(5) { true to true } + listOf(false to true) + List(3) { false to false } + listOf(true to false)
        val c = Agreement.classification(pairs)
        assertEquals(10, c.n); assertEquals(5, c.truePositive); assertEquals(1, c.falseNegative)
        assertEquals(3, c.trueNegative); assertEquals(1, c.falsePositive)
        assertEquals(0.8, c.agreement!!, 1e-9)
        assertEquals(5.0 / 6, c.sensitivity!!, 1e-9)
        // only 4 reference-negative cases: specificity is not shown
        assertNull(c.specificity)
    }

    @Test fun nothingIsShownFromTooFewPairs() {
        val c = Agreement.classification(listOf(true to true, false to false))
        assertNull(c.agreement); assertNull(c.sensitivity); assertNull(c.specificity)
        assertNull(Agreement.repeatability(listOf(10.0 to 12.0)).meanAbsDiff)
        assertNull(Agreement.proposeCutoffs(List(9) { 30.0 to true } + List(30) { 10.0 to false }))
    }

    @Test fun repeatabilityByHand() {
        val r = Agreement.repeatability(listOf(10.0 to 12.0, 20.0 to 19.0, 15.0 to 15.0, 30.0 to 33.0, 8.0 to 7.0))
        assertEquals(5, r.n)
        assertEquals(1.4, r.meanAbsDiff!!, 1e-9)
        assertEquals(3.0, r.maxAbsDiff!!, 1e-9)
        assertTrue(r.sdDiff!! > 0)
    }

    @Test fun referenceFindingFromTheExam() {
        assertNull(Agreement.referenceLops(null, null, null))
        assertEquals(false, Agreement.referenceLops(3, 3, null))
        assertEquals(true, Agreement.referenceLops(3, 2, null))
        assertEquals(true, Agreement.referenceLops(3, 3, false))
        assertEquals(false, Agreement.referenceLops(null, null, true))
        assertEquals(true, Agreement.referenceLops(null, null, false))
    }

    @Test fun cutoffsSeparateTheTwoGroups() {
        val neg = (1..12).map { 8.0 + it to false }      // 9..20
        val pos = (1..12).map { 24.0 + it to true }      // 25..36
        val c = Agreement.proposeCutoffs(neg + pos)
        assertNotNull(c)
        assertEquals(22.5, c!!.referAbove, 1e-9)
        assertEquals(22.5, c.normalMax, 1e-9)
        assertEquals(1.0, c.sensitivity, 1e-9); assertEquals(1.0, c.specificity, 1e-9)
        assertEquals(12, c.positives); assertEquals(12, c.negatives)
    }

    @Test fun overlappingGroupsGiveALowerNormalCutoff() {
        val neg = (1..12).map { 8.0 + it to false }                       // 9..20
        val pos = listOf(15.5 to true) + (1..11).map { 24.0 + it to true }  // one low positive
        val c = Agreement.proposeCutoffs(neg + pos)!!
        // Normal range ends just below the lowest reference-positive case.
        assertEquals(15.25, c.normalMax, 1e-9)
        assertTrue(c.referAbove >= c.normalMax)
        assertTrue(c.sensitivity < 1.0 || c.specificity < 1.0)
    }

    @Test fun repeatPairsNeedSameIdFootAndDay() {
        val zone = ZoneId.of("UTC")
        val day = 86_400_000L
        val runs = listOf(
            Agreement.NerveRun("7", "LEFT", 1_000, 10.0),
            Agreement.NerveRun("7", "LEFT", 2_000, 12.0),
            Agreement.NerveRun("7", "LEFT", 3_000, 11.0),
            Agreement.NerveRun("7", "RIGHT", 4_000, 30.0),   // other foot
            Agreement.NerveRun("8", "LEFT", 5_000, 20.0),    // other person
            Agreement.NerveRun("7", "LEFT", day + 1_000, 14.0), // next day
        )
        assertEquals(listOf(10.0 to 12.0, 12.0 to 11.0), Agreement.repeatPairs(runs, zone))
    }
}
