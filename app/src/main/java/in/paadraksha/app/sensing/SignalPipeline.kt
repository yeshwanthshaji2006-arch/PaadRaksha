package `in`.paadraksha.app.sensing

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Three-axis samples with event timestamps (ns, SensorEvent.timestamp clock). */
class Samples3(val t: LongArray, val x: FloatArray, val y: FloatArray, val z: FloatArray) {
    val size: Int get() = t.size

    fun slice(fromNs: Long, toNs: Long): Samples3 {
        var a = 0
        while (a < size && t[a] < fromNs) a++
        var b = a
        while (b < size && t[b] <= toNs) b++
        return Samples3(t.copyOfRange(a, b), x.copyOfRange(a, b), y.copyOfRange(a, b), z.copyOfRange(a, b))
    }

    companion object {
        val EMPTY = Samples3(LongArray(0), FloatArray(0), FloatArray(0), FloatArray(0))
    }
}

/**
 * Second-order IIR (biquad), Butterworth (Q = 1/√2), from the RBJ audio-EQ cookbook.
 * Direct form I. [primeWith] sets the state as if the input had been constant forever,
 * which removes the start-up transient caused by gravity (a large DC value) on the high-pass.
 */
class Biquad private constructor(
    private val b0: Double, private val b1: Double, private val b2: Double,
    private val a1: Double, private val a2: Double,
) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    fun primeWith(value: Double) {
        // Steady-state output for a constant input = DC gain × value.
        val dcGain = (b0 + b1 + b2) / (1 + a1 + a2)
        x1 = value; x2 = value
        y1 = dcGain * value; y2 = dcGain * value
    }

    fun process(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x
        y2 = y1; y1 = y
        return y
    }

    companion object {
        private const val Q = 0.7071067811865476

        fun highPass(cutoffHz: Double, sampleRateHz: Double): Biquad {
            val w0 = 2 * PI * (cutoffHz / sampleRateHz).coerceIn(1e-6, 0.49)
            val alpha = sin(w0) / (2 * Q)
            val c = cos(w0)
            val a0 = 1 + alpha
            return Biquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }

        fun lowPass(cutoffHz: Double, sampleRateHz: Double): Biquad {
            val w0 = 2 * PI * (cutoffHz / sampleRateHz).coerceIn(1e-6, 0.49)
            val alpha = sin(w0) / (2 * Q)
            val c = cos(w0)
            val a0 = 1 + alpha
            return Biquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }
    }
}

/**
 * Turns raw accelerometer / gyroscope samples into the numbers the quality checks need.
 *
 * HONEST NOTE ON WHAT THIS MEASURES: phone vibration motors run at roughly 150–300 Hz.
 * Phone accelerometers typically deliver 200–500 samples/s at the fastest rate, with on-chip
 * anti-alias filtering that varies by part. So the motor frequency is at or above the Nyquist
 * limit and we do NOT see the true vibration waveform; we see an aliased, attenuated version.
 * After a 20 Hz high-pass (which removes gravity and slow hand/foot movement), the RMS during the
 * buzz minus the RMS of the quiet baseline is therefore a RELATIVE energy measure. It is useful
 * for "was a buzz delivered?" and for comparing conditions on the SAME phone, and it is NOT an
 * absolute vibration amplitude and not comparable across phone models.
 */
object SignalPipeline {

    /** Median-interval sample rate, robust to occasional dropped events. */
    fun sampleRateHz(t: LongArray): Double {
        if (t.size < 3) return 0.0
        val d = LongArray(t.size - 1) { t[it + 1] - t[it] }.filter { it > 0 }.sorted()
        if (d.isEmpty()) return 0.0
        return 1e9 / d[d.size / 2]
    }

    /** Per-axis filter applied to the whole recording (so the buzz window inherits a settled filter state). */
    fun filterAxes(s: Samples3, makeFilter: () -> Biquad): Samples3 {
        val n = s.size
        val fx = FloatArray(n); val fy = FloatArray(n); val fz = FloatArray(n)
        if (n == 0) return s
        val bx = makeFilter().also { it.primeWith(s.x[0].toDouble()) }
        val by = makeFilter().also { it.primeWith(s.y[0].toDouble()) }
        val bz = makeFilter().also { it.primeWith(s.z[0].toDouble()) }
        for (i in 0 until n) {
            fx[i] = bx.process(s.x[i].toDouble()).toFloat()
            fy[i] = by.process(s.y[i].toDouble()).toFloat()
            fz[i] = bz.process(s.z[i].toDouble()).toFloat()
        }
        return Samples3(s.t, fx, fy, fz)
    }

    /** RMS of the vector magnitude, i.e. sqrt(mean(x² + y² + z²)). 0 when empty. */
    fun vectorRms(s: Samples3): Double {
        if (s.size == 0) return 0.0
        var acc = 0.0
        for (i in 0 until s.size) {
            acc += s.x[i].toDouble() * s.x[i] + s.y[i].toDouble() * s.y[i] + s.z[i].toDouble() * s.z[i]
        }
        return sqrt(acc / s.size)
    }

    /** Largest per-axis peak-to-peak range. */
    fun maxAxisPeakToPeak(s: Samples3): Double {
        if (s.size == 0) return 0.0
        fun p2p(a: FloatArray): Double {
            var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
            for (v in a) { lo = min(lo, v); hi = max(hi, v) }
            return (hi - lo).toDouble()
        }
        return maxOf(p2p(s.x), p2p(s.y), p2p(s.z))
    }

    /**
     * Analyse one trial.
     * @param baselineFromNs start of the quiet baseline (≈300 ms before onset)
     * @param onsetNs buzz onset (for a blank trial: the moment the buzz would have started)
     * @param buzzFromNs start of the analysed buzz window (after ramp-up and motor spin-up)
     * @param buzzToNs end of the analysed buzz window (end of hold, or just before a tap)
     */
    fun analyse(
        accel: Samples3,
        gyro: Samples3,
        baselineFromNs: Long,
        onsetNs: Long,
        buzzFromNs: Long,
        buzzToNs: Long,
        highPassHz: Double,
        movementLowPassHz: Double,
    ): TrialMeasurement {
        val rate = sampleRateHz(accel.t)
        if (rate <= 2 * highPassHz || accel.size < 8) {
            return TrialMeasurement(0.0, 0.0, 0.0, 0.0, 0.0, rate, accel.size, valid = false)
        }
        val all = accel.slice(baselineFromNs - WARMUP_NS, buzzToNs)
        val hp = filterAxes(all) { Biquad.highPass(highPassHz, rate) }
        // Drop the first ~30 ms of the baseline as extra protection against filter start-up.
        val baseline = hp.slice(baselineFromNs + SETTLE_NS, onsetNs)
        val buzz = hp.slice(buzzFromNs, buzzToNs)
        val baseRms = vectorRms(baseline)
        val buzzRms = vectorRms(buzz)

        val lp = filterAxes(all) { Biquad.lowPass(movementLowPassHz, rate) }
        val accelLowP2p = maxAxisPeakToPeak(lp.slice(baselineFromNs + SETTLE_NS, buzzToNs))

        val gyroWin = gyro.slice(baselineFromNs - WARMUP_NS, buzzToNs)
        val gyroRms = if (gyroWin.size >= 4) {
            val gRate = sampleRateHz(gyroWin.t)
            // Low-pass so that motor vibration picked up by the gyro is not mistaken for foot rotation.
            val gl = if (gRate > 4 * movementLowPassHz) filterAxes(gyroWin) { Biquad.lowPass(movementLowPassHz, gRate) } else gyroWin
            vectorRms(gl.slice(baselineFromNs + SETTLE_NS, buzzToNs))
        } else Double.NaN // No gyroscope on this phone: movement check falls back to accelerometer only.

        return TrialMeasurement(
            baselineRms = baseRms,
            buzzRms = buzzRms,
            // Noise-corrected buzz amplitude: sqrt(buzz² − baseline²). Linear in the buzz strength (a simple
            // RMS difference shrinks like amplitude² near the noise floor, so a foot-damped buzz looked missing).
            energyRise = sqrt(max(0.0, buzzRms * buzzRms - baseRms * baseRms)),
            gyroRms = gyroRms,
            accelLowP2p = accelLowP2p,
            sampleRateHz = rate,
            sampleCount = all.size,
            valid = baseline.size >= 4 && buzz.size >= 4,
            baselineCount = baseline.size,
            buzzCount = buzz.size,
        )
    }

    /** Samples before the baseline used only to settle the filters. */
    const val WARMUP_NS = 100_000_000L
    const val SETTLE_NS = 30_000_000L
}

data class TrialMeasurement(
    val baselineRms: Double,
    val buzzRms: Double,
    /** Noise-corrected buzz RMS, sqrt(buzz² − baseline²) (m/s²), after the 20 Hz high-pass. Relative measure — see SignalPipeline. */
    val energyRise: Double,
    /** Low-passed gyroscope RMS (rad/s); NaN when the phone has no gyroscope. */
    val gyroRms: Double,
    /** Largest per-axis peak-to-peak of low-passed acceleration (m/s²). */
    val accelLowP2p: Double,
    val sampleRateHz: Double,
    val sampleCount: Int,
    val valid: Boolean,
    val baselineCount: Int = 0,
    val buzzCount: Int = 0,
) {
    /**
     * Rise that sensor noise alone would exceed only ~0.1 % of the time (3 SD). For noise only,
     * buzz² − baseline² has SD ≈ baseline² · sqrt(2/3 · (1/Nbuzz + 1/Nbase)) (3-axis Gaussian noise).
     */
    val noiseRise: Double get() =
        if (baselineCount < 4 || buzzCount < 4) 0.0
        else sqrt(3.0 * baselineRms * baselineRms * sqrt(2.0 / 3.0 * (1.0 / buzzCount + 1.0 / baselineCount)))
}
