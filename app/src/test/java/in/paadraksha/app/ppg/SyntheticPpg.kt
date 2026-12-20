package `in`.paadraksha.app.ppg

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthetic camera-PPG for tests only: red = DC × (1 − PI/100 × pulse shape), 30 fps by default, ±2 ms timestamp jitter.
 * Normal shape: fast systolic upstroke plus a reflected (dicrotic) wave.
 * Damped shape: slow, rounded upstroke and no reflected wave (as distal to an artery narrowing).
 */
object SyntheticPpg {
    fun frames(
        hr: Double = 72.0, pi: Double = 1.0, dc: Double = 180.0, seconds: Double = 30.0,
        damped: Boolean = false, noise: Double = 0.02, driftRel: Double = 0.0,
        green: Double = 40.0, clipped: Double = 0.0, seed: Int = 1, startNs: Long = 0L,
        /** Pulse also on the green channel (as on real phones), with this PI in %. 0 = flat green. */
        greenPi: Double = 0.0,
        /** Camera frame rate. */
        fps: Double = 30.0,
    ): List<PpgFrame> {
        val rnd = Random(seed)
        val period = 60.0 / hr
        val n = (seconds * fps).toInt()
        val stepNs = (1e9 / fps).toLong()
        fun shape(ph: Double): Double {
            val t = ph * period
            return if (damped) exp(-((t - 0.40) / 0.22).let { it * it })
            else exp(-((t - 0.15) / 0.08).let { it * it }) + 0.45 * exp(-((t - 0.42) / 0.09).let { it * it })
        }
        val grid = (0 until 200).map { shape(it / 200.0) }
        val amp = grid.max() - grid.min()
        var t = startNs
        return List(n) {
            t += stepNs + rnd.nextLong(-2_000_000, 2_000_000)
            val s = t / 1e9
            val ph = (s % period) / period
            val drift = 1 + driftRel * sin(2 * PI * s / 7.0)
            val red = dc * drift * (1 - pi / 100 * shape(ph) / amp) + rnd.nextDouble(-1.0, 1.0) * noise * 1.7
            val g = green * drift * (1 - greenPi / 100 * shape(ph) / amp) + rnd.nextDouble(-1.0, 1.0) * noise * 0.4
            PpgFrame(t, red, g, clipped)
        }
    }
}
