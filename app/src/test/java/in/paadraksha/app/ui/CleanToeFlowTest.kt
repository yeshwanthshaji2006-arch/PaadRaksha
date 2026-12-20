package `in`.paadraksha.app.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import `in`.paadraksha.app.Draft
import `in`.paadraksha.app.PaadRakshaApp
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.ppg.*
import `in`.paadraksha.app.rules.ToePulseResult
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w360dp-h640dp")
class CleanToeFlowTest {
    @get:Rule val ui = createComposeRule()

    @Test fun bilateralPulseAnalysisCompletesAndNextIsVisibleOnShortScreen() {
        val c = ApplicationProvider.getApplicationContext<PaadRakshaApp>().container
        c.draft = Draft(patientId = "9003")
        var calls = 0
        var advances = 0
        val cfg = PpgConfig()
        ui.setContent {
            PaadRakshaTheme(AppLanguage.EN) {
                ToePulseContent(c, true, {}, { advances++ }) {
                    val frames = SyntheticPpg.frames(seed = ++calls)
                    val raw = PpgSignal.analyse(frames, cfg)
                    val reading = PpgSignal.finalise(raw, PpgSignal.quality(frames, raw, cfg))
                    ToeCapture(reading, null, frames, 1000L)
                }
            }
        }
        ui.onNodeWithText("Start").performScrollTo().performClick()
        ui.mainClock.advanceTimeBy(7500)
        ui.waitUntil(15000) { ui.onAllNodesWithText("Next").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Next").assertIsDisplayed().performClick()
        ui.runOnIdle {
            assertEquals(2, calls)
            assertEquals(1, advances)
            assertEquals(ToePulseResult.CAPTURED, c.draft.toePulse)
            assertEquals(listOf("LEFT", "RIGHT"), c.draft.toeRecordings.map { it.side })
            assertTrue(c.draft.toeRecordings.all { it.series.isNotEmpty() })
        }
    }
}
