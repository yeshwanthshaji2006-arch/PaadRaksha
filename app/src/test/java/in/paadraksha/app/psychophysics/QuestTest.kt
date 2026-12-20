package `in`.paadraksha.app.psychophysics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestTest {
    private fun q() = Quest(40, 16.0, 9.0, 0.55, 0.03, 0.02)

    @Test fun posteriorSumsToOne() {
        val q = q()
        q.update(20, true); q.update(10, false)
        assertEquals(1.0, q.posterior().sum(), 1e-9)
    }

    @Test fun feltMovesEstimateDownNotFeltMovesUp() {
        val a = q(); val m0 = a.mean()
        a.update(16, true)
        assertTrue(a.mean() < m0)
        val b = q(); b.update(16, false)
        assertTrue(b.mean() > m0)
    }

    @Test fun psychometricFunctionBounds() {
        val q = q()
        assertEquals(0.02, q.pFelt(-100.0, 10.0), 1e-6)
        assertEquals(0.97, q.pFelt(100.0, 10.0), 1e-6)
        assertEquals(0.02 + 0.95 / 2, q.pFelt(10.0, 10.0), 1e-9)
    }

    @Test fun nextLevelIsInRange() {
        val q = q()
        repeat(10) { q.update(q.nextLevel(), it % 2 == 0) }
        assertTrue(q.nextLevel() in 0..39)
    }

    @Test fun intervalShrinksWithData() {
        val q = q(); val w0 = q.ci95Width()
        repeat(15) { q.update(25, true); q.update(10, false) }
        assertTrue(q.ci95Width() < w0)
    }
}
