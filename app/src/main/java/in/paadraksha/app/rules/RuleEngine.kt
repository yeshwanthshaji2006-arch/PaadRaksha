package `in`.paadraksha.app.rules

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.psychophysics.TestOutcome
import java.time.LocalDate

/**
 * Fixed rule table. No AI is involved: Gemma only explains the decision made here and can never
 * change it. IWGDF-informed (International Working Group on the Diabetic Foot) screening logic;
 * it cannot test circulation or foot shape. Screening only, not a diagnosis.
 */
enum class Category { NORMAL, MONITOR, REFER, REPEAT }

enum class Reason {
    THRESHOLD_BELOW_RANGE,
    THRESHOLD_NORMAL,
    THRESHOLD_BORDERLINE,
    THRESHOLD_HIGH,
    WOUND_FLAG,
    PAST_ULCER,
    PAST_AMPUTATION,
    SYMPTOMS,
    UNRELIABLE_FIRST,
    CANNOT_TEST_FIRST,
    UNRELIABLE_AFTER_REPEAT,
    CANNOT_TEST_AFTER_REPEAT,
}

data class RuleInput(
    /** null when the vibration test was not run. */
    val outcome: TestOutcome?,
    /** Level units; only meaningful when outcome == OK. */
    val thresholdLevel: Double?,
    /** True when this is already the second (or later) attempt today. */
    val isRepeatAttempt: Boolean,
    /** null = photo check not done / not installed. */
    val woundFlag: Boolean?,
    val pastUlcer: Boolean,
    val pastAmputation: Boolean,
    val numbness: Boolean,
    val burning: Boolean,
    val acceptedNerveTrials: Int = 0,
)

data class RuleDecision(
    val category: Category,
    val reasons: List<Reason>,
    /** Date of the next check; for REPEAT this is today (repeat now). */
    val nextCheck: LocalDate,
    /** Every Refer and Monitor points to a clinician's 10 g monofilament / tuning-fork exam. */
    val needsClinicianExam: Boolean,
)

object RuleEngine {

    /**
     * Symptoms (numbness, burning) with an otherwise normal result raise the category to Monitor.
     * The brief's rule table does not mention symptoms; this is the conservative choice (see DECISIONS.md).
     */
    const val SYMPTOMS_RAISE_TO_MONITOR = true

    fun decide(input: RuleInput, config: TestConfig, today: LocalDate): RuleDecision {
        val refer = ArrayList<Reason>()
        if (input.pastUlcer) refer += Reason.PAST_ULCER
        if (input.pastAmputation) refer += Reason.PAST_AMPUTATION


        val testOk = input.outcome == TestOutcome.OK && input.thresholdLevel?.let { it.isFinite() && it >= 0.0 } == true
        val threshold = input.thresholdLevel ?: Double.NaN
        if (testOk && threshold > config.referAboveLevel) refer += Reason.THRESHOLD_HIGH

        // 1. Any refer reason wins, whatever else happened.
        if (refer.isNotEmpty()) {
            if (input.woundFlag == true) refer += Reason.WOUND_FLAG
            return RuleDecision(Category.REFER, refer, today.plusDays(config.referRecheckDays.toLong()), needsClinicianExam = true)
        }

        if (input.woundFlag == true && testOk) {
            return RuleDecision(Category.MONITOR, listOf(Reason.WOUND_FLAG), today, needsClinicianExam = true)
        }

        // A completed estimate below the motor floor is censored. Repeating
        // cannot extend the motor range. Keep the threshold unknown.
        if (input.outcome == TestOutcome.OK && threshold.isFinite() && threshold < 0.0 &&
            input.acceptedNerveTrials in config.minTrials..config.maxTrials) {
            return RuleDecision(
                Category.MONITOR, listOf(Reason.THRESHOLD_BELOW_RANGE),
                today.plusMonths(config.monitorRecheckMonths.toLong()), needsClinicianExam = true,
            )
        }

        // 2. Poor data: repeat once, then Monitor. Never guess.
        if (!testOk) {
            val unreliable = input.outcome == TestOutcome.UNRELIABLE
            return if (!input.isRepeatAttempt) {
                RuleDecision(
                    Category.REPEAT,
                    listOf(if (unreliable) Reason.UNRELIABLE_FIRST else Reason.CANNOT_TEST_FIRST),
                    today,
                    needsClinicianExam = false,
                )
            } else {
                RuleDecision(
                    Category.MONITOR,
                    listOf(if (unreliable) Reason.UNRELIABLE_AFTER_REPEAT else Reason.CANNOT_TEST_AFTER_REPEAT),
                    today.plusMonths(config.monitorRecheckMonths.toLong()),
                    needsClinicianExam = true,
                )
            }
        }

        // 3. Borderline threshold.
        if (threshold > config.normalMaxLevel) {
            return RuleDecision(
                Category.MONITOR, listOf(Reason.THRESHOLD_BORDERLINE),
                today.plusMonths(config.monitorRecheckMonths.toLong()), needsClinicianExam = true,
            )
        }

        // 4. Normal threshold, but symptoms reported.
        if (SYMPTOMS_RAISE_TO_MONITOR && (input.numbness || input.burning)) {
            return RuleDecision(
                Category.MONITOR, listOf(Reason.THRESHOLD_NORMAL, Reason.SYMPTOMS),
                today.plusMonths(config.monitorRecheckMonths.toLong()), needsClinicianExam = true,
            )
        }

        return RuleDecision(
            Category.NORMAL, listOf(Reason.THRESHOLD_NORMAL),
            today.plusMonths(config.normalRecheckMonths.toLong()), needsClinicianExam = false,
        )
    }
}
