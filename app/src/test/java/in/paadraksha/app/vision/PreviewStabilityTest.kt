package `in`.paadraksha.app.vision

import org.junit.Assert.*
import org.junit.Test

class PreviewStabilityTest {
    private val q = PhotoQuality.Report(140.0,.01,115.0,.8,null)
    @Test fun exposureMotionAndInterruptionsRestartTheWindow() {
        val gate = PreviewStability()
        for (change in listOf(null,q.copy(centreX=.65),q.copy(meanLuma=180.0),q.copy(unevenLight=true))) {
            repeat(3) { assertFalse(gate.offer(q,it*250L)) }
            assertFalse(gate.offer(change,750))
            repeat(3) { assertFalse(gate.offer(q,1000+it*250L)) }
            assertTrue(gate.offer(q,1750))
        }
    }
    @Test fun pauseAndLongGapBreakContinuity() {
        val gate = PreviewStability()
        repeat(3) { assertFalse(gate.offer(q,it*250L)) }
        gate.reset()
        assertFalse(gate.offer(q,750))
        assertFalse(gate.offer(q,1000))
        assertFalse(gate.offer(q,1250))
        assertFalse(gate.offer(q,3000))
    }
}
