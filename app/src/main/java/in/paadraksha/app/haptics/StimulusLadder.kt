package `in`.paadraksha.app.haptics

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.sensing.CalibrationCurve
import kotlin.math.roundToInt

/** How stimulus strength is varied on this phone. Stored with every screening. */
enum class HapticMode { AMPLITUDE, DUTY_CYCLE }

/**
 * The ordered set of stimulus strengths the adaptive test can use, weakest first.
 * Amplitude mode: 40 log-spaced amplitudes. Duty-cycle mode: the calibrated pulse-train ladder.
 */
interface StimulusLadder {
    val mode: HapticMode
    val count: Int
    /** Fewer than [TestConfig.minFullLadderLevels] usable levels: threshold is coarse. */
    val limited: Boolean
    fun waveform(level: Int, config: TestConfig): BuzzWaveform
    /** Table-calibrated energy rise for this level, or null if unknown. */
    fun expectedRise(level: Int): Double?
    /** Human-readable description of a level for CSV / developer screens. */
    fun describe(level: Int): String
}

class AmplitudeLadder(val levels: AmplitudeLevels, private val curve: CalibrationCurve) : StimulusLadder {
    override val mode = HapticMode.AMPLITUDE
    override val count = levels.count
    override val limited = false
    override fun waveform(level: Int, config: TestConfig) =
        BuzzWaveform.build(levels.amplitudeOf(level), config.rampUpMs, config.holdMs, config.rampDownMs, config.waveformStepMs)
    override fun expectedRise(level: Int) = curve.expectedRise(levels.amplitudeOf(level))
    override fun describe(level: Int) = "amp ${levels.amplitudeOf(level)}"
    val isCalibrated: Boolean get() = !curve.isEmpty
}

/** One on/off pulse-train pattern: motor on for [onMs], off for [offMs], repeated. */
data class DutyPattern(val onMs: Int, val offMs: Int) {
    val periodMs: Int get() = onMs + offMs
    val duty: Double get() = onMs.toDouble() / periodMs
    val key: String get() = "$onMs/$offMs"
    val isContinuous: Boolean get() = offMs == 0
}

/** A pattern with its measured (table) energy rise. */
data class MeasuredPattern(val pattern: DutyPattern, val energyRise: Double)

/**
 * Duty-cycle mode, for phones whose motor cannot change amplitude.
 *
 * HONEST NOTE: perceived strength from an on/off pulse train depends on the motor's spin-up and
 * spin-down behaviour, so a 30 % duty cycle is NOT "30 % strength". Calibration measures the real
 * delivered energy of each pattern on this phone, and only patterns that are measurably stronger
 * than the one below are kept. This is a usable substitute for amplitude control, not an equivalent.
 */
class DutyCycleLadder(val steps: List<MeasuredPattern>, private val minFull: Int) : StimulusLadder {
    override val mode = HapticMode.DUTY_CYCLE
    override val count = steps.size
    override val limited = steps.size < minFull
    override fun waveform(level: Int, config: TestConfig) =
        BuzzWaveform.dutyCycle(steps[level.coerceIn(0, count - 1)].pattern, config.rampUpMs + config.holdMs + config.rampDownMs)
    override fun expectedRise(level: Int) = steps.getOrNull(level)?.energyRise
    override fun describe(level: Int) = steps.getOrNull(level)?.let { "duty ${it.pattern.key} ms" } ?: "?"
}

/** Pure ladder construction for duty-cycle mode (unit-tested with synthetic energy curves). */
object LadderBuilder {

    /**
     * Candidate pulse trains: several periods × on-fractions, plus continuous.
     * On-times below 2 ms are skipped (most motors do not move at all).
     */
    fun candidates(): List<DutyPattern> {
        val out = LinkedHashSet<DutyPattern>()
        for (period in listOf(10, 20, 40)) {
            // 33–45 % added after the first real duty calibration: that motor stayed below the
            // noise floor up to ~30 % duty and jumped 3× in energy between 30 % and 40 %, the
            // region where most thresholds fall (bench-data/duty_calibration_phone.csv).
            for (pct in listOf(10, 15, 20, 25, 30, 33, 35, 38, 40, 45, 50, 60, 70, 80, 90)) {
                val on = (period * pct / 100.0).roundToInt()
                if (on >= 2 && on < period) out += DutyPattern(on, period - on)
            }
        }
        out += DutyPattern(450, 0)
        return out.toList()
    }

    /**
     * Build the usable, strictly increasing ladder.
     * 1. Drop patterns whose energy is inside sensor noise (below [noiseFloor]).
     * 2. Sort by measured energy.
     * 3. Keep a pattern only if it is stronger than the last kept one by at least
     *    [minRelativeStep] (relative) AND [minAbsoluteStep] (absolute): otherwise it is not
     *    "strictly stronger" in any measurable sense.
     * 4. If more than [maxLevels] remain, keep an evenly spread subset (always including the ends).
     */
    fun build(
        measured: List<MeasuredPattern>,
        noiseFloor: Double,
        minRelativeStep: Double = 0.05,
        minAbsoluteStep: Double = noiseFloor / 2,
        maxLevels: Int = 40,
    ): List<MeasuredPattern> {
        val usable = measured.filter { it.energyRise.isFinite() && it.energyRise >= noiseFloor }
            .sortedWith(compareBy({ it.energyRise }, { it.pattern.duty }))
        val kept = ArrayList<MeasuredPattern>()
        for (m in usable) {
            val last = kept.lastOrNull()
            if (last == null ||
                (m.energyRise - last.energyRise >= minAbsoluteStep && m.energyRise >= last.energyRise * (1 + minRelativeStep))
            ) kept += m
        }
        if (kept.size <= maxLevels) return kept
        return (0 until maxLevels).map { i -> kept[(i * (kept.size - 1).toDouble() / (maxLevels - 1)).roundToInt()] }.distinct()
    }

    /** Median energy per pattern from repeated sweeps. */
    fun medians(samples: List<Pair<DutyPattern, Double>>): List<MeasuredPattern> =
        samples.groupBy({ it.first }, { it.second }).map { (p, v) -> MeasuredPattern(p, CalibrationCurve.median(v)) }
}
