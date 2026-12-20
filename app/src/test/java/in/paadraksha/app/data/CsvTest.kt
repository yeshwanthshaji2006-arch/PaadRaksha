package `in`.paadraksha.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CsvTest {
    @Test fun escapesCommasQuotesNewlines() {
        assertEquals("plain", Csv.escape("plain"))
        assertEquals("\"a,b\"", Csv.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Csv.escape("say \"hi\""))
        assertEquals("\"x\ny\"", Csv.escape("x\ny"))
        assertEquals("", Csv.escape(null))
    }

    @Test fun screeningCsvHasHeaderAndNoNameColumn() {
        val csv = Csv.screenings(emptyList())
        assertFalse(csv.contains("name"))
        assertEquals(1, csv.trim().lines().size)
    }
}
