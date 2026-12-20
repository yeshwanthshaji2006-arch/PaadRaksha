package `in`.paadraksha.app.sensing

import `in`.paadraksha.app.config.TestConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Synthetic-signal tests for the RMS pipeline and quality checks. */
class SignalPipelineTest {
    private val fs = 400.0
    private val dtNs = (1e9 / fs).toLong()
    private val onset = 1_000_000_000L // 1 s into the recording
    private val config = TestConfig.Default

    /** 2 s of accelerometer data: gravity on z, white noise, optional buzz (aliased sine) and slow sway. */
    private fun accel(buzzAmp: Double, swayAmp: Double = 0.0, seed: Int = 1): Samples3 {
        val r = Random(seed)
        val n = (2 * fs).toInt()
        val t = LongArray(n) { it * dtNs }
        val x = FloatArray(n); val y = FloatArray(n); val z = FloatArray(n)
        for (i in 0 until n) {
            val ts = t[i]
            val inBuzz = ts >= onset && ts < onset + 450_000_000L
            val s = i / fs
            val buzz = if (inBuzz) buzzAmp * sin(2 * PI * 170 * s) else 0.0 // 170 Hz sampled at 400 Hz: aliased, as on a real phone
            val sway = swayAmp * sin(2 * PI * 1.0 * s)
            x[i] = (buzz + sway + r.nextDouble(-0.01, 0.01)).toFloat()
            y[i] = (r.nextDouble(-0.01, 0.01)).toFloat()
            z[i] = (9.81 + r.nextDouble(-0.01, 0.01)).toFloat()
        }
        return Samples3(t, x, y, z)
    }

    private fun gyro(rate: Double): Samples3 {
        val n = (2 * fs).toInt()
        return Samples3(LongArray(n) { it * dtNs }, FloatArray(n) { rate.toFloat() }, FloatArray(n), FloatArray(n))
    }

    private fun analyse(a: Samples3, g: Samples3) = SignalPipeline.analyse(
        a, g,
        baselineFromNs = onset - 300_000_000L, onsetNs = onset,
        buzzFromNs = onset + 55_000_000L, buzzToNs = onset + 425_000_000L,
        highPassHz = 20.0, movementLowPassHz = 5.0,
    )

    @Test fun sampleRateFromTimestamps() {
        assertEquals(400.0, SignalPipeline.sampleRateHz(accel(0.0).t), 0.5)
    }

    @Test fun highPassRemovesGravity() {
        val a = accel(0.0)
        val hp = SignalPipeline.filterAxes(a) { Biquad.highPass(20.0, fs) }
        // After priming, the 9.81 m/s² gravity offset must not leak into the RMS.
        assertTrue(SignalPipeline.vectorRms(hp.slice(200_000_000L, 1_800_000_000L)) < 0.05)
    }

    @Test fun energyRiseTracksBuzzAmplitude() {
        val none = analyse(accel(0.0), gyro(0.0))
        val small = analyse(accel(0.05), gyro(0.0))
        val big = analyse(accel(0.5), gyro(0.0))
        assertTrue(none.valid && small.valid && big.valid)
        assertTrue("no-buzz rise ${none.energyRise}", kotlin.math.abs(none.energyRise) < 0.005)
        assertTrue(small.energyRise > 0.01)
        assertTrue(big.energyRise > 5 * small.energyRise)
    }

    @Test fun deliveredBuzzPassesQualityCheck() {
        val m = analyse(accel(0.3), gyro(0.0))
        assertEquals(TrialVerdict.OK, TrialQuality.assess(m, isBlank = false, expectedTableRise = 0.2, config = config))
    }

    @Test fun missingBuzzIsNotDelivered() {
        val m = analyse(accel(0.0), gyro(0.0))
        assertEquals(TrialVerdict.NOT_DELIVERED, TrialQuality.assess(m, isBlank = false, expectedTableRise = 0.2, config = config))
    }

    @Test fun blankTrialIsNeverJudgedOnDelivery() {
        val m = analyse(accel(0.0), gyro(0.0))
        assertEquals(TrialVerdict.OK, TrialQuality.assess(m, isBlank = true, expectedTableRise = 0.2, config = config))
    }

    @Test fun deliveryUnverifiableBelowSensorFloor() {
        val m = analyse(accel(0.0), gyro(0.0))
        // Calibrated rise for this level is inside sensor noise → cannot fail delivery.
        assertEquals(TrialVerdict.OK, TrialQuality.assess(m, isBlank = false, expectedTableRise = 0.0005, config = config))
    }

    @Test fun slowSwayIsMovement() {
        val m = analyse(accel(0.3, swayAmp = 0.5), gyro(0.0))
        assertTrue("p2p ${m.accelLowP2p}", m.accelLowP2p > config.accelMovementP2pLimit)
        assertEquals(TrialVerdict.MOVED, TrialQuality.assess(m, false, 0.2, config))
    }

    @Test fun rotationIsMovement() {
        val m = analyse(accel(0.3), gyro(0.4))
        assertEquals(TrialVerdict.MOVED, TrialQuality.assess(m, false, 0.2, config))
    }

    @Test fun buzzAloneIsNotMovement() {
        val m = analyse(accel(0.8), gyro(0.0))
        assertTrue("p2p ${m.accelLowP2p}", m.accelLowP2p < config.accelMovementP2pLimit)
    }

    @Test fun tooFewSamplesIsSensorProblem() {
        val m = SignalPipeline.analyse(Samples3.EMPTY, Samples3.EMPTY, 0, 1, 2, 3, 20.0, 5.0)
        assertEquals(TrialVerdict.SENSOR_PROBLEM, TrialQuality.assess(m, false, null, config))
    }

    @Test fun footContactCheckFlagsUndampedVibration() {
        val cfg = config.copy(footContactCheckEnabled = true)
        val m = analyse(accel(0.3), gyro(0.0))
        // Same energy as on the table → not damped by a foot.
        assertEquals(TrialVerdict.NO_FOOT_CONTACT, TrialQuality.assess(m, false, expectedTableRise = m.energyRise, config = cfg))
        // Strongly damped (half of the table energy) → contact plausible.
        assertEquals(TrialVerdict.OK, TrialQuality.assess(m, false, expectedTableRise = m.energyRise * 2, config = cfg))
    }

    @Test fun calibrationCurveMedianAndInterpolation() {
        val c = CalibrationCurve.fromSweeps(listOf(10 to 0.1, 10 to 0.3, 10 to 0.2, 20 to 0.4))
        assertEquals(0.2, c.expectedRise(10)!!, 1e-9)
        assertEquals(0.3, c.expectedRise(15)!!, 1e-9)
        assertEquals(0.4, c.expectedRise(99)!!, 1e-9)
        assertEquals(20, c.lowestDetectableAmplitude(0.35))
    }
}
