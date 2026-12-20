package `in`.paadraksha.app.ai

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.psychophysics.AdaptiveTest
import `in`.paadraksha.app.psychophysics.Response
import `in`.paadraksha.app.psychophysics.TestOutcome
import `in`.paadraksha.app.sensing.Samples3
import `in`.paadraksha.app.sensing.SignalPipeline
import `in`.paadraksha.app.sensing.TrialQuality
import `in`.paadraksha.app.sensing.TrialVerdict
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Self-tests for AI layers 1 and 2, on simulated data, runnable on the JVM (unit tests record the
 * acceptance numbers) and on the phone (AI-layers screen). These measure the algorithms against
 * known truth; they say nothing about clinical accuracy.
 */
object SelfTests {

    // ---------------- Layer 1: QUEST adaptive threshold ----------------

    data class QuestReport(
        val ladderLevels: Int,
        val patients: Int,
        /** Mean (estimate − truth), standard 0–39 levels, OK outcomes only. */
        val bias: Double,
        val rmse: Double,
        val okShare: Double,
        val meanTrials: Double,
        val maxTrials: Int,
        /** Share of always-guessing patients flagged UNRELIABLE. */
        val guessersFlagged: Double,
    ) {
        val pass: Boolean get() = abs(bias) <= 1.0 && rmse <= 2.0 && maxTrials <= 30 && guessersFlagged >= 0.95
        override fun toString() =
            "ladder %d: n=%d bias %+.2f RMSE %.2f OK %.0f%% trials mean %.1f max %d guessers flagged %.0f%% → %s".format(
                ladderLevels, patients, bias, rmse, okShare * 100, meanTrials, maxTrials, guessersFlagged * 100, if (pass) "PASS" else "FAIL")
    }

    /**
     * Simulated patients: logistic psychometric function (slope 0.55 per standard level, lapse 3 %,
     * false alarms 2 %), true thresholds spread over 4–35 standard levels. On an n-level ladder the
     * patient's threshold and slope are expressed in ladder steps (assumes evenly spaced steps).
     */
    fun quest(ladderLevels: Int = 40, patients: Int = 1000, guessers: Int = 1000, seed: Int = 7): QuestReport {
        val base = TestConfig.Default
        val cfg = base.forLadder(ladderLevels)
        val k = (ladderLevels - 1) / 39.0
        val rnd = Random(mix(seed.toLong()))
        val errors = ArrayList<Double>()
        val trials = ArrayList<Int>()
        var ok = 0
        repeat(patients) { p ->
            val trueStd = 4.0 + rnd.nextDouble() * 31.0
            val r = runPatient(cfg, trueStd * k, 0.55 / k, guessAll = null, seed = seed * 1000 + p)
            trials += r.second
            if (r.first.outcome == TestOutcome.OK) {
                ok++
                errors += base.toStandardLevel(r.first.thresholdLevel, ladderLevels) - trueStd
            }
        }
        var flagged = 0
        repeat(guessers) { g ->
            val (res, n) = runPatient(cfg, 15.0 * k, 0.55 / k, guessAll = 0.5, seed = seed * 7777 + g)
            trials += n
            if (res.outcome != TestOutcome.OK) flagged++
        }
        val bias = errors.average()
        val rmse = sqrt(errors.map { it * it }.average())
        return QuestReport(ladderLevels, patients, bias, rmse, ok.toDouble() / patients, trials.average(), trials.max(), flagged.toDouble() / guessers)
    }

    /** SplitMix64 finaliser: independent-looking streams from nearby seeds (Kotlin's Random(seed) streams for seeds n, n+1 are correlated). */
    fun mix(seed: Long): Long {
        var z = seed + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    private fun runPatient(cfg: TestConfig, threshold: Double, slope: Double, guessAll: Double?, seed: Int): Pair<`in`.paadraksha.app.psychophysics.AdaptiveResult, Int> {
        val r = Random(mix(seed.toLong()))
        val t = AdaptiveTest(cfg, Random(mix(seed.toLong() xor 0x5DEECE66DL)))
        var n = 0
        while (true) {
            val spec = t.next() ?: break
            val felt = when {
                guessAll != null -> r.nextDouble() < guessAll
                spec.level == null -> r.nextDouble() < 0.02
                else -> r.nextDouble() < 0.02 + 0.95 / (1 + exp(-slope * (spec.level - threshold)))
            }
            t.submit(spec, if (felt) Response.FELT else Response.NOT_FELT, TrialVerdict.OK)
            if (!spec.isPractice) n++
            check(n < 500)
        }
        return t.result() to n
    }

    // ---------------- Layer 2: Buzz Check (sensor verification) ----------------

    data class BuzzReport(val traces: Int, val detection: Double, val falseAlarm: Double, val unverifiable: Int, val sampleRateHz: Double,
                          val missesByExpected: Map<String, String> = emptyMap()) {
        val pass: Boolean get() = detection >= 0.95 && falseAlarm <= 0.05
        override fun toString() = "%.0f Hz: n=%d detection %.1f%% false alarms %.1f%% (unverifiable levels skipped: %d) → %s".format(
            sampleRateHz, traces, detection * 100, falseAlarm * 100, unverifiable, if (pass) "PASS" else "FAIL")
    }

    /**
     * Synthetic accelerometer traces: gravity, sensor noise, a buzz aliased by the sample rate, damped by
     * the foot to 30–100 % of its on-table strength. Each trace is judged by the real SignalPipeline +
     * TrialQuality with the calibrated (table) rise for that strength. Detection = buzz played and judged
     * delivered; false alarm = motor silent but judged delivered.
     */
    fun buzz(traces: Int = 400, sampleRateHz: Double = 400.0, seed: Int = 11): BuzzReport {
        val cfg = TestConfig.Default
        val rnd = Random(mix(seed.toLong()))
        var hits = 0; var played = 0; var fa = 0; var silent = 0; var skipped = 0
        val bucket = HashMap<String, IntArray>()
        repeat(traces) { i ->
            val amp = exp(ln(0.005) + rnd.nextDouble() * (ln(0.5) - ln(0.005)))
            // One motor = one frequency, for its calibration (table) trace and the on-foot trace.
            val motorHz = 150.0 + 100.0 * rnd.nextDouble()
            val table = measure(amp, 1.0, sampleRateHz, seed * 100_000 + i * 3, motorHz)
            val expected = table.energyRise
            val damping = 0.3 + 0.7 * rnd.nextDouble()
            val on = measure(amp, damping, sampleRateHz, seed * 100_000 + i * 3 + 1, motorHz)
            // Levels whose calibrated buzz is inside this trial's noise cannot be verified (the app does not judge them).
            if (TrialQuality.deliveryFloor(expected, cfg, on.noiseRise) == null) { skipped++; return@repeat }
            played++
            val hit = TrialQuality.assess(on, isBlank = false, expectedTableRise = expected, config = cfg) == TrialVerdict.OK
            if (hit) hits++
            val key = when { expected < 0.004 -> "a <0.004"; expected < 0.01 -> "b 0.004-0.01"; expected < 0.05 -> "c 0.01-0.05"; else -> "d >=0.05" } +
                if (damping < 0.5) " damp<0.5" else " damp>=0.5"
            bucket.getOrPut(key) { IntArray(2) }.let { it[0]++; if (!hit) it[1]++ }
            val off = measure(0.0, 1.0, sampleRateHz, seed * 100_000 + i * 3 + 2, motorHz)
            silent++
            if (TrialQuality.assess(off, isBlank = false, expectedTableRise = expected, config = cfg) == TrialVerdict.OK) fa++
        }
        return BuzzReport(played + silent, hits.toDouble() / played.coerceAtLeast(1), fa.toDouble() / silent.coerceAtLeast(1), skipped, sampleRateHz,
            bucket.toSortedMap().mapValues { "${it.value[1]}/${it.value[0]} missed" })
    }

    private fun measure(amp: Double, damping: Double, fs: Double, seed: Int, motorHz: Double): `in`.paadraksha.app.sensing.TrialMeasurement {
        val r = Random(mix(seed.toLong()))
        val n = (2 * fs).toInt()
        val dt = (1e9 / fs).toLong()
        val onset = 1_000_000_000L
        val t = LongArray(n) { it * dt }
        val x = FloatArray(n); val y = FloatArray(n); val z = FloatArray(n)
        val phase = r.nextDouble() * 2 * PI
        for (i in 0 until n) {
            val inBuzz = t[i] >= onset + 25_000_000L && t[i] < onset + 425_000_000L
            val b = if (inBuzz) amp * damping * sin(2 * PI * motorHz * i / fs + phase) else 0.0
            x[i] = (b + r.nextDouble(-0.01, 0.01)).toFloat()
            y[i] = (0.6 * b + r.nextDouble(-0.01, 0.01)).toFloat()
            z[i] = (9.81 + r.nextDouble(-0.01, 0.01)).toFloat()
        }
        val g = Samples3(t, FloatArray(n), FloatArray(n), FloatArray(n))
        return SignalPipeline.analyse(
            Samples3(t, x, y, z), g, baselineFromNs = onset - 300_000_000L, onsetNs = onset,
            buzzFromNs = onset + 55_000_000L, buzzToNs = onset + 425_000_000L, highPassHz = 20.0, movementLowPassHz = 5.0,
        )
    }
}
