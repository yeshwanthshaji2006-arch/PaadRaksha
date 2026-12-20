package `in`.paadraksha.app.sensing

/**
 * Per-phone amplitude → energy-rise curve measured with the phone lying on a table.
 * Built from repeated sweeps; each amplitude stores the median rise (robust to one bad sweep).
 */
class CalibrationCurve(points: Map<Int, Double>) {
    private val sorted: List<Pair<Int, Double>> = points.entries.map { it.key to it.value }.sortedBy { it.first }

    val isEmpty: Boolean get() = sorted.isEmpty()
    val points: List<Pair<Int, Double>> get() = sorted

    /** Expected table rise at [amplitude]; linear interpolation between measured amplitudes. */
    fun expectedRise(amplitude: Int): Double? {
        if (sorted.isEmpty()) return null
        sorted.firstOrNull { it.first == amplitude }?.let { return it.second }
        if (amplitude <= sorted.first().first) return sorted.first().second
        if (amplitude >= sorted.last().first) return sorted.last().second
        val hi = sorted.indexOfFirst { it.first > amplitude }
        val (a0, e0) = sorted[hi - 1]
        val (a1, e1) = sorted[hi]
        return e0 + (e1 - e0) * (amplitude - a0).toDouble() / (a1 - a0)
    }

    /** Lowest amplitude whose table rise clears [noiseFloor]: below it, delivery cannot be confirmed. */
    fun lowestDetectableAmplitude(noiseFloor: Double): Int? = sorted.firstOrNull { it.second >= noiseFloor }?.first

    companion object {
        fun fromSweeps(samples: List<Pair<Int, Double>>): CalibrationCurve =
            CalibrationCurve(samples.groupBy({ it.first }, { it.second }).mapValues { (_, v) -> median(v) })

        fun median(v: List<Double>): Double {
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }
    }
}
