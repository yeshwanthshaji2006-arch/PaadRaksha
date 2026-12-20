package `in`.paadraksha.app.sensing

import `in`.paadraksha.app.config.TestConfig

enum class TrialVerdict {
    /** Measurement is good; the response can be used. */
    OK,
    /** Too few sensor samples or rate too low — repeat. */
    SENSOR_PROBLEM,
    /** Gyroscope or low-frequency accelerometer shows the foot/phone moved — repeat. */
    MOVED,
    /** Energy rise below the per-phone threshold: the buzz may not have been delivered — repeat. */
    NOT_DELIVERED,
    /** Experimental: vibration not damped as a resting foot would — ask the worker to check placement. */
    NO_FOOT_CONTACT,
}

/** Per-trial accept/repeat decision. Pure logic so it can be unit-tested with synthetic numbers. */
object TrialQuality {

    /**
     * @param expectedTableRise calibrated (phone-on-table) energy rise for this amplitude, or null if not calibrated
     */
    fun assess(
        m: TrialMeasurement,
        isBlank: Boolean,
        expectedTableRise: Double?,
        config: TestConfig,
        /** False only when the phone has no calibration (demo mode): delivery then cannot be judged. */
        deliveryCheck: Boolean = true,
    ): TrialVerdict {
        if (!m.valid || m.sampleRateHz < config.minSensorRateHz) return TrialVerdict.SENSOR_PROBLEM
        if (moved(m, config)) return TrialVerdict.MOVED
        if (isBlank) return TrialVerdict.OK

        val floor = deliveryFloor(expectedTableRise, config, m.noiseRise)
        if (deliveryCheck && floor != null && m.energyRise < floor) return TrialVerdict.NOT_DELIVERED

        if (config.footContactCheckEnabled && expectedTableRise != null && expectedTableRise >= config.calibrationNoiseFloor) {
            if (m.energyRise > expectedTableRise * config.footContactMaxRatio) return TrialVerdict.NO_FOOT_CONTACT
        }
        return TrialVerdict.OK
    }

    fun moved(m: TrialMeasurement, config: TestConfig): Boolean {
        val gyroMoved = !m.gyroRms.isNaN() && m.gyroRms > config.gyroMovementRmsLimit
        val accelMoved = m.accelLowP2p > config.accelMovementP2pLimit
        return gyroMoved || accelMoved
    }

    /**
     * Minimum energy rise that counts as "delivered", or null when delivery cannot be verified
     * at this level (calibrated rise is inside sensor noise, so a failure would be meaningless).
     */
    fun deliveryFloor(expectedTableRise: Double?, config: TestConfig, noiseRise: Double = 0.0): Double? = when {
        expectedTableRise == null -> maxOf(config.deliveryAbsoluteFloor, noiseRise)
        expectedTableRise < config.calibrationNoiseFloor -> null
        // The calibrated buzz is too close to this trial's own noise to tell delivered from not delivered.
        expectedTableRise < 2 * noiseRise -> null
        else -> maxOf(expectedTableRise * config.deliveryFractionOfCalibration, config.calibrationNoiseFloor / 2, noiseRise)
    }
}
