package `in`.paadraksha.app

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import `in`.paadraksha.app.bench.BenchScreen
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.ui.CalibrationScreen
import `in`.paadraksha.app.ui.DevMenuScreen
import `in`.paadraksha.app.ui.PerfScreen
import `in`.paadraksha.app.ui.ToePulseScreen
import `in`.paadraksha.app.ui.PulseLabScreen
import `in`.paadraksha.app.ui.ReferenceScreen
import `in`.paadraksha.app.ui.AiLayersScreen
import `in`.paadraksha.app.ui.SettingsScreen
import `in`.paadraksha.app.ui.QuestionsScreen
import `in`.paadraksha.app.ui.FingerprintScreen
import `in`.paadraksha.app.ui.GemmaSpeedScreen
import `in`.paadraksha.app.ui.HistoryScreen
import `in`.paadraksha.app.ui.HomeScreen
import `in`.paadraksha.app.ui.InfoScreen
import `in`.paadraksha.app.ui.LanguageScreen
import `in`.paadraksha.app.ui.PaadRakshaTheme
import `in`.paadraksha.app.ui.PatientScreen
import `in`.paadraksha.app.ui.PhotoScreen
import `in`.paadraksha.app.ui.ResultScreen
import `in`.paadraksha.app.ui.TestScreen
import java.util.Locale

/** Single activity. App language is applied here (Tamil / Hindi / English) from saved preferences. */
@androidx.camera.camera2.interop.ExperimentalCamera2Interop
class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        val lang = Prefs(newBase).language
        val locale = Locale.forLanguageTag(lang.tag)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration).apply { setLocale(locale) }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screeningProcess", processKey)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.light(0, 0))
        // Drafts are memory-only. Never restore a result route after the process lost its draft.
        val restorable = savedInstanceState?.takeIf {
            canRestoreDraft(it.getString("screeningProcess"), processKey)
        }
        super.onCreate(restorable)
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        val c = (application as PaadRakshaApp).container
        if (restorable == null) c.warmUp()
        setContent {
            PaadRakshaTheme(c.prefs.language) {
                val nav = rememberNavController()
                val start = if (c.prefs.languageChosen) Routes.HOME else Routes.LANGUAGE
                NavHost(nav, startDestination = start) {
                    composable(Routes.LANGUAGE) {
                        LanguageScreen(onPick = { lang: AppLanguage ->
                            val changed = lang != c.prefs.language || !c.prefs.languageChosen
                            c.prefs.language = lang
                            if (changed) recreate() else nav.navigate(Routes.HOME) { popUpTo(0) }
                        })
                    }
                    composable(Routes.HOME) {
                        HomeScreen(
                            container = c,
                            onNewScreening = { c.draft = Draft(); nav.navigate(Routes.PATIENT) },
                            onToday = { nav.navigate(Routes.TODAY) },
                            onHistory = { nav.navigate(Routes.HISTORY) },
                            onSettings = { nav.navigate(Routes.SETTINGS) },
                            onDev = { nav.navigate(Routes.DEV) },
                        )
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            c, onBack = { nav.popBackStack() },
                            onLanguage = { nav.navigate(Routes.LANGUAGE) },
                            onCalibrate = { nav.navigate(Routes.CALIBRATE) },
                            onInfo = { nav.navigate(Routes.INFO) },
                        )
                    }
                    composable(Routes.TODAY) { HistoryScreen(c, onBack = { nav.popBackStack() }, todayOnly = true) }
                    composable(Routes.QUESTIONS) {
                        QuestionsScreen(c, onDone = { nav.navigate(Routes.RESULT) { popUpTo(Routes.QUESTIONS) { inclusive = true } } })
                    }
                    composable(Routes.CALIBRATE) { CalibrationScreen(c, onBack = { nav.popBackStack() }) }
                    composable(Routes.PATIENT) {
                        PatientScreen(c, onBack = { nav.popBackStack() }, onNext = { nav.navigate(Routes.TEST) })
                    }
                    composable(Routes.TEST) {
                        TestScreen(c, onBack = { nav.popBackStack() }, onFinished = {
                            // A repeated nerve test goes straight back to the result; toe, photo and questions are already done.
                            nav.navigate(if (c.draft.demo || c.draft.nerveOnly || c.draft.attempts >= 2) Routes.RESULT else Routes.TOE) { popUpTo(Routes.TEST) { inclusive = true } }
                        })
                    }
                    composable(Routes.TOE) {
                        ToePulseScreen(c, onDone = { nav.navigate(Routes.PHOTO) { popUpTo(Routes.TOE) { inclusive = true } } })
                    }
                    composable(Routes.AI_LAYERS) { AiLayersScreen(c, onBack = { nav.popBackStack() }) }
                    composable(Routes.PULSE_LAB) { PulseLabScreen(c, onBack = { nav.popBackStack() }) }
                    composable(Routes.PHOTO) {
                        PhotoScreen(c, onDone = { nav.navigate(Routes.QUESTIONS) { popUpTo(Routes.PHOTO) { inclusive = true } } })
                    }
                    composable(Routes.RESULT) {
                        ResultScreen(
                            c,
                            onRepeat = { nav.navigate(Routes.TEST) { popUpTo(Routes.RESULT) { inclusive = true } } },
                            onFinish = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } },
                        )
                    }
                    composable(Routes.HISTORY) { HistoryScreen(c, onBack = { nav.popBackStack() }) }
                    composable(Routes.INFO) { InfoScreen(onBack = { nav.popBackStack() }) }
                    composable(Routes.DEV) {
                        DevMenuScreen(
                            c,
                            onBack = { nav.popBackStack() },
                            onBench = { nav.navigate(Routes.BENCH) },
                            onFingerprint = { nav.navigate(Routes.FINGERPRINT) },
                            onDemo = { c.draft = Draft(patientId = "DEMO", demo = true); nav.navigate(Routes.TEST) },
                            onGemma = { nav.navigate(Routes.GEMMA) },
                            onPulseLab = { nav.navigate(Routes.PULSE_LAB) },
                            onAiLayers = { nav.navigate(Routes.AI_LAYERS) },
                            onReference = { nav.navigate(Routes.REFERENCE) },
                            onPerf = { nav.navigate(Routes.PERF) },
                        )
                    }
                    composable(Routes.REFERENCE) {
                        ReferenceScreen(
                            c, onBack = { nav.popBackStack() },
                            onNerveOnly = { id, foot -> c.draft = Draft(patientId = id, foot = foot, nerveOnly = true); nav.navigate(Routes.TEST) },
                            onPulseLab = { nav.navigate(Routes.PULSE_LAB) },
                        )
                    }
                    composable(Routes.PERF) { PerfScreen(c, onBack = { nav.popBackStack() }) }
                    composable(Routes.BENCH) { BenchScreen(c, onBack = { nav.popBackStack() }) }
                    composable(Routes.FINGERPRINT) { FingerprintScreen(c, onBack = { nav.popBackStack() }) }
                    composable(Routes.GEMMA) { GemmaSpeedScreen(c, onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}

object Routes {
    const val LANGUAGE = "language"
    const val HOME = "home"
    const val CALIBRATE = "calibrate"
    const val PATIENT = "patient"
    const val TEST = "test"
    const val PHOTO = "photo"
    const val RESULT = "result"
    const val HISTORY = "history"
    const val INFO = "info"
    const val DEV = "dev"
    const val BENCH = "bench"
    const val PERF = "perf"
    const val FINGERPRINT = "fingerprint"
    const val GEMMA = "gemma"
    const val TOE = "toe"
    const val PULSE_LAB = "pulse_lab"
    const val AI_LAYERS = "ai_layers"
    const val SETTINGS = "settings"
    const val TODAY = "today"
    const val QUESTIONS = "questions"
    const val REFERENCE = "reference"
}

private val processKey = java.util.UUID.randomUUID().toString()
internal fun canRestoreDraft(saved: String?, current: String): Boolean = saved == current
