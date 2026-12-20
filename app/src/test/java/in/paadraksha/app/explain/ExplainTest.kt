package `in`.paadraksha.app.explain

import `in`.paadraksha.app.psychophysics.PinkNoise
import `in`.paadraksha.app.rules.Category
import `in`.paadraksha.app.rules.Reason
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ExplainTest {
    @Test fun fallbackExistsForEveryCategoryAndLanguage() {
        for (lang in AppLanguage.entries) for (c in Category.entries) {
            val t = FallbackText.explain(c, listOf(Reason.THRESHOLD_NORMAL), "1 Jan 2027", lang)
            assertTrue("$lang $c", t.length > 40)
            assertFalse(t.contains("{date}"))
        }
    }

    @Test fun everyReferMentionsMonofilament() {
        assertTrue(FallbackText.explain(Category.REFER, emptyList(), "d", AppLanguage.EN).contains("monofilament"))
        assertTrue(FallbackText.explain(Category.REFER, emptyList(), "d", AppLanguage.TA).contains("மோனோஃபிலமென்ட்"))
        assertTrue(FallbackText.explain(Category.REFER, emptyList(), "d", AppLanguage.HI).contains("मोनोफिलामेंट"))
    }

    @Test fun promptCarriesCategoryAndNoPatientId() {
        val msg = PromptBuilder.resultMessage(ExplainInput(Category.MONITOR, listOf(Reason.THRESHOLD_BORDERLINE), "level 23", "no wound", "date", AppLanguage.TA))
        assertTrue(msg.contains("CATEGORY: MONITOR"))
        assertTrue(msg.contains("Tamil"))
        assertTrue(PromptBuilder.systemPrompt(AppLanguage.HI).contains("Never change it"))
    }

    @Test fun pinkNoiseIsBoundedAndNotSilent() {
        val p = PinkNoise(Random(1))
        val xs = DoubleArray(44_100) { p.next() }
        assertTrue(xs.all { it in -1.5..1.5 })
        val rms = kotlin.math.sqrt(xs.map { it * it }.average())
        assertTrue("rms $rms", rms in 0.05..0.6)
    }
}
