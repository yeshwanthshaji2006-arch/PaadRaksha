package `in`.paadraksha.app.haptics

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Thin wrapper over the platform vibrator. Calls are non-blocking (the platform schedules the
 * waveform), so callers run them from a background coroutine and use the returned
 * `elapsedRealtimeNanos` onset time, which shares a clock with SensorEvent.timestamp.
 */
class HapticEngine(context: Context) {

    val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION") // getSystemService(VIBRATOR_SERVICE) is the only option below API 31.
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

    val hasVibrator: Boolean get() = vibrator.hasVibrator()

    /** Without amplitude control every buzz has the same strength, so a threshold test is impossible. */
    val hasAmplitudeControl: Boolean get() = hasVibrator && vibrator.hasAmplitudeControl()

    /** Plays the waveform once. Returns the onset time (elapsedRealtimeNanos) at the moment of the call. */
    @SuppressLint("MissingPermission") // VIBRATE is declared in the manifest (normal permission).
    fun play(waveform: BuzzWaveform): Long {
        val effect = VibrationEffect.createWaveform(waveform.timings, waveform.amplitudes, -1)
        val onset = SystemClock.elapsedRealtimeNanos()
        vibrate(effect)
        return onset
    }

    @SuppressLint("MissingPermission")
    fun vibrate(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // USAGE_MEDIA: not subject to the "touch feedback" toggle, which would silently kill the test.
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
        } else {
            vibrator.vibrate(effect)
        }
    }

    @SuppressLint("MissingPermission")
    fun cancel() = vibrator.cancel()
}
