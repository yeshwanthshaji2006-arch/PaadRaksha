package `in`.paadraksha.app.haptics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticsTest {
    @Test fun fortyStrictlyIncreasingLevelsFrom1To255() {
        val l = AmplitudeLevels()
        assertEquals(40, l.amplitudes.size)
        assertEquals(1, l.amplitudes.first())
        assertEquals(255, l.amplitudes.last())
        for (i in 1 until 40) assertTrue("level $i", l.amplitudes[i] > l.amplitudes[i - 1])
    }

    @Test fun upperLevelsAreLogSpaced() {
        val a = AmplitudeLevels().amplitudes
        // Above the integer-limited low end, successive ratios are roughly constant (255^(1/39) ≈ 1.153).
        for (i in 25 until 39) {
            val r = a[i + 1].toDouble() / a[i]
            assertTrue("ratio $r at $i", r in 1.10..1.22)
        }
    }

    @Test fun continuousLevelInterpolates() {
        val l = AmplitudeLevels()
        assertEquals(l.amplitudes[10].toDouble(), l.amplitudeAt(10.0), 1e-9)
        val mid = l.amplitudeAt(30.5)
        assertTrue(mid > l.amplitudes[30] && mid < l.amplitudes[31])
        assertEquals(255.0, l.amplitudeAt(99.0), 1e-9)
    }

    @Test fun waveformHasRampHoldRamp() {
        val w = BuzzWaveform.build(200, 25, 400, 25, 5)
        assertEquals(450L, w.totalMs)
        assertEquals(w.timings.size, w.amplitudes.size)
        val hold = w.timings.indexOf(400L)
        assertEquals(200, w.amplitudes[hold])
        for (i in 1..hold) assertTrue(w.amplitudes[i] >= w.amplitudes[i - 1])
        for (i in hold + 1 until w.amplitudes.size) assertTrue(w.amplitudes[i] <= w.amplitudes[i - 1])
        assertTrue(w.amplitudes.all { it in 1..200 })
    }

    @Test fun lowestAmplitudeWaveformNeverHasZero() {
        val w = BuzzWaveform.build(1, 25, 400, 25, 5)
        assertTrue(w.amplitudes.all { it == 1 })
    }
}
