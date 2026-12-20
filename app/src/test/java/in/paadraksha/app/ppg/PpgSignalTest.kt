package `in`.paadraksha.app.ppg

import `in`.paadraksha.app.rules.ToePulseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Synthetic camera-PPG recordings with known heart rate, perfusion index and shape. */
class PpgSignalTest {
    private val cfg = PpgConfig()

    private fun synth(
        hr: Double = 72.0, pi: Double = 1.0, dc: Double = 180.0, seconds: Double = 30.0,
        damped: Boolean = false, noise: Double = 0.02, driftRel: Double = 0.0,
        green: Double = 40.0, clipped: Double = 0.0, seed: Int = 1,
    ) = SyntheticPpg.frames(hr, pi, dc, seconds, damped, noise, driftRel, green, clipped, seed)

    @Test fun normalToeIsReadable() {
        val r = PpgSignal.analyse(synth(), cfg)
        assertTrue(r.problem.toString(), r.readable)
        assertEquals(72.0, r.heartRateBpm!!, 3.0)
        assertEquals(1.0, r.perfusionIndexPct!!, 0.3)
        assertTrue("rise ${r.riseTimeS}", r.riseTimeS!! < 0.30)
        assertEquals(PpgChannel.RED, r.channel)
        assertEquals(30.0, r.frameRateHz, 0.5)
        assertTrue("sqi ${r.sqi}", r.sqi > 0.9)
        assertEquals(true, r.dicroticNotch)
        assertEquals(ToeReading.ENSEMBLE_POINTS, r.ensemble.size)
    }

    @Test fun heartRateRange() {
        for (hr in listOf(50.0, 95.0, 120.0)) {
            val r = PpgSignal.analyse(synth(hr = hr), cfg)
            assertTrue("hr $hr ${r.problem}", r.readable)
            assertEquals(hr, r.heartRateBpm!!, hr * 0.05)
        }
    }

    @Test fun bandPassRemovesBaseline() {
        val x = DoubleArray(900) { 200.0 + 0.01 * it + sin(2 * PI * 1.2 * it / 30.0) }
        val y = PpgSignal.bandPass(x, 30.0, 0.5, 4.0)
        val mid = y.copyOfRange(150, 750)
        assertEquals(0.0, mid.average(), 0.05)
        assertEquals(1.0, mid.max(), 0.15)
    }

    @Test fun resampleIsUniform() {
        val f = synth(seconds = 10.0)
        val x = PpgSignal.resample(f, 30.0)
        assertEquals(((f.last().tNs - f.first().tNs) / 1e9 * 30).toInt() + 1, x.size)
    }

    @Test fun uncoveredCamera() = assertEquals(LiveAdvice.COVER_CAMERA, PpgSignal.analyse(synth(dc = 30.0), cfg).problem)

    @Test fun ambientLightIsNotContact() = assertEquals(LiveAdvice.COVER_CAMERA, PpgSignal.analyse(synth(green = 150.0), cfg).problem)

    /** Red saturated and almost no green (blood pressed out): nothing usable, press lighter. */
    @Test fun overPressureClips() = assertEquals(LiveAdvice.PRESS_LIGHTER, PpgSignal.analyse(synth(clipped = 0.5, green = 3.0), cfg).problem)

    /** Red saturated under the torch (common on real phones) but green carries the pulse: still readable. */
    @Test fun saturatedRedFallsBackToGreen() {
        val f = SyntheticPpg.frames(clipped = 0.6, green = 90.0, greenPi = 2.0)
        val r = PpgSignal.analyse(f, cfg)
        assertTrue("problem ${r.problem} sqi ${r.sqi}", r.readable)
        assertEquals(72.0, r.heartRateBpm!!, 3.0)
    }

    @Test fun movingFoot() = assertEquals(LiveAdvice.HOLD_STILL, PpgSignal.analyse(synth(driftRel = 0.10), cfg).problem)

    @Test fun noPulseIsColdFoot() {
        val r = PpgSignal.analyse(synth(pi = 0.0, noise = 0.3), cfg)
        assertFalse(r.readable)
        assertEquals(LiveAdvice.FOOT_TOO_COLD, r.problem)
    }

    @Test fun liveAdviceWaitsEarlyThenReportsGood() {
        val f = synth(seconds = 12.0)
        assertEquals(LiveAdvice.GOOD, PpgSignal.liveAdvice(f, cfg, elapsedS = 12.0))
        assertEquals(LiveAdvice.WAITING, PpgSignal.liveAdvice(synth(pi = 0.0, noise = 0.3, seconds = 5.0), cfg, elapsedS = 5.0))
        assertEquals(LiveAdvice.FOOT_TOO_COLD, PpgSignal.liveAdvice(synth(pi = 0.0, noise = 0.3, seconds = 12.0), cfg, elapsedS = 12.0))
    }

    @Test fun twoNormalToesAreCaptured() {
        val c = PpgSignal.compare(PpgSignal.analyse(synth(seed = 1), cfg), PpgSignal.analyse(synth(seed = 2, pi = 0.9, hr = 72.0), cfg))
        assertEquals(c.reasons.toString(), ToePulseResult.CAPTURED, c.result)
        assertTrue(c.shapeCorrelation!! > 0.95)
    }

    // A5: weak pulse, left/right difference and a slow upstroke are measured and reported, but no
    // unvalidated cut-off turns any of them into a warning.
    @Test fun weakPulseOnBothToesIsReportedNotWarned() {
        val l = PpgSignal.analyse(synth(pi = 0.12, noise = 0.005, seed = 3), cfg)
        val r = PpgSignal.analyse(synth(pi = 0.12, noise = 0.005, seed = 4), cfg)
        assertTrue(l.readable && r.readable)
        assertEquals(0.12, l.perfusionIndexPct!!, 0.05)
        assertEquals(ToePulseResult.CAPTURED, PpgSignal.compare(l, r).result)
    }

    @Test fun leftRightDifferenceIsAnObservationNotAWarning() {
        val c = PpgSignal.compare(PpgSignal.analyse(synth(pi = 1.0), cfg), PpgSignal.analyse(synth(pi = 0.35, seed = 5), cfg))
        assertEquals(ToePulseResult.CAPTURED, c.result)
        assertTrue(c.reasons.isEmpty())
        assertEquals(0.35, c.asymmetryRatio!!, 0.08)
    }

    @Test fun dampedWaveformIsMeasuredNotWarned() {
        val damped = PpgSignal.analyse(synth(damped = true, seed = 6), cfg)
        assertTrue(damped.problem.toString(), damped.readable)
        assertTrue("rise ${damped.riseTimeS}", damped.riseTimeS!! > 0.30)
        assertEquals(false, damped.dicroticNotch)
        assertEquals(ToePulseResult.CAPTURED, PpgSignal.compare(PpgSignal.analyse(synth(), cfg), damped).result)
    }

    @Test fun noComparisonEverProducesAWarning() {
        val readings = listOf(
            synth(), synth(pi = 0.12, noise = 0.005, seed = 3), synth(pi = 0.35, seed = 5), synth(damped = true, seed = 6),
            synth(pi = 0.0, noise = 0.3), synth(dc = 30.0),
        ).map { PpgSignal.analyse(it, cfg) }
        for (a in readings) for (b in readings) {
            val res = PpgSignal.compare(a, b).result
            // Never a warning: only captured / one-sided / flat / cannot read (no cut-off on the numbers).
            assertTrue(res.toString(), res != ToePulseResult.WARNING && res != ToePulseResult.NO_WARNING)
            if (a.readable && b.readable) assertTrue(res.toString(), res == ToePulseResult.CAPTURED || res == ToePulseResult.CANNOT_READ)
        }
    }

    /** One clean toe and one toe with good contact but no pulse: one-sided, never reassuring. */
    @Test fun noPulseOnOneToeIsOneSided() {
        val flat = PpgSignal.analyse(synth(pi = 0.0, noise = 0.3), cfg)
        val c = PpgSignal.compare(PpgSignal.analyse(synth(), cfg), flat)
        assertEquals(if (flat.problem == LiveAdvice.FOOT_TOO_COLD) ToePulseResult.ONE_SIDED else ToePulseResult.CANNOT_READ, c.result)
    }

    // A2: the channel is recorded, and toes read on different channels are not compared.
    @Test fun channelIsRecordedAndDifferentChannelsAreNotCompared() {
        val red = PpgSignal.analyse(synth(), cfg)
        val green = PpgSignal.analyse(SyntheticPpg.frames(clipped = 0.6, green = 90.0, greenPi = 2.0), cfg)
        assertTrue(red.readable && green.readable)
        assertEquals(PpgChannel.RED, red.channel)
        assertEquals(PpgChannel.GREEN, green.channel)
        val c = PpgSignal.compare(red, green)
        assertEquals(ToePulseResult.CANNOT_READ, c.result)
        assertTrue(c.reasons.toString(), c.reasons.single().contains("not comparable"))
        assertEquals(null, c.asymmetryRatio)
        // The same two toes on one channel are compared.
        val green2 = PpgSignal.analyse(SyntheticPpg.frames(clipped = 0.6, green = 90.0, greenPi = 1.5, seed = 9), cfg)
        assertEquals(ToePulseResult.CAPTURED, PpgSignal.compare(green, green2).result)
    }

    // A4: the frame rate is measured from the timestamps and the pipeline follows it.
    @Test fun frameRateIsMeasuredNotAssumed() {
        for (fps in listOf(20.0, 24.0, 30.0, 60.0)) {
            val f = SyntheticPpg.frames(fps = fps)
            val t = PpgSignal.timing(f)
            assertEquals(fps, t.frameRateHz, fps * 0.02)
            assertEquals(fps, t.nominalRateHz, fps * 0.03)
            assertEquals(0, t.droppedFrames)
            val r = PpgSignal.analyse(f, cfg)
            assertTrue("fps $fps ${r.problem}", r.readable)
            assertEquals(72.0, r.heartRateBpm!!, 3.0)
            assertEquals(fps, r.frameRateHz, fps * 0.02)
        }
    }

    @Test fun tooLowFrameRateCannotBeRead() {
        val r = PpgSignal.analyse(SyntheticPpg.frames(fps = 10.0), cfg)
        assertFalse(r.readable)
        assertEquals(LiveAdvice.LOW_FRAME_RATE, r.problem)
        assertEquals(null, r.heartRateBpm)
    }

    @Test fun droppedFramesAreCounted() {
        val full = synth()
        val rnd = kotlin.random.Random(4)
        val kept = full.filterIndexed { i, _ -> i == 0 || i == full.lastIndex || rnd.nextDouble() > 0.2 }
        val t = PpgSignal.timing(kept)
        val missing = full.size - kept.size
        assertEquals(missing.toDouble(), t.droppedFrames.toDouble(), missing * 0.1)
        assertEquals(0.2, t.droppedFraction, 0.04)
        assertEquals(30.0, t.nominalRateHz, 1.0)
    }

    // A3: in the live check, noise in the filter margins at the ends of the window does not fail a clean signal.
    private fun withNoise(f: List<PpgFrame>, fromS: Double, toS: Double, amp: Double, seed: Int): List<PpgFrame> {
        val rnd = kotlin.random.Random(seed)
        val t0 = f.first().tNs
        return f.map { val s = (it.tNs - t0) / 1e9; if (s in fromS..toS) it.copy(red = it.red + rnd.nextDouble(-amp, amp)) else it }
    }

    @Test fun liveCheckJudgesTheMiddleOfTheWindow() {
        val clean = synth(seconds = 7.0)
        assertEquals(LiveAdvice.GOOD, PpgSignal.liveAdvice(clean, cfg, elapsedS = 20.0))
        val noisyEnds = withNoise(withNoise(clean, 0.0, 0.5, 6.0, 1), 6.5, 7.0, 6.0, 2)
        assertEquals(LiveAdvice.GOOD, PpgSignal.liveAdvice(noisyEnds, cfg, elapsedS = 20.0))
        val noisyMiddle = withNoise(clean, 2.0, 5.0, 6.0, 3)
        assertFalse(PpgSignal.liveAdvice(noisyMiddle, cfg, elapsedS = 20.0) == LiveAdvice.GOOD)
    }

    @Test fun liveWindowIncludesTheFilterMargins() {
        val f = synth(seconds = 20.0)
        val w = PpgSignal.liveWindow(f, cfg)
        assertEquals(cfg.liveWindowSeconds + 2 * cfg.edgeTrimSeconds, (w.last().tNs - w.first().tNs) / 1e9, 0.1)
    }

    // C1: transparent quality grade; pulse rate only for GOOD.
    @Test fun cleanRecordingIsGoodAndKeepsItsPulseRate() {
        val f = synth()
        val r = PpgSignal.analyse(f, cfg)
        val q = PpgSignal.quality(f, r, cfg, cnnGoodShare = 1.0)
        assertEquals(q.describe(), PpgGrade.GOOD, q.grade)
        assertEquals(100, q.score)
        val names = q.indicators.map { it.name }
        for (n in listOf("frame_rate_hz", "dropped_frame_share", "steady_interval_share", "saturated_red_share", "motion_drift_rel", "beat_consistency_sqi", "pulse_amplitude_pct"))
            assertTrue(n, n in names)
        val fin = PpgSignal.finalise(r, q)
        assertTrue(fin.readable)
        assertEquals(72.0, fin.heartRateBpm!!, 3.0)
    }

    @Test fun noPulseIsPoorAndHasNoPulseRate() {
        val f = synth(pi = 0.0, noise = 0.3)
        val r = PpgSignal.analyse(f, cfg)
        val fin = PpgSignal.finalise(r, PpgSignal.quality(f, r, cfg))
        assertEquals(PpgGrade.POOR, fin.quality!!.grade)
        assertEquals(null, fin.heartRateBpm)
        assertFalse(fin.readable)
    }

    @Test fun cnnDisagreementIsInconclusiveAndRemovesThePulseRate() {
        val f = synth()
        val r = PpgSignal.analyse(f, cfg)
        assertTrue(r.readable)
        val fin = PpgSignal.finalise(r, PpgSignal.quality(f, r, cfg, cnnGoodShare = 0.2))
        assertEquals(PpgGrade.INCONCLUSIVE, fin.quality!!.grade)
        assertFalse(fin.readable)
        assertEquals(LiveAdvice.INCONCLUSIVE, fin.problem)
        assertEquals(null, fin.heartRateBpm)
        assertEquals(null, fin.perfusionIndexPct)
    }

    @Test fun manyDroppedFramesAreInconclusive() {
        val full = synth()
        val rnd = kotlin.random.Random(7)
        val kept = full.filterIndexed { i, _ -> i == 0 || i == full.lastIndex || rnd.nextDouble() > 0.2 }
        val r = PpgSignal.analyse(kept, cfg)
        val q = PpgSignal.quality(kept, r, cfg)
        assertTrue(q.describe(), q.indicators.first { it.name == "dropped_frame_share" }.ok == false)
        assertTrue(q.grade != PpgGrade.GOOD)
        assertEquals(null, PpgSignal.finalise(r, q).heartRateBpm)
    }

    // C4: frames stopped arriving → INTERRUPTED, never a reading.
    @Test fun interruptedRecordingIsNeverReadable() {
        val r = PpgSignal.interrupted(synth(seconds = 4.0), cfg)
        assertFalse(r.readable)
        assertEquals(LiveAdvice.INTERRUPTED, r.problem)
        assertEquals(PpgGrade.POOR, r.quality!!.grade)
        assertEquals(ToePulseResult.CANNOT_READ, PpgSignal.compare(PpgSignal.analyse(synth(), cfg), r).result)
    }

    @Test fun pearsonBasics() {
        val a = DoubleArray(20) { it.toDouble() }
        assertEquals(1.0, PpgSignal.pearson(a, a), 1e-9)
        assertEquals(-1.0, PpgSignal.pearson(a, DoubleArray(20) { -it.toDouble() }), 1e-9)
        assertTrue(abs(PpgSignal.pearson(a, DoubleArray(20) { 1.0 })) < 1e-9)
    }
}
