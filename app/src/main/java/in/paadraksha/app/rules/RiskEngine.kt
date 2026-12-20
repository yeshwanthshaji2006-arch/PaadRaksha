package `in`.paadraksha.app.rules

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.psychophysics.TestOutcome
import java.time.LocalDate

/**
 * Screening decision. The result shown to anyone is only NORMAL, MONITOR or REFER (see [Status]);
 * a test that could not be done properly asks for a repeat instead of giving a result.
 *
 * Internally the findings are graded with the published international foot-risk table (loss of
 * feeling, pulses not felt, foot shape, history) only to choose how soon the next check is. That
 * grade is never shown and never sent to the language model.
 *
 * Fixed rules only. No AI decides anything here; Gemma only rephrases this result.
 * Screening only, not a diagnosis. Safety rules, each covered by RiskEngineTest:
 *  - a check that could not be done (nerve, foot pulses, toe pulse, photo) never gives NORMAL;
 *  - a flat or one-sided camera toe pulse never gives NORMAL (it raises to MONITOR and asks for a
 *    pulse / Doppler check; it can never lower a result or cause REFER on its own, because the
 *    camera toe pulse has no validated cut-off);
 *  - an unreliable nerve test (false alarms above the limit) asks to repeat; after a repeat it is MONITOR.
 */
/** Three-way finding: present, absent, or could not be determined. */
enum class Finding { PRESENT, ABSENT, UNKNOWN }

enum class Answer { YES, NO, NOT_SURE }

/**
 * Toe-pulse (camera PPG) outcome. Exploratory measurement with no validated cut-off.
 * CAPTURED = a clean pulse waveform was recorded on both toes. It does not mean blood flow is normal.
 * ONE_SIDED = a clean pulse on one toe only; the other toe gave no readable pulse.
 * FLAT = good contact on both toes but the signal was too weak to find a pulse (often a cold foot).
 * NO_WARNING and WARNING are no longer produced; they remain only so older saved screenings still load.
 */
enum class ToePulseResult { CAPTURED, ONE_SIDED, FLAT, CANNOT_READ, NOT_DONE, NO_WARNING, WARNING }

/** The only result words the app shows: Normal, Monitor, Refer. */
enum class Status { NORMAL, MONITOR, REFER }

enum class Deformity { CLAW_HAMMER_TOES, BUNION, CHARCOT, PROMINENT_BONES_CALLUS, LIMITED_TOE_MOVEMENT }

/** Overall instruction shown in the result pill next to the risk level. */
enum class Disposition { ROUTINE, MONITOR, REFER, REFER_NOW, REPEAT }

/** "What to do" items. Every LOPS points to a monofilament exam, every PAD to a pulse / Doppler check. */
enum class Action {
    WOUND_REFER_NOW,
    MONOFILAMENT_EXAM,
    PULSE_DOPPLER_CHECK,
    REPEAT_NERVE_TEST,
    FOOTWEAR_DEFORMITY_REVIEW,
    DAILY_FOOT_CHECK,
}

data class RiskInput(
    val nerveOutcome: TestOutcome?,
    val thresholdLevel: Double?,
    val isRepeatAttempt: Boolean,
    /** "Could you feel the foot pulses?" null = not asked. The only blood-flow input. */
    val pulsesFelt: Answer? = null,
    val deformities: Set<Deformity> = emptySet(),
    val pastUlcer: Boolean = false,
    val pastAmputation: Boolean = false,
    /** Kidney failure or dialysis. */
    val kidneyFailure: Boolean = false,
    /** Known active wound, separate from a model-only signal. */
    val activeWound: Boolean = false,
    /** Camera toe pulse. Can only raise a result to MONITOR, never lower it. */
    val toePulse: ToePulseResult = ToePulseResult.NOT_DONE,
    /** True when the photo check gave clear / mark; false when skipped, not installed or not run. */
    val photoDone: Boolean = false,
    val numbness: Boolean = false,
    val burning: Boolean = false,
    val photoFlag: Boolean = false,
    val symptomsUncertain: Boolean = false,
    val acceptedNerveTrials: Int = 0,
)

data class RiskDecision(
    /** Internal grade 0–3, used only to choose the next-check interval. Never shown. */
    val level: Int,
    /** True if a missing finding (UNKNOWN) could have raised the level: the level is a minimum. */
    val levelIsMinimum: Boolean,
    val disposition: Disposition,
    val lops: Finding,
    val pad: Finding,
    val deformity: Boolean,
    val highRiskHistory: Boolean,
    /** Normal / Monitor / Refer / Repeat for the nerve test alone. */
    val nerve: RuleDecision,
    val actions: List<Action>,
    val nextCheck: LocalDate,
    /** True when at least one check could not be done; the result can then never be NORMAL. */
    val incomplete: Boolean = false,
) {
    /** NORMAL / MONITOR / REFER, or null when the nerve test must be repeated first. */
    val status: Status? get() = when (disposition) {
        Disposition.ROUTINE -> Status.NORMAL
        Disposition.MONITOR -> Status.MONITOR
        Disposition.REFER, Disposition.REFER_NOW -> Status.REFER
        Disposition.REPEAT -> null
    }
}

object RiskEngine {

    fun decide(input: RiskInput, config: TestConfig, today: LocalDate): RiskDecision {
        // Nerve sub-result: the existing rule table, fed with nerve-related inputs only.
        // A numeric estimate without accepted observations is not a measured threshold.
        val observed = input.nerveOutcome.takeUnless {
            it == TestOutcome.OK && input.acceptedNerveTrials <= 0
        }
        val nerve = RuleEngine.decide(
            RuleInput(
                acceptedNerveTrials = input.acceptedNerveTrials,
                outcome = observed, thresholdLevel = input.thresholdLevel,
                isRepeatAttempt = input.isRepeatAttempt, woundFlag = null,
                pastUlcer = false, pastAmputation = false,
                numbness = input.numbness, burning = input.burning,
            ),
            config, today,
        )
        val nerveOk = observed == TestOutcome.OK && input.thresholdLevel?.let { it.isFinite() && it >= 0.0 } == true
        val lops = when {
            !nerveOk -> Finding.UNKNOWN
            input.thresholdLevel!! > config.referAboveLevel -> Finding.PRESENT
            else -> Finding.ABSENT
        }

        val pad = when (input.pulsesFelt) {
            Answer.NO -> Finding.PRESENT
            Answer.YES -> Finding.ABSENT
            Answer.NOT_SURE, null -> Finding.UNKNOWN
        }

        val deformity = input.deformities.isNotEmpty()
        val history = input.pastUlcer || input.pastAmputation || input.kidneyFailure

        val level = levelOf(lops == Finding.PRESENT, pad == Finding.PRESENT, deformity, history)
        // Worst case: every unknown finding turns out present.
        val worst = levelOf(lops != Finding.ABSENT, pad != Finding.ABSENT, deformity, history)
        val levelIsMinimum = worst > level
        val toeMissing = input.toePulse == ToePulseResult.CANNOT_READ || input.toePulse == ToePulseResult.NOT_DONE
        val incomplete = input.symptomsUncertain || lops == Finding.UNKNOWN || pad == Finding.UNKNOWN || toeMissing || !input.photoDone

        val actions = ArrayList<Action>()
        if (input.activeWound || input.photoFlag) actions += Action.WOUND_REFER_NOW
        if (input.symptomsUncertain || lops == Finding.PRESENT) actions += Action.MONOFILAMENT_EXAM
        if (pad == Finding.PRESENT) actions += Action.PULSE_DOPPLER_CHECK
        if (lops == Finding.UNKNOWN) {
            actions += if (nerve.category == Category.REPEAT) Action.REPEAT_NERVE_TEST else Action.MONOFILAMENT_EXAM
        }
        if (pad == Finding.UNKNOWN) actions += Action.PULSE_DOPPLER_CHECK
        val toeConcern = input.toePulse in setOf(
            ToePulseResult.FLAT, ToePulseResult.ONE_SIDED, ToePulseResult.WARNING,
        )
        if (toeConcern) actions += Action.PULSE_DOPPLER_CHECK
        if (deformity) actions += Action.FOOTWEAR_DEFORMITY_REVIEW
        actions += Action.DAILY_FOOT_CHECK

        val disposition = when {
            input.activeWound -> Disposition.REFER_NOW
            level >= 1 -> Disposition.REFER
            // Conservative: a past ulcer or amputation always goes to a clinician, even at IWGDF 0.
            input.pastUlcer || input.pastAmputation -> Disposition.REFER
            input.photoFlag || input.kidneyFailure -> Disposition.MONITOR
            nerve.category == Category.REPEAT -> Disposition.REPEAT
            input.symptomsUncertain || levelIsMinimum || nerve.category == Category.MONITOR -> Disposition.MONITOR
            // Not in the risk table but never "Normal": foot shape changes, kidney failure, a weak or
            // one-sided camera pulse, or any check that was not done.
            deformity || history || toeConcern || toeMissing || !input.photoDone -> Disposition.MONITOR
            else -> Disposition.ROUTINE
        }

        val nextCheck = if (input.photoFlag) today else when (disposition) {
            Disposition.REFER_NOW, Disposition.REPEAT -> today
            else -> today.plusMonths(config.riskRecheckMonths[level].toLong())
                .let { if (disposition == Disposition.MONITOR) minOf(it, today.plusMonths(config.monitorRecheckMonths.toLong())) else it }
        }

        return RiskDecision(
            level = level, levelIsMinimum = levelIsMinimum, disposition = disposition,
            lops = lops, pad = pad, deformity = deformity, highRiskHistory = history,
            nerve = nerve, actions = actions.distinct(), nextCheck = nextCheck, incomplete = incomplete,
        )
    }

    fun levelOf(lops: Boolean, pad: Boolean, deformity: Boolean, history: Boolean): Int = when {
        (lops || pad) && history -> 3
        (lops && pad) || (lops && deformity) || (pad && deformity) -> 2
        lops || pad -> 1
        else -> 0
    }
}
