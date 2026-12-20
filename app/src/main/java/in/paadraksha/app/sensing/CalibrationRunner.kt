package `in`.paadraksha.app.sensing

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.data.CalibrationDao
import `in`.paadraksha.app.data.CalibrationPoint
import `in`.paadraksha.app.haptics.AmplitudeLevels
import kotlinx.coroutines.delay

/**
 * First-run calibration with the phone flat on a table: sweeps all 40 levels several times
 * (order shuffled each sweep so motor warm-up does not bias one end), stores the median
 * energy rise per amplitude in Room.
 */
class CalibrationRunner(
    private val probe: BuzzProbe,
    private val recorder: SensorRecorder,
    private val dao: CalibrationDao,
) {
    suspend fun run(config: TestConfig, levels: AmplitudeLevels, onProgress: (done: Int, total: Int, amp: Int, rise: Double) -> Unit): CalibrationCurve {
        val samples = ArrayList<Pair<Int, Double>>()
        val rates = ArrayList<Double>()
        val total = levels.count * config.calibrationRepeats
        var done = 0
        recorder.start()
        try {
            delay(500) // let the sensor stream settle
            repeat(config.calibrationRepeats) {
                for (lvl in (0 until levels.count).shuffled()) {
                    val amp = levels.amplitudeOf(lvl)
                    val m = probe.probe(amp, config)
                    if (m.valid) {
                        samples += amp to m.energyRise
                        rates += m.sampleRateHz
                    }
                    done++
                    onProgress(done, total, amp, m.energyRise)
                    delay(CALIBRATION_GAP_MS)
                }
            }
        } finally {
            recorder.stop()
        }
        val curve = CalibrationCurve.fromSweeps(samples)
        val rate = if (rates.isEmpty()) 0.0 else CalibrationCurve.median(rates)
        val now = System.currentTimeMillis()
        dao.replaceAll(curve.points.map { (a, e) -> CalibrationPoint(a, e, rate, now) })
        return curve
    }

    companion object {
        /** Ring-down time between calibration buzzes. */
        const val CALIBRATION_GAP_MS = 350L
    }
}
