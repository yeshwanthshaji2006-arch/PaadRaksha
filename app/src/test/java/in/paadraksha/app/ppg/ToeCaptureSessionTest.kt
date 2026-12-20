package `in`.paadraksha.app.ppg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToeCaptureSessionTest {
    private val cfg = PpgConfig()

    /** Feeds frames one simulated second at a time, ticking after each second. */
    private fun feed(s: ToeCaptureSession, frames: List<PpgFrame>): List<ToeCaptureSession.Live> =
        frames.chunked(30).map { chunk -> chunk.forEach { s.add(it) }; s.tick() }

    @Test fun countdownPausesWhileSignalIsBad() {
        val s = ToeCaptureSession(cfg)
        val uncovered = SyntheticPpg.frames(dc = 30.0, seconds = 6.0)
        val good = SyntheticPpg.frames(seconds = 12.0, startNs = uncovered.last().tNs, seed = 2)
        val live1 = feed(s, uncovered)
        assertEquals(0.0, live1.last().goodSeconds, 1e-9)
        assertEquals(LiveAdvice.COVER_CAMERA, live1.last().advice)
        val live2 = feed(s, good)
        assertEquals(LiveAdvice.GOOD, live2.last().advice)
        assertTrue("good ${live2.last().goodSeconds}", live2.last().goodSeconds in 3.0..12.5)
        assertFalse(live2.last().done)
    }

    @Test fun finishesAfterEnoughGoodSignalAndKeepsCleanSegment() {
        val s = ToeCaptureSession(cfg)
        val moving = SyntheticPpg.frames(driftRel = 0.15, seconds = 8.0)
        val good = SyntheticPpg.frames(seconds = 30.0, startNs = moving.last().tNs, seed = 3)
        feed(s, moving)
        val live = feed(s, good)
        assertTrue(live.any { it.done })
        val seg = s.bestSegment()
        assertTrue("segment ${seg.size}", seg.size >= 300)
        assertTrue(seg.first().tNs > moving.last().tNs - 6_000_000_000L)
        assertTrue(PpgSignal.analyse(seg, cfg).readable)
        assertTrue(live.last().waveform.isNotEmpty())
    }

    /** Autocorrelation of [w] at a lag of one beat: near 1 for a clean pulse wave, near 0 for noise. */
    private fun beatAutocorrelation(w: FloatArray, lag: Int): Double {
        val a = DoubleArray(w.size - lag) { w[it].toDouble() }
        val b = DoubleArray(w.size - lag) { w[it + lag].toDouble() }
        return PpgSignal.pearson(a, b)
    }

    // A1: when red is saturated the analysis uses green, and the drawn waveform must be green too.
    // Here red carries no pulse at all, so a waveform drawn from red would be noise.
    @Test fun waveformIsDrawnFromTheAnalysedChannel() {
        val s = ToeCaptureSession(cfg)
        val live = feed(s, SyntheticPpg.frames(pi = 0.0, noise = 0.3, clipped = 0.6, green = 90.0, greenPi = 2.0, seconds = 14.0))
        val last = live.last()
        assertEquals(LiveAdvice.GOOD, last.advice)
        assertEquals(PpgChannel.GREEN, last.channel)
        val lag = (60.0 / 72.0 * 30.0).toInt()
        assertTrue("autocorrelation ${beatAutocorrelation(last.waveform, lag)}", beatAutocorrelation(last.waveform, lag) > 0.8)
        // The filter margins are cut off: about 5 s is drawn, not the 7 s that was filtered.
        assertEquals(cfg.liveWindowSeconds * 30, last.waveform.size.toDouble(), 12.0)
        assertEquals(30.0, last.frameRateHz, 1.0)
    }

    @Test fun redWaveformWhenRedIsUsable() {
        val s = ToeCaptureSession(cfg)
        val last = feed(s, SyntheticPpg.frames(seconds = 14.0)).last()
        assertEquals(PpgChannel.RED, last.channel)
        assertTrue(beatAutocorrelation(last.waveform, 25) > 0.8)
    }

    // C4: frames stop arriving (app in the background, camera lost). Frame timestamps cannot show
    // this, so the session watches wall-clock time.
    @Test fun stalledWhenFramesStopArriving() {
        val s = ToeCaptureSession(cfg)
        val frames = SyntheticPpg.frames(seconds = 2.0)
        frames.forEachIndexed { i, f -> s.add(f, wallNs = i * 33_000_000L) }
        val lastWall = (frames.size - 1) * 33_000_000L
        assertFalse(s.stalled(nowWallNs = lastWall + 1_000_000_000L))
        assertTrue(s.stalled(nowWallNs = lastWall + 4_000_000_000L))
    }

    @Test fun contactNeedsAFullSecondOfCoveredFrames() {
        val s = ToeCaptureSession(cfg)
        SyntheticPpg.frames(seconds = 0.5).forEach { s.add(it) }
        assertFalse(s.hasContact())
        val t = SyntheticPpg.frames(seconds = 2.0)
        val s2 = ToeCaptureSession(cfg)
        t.forEach { s2.add(it) }
        assertTrue(s2.hasContact())
        val s3 = ToeCaptureSession(cfg)
        SyntheticPpg.frames(dc = 30.0, seconds = 2.0).forEach { s3.add(it) }
        assertFalse(s3.hasContact())
    }

    @Test fun timesOutWithoutPulse() {
        val s = ToeCaptureSession(cfg, maxSeconds = 20.0)
        val live = feed(s, SyntheticPpg.frames(pi = 0.0, noise = 0.3, seconds = 22.0))
        assertTrue(live.last().timedOut)
        assertEquals(LiveAdvice.FOOT_TOO_COLD, live.last().advice)
        assertFalse(PpgSignal.analyse(s.bestSegment(), cfg).readable)
    }
}
