package `in`.paadraksha.app.explain

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class LanguageCoverageTest {
    private fun strings(suffix: String): Map<String, String> {
        val file = File("src/main/res/values$suffix/strings.xml")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .filter { it.getAttribute("translatable") != "false" }
            .associate { it.getAttribute("name") to it.textContent }
    }

    @Test fun localizedResourcesKeepAllFormattingArguments() {
        val original = strings("")
        val format = Regex("""%[0-9$.]*[dfs%]""")
        fun arguments(value: String) = format.findAll(value).map { it.value }.sorted().toList()
        for (language in listOf(AppLanguage.TE, AppLanguage.KN, AppLanguage.ML)) {
            val localized = strings("-" + language.tag)
            assertEquals(original.keys, localized.keys)
            original.forEach { (key, text) ->
                val value = localized.getValue(key)
                assertTrue("$language $key", value.isNotBlank())
                assertEquals("$language $key", arguments(text), arguments(value))
            }
        }
    }

    @Test fun preferencesRoundTripAndUnreviewedGenerationIsBlocked() {
        assertEquals(6, AppLanguage.entries.map { it.tag }.distinct().size)
        for (language in AppLanguage.entries) {
            assertEquals(language, AppLanguage.fromTag(language.tag))
            assertEquals(language in GemmaEval.cases.map { it.language }, language.supportsGemma)
            if (!language.supportsGemma) {
                assertFalse(OutputValidator.validate("A generated sentence.", language, null).ok)
            }
        }
    }
}
