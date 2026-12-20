package `in`.paadraksha.app.psychophysics

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.sensing.TrialVerdict
import kotlin.math.roundToInt
import kotlin.random.Random

/** What the patient did during the response window. */
enum class Response { FELT, NOT_FELT, TOO_FAST }

/** Classifies taps relative to buzz onset (all times in ns, same clock). */
object ResponseClassifier {
    /**
     * @param tapNs first tap time, or null if no tap
     * @param earliestTapNs any tap seen during the baseline before onset (anticipation)
     */
    fun classify(onsetNs: Long, tapNs: Long?, earliestTapNs: Long?, config: TestConfig): Response {
        if (earliestTapNs != null && earliestTapNs < onsetNs) return Response.TOO_FAST
        if (tapNs == null) return Response.NOT_FELT
        val dtMs = (tapNs - onsetNs) / 1_000_000L
        return when {
            dtMs < config.tooFastMs -> Response.TOO_FAST
            dtMs <= config.responseWindowMs -> Response.FELT
            else -> Response.NOT_FELT
        }
    }
}

/** One presentation. [level] null = blank trial (no buzz). */
data class TrialSpec(
    val position: Int,
    val level: Int?,
    val attempt: Int,
    val isPractice: Boolean = false,
) {
    val isBlank: Boolean get() = level == null && !isPractice
}

/** What the session should tell the person after a trial. */
enum class TrialFeedback {
    ACCEPTED,
    FALSE_ALARM,
    REPEAT_MOVED,
    REPEAT_NOT_DELIVERED,
    REPEAT_TOO_FAST,
    REPEAT_SENSOR,
    REPEAT_NO_CONTACT,
    SKIPPED_TOO_MANY_REPEATS,
}

data class TrialRecord(
    val spec: TrialSpec,
    val response: Response,
    val verdict: TrialVerdict,
    val feedback: TrialFeedback,
)

enum class TestOutcome { OK, UNRELIABLE, CANNOT_TEST }

data class AdaptiveResult(
    val outcome: TestOutcome,
    /** Posterior mean threshold in level units; may exceed levelCount-1 when even the strongest buzz is not felt. */
    val thresholdLevel: Double,
    val ci95Low: Double,
    val ci95High: Double,
    val acceptedTrials: Int,
    val blankTrials: Int,
    val falseAlarms: Int,
    val repeats: Int,
) {
    val falseAlarmRate: Double get() = if (blankTrials == 0) 0.0 else falseAlarms.toDouble() / blankTrials
}

/**
 * The adaptive test as a pure state machine (no timing, no Android): the screening session asks
 * [next] for what to present, presents it, and reports back with [submit]. Unit tests drive the
 * same class with simulated observers.
 *
 * Trial counting: min/max trials count ACCEPTED presentations, blanks included, so the test
 * length is bounded. Repeated trials (movement, delivery, too fast) do not count.
 */
class AdaptiveTest(
    val config: TestConfig,
    private val random: Random = Random.Default,
    practiceLevel: Int? = null,
) {
    val quest = Quest(
        levelCount = config.levelCount,
        priorMean = config.priorMeanLevel,
        priorSd = config.priorSdLevels,
        slope = config.psychometricSlope,
        lapse = config.lapseRate,
        initialGuess = config.initialGuessRate,
    )

    private val blankPlan: Set<Int> = planBlanks(config, random)
    private var pendingPractice: Int? = practiceLevel
    private var position = 0
    private var current: TrialSpec? = null
    private var extraBlanksDue = ArrayDeque<Int>()
    private var extraBlanksAdded = 0
    /** Blank count at the first false alarm; later blanks show whether it was a one-off. */
    private var firstFalseAlarmBlanks = -1

    var accepted = 0; private set
    var blanks = 0; private set
    var falseAlarms = 0; private set
    var repeats = 0; private set
    val records = ArrayList<TrialRecord>()

    val isFinished: Boolean get() = cannotTest || stopRuleMet()
    private val cannotTest: Boolean get() = repeats > config.maxTotalRepeats

    private fun stopRuleMet(): Boolean =
        accepted >= config.maxTrials ||
            // After a false alarm, do not stop early until the extra blanks have been answered.
            // Early stop also needs enough blanks to catch a patient who taps at random.
            (accepted >= config.minTrials && quest.ci95Width() <= config.ci95MaxWidthLevels && extraBlanksDue.isEmpty() &&
                blanks >= config.minBlanksBeforeEarlyStop)

    /** Next presentation, or null when the test is over. Calling twice without [submit] returns the same spec. */
    fun next(): TrialSpec? {
        if (isFinished) return null
        current?.let { return it }
        pendingPractice?.let { lvl -> return TrialSpec(-1, lvl, 1, isPractice = true).also { current = it } }
        val blank = position in blankPlan || (extraBlanksDue.firstOrNull()?.let { it <= position } == true)
        if (blank && extraBlanksDue.firstOrNull()?.let { it <= position } == true) extraBlanksDue.removeFirst()
        val spec = TrialSpec(position, if (blank) null else quest.nextLevel(), attempt = 1)
        current = spec
        return spec
    }

    fun submit(spec: TrialSpec, response: Response, verdict: TrialVerdict): TrialFeedback {
        require(spec == current) { "submit() must answer the spec returned by next()" }
        if (spec.isPractice) {
            pendingPractice = null; current = null
            return TrialFeedback.ACCEPTED
        }
        val repeatReason = when {
            verdict == TrialVerdict.MOVED -> TrialFeedback.REPEAT_MOVED
            verdict == TrialVerdict.SENSOR_PROBLEM -> TrialFeedback.REPEAT_SENSOR
            response == Response.TOO_FAST -> TrialFeedback.REPEAT_TOO_FAST
            verdict == TrialVerdict.NOT_DELIVERED -> TrialFeedback.REPEAT_NOT_DELIVERED
            verdict == TrialVerdict.NO_FOOT_CONTACT -> TrialFeedback.REPEAT_NO_CONTACT
            else -> null
        }
        val feedback: TrialFeedback
        if (repeatReason != null) {
            repeats++
            if (spec.attempt >= config.maxRepeatsPerTrial) {
                // Give up on this presentation and move on; it does not count.
                feedback = TrialFeedback.SKIPPED_TOO_MANY_REPEATS
                position++
                current = null
            } else {
                feedback = repeatReason
                current = spec.copy(attempt = spec.attempt + 1)
            }
        } else {
            accepted++
            if (spec.level == null) {
                blanks++
                if (response == Response.FELT) {
                    falseAlarms++
                    // Possible guessing: add extra blanks soon to measure the guess rate better.
                    if (falseAlarms == 1) firstFalseAlarmBlanks = blanks
                    repeat(EXTRA_BLANKS_PER_FALSE_ALARM) {
                        if (extraBlanksAdded < MAX_EXTRA_BLANKS) {
                            val after = extraBlanksDue.lastOrNull()?.coerceAtLeast(position) ?: position
                            extraBlanksDue.addLast(after + 2)
                            extraBlanksAdded++
                        }
                    }
                }
                quest.setGuess(guessRate())
            } else {
                quest.update(spec.level, response == Response.FELT)
            }
            feedback = if (spec.level == null && response == Response.FELT) TrialFeedback.FALSE_ALARM else TrialFeedback.ACCEPTED
            position++
            current = null
        }
        records += TrialRecord(spec, response, verdict, feedback)
        return feedback
    }

    fun guessRate(): Double =
        if (blanks == 0) config.initialGuessRate
        else (falseAlarms.toDouble() / blanks).coerceIn(config.minGuessRate, config.maxGuessRate)

    fun result(): AdaptiveResult {
        val outcome = when {
            cannotTest -> TestOutcome.CANNOT_TEST
            blanks > 0 && falseAlarms.toDouble() / blanks > config.falseAlarmUnreliable -> TestOutcome.UNRELIABLE
            falseAlarms >= config.falseAlarmsUnreliableCount -> TestOutcome.UNRELIABLE
            // One false alarm that could not be followed up by at least 2 more blanks (it came too late): not trusted.
            falseAlarms == 1 && blanks - firstFalseAlarmBlanks < MIN_BLANKS_AFTER_FALSE_ALARM -> TestOutcome.UNRELIABLE
            accepted < config.minTrials -> TestOutcome.CANNOT_TEST
            else -> TestOutcome.OK
        }
        return AdaptiveResult(
            outcome = outcome,
            thresholdLevel = quest.mean(),
            ci95Low = quest.quantile(0.025),
            ci95High = quest.quantile(0.975),
            acceptedTrials = accepted,
            blankTrials = blanks,
            falseAlarms = falseAlarms,
            repeats = repeats,
        )
    }

    companion object {
        const val MAX_EXTRA_BLANKS = 6
        const val EXTRA_BLANKS_PER_FALSE_ALARM = 4
        const val MIN_BLANKS_AFTER_FALSE_ALARM = 2

        /**
         * Blank positions: about [TestConfig.blankFraction] of trials, never in the first two
         * positions, never two in a row; enough within the first minTrials that an early stop
         * still has blanks.
         */
        fun planBlanks(config: TestConfig, random: Random): Set<Int> {
            val result = HashSet<Int>()
            fun place(from: Int, until: Int, count: Int) {
                val candidates = (from until until).shuffled(random)
                for (c in candidates) {
                    if (result.count { it in from until until } >= count) break
                    if ((c - 1) !in result && (c + 1) !in result) result += c
                }
            }
            val firstPart = (config.minTrials * config.blankFraction).roundToInt().coerceAtLeast(2)
            place(2, config.minTrials, firstPart)
            val rest = ((config.maxTrials - config.minTrials) * config.blankFraction).roundToInt()
            if (rest > 0) place(config.minTrials, config.maxTrials, rest)
            return result
        }
    }
}
