package `in`.paadraksha.app.psychophysics

import android.os.SystemClock
import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.data.TrialRow
import `in`.paadraksha.app.haptics.StimulusLadder
import `in`.paadraksha.app.sensing.BuzzProbe
import `in`.paadraksha.app.sensing.SensorRecorder
import `in`.paadraksha.app.sensing.TrialQuality
import `in`.paadraksha.app.sensing.TrialVerdict
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random

/** Live progress for the test screen. */
data class SessionProgress(
    val accepted: Int,
    val maxTrials: Int,
    val isPractice: Boolean,
    val buzzing: Boolean,
    val lastFeedback: TrialFeedback?,
)

/**
 * Runs one adaptive vibration test: timing, sensors, taps, quality checks, masking noise.
 * Runs on a background dispatcher; the only thing the UI thread does is call [onTap].
 */
class ScreeningSession(
    /** Must already be scaled to the ladder: `baseConfig.forLadder(ladder.count)`. */
    private val config: TestConfig,
    private val ladder: StimulusLadder,
    private val probe: BuzzProbe,
    private val recorder: SensorRecorder,
    /** False only for demo mode on an uncalibrated amplitude phone. */
    private val deliveryCheck: Boolean,
    private val masking: MaskingPlayer?,
    private val random: Random = Random.Default,
) {
    /** Tap times in elapsedRealtimeNanos. */
    private val taps = CopyOnWriteArrayList<Long>()
    val trialRows = ArrayList<TrialRow>()

    /** Called from the UI. [eventUptimeMs] is the touch event's uptime timestamp, converted to the sensor clock here. */
    fun onTap(eventUptimeMs: Long) {
        val offsetMs = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
        taps += (eventUptimeMs + offsetMs) * 1_000_000L
    }

    /** Set true to pause between trials (the current trial finishes first). */
    val paused = kotlinx.coroutines.flow.MutableStateFlow(false)

    suspend fun run(onProgress: (SessionProgress) -> Unit): AdaptiveResult {
        val practiceLevel = (ladder.count * 3) / 4
        val test = AdaptiveTest(config, random, practiceLevel = practiceLevel)
        try {
            recorder.start()
            masking?.start()
            delay(800)
            while (true) {
                // Pause: wait here, between trials, until resumed.
                paused.first { !it }
                val spec = test.next() ?: break
                val waveform = spec.level?.let { ladder.waveform(it, config) }
                onProgress(SessionProgress(test.accepted, config.maxTrials, spec.isPractice, buzzing = false, lastFeedback = null))
                taps.clear()
                val played = probe.start(waveform, config)
                onProgress(SessionProgress(test.accepted, config.maxTrials, spec.isPractice, buzzing = true, lastFeedback = null))
                val buzzEndNs = played.onsetNs + played.durationMs * 1_000_000L
                val windowEndNs = played.onsetNs + config.responseWindowMs * 1_000_000L
                delay(((windowEndNs - SystemClock.elapsedRealtimeNanos()) / 1_000_000L).coerceAtLeast(0))

                val baselineStart = played.onsetNs - config.baselineMs * 1_000_000L
                val tapsNow = taps.toList()
                val early = tapsNow.filter { it in baselineStart until played.onsetNs }.minOrNull()
                val firstTap = tapsNow.filter { it >= played.onsetNs }.minOrNull()
                val response = ResponseClassifier.classify(played.onsetNs, firstTap, early, config)

                val m = probe.measure(played, config, cutoffNs = firstTap)
                val expected = spec.level?.let { ladder.expectedRise(it) }
                val verdict = if (spec.isPractice) TrialVerdict.OK else TrialQuality.assess(
                    m, isBlank = spec.isBlank, expectedTableRise = expected, config = config,
                    deliveryCheck = deliveryCheck,
                )
                val feedback = test.submit(spec, response, verdict)
                if (!spec.isPractice) {
                    trialRows += TrialRow(
                        screeningId = 0, position = spec.position, attempt = spec.attempt, level = spec.level,
                        stimulus = spec.level?.let { ladder.describe(it) }, response = response.name, verdict = verdict.name, feedback = feedback.name,
                        energyRise = m.energyRise, gyroRms = m.gyroRms, accelLowP2p = m.accelLowP2p,
                        sampleRateHz = m.sampleRateHz, reactionMs = firstTap?.let { (it - played.onsetNs) / 1_000_000L },
                    )
                }
                onProgress(SessionProgress(test.accepted, config.maxTrials, spec.isPractice, buzzing = false, lastFeedback = feedback))

                // Random 3–6 s gap from the end of this buzz to the start of the next (which begins with its baseline).
                val gapMs = random.nextLong(config.gapMinMs, config.gapMaxMs + 1)
                val nextOnsetNs = buzzEndNs + gapMs * 1_000_000L
                val waitMs = (nextOnsetNs - SystemClock.elapsedRealtimeNanos()) / 1_000_000L - config.baselineMs
                if (waitMs > 0) delay(waitMs)
            }
        } finally {
            try { masking?.stop() } finally { recorder.stop() }
        }
        return test.result()
    }
}
