package `in`.paadraksha.app.psychophysics

import kotlin.math.exp
import kotlin.math.ln

/**
 * QUEST-style Bayesian adaptive threshold estimation (after Watson & Pelli, 1983, "QUEST: A
 * Bayesian adaptive psychometric method", Perception & Psychophysics 33:113–120). Written from
 * the published method; no code copied.
 *
 * Stimulus and threshold are both in LEVEL units (0 .. levelCount-1, the log-spaced amplitude
 * levels), so the psychometric function is logistic in log-amplitude:
 *
 *   P(felt | x, θ) = γ + (1 − γ − δ) / (1 + exp(−β (x − θ)))
 *
 * γ = guess rate (from blank-trial false alarms), δ = lapse rate (~3 %), β = slope per level.
 *
 * Because γ is re-estimated as blank trials come in, the posterior is recomputed from the full
 * trial history each time (cheap: ≤ 30 trials × ~200 grid points) instead of updated in place.
 */
class Quest(
    val levelCount: Int,
    priorMean: Double,
    priorSd: Double,
    val slope: Double,
    val lapse: Double,
    initialGuess: Double,
    gridStep: Double = 0.25,
    /** Grid extends beyond the stimulus range so "can't feel even the strongest" is representable. */
    gridMargin: Double = 6.0,
) {
    val grid: DoubleArray
    private val logPrior: DoubleArray
    private val history = ArrayList<Pair<Int, Boolean>>()

    var guess: Double = initialGuess
        private set

    private var posterior: DoubleArray

    init {
        val lo = -gridMargin
        val hi = levelCount - 1 + gridMargin
        val n = ((hi - lo) / gridStep).toInt() + 1
        grid = DoubleArray(n) { lo + it * gridStep }
        logPrior = DoubleArray(n) { val z = (grid[it] - priorMean) / priorSd; -0.5 * z * z }
        posterior = normalise(logPrior.copyOf())
    }

    val trialCount: Int get() = history.size

    fun pFelt(x: Double, theta: Double, g: Double = guess): Double =
        g + (1 - g - lapse) / (1 + exp(-slope * (x - theta)))

    fun update(level: Int, felt: Boolean) {
        history += level to felt
        recompute()
    }

    fun setGuess(g: Double) {
        if (g != guess) { guess = g; recompute() }
    }

    private fun recompute() {
        val lp = logPrior.copyOf()
        for ((x, felt) in history) {
            for (i in grid.indices) {
                val p = pFelt(x.toDouble(), grid[i])
                lp[i] += ln(if (felt) p else 1 - p)
            }
        }
        posterior = normalise(lp)
    }

    private fun normalise(logP: DoubleArray): DoubleArray {
        val m = logP.max()
        var s = 0.0
        val out = DoubleArray(logP.size) { exp(logP[it] - m).also { v -> s += v } }
        for (i in out.indices) out[i] /= s
        return out
    }

    fun posterior(): DoubleArray = posterior.copyOf()

    fun mean(): Double = grid.indices.sumOf { grid[it] * posterior[it] }

    fun mode(): Double = grid[posterior.indices.maxBy { posterior[it] }]

    fun quantile(q: Double): Double {
        var c = 0.0
        for (i in grid.indices) {
            c += posterior[i]
            if (c >= q) return grid[i]
        }
        return grid.last()
    }

    /** Width of the central 95 % credible interval, in levels. */
    fun ci95Width(): Double = quantile(0.975) - quantile(0.025)

    /**
     * Next stimulus level: the one that minimises the expected posterior entropy
     * (maximum expected information gain). Falls back to the rounded posterior mode on ties.
     */
    fun nextLevel(): Int {
        var best = mode().toInt().coerceIn(0, levelCount - 1)
        var bestH = Double.MAX_VALUE
        val post = posterior
        val tmpYes = DoubleArray(grid.size)
        val tmpNo = DoubleArray(grid.size)
        for (x in 0 until levelCount) {
            var pYes = 0.0
            for (i in grid.indices) {
                val p = pFelt(x.toDouble(), grid[i])
                tmpYes[i] = post[i] * p
                tmpNo[i] = post[i] * (1 - p)
                pYes += tmpYes[i]
            }
            val pNo = 1 - pYes
            val h = pYes * entropy(tmpYes, pYes) + pNo * entropy(tmpNo, pNo)
            if (h < bestH - 1e-12) { bestH = h; best = x }
        }
        return best
    }

    private fun entropy(unnorm: DoubleArray, total: Double): Double {
        if (total <= 0) return 0.0
        var h = 0.0
        for (v in unnorm) {
            val p = v / total
            if (p > 0) h -= p * ln(p)
        }
        return h
    }
}
