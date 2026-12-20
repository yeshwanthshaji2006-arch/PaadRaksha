package `in`.paadraksha.app.haptics

import kotlin.math.roundToInt

/**
 * A ramped buzz as the (timings, amplitudes) pair that
 * `VibrationEffect.createWaveform(timings, amplitudes, -1)` expects.
 *
 * Shape: linear ramp up (~25 ms) → hold (~400 ms) → linear ramp down (~25 ms).
 * Ramps avoid the click/onset transient of a square pulse, which patients can detect
 * by sound or by a sharp mechanical jolt rather than by vibration sense.
 */
class BuzzWaveform(val timings: LongArray, val amplitudes: IntArray) {
    val totalMs: Long get() = timings.sum()

    companion object {
        fun build(amplitude: Int, rampUpMs: Long, holdMs: Long, rampDownMs: Long, stepMs: Long): BuzzWaveform {
            require(amplitude in 1..255) { "Amplitude must be 1..255, was $amplitude" }
            require(stepMs > 0)
            val t = ArrayList<Long>()
            val a = ArrayList<Int>()
            val upSteps = (rampUpMs / stepMs).toInt().coerceAtLeast(1)
            for (k in 1..upSteps) {
                t += stepMs
                a += scaled(amplitude, k.toDouble() / (upSteps + 1))
            }
            t += holdMs
            a += amplitude
            val downSteps = (rampDownMs / stepMs).toInt().coerceAtLeast(1)
            for (k in downSteps downTo 1) {
                t += stepMs
                a += scaled(amplitude, k.toDouble() / (downSteps + 1))
            }
            return BuzzWaveform(t.toLongArray(), a.toIntArray())
        }

        /**
         * Duty-cycle buzz for phones without amplitude control: an on/off pulse train lasting
         * [totalMs] (the same 25 + 400 + 25 ms envelope as amplitude mode). On segments use
         * amplitude 255; on a phone without amplitude control the platform treats any non-zero
         * amplitude as "on at default strength", and 0 as off. There is no smooth ramp in this mode:
         * the motor's own spin-up/spin-down is the only ramp.
         */
        fun dutyCycle(pattern: DutyPattern, totalMs: Long): BuzzWaveform {
            if (pattern.isContinuous) return BuzzWaveform(longArrayOf(totalMs), intArrayOf(255))
            val t = ArrayList<Long>()
            val a = ArrayList<Int>()
            var elapsed = 0L
            while (elapsed < totalMs) {
                val on = minOf(pattern.onMs.toLong(), totalMs - elapsed)
                t += on; a += 255; elapsed += on
                if (elapsed >= totalMs) break
                val off = minOf(pattern.offMs.toLong(), totalMs - elapsed)
                t += off; a += 0; elapsed += off
            }
            return BuzzWaveform(t.toLongArray(), a.toIntArray())
        }

        // Amplitude 0 would mean "motor off" inside a waveform, so ramps never go below 1.
        private fun scaled(amplitude: Int, fraction: Double): Int =
            (amplitude * fraction).roundToInt().coerceIn(1, amplitude)
    }
}
