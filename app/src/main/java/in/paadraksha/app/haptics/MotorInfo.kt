package `in`.paadraksha.app.haptics

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

/** What the platform reports about the vibration motor. Every field is null when the OS cannot tell us. */
data class MotorInfo(
    val sdkInt: Int,
    val hasVibrator: Boolean,
    val hasAmplitudeControl: Boolean,
    /** API 34+. NaN from the platform is mapped to null. */
    val resonantFrequencyHz: Float?,
    val qFactor: Float?,
    /** API 36+ (Android 16). */
    val minFrequencyHz: Float?,
    val maxFrequencyHz: Float?,
    val maxOutputAccelerationGs: Float?,
    /** (frequency Hz, max output acceleration g) pairs from the frequency profile. */
    val accelerationCurve: List<Pair<Float, Float>>,
    val envelopeEffectsSupported: Boolean,
) {
    companion object {
        fun read(vibrator: Vibrator): MotorInfo {
            val sdk = Build.VERSION.SDK_INT
            var resonant: Float? = null
            var q: Float? = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                resonant = vibrator.resonantFrequency.takeUnless { it.isNaN() || it <= 0f }
                q = vibrator.qFactor.takeUnless { it.isNaN() || it <= 0f }
            }
            var minF: Float? = null
            var maxF: Float? = null
            var maxG: Float? = null
            val curve = ArrayList<Pair<Float, Float>>()
            var envelope = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                envelope = runCatching { vibrator.areEnvelopeEffectsSupported() }.getOrDefault(false)
                runCatching { vibrator.frequencyProfile }.getOrNull()?.let { profile ->
                    minF = profile.minFrequencyHz.takeUnless { it.isNaN() || it <= 0f }
                    maxF = profile.maxFrequencyHz.takeUnless { it.isNaN() || it <= 0f }
                    maxG = profile.maxOutputAccelerationGs.takeUnless { it.isNaN() || it <= 0f }
                    val map = profile.frequenciesOutputAcceleration
                    for (i in 0 until map.size()) curve += map.keyAt(i).toFloat() to map.valueAt(i)
                }
            }
            return MotorInfo(
                sdkInt = sdk,
                hasVibrator = vibrator.hasVibrator(),
                hasAmplitudeControl = vibrator.hasAmplitudeControl(),
                resonantFrequencyHz = resonant,
                qFactor = q,
                minFrequencyHz = minF,
                maxFrequencyHz = maxF,
                maxOutputAccelerationGs = maxG,
                accelerationCurve = curve,
                envelopeEffectsSupported = envelope,
            )
        }

        /**
         * Android 16+ envelope effect: a 1.2 s frequency sweep across the motor's usable range at
         * constant intensity, for the Device fingerprint screen. Returns null when unsupported.
         */
        fun frequencySweep(info: MotorInfo): VibrationEffect? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || !info.envelopeEffectsSupported) return null
            val lo = info.minFrequencyHz ?: return null
            val hi = info.maxFrequencyHz ?: return null
            return runCatching {
                VibrationEffect.WaveformEnvelopeBuilder()
                    .setInitialFrequencyHz(lo)
                    .addControlPoint(0.6f, lo, 50)
                    .addControlPoint(0.6f, hi, 1_100)
                    .addControlPoint(0.0f, hi, 50)
                    .build()
            }.getOrNull()
        }
    }
}
