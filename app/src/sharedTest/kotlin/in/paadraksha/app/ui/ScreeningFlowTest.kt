package `in`.paadraksha.app.ui

import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import `in`.paadraksha.app.Draft
import `in`.paadraksha.app.PaadRakshaApp
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.ppg.PpgConfig
import `in`.paadraksha.app.ppg.PpgSignal
import `in`.paadraksha.app.psychophysics.AdaptiveResult
import `in`.paadraksha.app.psychophysics.TestOutcome
import `in`.paadraksha.app.rules.ToePulseResult
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreeningFlowTest {
    @get:Rule val ui = createComposeRule()
    private val c get() = ApplicationProvider.getApplicationContext<PaadRakshaApp>().container
    private fun tap(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()
    private fun interrupted() = ToeCapture(
        PpgSignal.interrupted(emptyList(), PpgConfig()), null, emptyList(), 1000L,
    )

    @ExperimentalCamera2Interop
    @Test fun fullFlowWithSyntheticNerveInterruptedToesAndSkippedPhoto() {
        val app = ApplicationProvider.getApplicationContext<PaadRakshaApp>()
        check(android.os.Build.FINGERPRINT.contains("robolectric") || app.packageName.endsWith(".screeningqa")) {
            "Run device tests with -PisolatedScreeningTest=true to protect screening history"
        }
        c.prefs.language = AppLanguage.EN
        val step = mutableIntStateOf(1)
        var captures = 0
        ui.setContent {
            PaadRakshaTheme(AppLanguage.EN) {
                when (step.intValue) {
                    1 -> PatientScreen(c, {}, { step.intValue = 2 })
                    2 -> TestScreen(c, {}, { step.intValue = 3 })
                    3 -> ToePulseContent(c, true, {}, { step.intValue = 4 }) {
                        captures++
                        interrupted()
                    }
                    4 -> PhotoScreen(c) { step.intValue = 5 }
                    5 -> QuestionsScreen(c) { step.intValue = 6 }
                    6 -> ResultScreen(c, {}, { step.intValue = 7 })
                }
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("9001")
        tap("Left")
        tap("Next")
        ui.onNodeWithText("Vibration test").assertExists()
        // Replace the physical response trials only inside the test process.
        ui.runOnIdle {
            assertEquals("9001", c.draft.patientId)
            c.draft = c.draft.copy(attempts = 1, result = AdaptiveResult(TestOutcome.OK, 10.0, 8.0, 12.0, 24, 6, 0, 0))
            step.intValue = 3
        }
        tap("Start")
        ui.mainClock.advanceTimeBy(7500)
        fun awaitNext() {
            ui.waitUntil(10000) { ui.onAllNodesWithText("Next").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Next").assertIsDisplayed()
            assertEquals(2, c.draft.toeRecordings.size)
        }
        awaitNext()
        assertEquals(2, captures)
        tap("Repeat left toe")
        tap("Start")
        awaitNext()
        assertEquals(3, captures)
        ui.onNodeWithText("Next").performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Skip photo").fetchSemanticsNodes().isNotEmpty() }
        tap("Skip photo")
        repeat(Question.entries.size) { tap("Not sure") }
        tap("None of these")
        tap("See result")
        ui.onNodeWithText("Save and finish").assertExists()
        ui.onNodeWithContentDescription("REFER.", substring = true).assertExists()
        assertEquals(6, step.intValue)
        ui.waitUntil(15000) {
            !ui.onNodeWithText("Save and finish").fetchSemanticsNode().config.contains(
                androidx.compose.ui.semantics.SemanticsProperties.Disabled)
        }
        tap("Save and finish")
        ui.runOnIdle { assertEquals(7, step.intValue) }
    }

    @Test fun unavailableCameraCanContinueWithoutStaleData() {
        c.draft = Draft(patientId = "9002", toePulse = ToePulseResult.CAPTURED, toePulseLeftPi = 1.0)
        var completed = false
        ui.setContent {
            PaadRakshaTheme(AppLanguage.EN) {
                ToePulseContent(c, true, {}, { completed = true }) { null }
            }
        }
        tap("Start")
        tap("Next")
        ui.runOnIdle {
            assertTrue(completed)
            assertEquals(ToePulseResult.NOT_DONE, c.draft.toePulse)
            assertNull(c.draft.toePulseLeftPi)
        }
    }
}
