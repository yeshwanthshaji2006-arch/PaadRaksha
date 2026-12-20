package `in`.paadraksha.app.ui

import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziComposeOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.fontScale
import com.github.takahirom.roborazzi.size
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.Draft
import `in`.paadraksha.app.PaadRakshaApp
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.psychophysics.AdaptiveResult
import `in`.paadraksha.app.psychophysics.TestOutcome
import `in`.paadraksha.app.rules.Answer
import `in`.paadraksha.app.rules.Deformity
import `in`.paadraksha.app.rules.ToePulseResult
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Part D screenshots: every main screen in English, Tamil and Hindi at font scale 1.0 and 1.3.
 * Rendered on the JVM (Robolectric native graphics), written to /screenshots. Phone screenshots
 * are separate (device-info/).
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotTest {
    private val root = File(System.getProperty("paadraksha.root") ?: ".")
    private val out = File(root, "screenshots").apply { mkdirs() }
    private val c: AppContainer get() = ApplicationProvider.getApplicationContext<PaadRakshaApp>().container

    private fun matrix(name: String, heightDp: Int = 851, widthDp: Int = 393, draft: (() -> Draft)? = null, content: @Composable () -> Unit) {
        for (lang in AppLanguage.entries) for (scale in listOf(1.0f, 1.3f)) {
            RuntimeEnvironment.setQualifiers("+${lang.tag}")
            c.prefs.language = lang
            draft?.let { c.draft = it() }
            captureRoboImage(
                File(out, "${name}_${lang.tag}_${if (scale == 1.0f) "1.0" else "1.3"}.png").absolutePath,
                roborazziComposeOptions = RoborazziComposeOptions { size(widthDp, heightDp); fontScale(scale) },
            ) { PaadRakshaTheme(lang) { content() } }
        }
    }

    private fun nerve(level: Double) = AdaptiveResult(TestOutcome.OK, level, level - 2, level + 2, 24, 6, 0, 0)

    @Test fun s01_language() = matrix("01_language") { LanguageScreen {} }
    @Test fun s02_home() = matrix("02_home") { HomeScreen(c, {}, {}, {}, {}, {}) }
    @Test fun s03_patient() = matrix("03_patient") { PatientScreen(c, {}, {}) }
    @Test fun s04_nerve_test() = matrix("04_nerve_test", draft = { Draft(patientId = "1001") }) { TestScreen(c, {}, {}) }
    @Test fun nervePadCompact() = matrix("16_nerve_pad", heightDp = 640, widthDp = 320) {
        Screen(androidx.compose.ui.res.stringResource(`in`.paadraksha.app.R.string.test_title)) {
            Stepper(Step.NERVES)
            NerveControls(`in`.paadraksha.app.psychophysics.SessionProgress(12, 30, false, false, null), false, {}, {}, {})
        }
    }
    @Test fun s05_toe_pulse() = matrix("05_toe_pulse", draft = { Draft(patientId = "1001") }) { ToePulseScreen(c) {} }
    @Test fun s06_photo() = matrix("06_photo", draft = { Draft(patientId = "1001") }) { PhotoScreen(c) {} }
    @Test fun s07_questions() = matrix("07_questions", draft = { Draft(patientId = "1001") }) { QuestionsScreen(c) {} }
    @Test fun s08_result_risk2() = matrix("08_result_risk2", heightDp = 1500, draft = {
        Draft(patientId = "1001", attempts = 1, result = nerve(33.0), pulsesFelt = Answer.YES, toePulse = ToePulseResult.CAPTURED,
            deformities = setOf(Deformity.CLAW_HAMMER_TOES), woundFlag = false, photoInstalled = true)
    }) { ResultScreen(c, {}, {}) }
    @Test fun s09_result_wound() = matrix("09_result_wound", heightDp = 1500, draft = {
        Draft(patientId = "1002", attempts = 1, result = nerve(12.0), pulsesFelt = Answer.YES, toePulse = ToePulseResult.CAPTURED,
            woundFlag = true, photoInstalled = true)
    }) { ResultScreen(c, {}, {}) }
    @Test fun s10_settings() = matrix("10_settings") { SettingsScreen(c, {}, {}, {}, {}) }
    @Test fun s12_edge_review() = matrix("12_edge_review", heightDp = 1800, widthDp = 320, draft = {
        Draft(patientId = "1003", attempts = 1, result = nerve(12.0), pulsesFelt = Answer.NOT_SURE,
            toePulse = ToePulseResult.CAPTURED, woundFlag = true, photoEdgeSensitive = true, photoInstalled = true)
    }) { ResultScreen(c, {}, {}) }
    @Test fun s13_compact_photo() = matrix("13_compact_photo", heightDp = 640, widthDp = 320) { PhotoScreen(c) {} }
    @Test fun s14_info() = matrix("14_info", heightDp = 1400) { InfoScreen {} }
    @Test fun largeNerveLabels() {
        for (lang in AppLanguage.entries) {
            RuntimeEnvironment.setQualifiers("+${lang.tag}")
            c.prefs.language = lang
            captureRoboImage(
                File(out, "nerve_labels_${lang.tag}_2.0.png").absolutePath,
                roborazziComposeOptions = RoborazziComposeOptions { size(320, 1450); fontScale(2f) },
            ) {
                PaadRakshaTheme(lang) {
                    Screen(androidx.compose.ui.res.stringResource(`in`.paadraksha.app.R.string.test_title)) {
                        NerveControls(`in`.paadraksha.app.psychophysics.SessionProgress(12, 30, false, false, null), false, {}, {}, {})
                    }
                }
            }
        }
    }

    @Test fun largePhotoLabels() {
        for (lang in AppLanguage.entries) {
            RuntimeEnvironment.setQualifiers("+${lang.tag}")
            captureRoboImage(
                File(out, "skin_labels_${lang.tag}_2.0.png").absolutePath,
                roborazziComposeOptions = RoborazziComposeOptions { size(320, 1450); fontScale(2f) },
            ) {
                PaadRakshaTheme(lang) {
                    Screen(androidx.compose.ui.res.stringResource(`in`.paadraksha.app.R.string.photo_title)) {
                        for (id in listOf(`in`.paadraksha.app.R.string.photo_clear, `in`.paadraksha.app.R.string.photo_flagged,
                            `in`.paadraksha.app.R.string.skin_unclear)) {
                            Banner(androidx.compose.ui.res.stringResource(id), BannerKind.INFO)
                        }
                        SecondaryButton(androidx.compose.ui.res.stringResource(`in`.paadraksha.app.R.string.retake), {})
                        androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(`in`.paadraksha.app.R.string.screening_only))
                    }
                }
            }
        }
    }
    @Test fun s11_history() = matrix("11_history") { HistoryScreen(c, {}) }
}
