package `in`.paadraksha.app.vision

import org.junit.Assert.*
import org.junit.Test

class SoleAnomalyTest {
    private fun locate(colour: Int, x: IntRange = 43..55, y: IntRange = 42..54): Patch? {
        val px = IntArray(10000) { if (it%100 in x && it/100 in y) colour else 0xffd89d79.toInt() }
        return SoleAnomaly.locate(px,100,100,SoleRegion.find(BooleanArray(px.size) { true },100,100)!!)
    }
    @Test fun localDarkRedAndBlue() {
        for (c in listOf(0x392629,0xe42524,0x593f8b)) assertNotNull(locate(c))
    }
    @Test fun lineCallusAndRim() {
        assertNull(locate(0x392629,20..80,48..49))
        assertNull(locate(0xdab578))
        assertNull(locate(0x392629,0..4,30..50))
    }

    @Test fun irregularRedPatchDoesNotNeedCircularShape() {
        val px = IntArray(10000) {
            val x = it%100
            val y = it/100
            if (x in 43..52 && y in 30..53) 0xe42524 else 0xd89d79
        }
        val region = SoleRegion.find(BooleanArray(px.size) { true },100,100)!!
        assertNotNull(SoleAnomaly.locate(px,100,100,region))
    }
}
