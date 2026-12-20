package `in`.paadraksha.app.perf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfStatsTest {
    @Test fun percentilesAndJank() {
        // 90 smooth frames at 16.7 ms, 9 janky at 40 ms, 1 frozen at 800 ms.
        val x = DoubleArray(90) { 16.7 } + DoubleArray(9) { 40.0 } + doubleArrayOf(800.0)
        val f = PerfStats.frames(x)
        assertEquals(100, f.frames)
        assertEquals(16.7, f.p50Ms, 1e-9)
        assertEquals(40.0, f.p95Ms, 1e-9)
        assertEquals(800.0, f.maxMs, 1e-9)
        assertEquals(10.0, f.jankyPct, 1e-9)
        assertEquals(1, f.frozen)
    }

    @Test fun emptyIsNaNNotZero() {
        val f = PerfStats.frames(DoubleArray(0))
        assertEquals(0, f.frames); assertTrue(f.p50Ms.isNaN()); assertTrue(f.jankyPct.isNaN())
    }

    @Test fun csvHasBatteryDropAndSamples() {
        val s = listOf(
            PerfSample(0, 80, 31.0, 0, 50.0, 20.0, 300.0, null),
            PerfSample(60_000, 78, 34.5, 1, 60.0, 900.0, 1500.0, 40.0),
        )
        val csv = PerfStats.csv(s, PerfStats.frames(doubleArrayOf(16.7, 16.7)), 0, "test", "GPU")
        assertTrue("battery_drop_pct,2" in csv)
        assertTrue("battery_temp_max_c,34.5" in csv)
        assertTrue("gemma_backend,GPU" in csv)
        assertTrue("60.0,78,34.5,1" in csv)
    }
}
