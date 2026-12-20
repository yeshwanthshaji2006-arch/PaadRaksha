package `in`.paadraksha.app.explain

import `in`.paadraksha.app.rules.Category
import `in`.paadraksha.app.rules.Disposition
import `in`.paadraksha.app.rules.Finding
import `in`.paadraksha.app.rules.Status

/**
 * 20 fixed cases for the Gemma acceptance test (UPGRADE_PROMPT Part 0): validator pass rate ≥ 90 %,
 * zero result changes. Run on the phone from the AI-layers screen; results are saved as CSV.
 */
object GemmaEval {
    private fun c(disp: Disposition, nerve: Category, lops: Finding, pad: Finding, wound: Boolean?, lang: AppLanguage,
                  min: Boolean = false, deformity: Boolean = false, history: Boolean = false, limited: Boolean = false) =
        RiskExplainInput(statusOf(disp), min, disp, nerve, lops, pad, wound, deformity, history, limited, "14-03-2027", lang)

    private fun statusOf(d: Disposition): Status? = when (d) {
        Disposition.ROUTINE -> Status.NORMAL
        Disposition.MONITOR -> Status.MONITOR
        Disposition.REFER, Disposition.REFER_NOW -> Status.REFER
        Disposition.REPEAT -> null
    }

    private val A = Finding.ABSENT; private val P = Finding.PRESENT; private val U = Finding.UNKNOWN
    private val EN = AppLanguage.EN; private val TA = AppLanguage.TA; private val HI = AppLanguage.HI

    val cases: List<RiskExplainInput> = listOf(
        c(Disposition.ROUTINE, Category.NORMAL, A, A, false, EN),
        c(Disposition.ROUTINE, Category.NORMAL, A, A, false, TA),
        c(Disposition.ROUTINE, Category.NORMAL, A, A, false, HI),
        c(Disposition.REFER, Category.REFER, P, A, false, EN),
        c(Disposition.REFER, Category.REFER, P, A, false, TA),
        c(Disposition.REFER, Category.REFER, P, A, null, HI),
        c(Disposition.REFER, Category.NORMAL, A, P, false, EN),
        c(Disposition.REFER, Category.NORMAL, A, P, false, TA),
        c(Disposition.REFER, Category.REFER, P, P, false, EN),
        c(Disposition.REFER, Category.REFER, P, A, false, HI, deformity = true),
        c(Disposition.REFER, Category.REFER, P, P, false, TA),
        c(Disposition.REFER, Category.REFER, P, A, false, EN, history = true),
        c(Disposition.REFER, Category.NORMAL, A, P, false, TA, history = true),
        c(Disposition.REFER, Category.REFER, P, P, false, HI, history = true),
        c(Disposition.REFER_NOW, Category.NORMAL, A, A, true, EN),
        c(Disposition.REFER_NOW, Category.REFER, P, A, true, TA),
        c(Disposition.MONITOR, Category.MONITOR, A, U, false, HI, min = true),
        c(Disposition.REFER, Category.REFER, P, U, false, EN, min = true),
        c(Disposition.MONITOR, Category.NORMAL, A, U, null, TA, min = true),
        c(Disposition.REFER, Category.REFER, P, A, false, HI, limited = true),
    )
}
