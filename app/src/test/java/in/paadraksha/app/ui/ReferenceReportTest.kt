package `in`.paadraksha.app.ui

import `in`.paadraksha.app.data.NerveReference
import `in`.paadraksha.app.data.PulsePairRow
import `in`.paadraksha.app.data.Screening
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reference report uses stored pairs only and says "not enough data" instead of a number. Test rows only. */
class ReferenceReportTest {
    private fun screening(id: Long, level: Double?, outcome: String = "OK", demo: Boolean = false, pid: String = "1", at: Long = id * 1000) = Screening(
        id = id, patientId = pid, foot = "LEFT", createdAtMillis = at, pastUlcer = false, pastAmputation = false,
        numbness = false, burning = false, outcome = outcome, thresholdLevel = level, thresholdAmplitude = null,
        ci95Low = null, ci95High = null, acceptedTrials = 24, blankTrials = 5, falseAlarms = 0, repeats = 0,
        woundFlag = null, woundScore = null, category = "NORMAL", reasons = "", nextCheckIso = "2027-01-01", isDemo = demo,
        deviceModel = "test phone",
    )
    private fun ref(sid: Long, lops: Boolean, at: Long = 1) = NerveReference(screeningId = sid, createdAtMillis = at, monofilamentSitesTested = 3, monofilamentSitesFelt = if (lops) 1 else 3, referenceLops = lops)

    @Test fun emptyDatabaseShowsNoNumbers() {
        val d = ReferenceReport.build(emptyList(), emptyList(), emptyList(), 0, 27.0)
        assertEquals(0, d.pulse.n); assertEquals(0, d.nerve.n); assertEquals(0, d.repeat.n)
        for ((name, value, _) in ReferenceReport.rows(d)) assertEquals(name, ReferenceReport.NOT_ENOUGH, value)
        val csv = ReferenceReport.csv(d, "test phone", 0)
        assertTrue(csv.contains("not a clinical validation"))
        assertFalse(csv.contains("NaN"))
    }

    @Test fun demoAndFailedRunsAreNeverPaired() {
        val s = listOf(screening(1, 30.0), screening(2, 30.0, demo = true), screening(3, null, outcome = "UNRELIABLE"), screening(4, 10.0, pid = "2"))
        val d = ReferenceReport.build(s, listOf(ref(1, true), ref(2, true), ref(3, true), ref(4, false)), emptyList(), 0, 27.0)
        assertEquals(listOf(1L, 4L), d.nervePairs.map { it.screening.id })
        assertTrue(d.waiting.isEmpty())
    }

    @Test fun latestReferenceEntryWinsAndUnreferencedResultsWait() {
        val s = listOf(screening(1, 30.0), screening(2, 12.0, pid = "2"))
        val d = ReferenceReport.build(s, listOf(ref(1, false, at = 1), ref(1, true, at = 2)), emptyList(), 0, 27.0)
        assertEquals(true, d.nervePairs.single().reference.referenceLops)
        assertEquals(listOf(2L), d.waiting.map { it.id })
        assertEquals(1, d.nerve.truePositive)
    }

    @Test fun pulsePairsFeedTheErrorFigures() {
        fun p(i: Long, app: Double, refBpm: Double) = PulsePairRow(i, "1", "LEFT", i, app, refBpm, "fingertip pulse oximeter", "test phone", "RED", 30.0, 100)
        val d = ReferenceReport.build(emptyList(), emptyList(), listOf(p(1, 72.0, 70.0), p(2, 68.0, 70.0), p(3, 84.0, 80.0), p(4, 60.0, 60.0), p(5, 91.0, 90.0)), 5, 27.0)
        assertEquals(5, d.pulse.n)
        val rows = ReferenceReport.rows(d).associate { it.first to it.second }
        assertEquals("1.8", rows["pulse_rate_mean_absolute_error_bpm"])
        assertEquals("1.0", rows["pulse_rate_bias_bpm_app_minus_reference"])
        assertEquals(ReferenceReport.NOT_ENOUGH, rows["pulse_rate_limit_of_agreement_low_bpm"])
    }
}
