package `in`.paadraksha.app.haptics

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * The 40 stimulus levels, log-spaced across vibration amplitude 1–255.
 *
 * Amplitudes are integers, so pure log spacing would repeat values at the low end
 * (1, 1, 1, 2, 2, ...). We keep every level distinct: each level is the log-spaced value,
 * but at least one more than the level below it. That makes the bottom few levels linear
 * steps of 1 and the rest log-spaced. The top level is always exactly [max].
 */
class AmplitudeLevels(
    val count: Int = 40,
    val min: Int = 1,
    val max: Int = 255,
) {
    val amplitudes: IntArray = build()

    private fun build(): IntArray {
        require(count >= 2) { "Need at least 2 levels" }
        require(min >= 1 && max <= 255 && max - min + 1 >= count) { "Range too small for $count distinct levels" }
        val lnMin = ln(min.toDouble())
        val lnMax = ln(max.toDouble())
        val out = IntArray(count)
        for (i in 0 until count) {
            val ideal = exp(lnMin + (lnMax - lnMin) * i / (count - 1)).roundToInt()
            out[i] = if (i == 0) min else maxOf(ideal, out[i - 1] + 1)
        }
        // Forward pass can overshoot near the top only if the range is tiny; pull back so the top is max
        // and values stay strictly increasing.
        out[count - 1] = max
        for (i in count - 2 downTo 0) {
            if (out[i] >= out[i + 1]) out[i] = out[i + 1] - 1
        }
        return out
    }

    fun amplitudeOf(level: Int): Int = amplitudes[level.coerceIn(0, count - 1)]

    /** Continuous level (e.g. a QUEST threshold like 17.3) → amplitude, interpolated in log space. */
    fun amplitudeAt(level: Double): Double {
        val l = level.coerceIn(0.0, (count - 1).toDouble())
        val lo = l.toInt().coerceAtMost(count - 2)
        val f = l - lo
        val a = ln(amplitudes[lo].toDouble())
        val b = ln(amplitudes[lo + 1].toDouble())
        return exp(a + (b - a) * f)
    }

    /** Amplitude expressed as a percentage of full scale, for display. */
    fun percentOfMax(level: Double): Double = amplitudeAt(level) / max * 100.0
}
