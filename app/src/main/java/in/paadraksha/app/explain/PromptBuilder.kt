package `in`.paadraksha.app.explain

import `in`.paadraksha.app.rules.Disposition
import `in`.paadraksha.app.rules.ToePulseResult
import `in`.paadraksha.app.rules.Category
import `in`.paadraksha.app.rules.Finding
import `in`.paadraksha.app.rules.Reason

/** The structured result Gemma is allowed to see. No name, no patient ID. */
data class ExplainInput(
    val category: Category,
    val reasons: List<Reason>,
    /** e.g. "level 18 of 40 (normal up to 20)", or null when the test did not give a threshold. */
    val thresholdText: String?,
    /** "wound-like area found", "no wound-like area", or "photo not checked". */
    val photoText: String,
    val nextCheckDate: String,
    val language: AppLanguage,
)

object PromptBuilder {

    fun systemPrompt(lang: AppLanguage): String = """
        You explain the result of a foot nerve SCREENING to a person with diabetes in a village clinic.
        Rules you must follow:
        1. Reply ONLY in ${lang.englishName}, in very simple words a person with little schooling understands.
        2. Write 3 or 4 short sentences, then one short foot-care tip.
        3. The CATEGORY is final. It was decided by fixed clinical rules. Never change it, never question it, never suggest a different category.
        4. Never diagnose. Never name a disease. Say this is a screening, not a diagnosis.
        5. If the category is REFER or MONITOR, say a clinician should do a 10 g monofilament or tuning-fork test.
        6. Never give medicine names or doses. Never mention blood sugar numbers.
        7. If asked something outside foot care or this result, say a health worker or doctor should answer it.
    """.trimIndent()

    fun resultMessage(i: ExplainInput): String = buildString {
        appendLine("Screening result:")
        appendLine("CATEGORY: ${i.category.name}")
        appendLine("Reasons: ${i.reasons.joinToString { it.name.lowercase().replace('_', ' ') }}")
        i.thresholdText?.let { appendLine("Vibration test: $it") }
        appendLine("Photo check: ${i.photoText}")
        appendLine("Next check date: ${i.nextCheckDate}")
        append("Explain this result to the person now, in ${i.language.englishName}.")
    }

    /** v2: Gemma only adds 2–3 plain sentences under the fixed result; safety lines are shown separately. */
    fun riskSystemPrompt(lang: AppLanguage): String = """
        You add a short, kind explanation under a diabetic foot SCREENING result for a person in a village clinic.
        Rules you must follow:
        1. Reply ONLY in ${lang.englishName}, using only ${lang.englishName} script, in very simple words.
        2. Write 2 or 3 short sentences. No lists, no headings.
        3. The RESULT (Normal, Monitor or Refer) is final. It was decided by fixed rules. Never change it, never name another result, never mention any risk level or number.
        4. Never diagnose. Never name a disease. Never give medicine names or doses.
        5. Do not repeat the instructions about tests; they are shown separately. Explain what the result means for daily life.
        6. Never use Chinese, Japanese or any other language's characters.${glossary(lang)}
    """.trimIndent()

    /**
     * Fixed words for terms the model otherwise borrows from other languages. Added after the
     * first on-phone 20-case run: all 4 failures were Tamil replies writing Chinese "检查" for "check".
     */
    private fun glossary(lang: AppLanguage): String = when (lang) {
        AppLanguage.TA -> " For \"check\" write பரிசோதனை; for \"next check\" write அடுத்த பரிசோதனை."
        AppLanguage.HI -> " For \"check\" write जाँच; for \"next check\" write अगली जाँच."
        AppLanguage.EN, AppLanguage.TE, AppLanguage.KN, AppLanguage.ML -> ""
    }

    fun riskMessage(i: RiskExplainInput): String = buildString {
        appendLine("Screening result:")
        appendLine("RESULT: ${i.status?.name?.lowercase() ?: "repeat the test"}${if (i.incomplete) " (some checks could not be done)" else ""}")
        if (i.disposition == Disposition.REFER_NOW) appendLine("Urgency: see a clinic today")
        appendLine("Feeling in the foot: ${when (i.lops) { Finding.PRESENT -> "reduced"; Finding.ABSENT -> "no loss found"; Finding.UNKNOWN -> "could not be tested" }}")
        appendLine("Foot pulses: ${when (i.pad) { Finding.PRESENT -> "not felt"; Finding.ABSENT -> "felt"; Finding.UNKNOWN -> "not checked" }}")
        appendLine("Skin photo: ${when (i.woundFlag) { true -> "possible mark, needs checking"; false -> "no mark found"; null -> "not checked" }}")
        appendLine("Camera toe pulse: ${when (i.toePulse) { ToePulseResult.CAPTURED, ToePulseResult.NO_WARNING, ToePulseResult.WARNING -> "recorded on both toes"; ToePulseResult.ONE_SIDED -> "found on one toe only"; ToePulseResult.FLAT -> "too weak to read"; ToePulseResult.CANNOT_READ, ToePulseResult.NOT_DONE -> "not recorded" }}")
        if (i.deformity) appendLine("Foot shape: changes seen")
        if (i.highRiskHistory) appendLine("History: past ulcer, amputation or kidney failure")
        appendLine("Next check: ${i.nextCheckDate}")
        append("Explain this in ${i.language.englishName}, 2 or 3 sentences.")
    }

    fun followUp(question: String, lang: AppLanguage): String =
        "The person asks: \"${question.take(300)}\". Answer in ${lang.englishName} in at most 3 simple sentences. " +
            "Do not change or restate the result. If it is not about foot care or this result, say a health worker should answer."
}
