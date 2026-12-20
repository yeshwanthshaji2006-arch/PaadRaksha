package `in`.paadraksha.app.sensing

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.data.DutyCalibrationDao
import `in`.paadraksha.app.data.DutyCalibrationPoint
import `in`.paadraksha.app.haptics.BuzzWaveform
import `in`.paadraksha.app.haptics.DutyCycleLadder
import `in`.paadraksha.app.haptics.LadderBuilder
import `in`.paadraksha.app.haptics.MeasuredPattern
import kotlinx.coroutines.delay

/**
 * Duty-cycle mode calibration (phone flat on a table): plays every candidate pulse train several
 * times in shuffled order, measures its energy with the same sensor pipeline as everything else,
 * stores the median per pattern, and builds the increasing ladder that defines the test levels.
 */
class DutyCalibrationRunner(
    private val probe: BuzzProbe,
    private val recorder: SensorRecorder,
    private val dao: DutyCalibrationDao,
) {
    suspend fun run(config: TestConfig, onProgress: (done: Int, total: Int) -> Unit): DutyCycleLadder {
        val candidates = LadderBuilder.candidates()
        val total = candidates.size * config.calibrationRepeats
        val samples = ArrayList<Pair<`in`.paadraksha.app.haptics.DutyPattern, Double>>()
        val rates = ArrayList<Double>()
        val noise = ArrayList<Double>()
        var done = 0
        val envelopeMs = config.rampUpMs + config.holdMs + config.rampDownMs
        recorder.start()
        try {
            delay(500)
            repeat(config.calibrationRepeats) {
                for (p in candidates.shuffled()) {
                    val m = probe.probe(BuzzWaveform.dutyCycle(p, envelopeMs), config)
                    if (m.valid) { samples += p to m.energyRise; rates += m.sampleRateHz; noise += m.noiseRise }
                    onProgress(++done, total)
                    delay(CalibrationRunner.CALIBRATION_GAP_MS)
                }
            }
        } finally {
            recorder.stop()
        }
        val medians = LadderBuilder.medians(samples)
        val rate = if (rates.isEmpty()) 0.0 else CalibrationCurve.median(rates)
        val now = System.currentTimeMillis()
        // This phone's own sensor noise, stored as a silent "0 ms on" entry: patterns must rise clearly above it.
        val noiseFloor = if (noise.isEmpty()) 0.0 else CalibrationCurve.median(noise)
        val all = medians + MeasuredPattern(SILENT, noiseFloor)
        dao.replaceAll(all.map { DutyCalibrationPoint(it.pattern.onMs, it.pattern.offMs, it.energyRise, rate, now) })
        return ladderFrom(all, config)
    }

    companion object {
        /** Marker for the measured noise floor in the stored calibration (no motor time). */
        val SILENT = `in`.paadraksha.app.haptics.DutyPattern(0, 450)

        fun ladderFrom(medians: List<MeasuredPattern>, config: TestConfig): DutyCycleLadder {
            val measuredNoise = medians.firstOrNull { it.pattern == SILENT }?.energyRise ?: 0.0
            val floor = maxOf(config.calibrationNoiseFloor, measuredNoise)
            return DutyCycleLadder(LadderBuilder.build(medians.filter { it.pattern != SILENT }, floor), config.minFullLadderLevels)
        }
    }
}
