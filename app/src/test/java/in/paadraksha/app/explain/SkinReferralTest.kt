package `in`.paadraksha.app.explain

import `in`.paadraksha.app.rules.Action
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinReferralTest {
    @Test fun possibleMarkKeepsSameDayActionInAllLanguages() {
        val phrases = mapOf(
            AppLanguage.EN to listOf("Possible skin mark", "today"),
            AppLanguage.TE to listOf("ఉండవచ్చు", "ఈరోజే"),
            AppLanguage.KN to listOf("ಇರಬಹುದು", "ಇಂದೇ"),
            AppLanguage.ML to listOf("ഉണ്ടാകാം", "ഇന്നുതന്നെ"),
            AppLanguage.TA to listOf("இருக்கலாம்", "இன்றே"),
            AppLanguage.HI to listOf("हो सकता है", "आज ही"),
        )
        for (language in AppLanguage.entries) {
            val line = RiskText.safetyLine(Action.WOUND_REFER_NOW, language)
            for (phrase in phrases.getValue(language)) assertTrue(line, line.contains(phrase))
        }
    }
}
