package `in`.paadraksha.app.ppg

/**
 * One toe recording, independent of the camera (testable on the JVM).
 * Frames arrive from the camera thread; [tick] is called a few times a second from the UI.
 * The countdown runs only while the live signal is GOOD, and pauses otherwise (it does not reset).
 * Analysis uses the longest unbroken stretch of good signal.
 */
class ToeCaptureSession(private val cfg: PpgConfig, private val maxSeconds: Double? = null) {
    /** Recording ceiling: the configured capture length, or a test override. A leftover 75 s made a
     *  poor-signal toe sit for over a minute looking stuck; the configured capture is 30 s. */
    private val capSeconds: Double = maxSeconds ?: cfg.captureSeconds.toDouble()

    data class Live(
        val advice: LiveAdvice,
        val sqi: Double,
        val goodSeconds: Double,
        val elapsedSeconds: Double,
        /** Band-passed, inverted, scaled −1..1 signal of the judged window, on [channel], for drawing. */
        val waveform: FloatArray,
        val done: Boolean,
        val timedOut: Boolean,
        /** Mean red / green (0–255) and share of saturated red pixels over the window, for the on-screen diagnosis. */
        val red: Double = 0.0,
        val green: Double = 0.0,
        val clipped: Double = 0.0,
        /** True once beats were found and compared, so [sqi] is meaningful. */
        val sqiMeasured: Boolean = false,
        /** The channel the analysis used for this window; the waveform is drawn from the same one. */
        val channel: PpgChannel = PpgChannel.RED,
        /** Frame rate measured over the window. */
        val frameRateHz: Double = 0.0,
    )

    private val frames = ArrayList<PpgFrame>()
    private var lastTickNs = -1L
    private var goodNs = 0L
    private var runStart = -1
    private var bestRun = 0 until 0
    /** Wall-clock time of the last frame (or of creation), to notice that frames stopped arriving. */
    private var lastFrameWallNs = System.nanoTime()

    @Synchronized fun add(f: PpgFrame, wallNs: Long = System.nanoTime()) {
        // Malformed samples must not reset the stall timer or contaminate the filters.
        if (f.red !in 0.0..255.0 || f.green !in 0.0..255.0 || f.clippedFraction !in 0.0..1.0) return
        if (frames.isEmpty() || f.tNs > frames.last().tNs) { frames += f; lastFrameWallNs = wallNs }
    }

    /**
     * True when no frame has arrived for [seconds]: the app went to the background, another app took
     * the camera, or the camera failed. The frame timestamps cannot show this, so wall-clock time is used.
     */
    @Synchronized fun stalled(nowWallNs: Long = System.nanoTime(), seconds: Double = STALL_SECONDS): Boolean =
        (nowWallNs - lastFrameWallNs) / 1e9 > seconds

    @Synchronized fun snapshot(): List<PpgFrame> = frames.toList()

    /** Drops everything recorded so far (used once exposure is locked, so the settling period is not analysed). */
    @Synchronized fun reset() {
        frames.clear(); lastTickNs = -1L; goodNs = 0L; runStart = -1; bestRun = 0 until 0
    }

    /** True if the last second of frames shows the toe covering the lens (red-dominant, or red saturated by the torch). */
    @Synchronized fun hasContact(): Boolean {
        if (frames.isEmpty()) return false
        val now = frames.last().tNs
        if (now - frames.first().tNs < 1_000_000_000L) return false
        val last = frames.takeLastWhile { now - it.tNs <= 1_000_000_000L }
        if (last.size < 8) return false
        return last.all { f -> f.clippedFraction > cfg.clipMaxFraction || (f.red >= cfg.contactMinRed && f.red / f.green.coerceAtLeast(1.0) >= cfg.contactMinRedToGreen) }
    }

    fun tick(): Live {
        val all = snapshot()
        if (all.size < 10) return Live(LiveAdvice.WAITING, 0.0, 0.0, 0.0, FloatArray(0), false, false)
        val nowNs = all.last().tNs
        val elapsed = (nowNs - all.first().tNs) / 1e9
        val window = PpgSignal.liveWindow(all, cfg)
        val reading = PpgSignal.analyse(window, cfg, liveMode = true, elapsedS = elapsed)
        val advice = if (window.size < 10) LiveAdvice.WAITING else reading.problem ?: LiveAdvice.GOOD
        val channel = reading.channel ?: PpgSignal.chooseChannel(window, cfg)

        synchronized(this) {
            if (advice == LiveAdvice.GOOD) {
                if (lastTickNs > 0) goodNs += nowNs - lastTickNs
                if (runStart < 0) runStart = (frames.size - window.size).coerceAtLeast(0)
                val run = runStart until frames.size
                if (run.count() > bestRun.count()) bestRun = run
            } else {
                runStart = -1
            }
            lastTickNs = nowNs
        }
        val good = goodNs / 1e9
        return Live(
            advice = advice, sqi = reading.sqi, goodSeconds = good, elapsedSeconds = elapsed,
            waveform = waveform(window, channel), done = good >= cfg.goodSecondsNeeded,
            timedOut = elapsed >= capSeconds && good < cfg.goodSecondsNeeded,
            red = window.map { it.red }.average(), green = window.map { it.green }.average(),
            clipped = window.map { it.clippedFraction }.average(), sqiMeasured = reading.beats >= 3,
            channel = channel, frameRateHz = reading.frameRateHz,
        )
    }

    /** Longest unbroken good stretch; falls back to the last [PpgConfig.goodSecondsNeeded] s. */
    @Synchronized fun bestSegment(): List<PpgFrame> {
        if (!bestRun.isEmpty()) {
            val seg = frames.subList(bestRun.first, bestRun.last + 1)
            if ((seg.last().tNs - seg.first().tNs) / 1e9 >= cfg.minDurationSeconds) return seg.toList()
        }
        if (frames.isEmpty()) return emptyList()
        val from = frames.last().tNs - (cfg.goodSecondsNeeded * 1e9).toLong()
        return frames.filter { it.tNs >= from }
    }

    /**
     * What is drawn: the same channel the analysis used, filtered at the measured frame rate, with the
     * filter margins cut off so edge ringing is never shown as if it were pulse.
     */
    private fun waveform(window: List<PpgFrame>, channel: PpgChannel): FloatArray {
        if (window.size < 10) return FloatArray(0)
        val timing = PpgSignal.timing(window)
        if (timing.frameRateHz < cfg.minFrameRateHz) return FloatArray(0)
        val fs = PpgSignal.processingRate(timing, cfg)
        val x = PpgSignal.resample(window, fs, PpgSignal.pick(channel))
        val full = PpgSignal.bandPass(x, fs, cfg.bandLowHz, cfg.bandHighHz)
        val trim = (cfg.edgeTrimSeconds * fs).toInt()
        val y = if (full.size > 2 * trim + (3 * fs).toInt()) full.copyOfRange(trim, full.size - trim) else full
        val m = y.maxOf { kotlin.math.abs(it) }.takeIf { it > 1e-12 } ?: 1.0
        return FloatArray(y.size) { (-y[it] / m).toFloat() }
    }

    companion object {
        /** No frame for this long → the recording was interrupted. */
        const val STALL_SECONDS = 3.0
    }
}
