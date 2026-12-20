package `in`.paadraksha.app.vision

import org.junit.Assert.*
import org.junit.Test

class SoleRegionTest {
    @Test fun excludesDistractorButPreservesDarkInterior() {
        val mask = BooleanArray(10000) { it%100 < 10 || (it%100 in 30..70 && it/100 in 10..90) }
        mask[5050] = false
        val r = SoleRegion.find(mask,100,100)!!
        assertFalse(r.inside[5001])
        assertFalse(r.skin[5050])
        assertTrue(r.inside[5050])
        assertEquals(30,r.left)
    }

    @Test fun tooSmall() = assertNull(SoleRegion.find(BooleanArray(10000) { it%100 in 45..55 },100,100))
}
