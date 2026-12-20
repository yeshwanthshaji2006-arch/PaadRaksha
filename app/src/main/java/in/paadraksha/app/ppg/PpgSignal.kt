package `in`.paadraksha.app.ppg

import `in`.paadraksha.app.rules.ToePulseResult
import `in`.paadraksha.app.sensing.Biquad
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Toe photoplethysmography (PPG) from the phone camera with the torch on.
 *
 * The toe covers the lens; the torch light passes through the skin. Each heartbeat brings more blood,
 * which absorbs more light, so the red brightness dips once per beat. Pipeline:
 * measure the real frame rate → resample to a uniform grid at that rate → band-pass 0.5–4 Hz
 * (zero-phase) → invert → beat detection → per-beat features → ensemble (average) beat → quality.
 *
 * Exploratory signal only. It is never used to decide the risk level, and no blood-flow cut-off is
 * applied: none has been validated against a Doppler / ankle-brachial / toe-brachial reference.
 * The limits in [PpgConfig] are signal-quality limits (is the recording clean enough to read?).
 */

/** Colour channel a recording was analysed on. Red is used unless it saturates under the torch. */
enum class PpgChannel { RED, GREEN }

/** One camera frame, reduced to the mean of the centre region. Colours 0..255. */
data class PpgFrame(
    /** Sensor timestamp (ns). */
    val tNs: Long,
    val red: Double,
    val green: Double,
    /** Fraction of centre pixels at or above 250 (saturated). */
    val clippedFraction: Double,
)

/** Signal-quality limits for the toe pulse. None is a clinical cut-off. */
data class PpgConfig(
    val bandLowHz: Double = 0.5,
    val bandHighHz: Double = 4.0,
    /** Seconds recorded per toe. */
    val captureSeconds: Int = 30,
    /** Good-signal seconds needed before a toe is accepted (countdown only runs while good). */
    val goodSecondsNeeded: Int = 20,
    /** Live quality is judged on the middle of this trailing window... */
    val liveWindowSeconds: Double = 5.0,
    /** ...after filtering this much extra signal on each side, because a 0.5 Hz high-pass rings for
     *  about a second at the ends of a short window and distorts the first and last beat. */
    val edgeTrimSeconds: Double = 1.0,
    // -- frame timing (engineering limits) --
    /** Below this real frame rate a beat upstroke has too few samples to time; the 0.5–4 Hz band needs > 8 Hz at the very least. */
    val minFrameRateHz: Double = 15.0,
    /** Processing rate is the measured rate, capped here. */
    val maxProcessingRateHz: Double = 60.0,
    /** More missing frames than this share → the recording is graded INCONCLUSIVE. */
    val maxDroppedFraction: Double = 0.10,
    /** Share of frame intervals within ±25 % of the median interval needed for a steady frame rate. */
    val minSteadyIntervalShare: Double = 0.90,
    /** Shortest recording that is analysed (s). */
    val minDurationSeconds: Double = 10.0,
    // -- contact / pressure / motion --
    /** Mean red of the centre region needed to count as "toe covers the lens". */
    val contactMinRed: Double = 60.0,
    /** Red / green ratio: light that went through tissue is strongly red. */
    val contactMinRedToGreen: Double = 1.8,
    /** More saturated red pixels than this → red is unusable and green is tried instead. */
    val clipMaxFraction: Double = 0.20,
    /** Green mean range in which green is used when red is saturated. */
    val greenUsableMin: Double = 8.0,
    val greenUsableMax: Double = 240.0,
    /** Slow (< 0.5 Hz) drift of the light level, relative to the mean, above which the foot is moving.
     *  0.15 tuned on BUT PPG finger recordings (even subjects), see ml/README_PPG.md. */
    val motionMaxRelativeDrift: Double = 0.15,
    // -- beat quality --
    val minHeartRateBpm: Double = 40.0,
    val maxHeartRateBpm: Double = 180.0,
    /** A beat must correlate at least this well with the ensemble beat to be used. */
    val beatMinCorrelation: Double = 0.80,
    /** Minimum share of good beats among all detected beats (tuned on BUT PPG, see ml/README_PPG.md). */
    val minGoodBeatShare: Double = 0.5,
    val minBeats: Int = 6,
    /** Signal quality index (0..1) needed for a readable toe (tuned on BUT PPG, see ml/README_PPG.md). */
    val minSqi: Double = 0.70,
    /** The quality CNN must rate at least this share of 10 s windows good (see ml/README_PPG.md). */
    val minCnnGoodShare: Double = 0.5,
)

/** What to tell the person now, and (as [ToeReading.problem]) why a recording could not be read. */
enum class LiveAdvice {
    COVER_CAMERA, PRESS_LIGHTER, HOLD_STILL, FOOT_TOO_COLD, WAITING, GOOD,
    /** The camera delivers too few frames per second for a pulse to be timed. */
    LOW_FRAME_RATE,
    /** Frames stopped arriving (app sent to the background, camera taken away, camera error). */
    INTERRUPTED,
    /** The beat check passed but another check disagrees: quality cannot be established. */
    INCONCLUSIVE,
}

/** Frame timing measured from the sensor timestamps. Nothing here is assumed. */
data class FrameTiming(
    /** Frames actually received per second, over the whole recording. */
    val frameRateHz: Double,
    /** 1 / median frame interval: the rate the camera runs at when it does not drop frames. */
    val nominalRateHz: Double,
    /** Frames missing, estimated from gaps longer than the median interval. */
    val droppedFrames: Int,
    val droppedFraction: Double,
    /** Share of frame intervals within ±25 % of the median interval. */
    val steadyShare: Double,
    val durationS: Double,
)

enum class PpgGrade { GOOD, POOR, INCONCLUSIVE }

/** One measured quality indicator. [ok] null = shown for information, no limit applied. */
data class QualityIndicator(val name: String, val value: Double?, val limit: String, val ok: Boolean?)

/**
 * Transparent quality score: every indicator is a measured number with its limit.
 * GOOD = all pass. POOR = a signal check failed. INCONCLUSIVE = the beat check passed but a
 * frame-timing check or the quality CNN disagrees. [score] = share of limited indicators passed, 0–100.
 * A GOOD grade says the recording is clean. It says nothing about blood flow.
 */
data class PpgQuality(val grade: PpgGrade, val score: Int, val indicators: List<QualityIndicator>) {
    fun describe(): String = indicators.joinToString("; ") {
        "${it.name}=${it.value?.let { v -> "%.3f".format(v) } ?: "n/a"} (${it.limit}) ${when (it.ok) { true -> "ok"; false -> "FAIL"; null -> "info" }}"
    }
}

data class Beat(val foot: Int, val peak: Int, val nextFoot: Int)

data class ToeReading(
    val readable: Boolean,
    /** Why not readable (null when readable). */
    val problem: LiveAdvice?,
    val heartRateBpm: Double?,
    /** AC/DC × 100. */
    val perfusionIndexPct: Double?,
    val riseTimeS: Double?,
    /** Time above half amplitude (s). */
    val widthS: Double?,
    /** Steepest upstroke slope / amplitude (1/s). */
    val sharpness: Double?,
    val dicroticNotch: Boolean?,
    /** Mean correlation of good beats with the ensemble beat, times the share of good beats. */
    val sqi: Double,
    val beats: Int,
    val goodBeats: Int,
    /** Ensemble beat, [ENSEMBLE_POINTS] points, normalised 0..1. Empty if none. */
    val ensemble: DoubleArray,
    /** Channel the analysis used; null if it stopped before a channel was chosen. */
    val channel: PpgChannel? = null,
    /** Measured frame rate and missing frames of the analysed frames. */
    val frameRateHz: Double = 0.0,
    val droppedFrames: Int = 0,
    /** Set by [PpgSignal.finalise] for a finished recording. */
    val quality: PpgQuality? = null,
) {
    companion object { const val ENSEMBLE_POINTS = 50 }
}

/**
 * Left and right toe side by side. [result] is CAPTURED, ONE_SIDED, FLAT or CANNOT_READ: the numbers are
 * exploratory observations and no cut-off turns them into a warning.
 */
data class ToeComparison(
    val result: ToePulseResult,
    /** Why the toes could not be compared (empty when CAPTURED). */
    val reasons: List<String>,
    /** Weaker / stronger pulse amplitude (perfusion index), 0..1. Observation only. */
    val asymmetryRatio: Double?,
    /** Correlation of the two average beat shapes. Observation only. */
    val shapeCorrelation: Double?,
)

object PpgSignal {

    /** Frame rate, missing frames and steadiness, from the sensor timestamps. */
    fun timing(frames: List<PpgFrame>): FrameTiming {
        if (frames.size < 3) return FrameTiming(0.0, 0.0, 0, 0.0, 0.0, 0.0)
        val dt = DoubleArray(frames.size - 1) { (frames[it + 1].tNs - frames[it].tNs).toDouble() }
        val durNs = (frames.last().tNs - frames.first().tNs).toDouble()
        val med = median(dt.toList())
        if (med <= 0 || durNs <= 0) return FrameTiming(0.0, 0.0, 0, 0.0, 0.0, 0.0)
        var dropped = 0
        var steady = 0
        for (d in dt) {
            dropped += ((d / med).roundToInt() - 1).coerceAtLeast(0)
            if (abs(d - med) <= 0.25 * med) steady++
        }
        return FrameTiming(
            frameRateHz = (frames.size - 1) / (durNs / 1e9),
            nominalRateHz = 1e9 / med,
            droppedFrames = dropped,
            droppedFraction = dropped.toDouble() / (frames.size + dropped),
            steadyShare = steady.toDouble() / dt.size,
            durationS = durNs / 1e9,
        )
    }

    /** Rate the signal is resampled and filtered at: the camera's own rate, whole Hz, capped. */
    fun processingRate(t: FrameTiming, cfg: PpgConfig): Double =
        t.nominalRateHz.roundToInt().toDouble().coerceIn(cfg.minFrameRateHz, cfg.maxProcessingRateHz)

    /** Red unless more than [PpgConfig.clipMaxFraction] of red pixels are saturated; then green. */
    fun chooseChannel(frames: List<PpgFrame>, cfg: PpgConfig): PpgChannel =
        if (frames.isNotEmpty() && frames.map { it.clippedFraction }.average() > cfg.clipMaxFraction) PpgChannel.GREEN else PpgChannel.RED

    fun pick(channel: PpgChannel): (PpgFrame) -> Double = if (channel == PpgChannel.GREEN) { f -> f.green } else { f -> f.red }

    /** Linear resampling of one channel (red by default) onto a uniform grid at [fs] Hz. */
    fun resample(frames: List<PpgFrame>, fs: Double, pick: (PpgFrame) -> Double = { it.red }): DoubleArray {
        if (frames.size < 2) return DoubleArray(frames.size) { pick(frames[it]) }
        val t0 = frames.first().tNs
        val durS = (frames.last().tNs - t0) / 1e9
        val n = (durS * fs).toInt() + 1
        val out = DoubleArray(n)
        var j = 0
        for (i in 0 until n) {
            val t = t0 + (i / fs * 1e9).toLong()
            while (j < frames.size - 2 && frames[j + 1].tNs < t) j++
            val a = frames[j]; val b = frames[j + 1]
            val span = (b.tNs - a.tNs).toDouble()
            val f = if (span <= 0) 0.0 else ((t - a.tNs) / span).coerceIn(0.0, 1.0)
            out[i] = pick(a) + f * (pick(b) - pick(a))
        }
        return out
    }

    /** Zero-phase band-pass: 2nd-order Butterworth high-pass and low-pass, run forward then backward. */
    fun bandPass(x: DoubleArray, fs: Double, lowHz: Double, highHz: Double): DoubleArray {
        if (x.isEmpty()) return x
        fun pass(input: DoubleArray): DoubleArray {
            val hp = Biquad.highPass(lowHz, fs).also { it.primeWith(input[0]) }
            val lp = Biquad.lowPass(highHz, fs)
            val y = DoubleArray(input.size) { hp.process(input[it]) }
            lp.primeWith(y[0])
            return DoubleArray(y.size) { lp.process(y[it]) }
        }
        val fwd = pass(x)
        return pass(fwd.reversedArray()).reversedArray()
    }

    /** Zero-phase low-pass (for slow drift / motion). */
    fun lowPass(x: DoubleArray, fs: Double, cutHz: Double): DoubleArray {
        if (x.isEmpty()) return x
        fun pass(input: DoubleArray): DoubleArray {
            val lp = Biquad.lowPass(cutHz, fs).also { it.primeWith(input[0]) }
            return DoubleArray(input.size) { lp.process(input[it]) }
        }
        return pass(pass(x).reversedArray()).reversedArray()
    }

    /**
     * Beat detection on the inverted, band-passed signal: local maxima at least one shortest
     * beat interval apart, above 40 % of the median candidate height; the foot is the minimum
     * between the previous peak and this one.
     */
    fun detectBeats(pulse: DoubleArray, fs: Double, cfg: PpgConfig): List<Beat> {
        val minGap = (60.0 / cfg.maxHeartRateBpm * fs).roundToInt().coerceAtLeast(2)
        val maxGap = (60.0 / cfg.minHeartRateBpm * fs).roundToInt()
        val cands = ArrayList<Int>()
        for (i in 1 until pulse.size - 1) {
            if (pulse[i] > 0 && pulse[i] >= pulse[i - 1] && pulse[i] > pulse[i + 1]) {
                if (cands.isNotEmpty() && i - cands.last() < minGap) {
                    if (pulse[i] > pulse[cands.last()]) cands[cands.size - 1] = i
                } else cands += i
            }
        }
        if (cands.size < 3) return emptyList()
        val thr = 0.4 * median(cands.map { pulse[it] })
        val peaks = ArrayList<Int>()
        for (p in cands) {
            if (pulse[p] < thr) continue
            if (peaks.isNotEmpty() && p - peaks.last() < minGap) {
                if (pulse[p] > pulse[peaks.last()]) peaks[peaks.size - 1] = p
            } else peaks += p
        }
        // Feet: minimum in the window before each peak.
        val feet = peaks.mapIndexed { k, p ->
            val from = if (k == 0) max(0, p - maxGap / 2) else peaks[k - 1]
            var m = from
            for (i in from..p) if (pulse[i] < pulse[m]) m = i
            m
        }
        val beats = ArrayList<Beat>()
        for (k in 0 until peaks.size - 1) {
            val foot = feet[k]; val next = feet[k + 1]
            val gap = next - foot
            if (gap in minGap..maxGap && peaks[k] > foot) beats += Beat(foot, peaks[k], next)
        }
        return beats
    }

    /** Beat segment (foot to next foot), resampled to [n] points and scaled to 0..1. */
    fun normalisedBeat(pulse: DoubleArray, b: Beat, n: Int = ToeReading.ENSEMBLE_POINTS): DoubleArray {
        val len = b.nextFoot - b.foot
        val seg = DoubleArray(n) { i ->
            val x = b.foot + i * len / (n - 1).toDouble()
            val a = x.toInt().coerceAtMost(pulse.size - 2)
            val f = x - a
            pulse[a] + f * (pulse[a + 1] - pulse[a])
        }
        val lo = seg.min(); val hi = seg.max()
        val span = (hi - lo).takeIf { it > 1e-12 } ?: 1.0
        return DoubleArray(n) { (seg[it] - lo) / span }
    }

    fun pearson(a: DoubleArray, b: DoubleArray): Double {
        val n = min(a.size, b.size)
        if (n < 3) return 0.0
        val ma = a.take(n).average(); val mb = b.take(n).average()
        var sab = 0.0; var saa = 0.0; var sbb = 0.0
        for (i in 0 until n) { val da = a[i] - ma; val db = b[i] - mb; sab += da * db; saa += da * da; sbb += db * db }
        return if (saa <= 0 || sbb <= 0) 0.0 else sab / sqrt(saa * sbb)
    }

    /** True if the descending part of the ensemble beat has a notch: a local dip, or a flat shoulder. */
    fun hasDicroticNotch(ensemble: DoubleArray): Boolean {
        if (ensemble.size < 10) return false
        val peak = ensemble.indices.maxBy { ensemble[it] }
        val d = DoubleArray(ensemble.size - 1) { ensemble[it + 1] - ensemble[it] }
        val steepestFall = (peak until d.size).minOfOrNull { d[it] } ?: return false
        if (steepestFall >= 0) return false
        // Look in the late part of the down-slope for a rise (true notch) or a near-flat shoulder.
        val from = peak + 2
        val to = (d.size - 3).coerceAtLeast(from)
        for (i in from until to) {
            if (d[i] > 0) return true
            if (d[i] > 0.15 * steepestFall && d[i - 1] < 0.5 * steepestFall && i > peak + 3) return true
        }
        return false
    }

    /** The trailing frames the live check looks at: the judged window plus a filter margin on each side. */
    fun liveWindow(frames: List<PpgFrame>, cfg: PpgConfig): List<PpgFrame> {
        if (frames.isEmpty()) return frames
        val spanNs = ((cfg.liveWindowSeconds + 2 * cfg.edgeTrimSeconds) * 1e9).toLong()
        val last = frames.last().tNs
        return frames.takeLastWhile { last - it.tNs <= spanNs }
    }

    /** Live advice from the trailing window of frames. */
    fun liveAdvice(frames: List<PpgFrame>, cfg: PpgConfig, elapsedS: Double): LiveAdvice {
        val window = liveWindow(frames, cfg)
        if (window.size < 10) return LiveAdvice.WAITING
        return analyse(window, cfg, liveMode = true, elapsedS = elapsedS).problem ?: LiveAdvice.GOOD
    }

    /**
     * Analysis of one toe recording.
     *
     * [liveMode] is the short trailing-window check during capture: the whole window is filtered,
     * but only beats that lie at least [PpgConfig.edgeTrimSeconds] from either end are judged, so
     * filter edge effects cannot fail a clean signal.
     */
    fun analyse(frames: List<PpgFrame>, cfg: PpgConfig, liveMode: Boolean = false, elapsedS: Double = Double.MAX_VALUE): ToeReading {
        val timing = timing(frames)
        fun unreadable(p: LiveAdvice, sqi: Double = 0.0, beats: Int = 0, good: Int = 0, ch: PpgChannel? = null) =
            ToeReading(false, p, null, null, null, null, null, null, sqi, beats, good, DoubleArray(0),
                channel = ch, frameRateHz = timing.frameRateHz, droppedFrames = timing.droppedFrames)
        if (frames.size < 10) return unreadable(LiveAdvice.WAITING)
        // The real frame rate, never an assumed one. Too slow → the pulse cannot be timed.
        if (timing.frameRateHz < cfg.minFrameRateHz) return unreadable(LiveAdvice.LOW_FRAME_RATE)

        val red = frames.map { it.red }.average()
        val green = frames.map { it.green }.average().coerceAtLeast(1.0)
        if (red < cfg.contactMinRed || red / green < cfg.contactMinRedToGreen) return unreadable(LiveAdvice.COVER_CAMERA)
        // Under the torch the red channel often saturates on real phones. Then the green channel,
        // which rarely saturates and carries a stronger pulse, is used. The choice is recorded.
        val channel = chooseChannel(frames, cfg)
        if (channel == PpgChannel.GREEN && green !in cfg.greenUsableMin..cfg.greenUsableMax) return unreadable(LiveAdvice.PRESS_LIGHTER, ch = channel)
        val level = if (channel == PpgChannel.GREEN) green else red

        val fs = processingRate(timing, cfg)
        val raw = resample(frames, fs, pick(channel))
        val drift = lowPass(raw, fs, cfg.bandLowHz)
        val driftRel = (drift.max() - drift.min()) / level
        if (driftRel > cfg.motionMaxRelativeDrift) return unreadable(LiveAdvice.HOLD_STILL, ch = channel)

        val pulse = bandPass(raw, fs, cfg.bandLowHz, cfg.bandHighHz).map { -it }.toDoubleArray()
        val allBeats = detectBeats(pulse, fs, cfg)
        val trim = (cfg.edgeTrimSeconds * fs).roundToInt()
        val beats = if (liveMode && pulse.size > 2 * trim + (3 * fs).toInt()) {
            allBeats.filter { it.foot >= trim && it.nextFoot <= pulse.size - 1 - trim }
        } else allBeats
        // Contact is good and the foot is still, but no clear pulse: most often a cold foot.
        val noPulse = if (liveMode && elapsedS < 8.0) LiveAdvice.WAITING else LiveAdvice.FOOT_TOO_COLD
        if (beats.size < (if (liveMode) 3 else cfg.minBeats)) return unreadable(noPulse, beats = beats.size, ch = channel)

        val shapes = beats.map { normalisedBeat(pulse, it) }
        val first = median2d(shapes)
        val corr = shapes.map { pearson(it, first) }
        val goodIdx = corr.indices.filter { corr[it] >= cfg.beatMinCorrelation }
        val share = goodIdx.size.toDouble() / beats.size
        val sqi = if (goodIdx.isEmpty()) 0.0 else goodIdx.map { corr[it] }.average() * share
        if (goodIdx.size < (if (liveMode) 2 else cfg.minBeats) || share < cfg.minGoodBeatShare || sqi < cfg.minSqi) {
            return unreadable(noPulse, sqi, beats.size, goodIdx.size, channel)
        }
        val good = goodIdx.map { beats[it] }
        val ensemble = DoubleArray(ToeReading.ENSEMBLE_POINTS) { i -> goodIdx.map { shapes[it][i] }.average() }

        val intervals = good.map { (it.nextFoot - it.foot) / fs }
        val hr = 60.0 / median(intervals)
        val pi = median(good.map { b ->
            val ac = pulse[b.peak] - pulse[b.foot]
            val dc = (b.foot..b.nextFoot).map { raw[it] }.average()
            ac / dc * 100.0
        })
        val rise = median(good.map { (it.peak - it.foot) / fs })
        val width = median(good.map { b ->
            val half = pulse[b.foot] + 0.5 * (pulse[b.peak] - pulse[b.foot])
            (b.foot..b.nextFoot).count { pulse[it] >= half } / fs
        })
        val sharp = median(good.map { b ->
            val amp = (pulse[b.peak] - pulse[b.foot]).coerceAtLeast(1e-12)
            (b.foot until b.peak).maxOfOrNull { (pulse[it + 1] - pulse[it]) * fs }?.div(amp) ?: 0.0
        })
        return ToeReading(
            readable = true, problem = null, heartRateBpm = hr, perfusionIndexPct = pi, riseTimeS = rise,
            widthS = width, sharpness = sharp, dicroticNotch = hasDicroticNotch(ensemble), sqi = sqi,
            beats = beats.size, goodBeats = good.size, ensemble = ensemble,
            channel = channel, frameRateHz = timing.frameRateHz, droppedFrames = timing.droppedFrames,
        )
    }

    /**
     * Quality of a finished recording from measured indicators only. [cnnGoodShare] is the share of
     * 10 s windows the quality CNN rated good, or null when the model is not installed or the
     * recording is too short for it.
     */
    fun quality(frames: List<PpgFrame>, reading: ToeReading, cfg: PpgConfig, cnnGoodShare: Double? = null): PpgQuality {
        val t = timing(frames)
        val red = if (frames.isEmpty()) 0.0 else frames.map { it.red }.average()
        val green = if (frames.isEmpty()) 1.0 else frames.map { it.green }.average().coerceAtLeast(1.0)
        val clipped = if (frames.isEmpty()) 0.0 else frames.map { it.clippedFraction }.average()
        val channel = chooseChannel(frames, cfg)
        val level = if (channel == PpgChannel.GREEN) green else red
        val driftRel = if (frames.size < 10 || t.frameRateHz < cfg.minFrameRateHz || level <= 0) null else {
            val fs = processingRate(t, cfg)
            val d = lowPass(resample(frames, fs, pick(channel)), fs, cfg.bandLowHz)
            (d.max() - d.min()) / level
        }
        val signal = listOf(
            QualityIndicator("frame_rate_hz", t.frameRateHz, ">= %.0f".format(cfg.minFrameRateHz), t.frameRateHz >= cfg.minFrameRateHz),
            QualityIndicator("duration_s", t.durationS, ">= %.0f".format(cfg.minDurationSeconds), t.durationS >= cfg.minDurationSeconds),
            QualityIndicator("contact_red_level", red, ">= %.0f and red/green >= %.1f".format(cfg.contactMinRed, cfg.contactMinRedToGreen),
                red >= cfg.contactMinRed && red / green >= cfg.contactMinRedToGreen),
            QualityIndicator("saturated_red_share", clipped, "<= %.2f, or green within %.0f–%.0f".format(cfg.clipMaxFraction, cfg.greenUsableMin, cfg.greenUsableMax),
                channel == PpgChannel.RED || green in cfg.greenUsableMin..cfg.greenUsableMax),
            QualityIndicator("motion_drift_rel", driftRel, "<= %.2f".format(cfg.motionMaxRelativeDrift), driftRel != null && driftRel <= cfg.motionMaxRelativeDrift),
            QualityIndicator("good_beats", reading.goodBeats.toDouble(), ">= %d and >= %.0f %% of beats".format(cfg.minBeats, cfg.minGoodBeatShare * 100),
                reading.goodBeats >= cfg.minBeats && reading.beats > 0 && reading.goodBeats.toDouble() / reading.beats >= cfg.minGoodBeatShare),
            QualityIndicator("beat_consistency_sqi", reading.sqi, ">= %.2f".format(cfg.minSqi), reading.sqi >= cfg.minSqi),
        )
        val timingChecks = listOf(
            QualityIndicator("dropped_frame_share", t.droppedFraction, "<= %.2f".format(cfg.maxDroppedFraction), t.droppedFraction <= cfg.maxDroppedFraction),
            QualityIndicator("steady_interval_share", t.steadyShare, ">= %.2f".format(cfg.minSteadyIntervalShare), t.steadyShare >= cfg.minSteadyIntervalShare),
        )
        val cnn = cnnGoodShare?.let { QualityIndicator("cnn_good_window_share", it, ">= %.2f".format(cfg.minCnnGoodShare), it >= cfg.minCnnGoodShare) }
        val amplitude = QualityIndicator("pulse_amplitude_pct", reading.perfusionIndexPct, "no limit (information)", null)
        val all = signal + timingChecks + listOfNotNull(cnn) + amplitude
        val limited = all.filter { it.ok != null }
        val grade = when {
            !reading.readable || signal.any { it.ok == false } -> PpgGrade.POOR
            timingChecks.any { it.ok == false } || cnn?.ok == false -> PpgGrade.INCONCLUSIVE
            else -> PpgGrade.GOOD
        }
        return PpgQuality(grade, (100.0 * limited.count { it.ok == true } / limited.size).roundToInt(), all)
    }

    /**
     * Attaches the quality to a reading. Pulse rate and every beat feature are kept only for a
     * GOOD recording; otherwise they are removed so that nothing unreliable can be reported.
     */
    fun finalise(reading: ToeReading, quality: PpgQuality): ToeReading = when {
        quality.grade == PpgGrade.GOOD -> reading.copy(quality = quality)
        else -> reading.copy(
            readable = false,
            problem = if (reading.readable) LiveAdvice.INCONCLUSIVE else reading.problem,
            heartRateBpm = null, perfusionIndexPct = null, riseTimeS = null, widthS = null, sharpness = null,
            dicroticNotch = null, ensemble = DoubleArray(0), quality = quality,
        )
    }

    /** A recording that stopped because frames stopped arriving. */
    fun interrupted(frames: List<PpgFrame>, cfg: PpgConfig): ToeReading {
        val t = timing(frames)
        val r = ToeReading(false, LiveAdvice.INTERRUPTED, null, null, null, null, null, null, 0.0, 0, 0, DoubleArray(0),
            channel = null, frameRateHz = t.frameRateHz, droppedFrames = t.droppedFrames)
        val q = quality(frames, r, cfg)
        return r.copy(quality = q.copy(grade = PpgGrade.POOR))
    }

    /**
     * Left and right side by side. CANNOT_READ if either toe is unreadable or the two toes were
     * read on different colour channels (pulse amplitude differs between channels, so the pair
     * would show a difference that is not in the feet). Otherwise CAPTURED, with the amplitude
     * ratio and shape correlation as exploratory observations. No cut-off, no warning.
     */
    fun compare(left: ToeReading, right: ToeReading): ToeComparison {
        if (!left.readable || !right.readable) {
            val r = buildList {
                if (!left.readable) add("left unreadable: ${left.problem}")
                if (!right.readable) add("right unreadable: ${right.problem}")
            }
            val result = when {
                // A clean pulse on one toe; the other had good contact but no pulse could be found.
                // A recording that failed for another reason (moved, interrupted, no cover) is CANNOT_READ.
                left.readable != right.readable && (if (left.readable) right.problem else left.problem) == LiveAdvice.FOOT_TOO_COLD -> ToePulseResult.ONE_SIDED
                // Good contact on both toes but too weak to find a pulse.
                left.problem == LiveAdvice.FOOT_TOO_COLD && right.problem == LiveAdvice.FOOT_TOO_COLD -> ToePulseResult.FLAT
                else -> ToePulseResult.CANNOT_READ
            }
            return ToeComparison(result, r, null, null)
        }
        if (left.channel != right.channel) {
            return ToeComparison(
                ToePulseResult.CANNOT_READ,
                listOf("left read on ${left.channel}, right on ${right.channel}: the two channels are not comparable"),
                null, null,
            )
        }
        val lp = left.perfusionIndexPct!!; val rp = right.perfusionIndexPct!!
        val ratio = min(lp, rp) / max(lp, rp).coerceAtLeast(1e-12)
        return ToeComparison(ToePulseResult.CAPTURED, emptyList(), ratio, pearson(left.ensemble, right.ensemble))
    }

    fun median(v: List<Double>): Double {
        if (v.isEmpty()) return Double.NaN
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    private fun median2d(rows: List<DoubleArray>): DoubleArray =
        DoubleArray(rows.first().size) { i -> median(rows.map { it[i] }) }

}
