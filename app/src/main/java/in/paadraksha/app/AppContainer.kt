package `in`.paadraksha.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.data.AppDatabase
import `in`.paadraksha.app.data.PpgRecording
import `in`.paadraksha.app.data.TrialRow
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.rules.Answer
import `in`.paadraksha.app.rules.Deformity
import `in`.paadraksha.app.rules.ToePulseResult
import `in`.paadraksha.app.explain.GemmaEngine
import `in`.paadraksha.app.explain.Speaker
import `in`.paadraksha.app.haptics.AmplitudeLevels
import `in`.paadraksha.app.haptics.AmplitudeLadder
import `in`.paadraksha.app.haptics.DutyPattern
import `in`.paadraksha.app.haptics.HapticEngine
import `in`.paadraksha.app.haptics.HapticMode
import `in`.paadraksha.app.haptics.MeasuredPattern
import `in`.paadraksha.app.haptics.StimulusLadder
import `in`.paadraksha.app.sensing.DutyCalibrationRunner
import `in`.paadraksha.app.psychophysics.AdaptiveResult
import `in`.paadraksha.app.sensing.BuzzProbe
import `in`.paadraksha.app.sensing.CalibrationCurve
import `in`.paadraksha.app.sensing.SensorRecorder
import `in`.paadraksha.app.vision.WoundClassifier

/** Manual dependency container (no DI framework). One instance per process. */
class AppContainer(context: Context) {
    val app: Context = context.applicationContext
    val db: AppDatabase by lazy { AppDatabase.create(app) }
    val haptics: HapticEngine by lazy { HapticEngine(app) }
    val recorder: SensorRecorder by lazy { SensorRecorder(app) }
    val probe: BuzzProbe by lazy { BuzzProbe(haptics, recorder) }
    val gemma: GemmaEngine by lazy { GemmaEngine(app) }
    val speaker: Speaker by lazy { Speaker(app) }
    val perf: `in`.paadraksha.app.perf.PerfMonitor by lazy { `in`.paadraksha.app.perf.PerfMonitor(app, appScope) }
    val prefs = Prefs(app)

    /** Phone model, saved with every result so readings from different phones are never pooled. */
    val deviceModel: String = listOf(android.os.Build.MANUFACTURER, android.os.Build.MODEL).joinToString(" ") { it ?: "" }.trim().ifEmpty { "unknown" }

    /** Vibration motor capabilities, saved with every nerve result. */
    val vibratorInfo: String
        get() = "vibrator=${haptics.hasVibrator};amplitude_control=${haptics.hasAmplitudeControl};api=${android.os.Build.VERSION.SDK_INT}"

    /** For work that must outlive a screen (saving a result, unloading Gemma). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun levels(config: TestConfig = TestConfig.Default) = AmplitudeLevels(config.levelCount, config.minAmplitude, config.maxAmplitude)

    suspend fun calibration(): CalibrationCurve =
        CalibrationCurve(db.calibration().all().associate { it.amplitude to it.energyRise })

    /** Amplitude mode when the motor supports it, otherwise duty-cycle mode (calibration defines the levels). */
    val hapticMode: HapticMode
        get() = if (haptics.hasAmplitudeControl) HapticMode.AMPLITUDE else HapticMode.DUTY_CYCLE

    /**
     * The stimulus ladder for this phone, or null when the phone cannot run the nerve test yet
     * (no vibrator, or duty-cycle mode not calibrated / too few usable levels).
     */
    suspend fun ladder(config: TestConfig = TestConfig.Default): StimulusLadder? {
        if (!haptics.hasVibrator) return null
        return when (hapticMode) {
            HapticMode.AMPLITUDE -> AmplitudeLadder(levels(config), calibration())
            HapticMode.DUTY_CYCLE -> {
                val pts = db.dutyCalibration().all()
                if (pts.isEmpty()) return null
                val ladder = DutyCalibrationRunner.ladderFrom(
                    pts.map { MeasuredPattern(DutyPattern(it.onMs, it.offMs), it.energyRise) }, config,
                )
                ladder.takeIf { it.count >= config.minUsableLadderLevels }
            }
        }
    }

    /** True once this phone has a calibration for its mode. */
    suspend fun isCalibrated(): Boolean = when (hapticMode) {
        HapticMode.AMPLITUDE -> db.calibration().all().isNotEmpty()
        HapticMode.DUTY_CYCLE -> db.dutyCalibration().all().isNotEmpty()
    }

    /** The screening in progress (in memory until saved on the result screen). */
    var draft: Draft = Draft()

    @Volatile var woundClassifier: WoundClassifier? = null

    enum class Warmup { LOADING, READY }
    /** "Getting ready" until the photo model is loaded; Gemma keeps loading in the background (GPU first, CPU fallback). */
    val warmup = kotlinx.coroutines.flow.MutableStateFlow(Warmup.LOADING)

    /** Called once on launch: loads the on-device models off the main thread so the first screening does not wait. */
    fun warmUp() {
        appScope.launch(Dispatchers.IO) {
            runCatching { if (woundClassifier == null) woundClassifier = WoundClassifier.load(app) }
            warmup.value = Warmup.READY
            gemma.preload(appScope)
        }
    }
}

data class Draft(
    val patientId: String = "",
    val foot: String = "LEFT",
    val pastUlcer: Boolean = false,
    val pastAmputation: Boolean = false,
    val numbness: Boolean = false,
    val burning: Boolean = false,
    val symptomsUncertain: Boolean = false,
    /** Number of vibration tests run for this patient in this visit (1 = first attempt). */
    val attempts: Int = 0,
    val demo: Boolean = false,
    val hapticMode: String = "AMPLITUDE",
    val ladderLevels: Int = 40,
    val ladderLimited: Boolean = false,
    val result: AdaptiveResult? = null,
    val trials: List<TrialRow> = emptyList(),
    val woundScore: Float? = null,
    val woundFlag: Boolean? = null,
    val photoEdgeSensitive: Boolean = false,
    val photoConflict: Boolean = false,
    val photoInstalled: Boolean = false,
    // ---- v2: IWGDF risk inputs ----
    val kidneyFailure: Boolean = false,
    /** "Could you feel the foot pulses?" null = not asked. */
    val pulsesFelt: Answer? = null,
    val deformities: Set<Deformity> = emptySet(),
    val toePulse: ToePulseResult = ToePulseResult.NOT_DONE,
    val toePulseLeftPi: Double? = null,
    val toePulseRightPi: Double? = null,
    val toePulseCorrelation: Double? = null,
    /** Raw toe recordings of this screening (saved with it, then cleared). */
    val toeRecordings: List<PpgRecording> = emptyList(),
    /** Reference-comparison run: nerve test only, straight to the result. */
    val nerveOnly: Boolean = false,
)

/** Nerve cut-offs chosen from reference pairs collected on this phone (see validation/Agreement.kt). */
data class NerveCutoffs(val normalMax: Double, val referAbove: Double, val pairs: Int)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("paadraksha", Context.MODE_PRIVATE)

    var language: AppLanguage
        get() = AppLanguage.fromTag(sp.getString("lang", null))
        set(v) = sp.edit().putString("lang", v.tag).apply()

    val languageChosen: Boolean get() = sp.contains("lang")

    var maskingNoise: Boolean
        get() = sp.getBoolean("masking", true)
        set(v) = sp.edit().putBoolean("masking", v).apply()

    var footContactCheck: Boolean
        get() = sp.getBoolean("foot_contact", false)
        set(v) = sp.edit().putBoolean("foot_contact", v).apply()

    /**
     * Nerve cut-offs applied from reference data on this phone. null = the provisional defaults in
     * TestConfig are in use, and the result screen says so.
     */
    var nerveCutoffs: NerveCutoffs?
        get() = if (sp.contains("cut_refer")) NerveCutoffs(sp.getFloat("cut_normal", 0f).toDouble(), sp.getFloat("cut_refer", 0f).toDouble(), sp.getInt("cut_pairs", 0)) else null
        set(v) {
            val e = sp.edit()
            if (v == null) e.remove("cut_normal").remove("cut_refer").remove("cut_pairs")
            else e.putFloat("cut_normal", v.normalMax.toFloat()).putFloat("cut_refer", v.referAbove.toFloat()).putInt("cut_pairs", v.pairs)
            e.apply()
        }

    /** Last self-test result per AI layer (developer screen). */
    fun aiReport(layer: String): String? = sp.getString("ai_$layer", null)
    fun setAiReport(layer: String, text: String) = sp.edit().putString("ai_$layer", text).apply()
}
