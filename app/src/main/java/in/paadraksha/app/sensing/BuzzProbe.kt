package `in`.paadraksha.app.sensing

import android.os.SystemClock
import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.haptics.BuzzWaveform
import `in`.paadraksha.app.haptics.HapticEngine
import kotlinx.coroutines.delay

/**
 * Plays one buzz (or a silent "blank" of the same length) and measures it with the phone's own
 * sensors. Used by calibration, the bench screen and the screening test, so all three measure
 * energy the same way. Call from a background dispatcher.
 */
class BuzzProbe(
    private val haptics: HapticEngine,
    private val recorder: SensorRecorder,
) {
    data class Played(val onsetNs: Long, val isBlank: Boolean, val durationMs: Long)

    /**
     * Waits out the baseline, then starts the buzz. Returns as soon as the buzz has started;
     * use [measure] after the buzz has ended (or after a tap) to analyse it.
     * @param waveform null = blank trial (nothing is played, timing is identical)
     */
    suspend fun start(waveform: BuzzWaveform?, config: TestConfig): Played {
        check(recorder.isRunning) { "SensorRecorder must be running" }
        delay(config.baselineMs) // quiet baseline before every buzz
        val total = config.rampUpMs + config.holdMs + config.rampDownMs
        val onset = if (waveform != null) haptics.play(waveform) else SystemClock.elapsedRealtimeNanos()
        return Played(onset, waveform == null, waveform?.totalMs ?: total)
    }

    /** Waits until the sensor buffer covers the window end, then analyses it. */
    suspend fun measure(played: Played, config: TestConfig, cutoffNs: Long? = null): TrialMeasurement {
        val holdStart = played.onsetNs + ms(config.rampUpMs) + MOTOR_SPINUP_NS
        val holdEnd = played.onsetNs + ms(config.rampUpMs + config.holdMs)
        val buzzTo = if (cutoffNs != null) minOf(holdEnd, cutoffNs - TAP_GUARD_NS) else holdEnd
        val buzzFrom = minOf(holdStart, buzzTo - MIN_WINDOW_NS)
        // Sensor events arrive in batches; wait (bounded) until the buffer has passed the window end.
        var waited = 0
        while (recorder.latestAccelTimestamp() < buzzTo && waited < 400) { delay(10); waited += 10 }
        val from = played.onsetNs - ms(config.baselineMs) - SignalPipeline.WARMUP_NS
        val accel = recorder.accelWindow(from, buzzTo)
        val gyro = recorder.gyroWindow(from, buzzTo)
        return SignalPipeline.analyse(
            accel, gyro,
            baselineFromNs = played.onsetNs - ms(config.baselineMs),
            onsetNs = played.onsetNs,
            buzzFromNs = buzzFrom,
            buzzToNs = buzzTo,
            highPassHz = config.highPassHz,
            movementLowPassHz = config.movementLowPassHz,
        )
    }

    /** Convenience: play and measure the full buzz (no tap), then let the motor ring down. */
    suspend fun probe(amplitude: Int?, config: TestConfig): TrialMeasurement =
        probe(amplitude?.let { BuzzWaveform.build(it, config.rampUpMs, config.holdMs, config.rampDownMs, config.waveformStepMs) }, config)

    suspend fun probe(waveform: BuzzWaveform?, config: TestConfig): TrialMeasurement {
        val p = start(waveform, config)
        delay(p.durationMs + 20)
        val m = measure(p, config)
        return m
    }

    private fun ms(v: Long) = v * 1_000_000L

    companion object {
        /** Motors take a few tens of ms to reach steady amplitude; skip that part of the hold. */
        const val MOTOR_SPINUP_NS = 30_000_000L
        /** A tap itself shakes the phone; stop analysing shortly before it. */
        const val TAP_GUARD_NS = 30_000_000L
        const val MIN_WINDOW_NS = 60_000_000L
    }
}
