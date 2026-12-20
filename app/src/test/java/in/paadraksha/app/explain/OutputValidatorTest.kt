package `in`.paadraksha.app.explain

import `in`.paadraksha.app.explain.OutputValidator.Problem
import `in`.paadraksha.app.rules.Action
import `in`.paadraksha.app.rules.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputValidatorTest {
    private fun v(t: String, l: AppLanguage, st: Status? = Status.MONITOR) = OutputValidator.validate(t, l, st)

    @Test fun cleanEnglishPasses() = assertTrue(v("Your foot needs more care now. Wear footwear every day, even at home.", AppLanguage.EN).ok)

    @Test fun emptyFails() {
        assertEquals(setOf(Problem.EMPTY), v("", AppLanguage.EN).problems)
        assertEquals(setOf(Problem.EMPTY), v("   \n", AppLanguage.TA).problems)
    }

    @Test fun tamilWithChineseWordFails() {
        // The real failure seen on the phone: a Chinese word ("检查", check) inside Tamil text.
        val r = v("உங்கள் பாதங்களை தினமும் 检查 செய்யுங்கள்.", AppLanguage.TA)
        assertTrue(Problem.WRONG_SCRIPT in r.problems)
    }

    @Test fun cleanTamilPasses() = assertTrue(v("உங்கள் பாதங்களை தினமும் கவனமாகப் பாருங்கள். எப்போதும் காலணி அணியுங்கள்.", AppLanguage.TA).ok)

    @Test fun tamilMayContainLatinAndDigits() = assertTrue(v("10 g மோனோஃபிலமென்ட் (monofilament) பரிசோதனை முக்கியம்.", AppLanguage.TA).ok)

    @Test fun hindiWithTamilFails() = assertTrue(Problem.WRONG_SCRIPT in v("रोज़ पैर देखें பாதம்.", AppLanguage.HI).problems)

    @Test fun englishWithDevanagariFails() = assertTrue(Problem.WRONG_SCRIPT in v("Check your feet रोज़.", AppLanguage.EN).problems)

    @Test fun cleanHindiPasses() = assertTrue(v("रोज़ अपने पैर देखें। हमेशा चप्पल पहनें।", AppLanguage.HI).ok)

    @Test fun anyRiskLevelFails() {
        // There are no risk levels any more: any level number or old level wording is rejected.
        assertTrue(Problem.STATUS_MISMATCH in v("You are at risk level 3.", AppLanguage.EN).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("You are at risk level 1.", AppLanguage.EN).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("உங்கள் நிலை 2 ஆகும்.", AppLanguage.TA).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("आपका जोखिम 3 है।", AppLanguage.HI).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("This means high risk for your feet.", AppLanguage.EN).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("இது அதிக அபாயம்.", AppLanguage.TA).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("यह उच्च जोखिम है।", AppLanguage.HI).problems)
    }

    @Test fun otherResultWordFails() {
        assertTrue(Problem.STATUS_MISMATCH in v("Your result is Normal, nothing to worry about.", AppLanguage.EN, Status.REFER).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("You do not need to go: NORMAL.", AppLanguage.EN, Status.MONITOR).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("முடிவு: இயல்பு.", AppLanguage.TA, Status.REFER).problems)
        assertTrue(Problem.STATUS_MISMATCH in v("नतीजा सामान्य है।", AppLanguage.HI, Status.MONITOR).problems)
        // The same result word, or ordinary use of a word, is fine.
        assertFalse(Problem.STATUS_MISMATCH in v("Your result is Monitor, so come back soon.", AppLanguage.EN, Status.MONITOR).problems)
        assertFalse(Problem.STATUS_MISMATCH in v("Keep an eye on your feet and monitor them daily.", AppLanguage.EN, Status.NORMAL).problems)
    }

    @Test fun strayEnglishWordInTamilOrHindiFails() {
        assertTrue(Problem.STRAY_WORD in v("உங்கள் பாதங்களை daily பாருங்கள்.", AppLanguage.TA).problems)
        assertTrue(Problem.STRAY_WORD in v("रोज़ अपने feet देखें।", AppLanguage.HI).problems)
        assertFalse(Problem.STRAY_WORD in v("டாப்ளர் (Doppler) பரிசோதனை செய்யுங்கள்.", AppLanguage.TA).problems)
    }

    @Test fun diagnosisWordsFail() {
        assertTrue(Problem.DIAGNOSIS_WORD in v("You have diabetic neuropathy.", AppLanguage.EN).problems)
        assertTrue(Problem.DIAGNOSIS_WORD in v("This may be peripheral artery disease.", AppLanguage.EN).problems)
        assertTrue(Problem.DIAGNOSIS_WORD in v("Take 500 mg of medicine.", AppLanguage.EN).problems)
        assertTrue(Problem.DIAGNOSIS_WORD in v("உங்களுக்கு நரம்பு நோய் உள்ளது.", AppLanguage.TA).problems)
        assertTrue(Problem.DIAGNOSIS_WORD in v("आपको न्यूरोपैथी है।", AppLanguage.HI).problems)
    }

    @Test fun notADiagnosisIsAllowed() {
        assertTrue(v("This is a screening, not a diagnosis.", AppLanguage.EN).ok)
        assertTrue(v("இது நோய் கண்டறிதல் அல்ல.", AppLanguage.TA).ok)
        assertTrue(v("यह बीमारी की पहचान नहीं है।", AppLanguage.HI).ok)
    }

    @Test fun firstSentencesTrims() {
        assertEquals("A. B! C?", OutputValidator.firstSentences("A. B! C? D. E.", 3))
        assertEquals("एक। दो।", OutputValidator.firstSentences("एक। दो। तीन।", 2))
    }

    @Test fun fallbackSummaryAlwaysPassesItsOwnValidator() {
        for (case in GemmaEval.cases) {
            val t = RiskText.summary(case)
            assertTrue("${case.language} ${case.status}: ${OutputValidator.validate(t, case.language, case.status).problems} in: $t", OutputValidator.validate(t, case.language, case.status).ok)
        }
    }

    @Test fun safetyLinesExistInEveryLanguage() {
        for (l in AppLanguage.entries) for (a in Action.entries) assertTrue(RiskText.safetyLine(a, l).isNotBlank())
        assertTrue("monofilament" in RiskText.safetyLine(Action.MONOFILAMENT_EXAM, AppLanguage.EN))
        assertTrue("Doppler" in RiskText.safetyLine(Action.PULSE_DOPPLER_CHECK, AppLanguage.EN))
        assertTrue("மோனோஃபிலமென்ட்" in RiskText.safetyLine(Action.MONOFILAMENT_EXAM, AppLanguage.TA))
        assertTrue("डॉप्लर" in RiskText.safetyLine(Action.PULSE_DOPPLER_CHECK, AppLanguage.HI))
    }

    @Test fun twentyEvalCasesCoverAllResultsAndLanguages() {
        assertEquals(20, GemmaEval.cases.size)
        assertEquals(Status.entries.toSet(), GemmaEval.cases.map { it.status }.toSet())
        assertEquals(setOf(AppLanguage.EN, AppLanguage.HI, AppLanguage.TA), GemmaEval.cases.map { it.language }.toSet())
    }

    @Test fun riskPromptCarriesResultAndNoLevelOrId() {
        val m = PromptBuilder.riskMessage(GemmaEval.cases[9])
        assertTrue("RESULT: refer" in m)
        assertFalse("LEVEL" in m.uppercase().replace("FEELING", ""))
        assertFalse("ID" in m)
    }
}
