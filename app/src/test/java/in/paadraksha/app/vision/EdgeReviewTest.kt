package `in`.paadraksha.app.vision

import org.junit.Assert.*
import org.junit.Test

class EdgeReviewTest {
    private val size = WoundClassifier.SIZE
    private val frame = IntArray(size * size) { 42 }

    @Test fun onlyBorderChangesAndOriginalScoreSurvives() {
        var n = 0
        val result = WoundClassifier.reviewEdges(frame) { pixels ->
            val colour = intArrayOf(42, -1, 0xff000000.toInt())[n]
            pixels.forEachIndexed { i, value ->
                val inside = i % size in 12 until size - 12 && i / size in 12 until size - 12
                assertEquals(if (inside) 42 else colour, value)
            }
            WoundClassifier.checkedResult(floatArrayOf(.91f, .7f, .1f)[n++])
        }
        assertEquals(3, n)
        assertTrue(frame.all { it == 42 })
        assertEquals(WoundClassifier.Result(.91f, true, true), result)
    }

    @Test fun probeCannotCreateAReferral() {
        val result = WoundClassifier.reviewEdges(frame) {
            WoundClassifier.checkedResult(if (it === frame) .1f else .99f)
        }
        assertEquals(WoundClassifier.Result(.1f, false, true), result)
    }

    @Test fun consistentProbesDoNotWarn() {
        assertEquals(false, WoundClassifier.reviewEdges(frame) {
            WoundClassifier.checkedResult(.5f)
        }.edgeSensitive)
    }

    @Test fun probeFailurePreservesPrimary() {
        val result = WoundClassifier.reviewEdges(frame) {
            check(it === frame)
            WoundClassifier.checkedResult(.9f)
        }
        assertEquals(WoundClassifier.Result(.9f, true), result)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidOriginalStillFails() {
        WoundClassifier.reviewEdges(frame) { WoundClassifier.checkedResult(Float.NaN) }
    }
}
