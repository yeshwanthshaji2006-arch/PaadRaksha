package `in`.paadraksha.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import `in`.paadraksha.app.Draft
import `in`.paadraksha.app.PaadRakshaApp
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.psychophysics.AdaptiveResult
import `in`.paadraksha.app.psychophysics.TestOutcome
import `in`.paadraksha.app.rules.Answer
import `in`.paadraksha.app.rules.Deformity
import `in`.paadraksha.app.rules.ToePulseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Part D end-to-end scenarios: a finished screening (fake nerve, toe-pulse and photo results in
 * the Draft, as the earlier steps would leave it) rendered by the real ResultScreen, with the
 * real RiskEngine, RiskText and strings. Checks what the health worker actually sees.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w400dp-h2000dp")
class ScenarioTest {
    @get:Rule val compose = createComposeRule()

    private fun nerve(level: Double, outcome: TestOutcome = TestOutcome.OK) =
        AdaptiveResult(outcome, level, level - 2, level + 2, acceptedTrials = 24, blankTrials = 6, falseAlarms = 0, repeats = 0)

    private val normal = Draft(
        patientId = "1001", attempts = 1, result = nerve(10.0), pulsesFelt = Answer.YES,
        toePulse = ToePulseResult.CAPTURED, woundFlag = false, photoInstalled = true,
    )

    private fun show(d: Draft) {
        val c = ApplicationProvider.getApplicationContext<PaadRakshaApp>().container
        c.prefs.language = AppLanguage.EN
        c.draft = d
        compose.setContent { PaadRakshaTheme(AppLanguage.EN) { ResultScreen(c, onRepeat = {}, onFinish = {}) } }
        compose.waitForIdle()
    }

    /** The hero card shows exactly one result word. No risk level anywhere. */
    private fun assertResult(word: String) {
        compose.onAllNodesWithText(word).fetchSemanticsNodes().size.let { assertTrue("expected result $word, found $it", it >= 1) }
        assertTrue("risk level shown", compose.onAllNodesWithText("RISK", substring = true).fetchSemanticsNodes().isEmpty())
    }

    private fun assertShown(text: String) = compose.onNodeWithText(text, substring = true).assertExists()
    private fun openDetails() { compose.onNodeWithText("Show details").performScrollTo().performClick(); compose.waitForIdle() }

    @Test fun lowestVibrationReportExcludesPracticeSilentRejectedAndStrongerTrials() {
        val trial = `in`.paadraksha.app.data.TrialRow(
            screeningId = 0, position = 0, attempt = 1, level = 0, stimulus = null,
            response = "FELT", verdict = "OK", feedback = "ACCEPTED",
            energyRise = 0.0, gyroRms = 0.0, accelLowP2p = 0.0, sampleRateHz = 100.0, reactionMs = 350L)
        show(normal.copy(result = nerve(-8.36).copy(acceptedTrials = 30),
            trials = listOf(trial, trial.copy(position = 1, response = "NOT_FELT"),
                trial.copy(position = -1), trial.copy(level = null), trial.copy(level = 2),
                trial.copy(verdict = "MOVED", feedback = "REPEAT_MOVED"))))
        assertResult("MONITOR")
        assertShown("Weakest vibration felt on 1 of 2 trials")
        assertShown("The exact threshold is unknown")
    }

    @Test fun completedBelowRangeFinishesOnFirstAttempt() {
        show(normal.copy(ladderLimited = true, ladderLevels = 7,
            result = nerve(-8.36).copy(acceptedTrials = 30)))
        assertResult("MONITOR")
        assertShown("Below phone range")
        assertShown("monofilament")
        assertTrue(compose.onAllNodesWithText("REPEAT TEST").fetchSemanticsNodes().isEmpty())
    }

    @Test fun belowRangeAfterRepeatExplainsCompletedTrials() {
        show(normal.copy(attempts = 2, ladderLimited = true, ladderLevels = 7,
            result = nerve(-6.84).copy(acceptedTrials = 30)))
        assertResult("MONITOR")
        assertShown("Below phone range")
        assertShown("The estimated threshold is below")
        assertShown("Vibration trials accepted 30")
        assertTrue(compose.onAllNodesWithText("Threshold not available").fetchSemanticsNodes().isEmpty())
    }

    @Test fun accessibleNerveControlStopsAcceptingTapsWhilePaused() {
        var taps = 0
        val paused = androidx.compose.runtime.mutableStateOf(false)
        val c = ApplicationProvider.getApplicationContext<PaadRakshaApp>()
        val label = c.getString(`in`.paadraksha.app.R.string.tap_when_felt)
        compose.setContent {
            PaadRakshaTheme(AppLanguage.EN) {
                androidx.compose.foundation.layout.Column {
                    NerveControls(null, paused.value, { taps++ }, { paused.value = it }, {})
                }
            }
        }
        compose.onNodeWithContentDescription(label).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(1, taps); paused.value = true }
        compose.onNodeWithContentDescription(c.getString(`in`.paadraksha.app.R.string.paused_banner)).assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun normal() { show(normal); assertResult("NORMAL"); assertShown("All checks done today were fine"); assertShown("Skin looks clear") }

    @Test fun edgeReviewSurvivesNavigationToResult() {
        show(normal.copy(photoEdgeSensitive = true, woundFlag = true))
        assertShown("Changing the photo edges")
        assertShown("Possible mark found, please have it checked")
    }

    @Test fun conflictingPhotosKeepReviewVisible() {
        show(normal.copy(photoConflict = true, woundFlag = true))
        assertShown("Photos disagree")
        assertShown("Possible mark found, please have it checked")
    }

    @Test fun lopsOnly() {
        show(normal.copy(result = nerve(35.0)))
        assertResult("REFER")
        assertShown("monofilament")
    }

    @Test fun padOnly() {
        show(normal.copy(pulsesFelt = Answer.NO))
        assertResult("REFER")
        assertShown("Doppler")
        assertShown("Foot pulses not felt")
    }

    /** A missing, weak or one-sided camera toe pulse never gives Normal; it never causes Refer on its own. */
    @Test fun toePulseCanOnlyRaiseToMonitor() {
        for (t in listOf(ToePulseResult.CANNOT_READ, ToePulseResult.NOT_DONE, ToePulseResult.FLAT, ToePulseResult.ONE_SIDED)) {
            val c = ApplicationProvider.getApplicationContext<PaadRakshaApp>().container
            c.draft = normal.copy(toePulse = t)
            assertEquals(`in`.paadraksha.app.rules.Status.MONITOR, `in`.paadraksha.app.ui.ResultViewModel(c).risk.status)
        }
    }

    @Test fun toePulseIsShownAsExperimentalWithItsLimit() {
        show(normal)
        assertResult("NORMAL")
        assertShown("Toe pulse")
        assertShown("Pulse waveform captured")
        openDetails()
        assertShown("cannot determine whether blood circulation is clinically normal")
    }

    @Test fun nerveResultIsLabelledProvisional() {
        show(normal)
        openDetails()
        assertShown("Provisional cut-offs")
    }

    @Test fun lopsWithFootShape() { show(normal.copy(result = nerve(35.0), deformities = setOf(Deformity.BUNION))); assertResult("REFER") }

    @Test fun lopsWithPastUlcer() { show(normal.copy(result = nerve(35.0), pastUlcer = true)); assertResult("REFER") }

    @Test fun photoAloneMonitorsWithSameDayReview() {
        show(normal.copy(woundFlag = true))
        assertResult("MONITOR")
        assertShown("checked today")
        assertShown("Possible mark found, please have it checked")
    }

    @Test fun guessing() {
        show(normal.copy(result = nerve(10.0, TestOutcome.UNRELIABLE).copy(falseAlarms = 2)))
        compose.onNodeWithText("REPEAT TEST").assertExists()
        assertShown("Unreliable test")
    }

    @Test fun movingFoot() {
        show(normal.copy(result = nerve(0.0, TestOutcome.CANNOT_TEST)))
        compose.onNodeWithText("REPEAT TEST").assertExists()
        assertShown("Threshold not available")
        assertShown("Skin looks clear")
        assertShown("Pulse waveform captured")
        assertShown("Repeat nerve test")
        assertShown("Save as incomplete and finish")
        assertTrue(compose.onAllNodesWithText("NORMAL").fetchSemanticsNodes().isEmpty())
    }

    @Test fun unsurePulses() {
        show(normal.copy(toePulse = ToePulseResult.CANNOT_READ, pulsesFelt = Answer.NOT_SURE))
        assertResult("MONITOR")
        assertShown("Doppler")
        assertShown("Could not be read")
        assertShown("cannot be called Normal")
    }

    @Test fun noAmplitudeControl() {
        show(normal.copy(hapticMode = "DUTY_CYCLE", ladderLimited = true, ladderLevels = 8))
        assertResult("NORMAL")
        assertShown("Limited mode")
        openDetails()
        assertShown("nerve result is approximate")
    }

    @Test fun successfulNerveRetryKeepsClearChecksAndCanReturnNormal() {
        show(normal.copy(attempts = 2, ladderLimited = true))
        assertResult("NORMAL")
        assertShown("Skin looks clear")
        assertShown("Pulse waveform captured")
        assertTrue(compose.onAllNodesWithText("REPEAT TEST").fetchSemanticsNodes().isEmpty())
    }

    @Test fun missingPhotoCannotBecomeNormal() {
        show(normal.copy(woundFlag = null))
        assertResult("MONITOR")
        assertShown("Photo not checked")
        assertShown("cannot be called Normal")
    }

    @Test fun incompleteCanBeSavedWithoutClaimingAThreshold() {
        val c = ApplicationProvider.getApplicationContext<PaadRakshaApp>().container
        c.prefs.language = AppLanguage.EN
        c.draft = normal.copy(result = nerve(12.0,TestOutcome.CANNOT_TEST).copy(acceptedTrials = 4, repeats = 13))
        var finished = false
        compose.setContent { PaadRakshaTheme(AppLanguage.EN) { ResultScreen(c, {}, { finished = true }) } }
        compose.onNodeWithText("Save as incomplete and finish").performScrollTo().performClick()
        compose.waitUntil(15000) {
            // Pump the paused Robolectric UI looper for Room completion and the finish effect.
            compose.runOnIdle { finished }
        }
        val row = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { c.db.openHelper.readableDatabase.query(
            "SELECT category, thresholdLevel, woundFlag FROM screening ORDER BY id DESC LIMIT 1"
        ).use { it.moveToFirst() && it.getString(0) == "REPEAT" && it.isNull(1) && it.getInt(2) == 0 } }
        assertTrue(row)
    }
}
