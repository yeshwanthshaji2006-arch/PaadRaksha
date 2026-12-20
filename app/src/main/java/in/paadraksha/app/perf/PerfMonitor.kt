package `in`.paadraksha.app.perf

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.view.Choreographer
import `in`.paadraksha.app.data.Csv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One sample, taken every [PerfMonitor.SAMPLE_MS]. Every value is measured; null = the phone does not report it. */
data class PerfSample(
    val tMs: Long,
    val batteryPct: Int?,
    val batteryTempC: Double?,
    /** PowerManager thermal status 0 (none) … 6 (shutdown); null below Android 10. */
    val thermalStatus: Int?,
    val javaHeapMb: Double,
    val nativeHeapMb: Double,
    /** Total process memory (PSS). */
    val pssMb: Double,
    /** CPU time used by the app since the previous sample, as % of one core. */
    val cpuPctOneCore: Double?,
)

data class FrameStats(val frames: Int, val p50Ms: Double, val p95Ms: Double, val p99Ms: Double, val maxMs: Double, val jankyPct: Double, val frozen: Int)

/** Pure statistics on frame intervals (unit-tested). */
object PerfStats {
    /** A frame longer than this counts as janky (about 1.5 frames at 60 Hz). */
    const val JANK_MS = 25.0
    /** Android vitals: a frame longer than 700 ms is a frozen frame. */
    const val FROZEN_MS = 700.0

    fun percentile(sorted: DoubleArray, p: Double): Double {
        if (sorted.isEmpty()) return Double.NaN
        val i = ((p / 100.0) * (sorted.size - 1)).coerceIn(0.0, (sorted.size - 1).toDouble())
        val lo = i.toInt(); val hi = minOf(lo + 1, sorted.size - 1)
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (i - lo)
    }

    fun frames(intervalsMs: DoubleArray): FrameStats {
        if (intervalsMs.isEmpty()) return FrameStats(0, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, 0)
        val s = intervalsMs.sortedArray()
        return FrameStats(
            frames = s.size,
            p50Ms = percentile(s, 50.0), p95Ms = percentile(s, 95.0), p99Ms = percentile(s, 99.0), maxMs = s.last(),
            jankyPct = 100.0 * s.count { it > JANK_MS } / s.size,
            frozen = s.count { it > FROZEN_MS },
        )
    }

    fun csv(samples: List<PerfSample>, frames: FrameStats, startMs: Long, device: String, gemmaBackend: String?): String = buildString {
        val first = samples.firstOrNull(); val last = samples.lastOrNull()
        val durS = if (first != null && last != null) (last.tMs - first.tMs) / 1000.0 else 0.0
        appendLine(Csv.row("summary", "value"))
        appendLine(Csv.row("device", device))
        appendLine(Csv.row("started_at_ms", startMs))
        appendLine(Csv.row("duration_s", "%.1f".format(java.util.Locale.US, durS)))
        appendLine(Csv.row("battery_start_pct", first?.batteryPct))
        appendLine(Csv.row("battery_end_pct", last?.batteryPct))
        appendLine(Csv.row("battery_drop_pct", if (first?.batteryPct != null && last?.batteryPct != null) first.batteryPct - last.batteryPct else null))
        appendLine(Csv.row("battery_temp_start_c", first?.batteryTempC))
        appendLine(Csv.row("battery_temp_max_c", samples.mapNotNull { it.batteryTempC }.maxOrNull()))
        appendLine(Csv.row("thermal_status_max", samples.mapNotNull { it.thermalStatus }.maxOrNull()))
        appendLine(Csv.row("pss_max_mb", samples.maxOfOrNull { it.pssMb }?.let { "%.1f".format(java.util.Locale.US, it) }))
        appendLine(Csv.row("java_heap_max_mb", samples.maxOfOrNull { it.javaHeapMb }?.let { "%.1f".format(java.util.Locale.US, it) }))
        appendLine(Csv.row("cpu_mean_pct_one_core", samples.mapNotNull { it.cpuPctOneCore }.takeIf { it.isNotEmpty() }?.average()?.let { "%.1f".format(java.util.Locale.US, it) }))
        appendLine(Csv.row("gemma_backend", gemmaBackend ?: "not loaded"))
        appendLine(Csv.row("frames", frames.frames))
        appendLine(Csv.row("frame_p50_ms", frames.p50Ms))
        appendLine(Csv.row("frame_p95_ms", frames.p95Ms))
        appendLine(Csv.row("frame_p99_ms", frames.p99Ms))
        appendLine(Csv.row("frame_max_ms", frames.maxMs))
        appendLine(Csv.row("janky_frames_pct_over_25ms", frames.jankyPct))
        appendLine(Csv.row("frozen_frames_over_700ms", frames.frozen))
        appendLine()
        appendLine(Csv.row("t_s", "battery_pct", "battery_temp_c", "thermal_status", "java_heap_mb", "native_heap_mb", "pss_mb", "cpu_pct_one_core"))
        for (x in samples) appendLine(Csv.row(
            "%.1f".format(java.util.Locale.US, (x.tMs - (first?.tMs ?: x.tMs)) / 1000.0), x.batteryPct, x.batteryTempC, x.thermalStatus,
            "%.1f".format(java.util.Locale.US, x.javaHeapMb), "%.1f".format(java.util.Locale.US, x.nativeHeapMb), "%.1f".format(java.util.Locale.US, x.pssMb),
            x.cpuPctOneCore?.let { "%.1f".format(java.util.Locale.US, it) },
        ))
    }
}

/**
 * Developer-menu performance report over a full screening: frame times (Choreographer), memory,
 * battery level and temperature, thermal status and app CPU time. Start it, do a full run, stop and
 * export the CSV. Frame intervals go into a preallocated array: nothing is allocated per frame.
 */
class PerfMonitor(private val app: Context, private val scope: CoroutineScope) {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    private val _samples = MutableStateFlow<List<PerfSample>>(emptyList())
    val samples: StateFlow<List<PerfSample>> = _samples

    private val intervals by lazy { DoubleArray(MAX_FRAMES) }
    @Volatile private var frameCount = 0
    private var lastFrameNs = 0L
    var startMs = 0L; private set
    private var job: Job? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!_running.value) return
            if (lastFrameNs != 0L && frameCount < MAX_FRAMES) intervals[frameCount++] = (frameTimeNanos - lastFrameNs) / 1e6
            lastFrameNs = frameTimeNanos
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    suspend fun start() {
        if (_running.value) return
        frameCount = 0; lastFrameNs = 0L; startMs = System.currentTimeMillis(); _samples.value = emptyList()
        _running.value = true
        withContext(Dispatchers.Main) { Choreographer.getInstance().postFrameCallback(frameCallback) }
        job = scope.launch(Dispatchers.IO) {
            var lastCpu = Process.getElapsedCpuTime(); var lastT = System.currentTimeMillis()
            while (isActive && _running.value) {
                val now = System.currentTimeMillis(); val cpu = Process.getElapsedCpuTime()
                val cpuPct = if (now > lastT) 100.0 * (cpu - lastCpu) / (now - lastT) else null
                lastCpu = cpu; lastT = now
                _samples.value = _samples.value + sample(now, cpuPct)
                delay(SAMPLE_MS)
            }
        }
    }

    suspend fun stop() {
        _running.value = false
        job?.cancel(); job = null
        withContext(Dispatchers.Main) { Choreographer.getInstance().removeFrameCallback(frameCallback) }
    }

    fun frameStats(): FrameStats = PerfStats.frames(intervals.copyOf(frameCount))

    private fun sample(now: Long, cpuPct: Double?): PerfSample {
        val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) (app.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus else null
        val rt = Runtime.getRuntime()
        return PerfSample(
            tMs = now,
            batteryPct = if (level >= 0 && scale > 0) level * 100 / scale else null,
            batteryTempC = if (temp != Int.MIN_VALUE) temp / 10.0 else null,
            thermalStatus = thermal,
            javaHeapMb = (rt.totalMemory() - rt.freeMemory()) / 1048576.0,
            nativeHeapMb = Debug.getNativeHeapAllocatedSize() / 1048576.0,
            pssMb = Debug.getPss() / 1024.0,
            cpuPctOneCore = cpuPct,
        )
    }

    companion object {
        const val SAMPLE_MS = 2_000L
        /** About 45 minutes at 120 Hz. */
        const val MAX_FRAMES = 330_000
    }
}
