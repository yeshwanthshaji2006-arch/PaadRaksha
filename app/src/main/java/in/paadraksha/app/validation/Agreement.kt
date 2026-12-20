package `in`.paadraksha.app.validation

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Agreement between this app and a reference device, computed only from pairs the worker stored.
 *
 * Every statistic is null ("not enough data") until its minimum sample size is reached. The minimums
 * are engineering choices that stop a number being shown from two or three pairs; they do not make a
 * small sample a validation. Nothing here is a clinical accuracy claim.
 */
object Agreement {
    /** Pairs needed before an error or agreement figure is shown. */
    const val MIN_PAIRS = 5
    /** Pairs needed before limits of agreement are shown (they rest on a standard deviation). */
    const val MIN_PAIRS_LOA = 10
    /** Reference-positive (or reference-negative) cases needed before sensitivity (or specificity) is shown. */
    const val MIN_PER_CLASS = 5
    /** Cases of each class needed before cut-offs are proposed. */
    const val MIN_PER_CLASS_CUTOFF = 10

    /** Pulse rate, app minus reference, in beats per minute. */
    data class PulseRate(
        val n: Int,
        val mae: Double?,
        /** Mean of (app − reference): positive = the app reads high. */
        val bias: Double?,
        val rmse: Double?,
        /** Bland–Altman 95 % limits of agreement: bias ± 1.96 × SD of the differences. */
        val loaLow: Double?,
        val loaHigh: Double?,
    )

    /** [pairs] = (app value, reference value). */
    fun pulseRate(pairs: List<Pair<Double, Double>>): PulseRate {
        val n = pairs.size
        if (n < MIN_PAIRS) return PulseRate(n, null, null, null, null, null)
        val d = pairs.map { it.first - it.second }
        val bias = d.average()
        val mae = d.map { abs(it) }.average()
        val rmse = sqrt(d.map { it * it }.average())
        if (n < MIN_PAIRS_LOA) return PulseRate(n, mae, bias, rmse, null, null)
        val sd = sqrt(d.sumOf { (it - bias) * (it - bias) } / (n - 1))
        return PulseRate(n, mae, bias, rmse, bias - 1.96 * sd, bias + 1.96 * sd)
    }

    /** App finding against the reference finding (true = loss of protective sensation). */
    data class Classification(
        val n: Int, val truePositive: Int, val falsePositive: Int, val trueNegative: Int, val falseNegative: Int,
        val agreement: Double?, val sensitivity: Double?, val specificity: Double?,
    ) {
        val referencePositives: Int get() = truePositive + falseNegative
        val referenceNegatives: Int get() = trueNegative + falsePositive
    }

    /** [pairs] = (app positive, reference positive). */
    fun classification(pairs: List<Pair<Boolean, Boolean>>): Classification {
        val tp = pairs.count { it.first && it.second }
        val fp = pairs.count { it.first && !it.second }
        val tn = pairs.count { !it.first && !it.second }
        val fn = pairs.count { !it.first && it.second }
        val n = pairs.size
        return Classification(
            n, tp, fp, tn, fn,
            agreement = if (n >= MIN_PAIRS) (tp + tn).toDouble() / n else null,
            sensitivity = if (tp + fn >= MIN_PER_CLASS) tp.toDouble() / (tp + fn) else null,
            specificity = if (tn + fp >= MIN_PER_CLASS) tn.toDouble() / (tn + fp) else null,
        )
    }

    /** Difference between two runs of the same test on the same foot in one session. */
    data class Repeatability(val n: Int, val meanAbsDiff: Double?, val sdDiff: Double?, val maxAbsDiff: Double?)

    /** [runs] = (first run, second run). */
    fun repeatability(runs: List<Pair<Double, Double>>): Repeatability {
        val n = runs.size
        if (n < MIN_PAIRS) return Repeatability(n, null, null, null)
        val d = runs.map { it.second - it.first }
        val mean = d.average()
        val sd = sqrt(d.sumOf { (it - mean) * (it - mean) } / (n - 1))
        return Repeatability(n, d.map { abs(it) }.average(), sd, d.maxOf { abs(it) })
    }

    /**
     * Reference finding from the exam the worker entered. A monofilament not felt at any tested site,
     * or a tuning fork not felt, counts as loss of protective sensation. null = no reference exam given.
     */
    fun referenceLops(monofilamentSitesTested: Int?, monofilamentSitesFelt: Int?, tuningForkFelt: Boolean?): Boolean? {
        val mono = if (monofilamentSitesTested != null && monofilamentSitesTested > 0 && monofilamentSitesFelt != null)
            monofilamentSitesFelt < monofilamentSitesTested else null
        val fork = tuningForkFelt?.let { !it }
        if (mono == null && fork == null) return null
        return mono == true || fork == true
    }

    data class Cutoffs(
        /** Thresholds at or below this are in the range where no reference-positive case was seen. */
        val normalMax: Double,
        /** Thresholds above this are called loss of protective sensation. */
        val referAbove: Double,
        /** Sensitivity and specificity of [referAbove] on the same pairs it was chosen from (optimistic). */
        val sensitivity: Double,
        val specificity: Double,
        val positives: Int,
        val negatives: Int,
    )

    /**
     * Proposes nerve cut-offs from (threshold level, reference LOPS) pairs collected on one phone.
     * Refer cut-off: the candidate with the highest sensitivity + specificity; on a tie the lower one,
     * because missing a numb foot is the worse error. Normal cut-off: just below the lowest threshold
     * of any reference-positive case, never above the refer cut-off.
     * null until there are [MIN_PER_CLASS_CUTOFF] cases of each class.
     */
    fun proposeCutoffs(points: List<Pair<Double, Boolean>>): Cutoffs? {
        val pos = points.filter { it.second }.map { it.first }
        val neg = points.filter { !it.second }.map { it.first }
        if (pos.size < MIN_PER_CLASS_CUTOFF || neg.size < MIN_PER_CLASS_CUTOFF) return null
        val values = points.map { it.first }.distinct().sorted()
        val candidates = if (values.size < 2) listOf(values.first()) else values.zipWithNext { a, b -> (a + b) / 2 }
        var best = candidates.first()
        var bestJ = Double.NEGATIVE_INFINITY
        var bestSens = 0.0
        var bestSpec = 0.0
        for (c in candidates) {
            val sens = pos.count { it > c }.toDouble() / pos.size
            val spec = neg.count { it <= c }.toDouble() / neg.size
            val j = sens + spec
            if (j > bestJ + 1e-12) { bestJ = j; best = c; bestSens = sens; bestSpec = spec }
        }
        val lowestPositive = pos.min()
        val below = values.lastOrNull { it < lowestPositive }
        val normal = (if (below != null) (below + lowestPositive) / 2 else lowestPositive - 0.5).coerceAtMost(best).coerceAtLeast(0.0)
        return Cutoffs(normal, best, bestSens, bestSpec, pos.size, neg.size)
    }

    /** One nerve run, for pairing repeats. */
    data class NerveRun(val patientId: String, val foot: String, val createdAtMillis: Long, val thresholdLevel: Double)

    /**
     * Consecutive runs on the same ID and the same foot on the same calendar day, as (earlier, later).
     * Three runs give two pairs.
     */
    fun repeatPairs(runs: List<NerveRun>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<Double, Double>> =
        runs.groupBy { Triple(it.patientId, it.foot, day(it.createdAtMillis, zone)) }
            .values.flatMap { g -> g.sortedBy { it.createdAtMillis }.zipWithNext { a, b -> a.thresholdLevel to b.thresholdLevel } }

    private fun day(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
}
