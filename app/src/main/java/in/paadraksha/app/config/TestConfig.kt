package `in`.paadraksha.app.config

/**
 * Every cut-off, timing and limit used by the screening lives here.
 *
 * IMPORTANT: values marked PROVISIONAL are starting guesses, chosen to be reasonable but
 * NOT validated. They are to be set from bench and repeat-test data (see bench-data/README.md).
 */
data class TestConfig(
    // ---------------- Haptics (brief 4.1) ----------------
    val levelCount: Int = 40,
    val minAmplitude: Int = 1,
    val maxAmplitude: Int = 255,
    val rampUpMs: Long = 25,
    val holdMs: Long = 400,
    val rampDownMs: Long = 25,
    /** Waveform segment length used to build the ramps. */
    val waveformStepMs: Long = 5,
    val gapMinMs: Long = 3_000,
    val gapMaxMs: Long = 6_000,

    // ---------------- Sensing (brief 4.2) ----------------
    val baselineMs: Long = 300,
    val highPassHz: Double = 20.0,
    /** Accelerometer content below this frequency is treated as limb/phone movement. */
    val movementLowPassHz: Double = 5.0,
    /** PROVISIONAL: gyroscope RMS (rad/s) above which the trial counts as "foot moved". */
    val gyroMovementRmsLimit: Double = 0.12,
    /** PROVISIONAL: peak-to-peak of low-passed accel magnitude (m/s²) above which the foot moved. */
    val accelMovementP2pLimit: Double = 0.35,
    /** PROVISIONAL: a buzz counts as delivered if its energy rise ≥ this fraction of the table-calibrated rise for that level. */
    val deliveryFractionOfCalibration: Double = 0.25,
    /** PROVISIONAL: absolute energy-rise floor (m/s² RMS) used when there is no calibration for a level. */
    val deliveryAbsoluteFloor: Double = 0.004,
    /** Levels whose table-calibrated rise is below this are "below sensor floor": delivery cannot be confirmed there, so it is not required. */
    val calibrationNoiseFloor: Double = 0.002,
    /** Experimental foot-contact check (brief 4.2). Off by default; the worker confirmation is always shown. */
    val footContactCheckEnabled: Boolean = false,
    /** PROVISIONAL: with a foot resting on the phone the rise should be at most this fraction of the table rise. */
    val footContactMaxRatio: Double = 0.85,
    /** Sweeps of all levels during first-run calibration. */
    val calibrationRepeats: Int = 3,
    /** Minimum usable sensor rate (Hz). Below this the energy measure is meaningless. */
    val minSensorRateHz: Double = 100.0,

    // ---------------- Responses (brief 4.4) ----------------
    /** Taps faster than this after buzz onset are "too fast" and not accepted. */
    val tooFastMs: Long = 150,
    /** Response window measured from buzz onset. No tap inside it = "not felt". */
    val responseWindowMs: Long = 2_000,

    // ---------------- QUEST (brief 4.4) ----------------
    /** Prior mean threshold, in level units (0..levelCount-1). PROVISIONAL. */
    val priorMeanLevel: Double = 16.0,
    val priorSdLevels: Double = 9.0,
    /** Logistic slope per level. 25 %→75 % detection spans 2·ln3/slope ≈ 4 levels. PROVISIONAL. */
    val psychometricSlope: Double = 0.55,
    val lapseRate: Double = 0.03,
    /** Guess rate used before any blank trial has been seen. */
    val initialGuessRate: Double = 0.02,
    val minGuessRate: Double = 0.01,
    val maxGuessRate: Double = 0.30,
    val minTrials: Int = 20,
    val maxTrials: Int = 30,
    /** Stop early when the 95 % credible interval is narrower than this (levels). */
    val ci95MaxWidthLevels: Double = 6.0,
    /** Fraction of blank (no-buzz) trials, within the 15–20 % the brief asks for. */
    val blankFraction: Double = 0.18,
    /** False-alarm rate on blank trials above which the test is "Unreliable". */
    val falseAlarmUnreliable: Double = 0.20,
    /** This many false alarms (taps on blank trials) make the test "Unreliable" whatever the rate. PROVISIONAL. */
    val falseAlarmsUnreliableCount: Int = 2,
    /** The test may stop before maxTrials only after this many blank trials (guesser detection, see SelfTests). */
    val minBlanksBeforeEarlyStop: Int = 6,
    /** Trials that fail delivery/movement checks are repeated at most this many times each... */
    val maxRepeatsPerTrial: Int = 3,
    /** ...and at most this many times overall, after which the result is "Can't test, please repeat". */
    val maxTotalRepeats: Int = 12,

    // ---------------- Rules (brief 4.6) — PROVISIONAL, to be set from bench and repeat-test data ----------------
    /** Threshold at or below this level is in the expected (normal) range. */
    val normalMaxLevel: Double = 20.0,
    /** Threshold above this level means "Refer". Between normal and refer = borderline ("Monitor"). */
    val referAboveLevel: Double = 27.0,
    val normalRecheckMonths: Int = 12,
    val monitorRecheckMonths: Int = 3,
    val referRecheckDays: Int = 14,
    /** IWGDF recheck interval by risk level 0–3 (months). Level 1 uses the short end of 6–12. */
    val riskRecheckMonths: List<Int> = listOf(12, 6, 3, 1),

    // ---------------- Duty-cycle mode (phones without amplitude control) ----------------
    /** Fewer usable calibrated levels than this → "Limited" mode, threshold is coarse. */
    val minFullLadderLevels: Int = 12,
    /** Fewer than this → the nerve test cannot run on this phone at all. */
    val minUsableLadderLevels: Int = 4,

    val isDemo: Boolean = false,
) {
    /**
     * Same test on a ladder with [n] levels instead of 40: QUEST prior and slope are rescaled so
     * they describe the same fraction of the stimulus range. Rule cut-offs stay on the 40-level
     * scale; thresholds are converted with [toStandardLevel] before the rules see them.
     */
    fun forLadder(n: Int): TestConfig {
        if (n == levelCount) return this
        val k = (n - 1).toDouble() / (levelCount - 1)
        return copy(
            levelCount = n,
            priorMeanLevel = priorMeanLevel * k,
            priorSdLevels = priorSdLevels * k,
            psychometricSlope = psychometricSlope / k,
            ci95MaxWidthLevels = ci95MaxWidthLevels * k,
        )
    }

    /** Threshold on an n-level ladder → the standard 40-level scale used by the rule cut-offs. */
    fun toStandardLevel(level: Double, ladderCount: Int): Double =
        if (ladderCount == Default.levelCount) level else level * (Default.levelCount - 1) / (ladderCount - 1).toDouble()

    companion object {
        val Default = TestConfig()

        /** Fingertip demo: about 12 trials in about 60 s. Not a valid screening. */
        val Demo = Default.copy(
            gapMinMs = 2_800,
            gapMaxMs = 4_000,
            minTrials = 12,
            maxTrials = 12,
            responseWindowMs = 1_500,
            blankFraction = 0.17,
            isDemo = true,
        )
    }
}
