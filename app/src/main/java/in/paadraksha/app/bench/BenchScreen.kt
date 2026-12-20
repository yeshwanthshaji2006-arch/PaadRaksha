package `in`.paadraksha.app.bench

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.data.Csv
import `in`.paadraksha.app.haptics.BuzzWaveform
import `in`.paadraksha.app.haptics.HapticMode
import `in`.paadraksha.app.haptics.LadderBuilder
import `in`.paadraksha.app.data.CsvFiles
import `in`.paadraksha.app.ui.Brand
import `in`.paadraksha.app.ui.Card
import `in`.paadraksha.app.ui.Choice
import `in`.paadraksha.app.ui.Screen
import `in`.paadraksha.app.ui.SecondaryButton
import `in`.paadraksha.app.ui.BigButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class BenchCondition(val label: String, val color: Color) {
    TABLE("table", Color(0xFF0B3D47)),
    HAND("hand", Color(0xFFE8962E)),
    FOOT("foot", Color(0xFFC8442A)),
}

data class BenchPoint(
    /** Amplitude 1–255; in duty-cycle mode the duty cycle mapped to 0–255 (see [pattern]). */
    val condition: BenchCondition, val amplitude: Int, val energyRise: Double, val baselineRms: Double,
    val buzzRms: Double, val gyroRms: Double, val sampleRateHz: Double, val timestampMs: Long,
    val mode: String = "AMPLITUDE", val pattern: String = "",
)

object BenchCsv {
    fun build(points: List<BenchPoint>): String = buildString {
        appendLine(Csv.row("condition", "amplitude", "energy_rise", "baseline_rms", "buzz_rms", "gyro_rms", "sample_rate_hz", "timestamp_ms", "mode", "pattern"))
        for (p in points) appendLine(Csv.row(p.condition.label, p.amplitude, p.energyRise, p.baselineRms, p.buzzRms, p.gyroRms, p.sampleRateHz, p.timestampMs, p.mode, p.pattern))
    }
}

/**
 * Bench test for the pitch deck: sweeps the 40 amplitude levels (1–255) in a labelled condition
 * (table / hand / foot) and plots energy rise vs amplitude. Same BuzzProbe as calibration and the test.
 */
class BenchViewModel(private val c: AppContainer) : ViewModel() {
    val condition = MutableStateFlow(BenchCondition.TABLE)
    val points = MutableStateFlow<List<BenchPoint>>(emptyList())
    val running = MutableStateFlow(false)
    val progress = MutableStateFlow(0f)
    private var job: Job? = null

    fun sweep() {
        if (job != null) return
        val cond = condition.value
        val config = TestConfig.Default
        val levels = c.levels(config)
        running.value = true
        points.value = points.value.filter { it.condition != cond }
        job = viewModelScope.launch(Dispatchers.Default) {
            c.recorder.start()
            try {
                delay(500)
                if (c.hapticMode == HapticMode.AMPLITUDE) {
                    for (i in 0 until levels.count) {
                        val amp = levels.amplitudeOf(i)
                        val m = c.probe.probe(amp, config)
                        if (m.valid) {
                            points.value = points.value + BenchPoint(cond, amp, m.energyRise, m.baselineRms, m.buzzRms, m.gyroRms, m.sampleRateHz, System.currentTimeMillis())
                        }
                        progress.value = (i + 1f) / levels.count
                        delay(300)
                    }
                } else {
                    // Duty-cycle mode: sweep every candidate pulse train; x = duty cycle × 255.
                    val cands = LadderBuilder.candidates().sortedBy { it.duty }
                    val envelope = config.rampUpMs + config.holdMs + config.rampDownMs
                    cands.forEachIndexed { i, p ->
                        val m = c.probe.probe(BuzzWaveform.dutyCycle(p, envelope), config)
                        if (m.valid) {
                            points.value = points.value + BenchPoint(cond, (p.duty * 255).toInt(), m.energyRise, m.baselineRms, m.buzzRms, m.gyroRms,
                                m.sampleRateHz, System.currentTimeMillis(), mode = "DUTY_CYCLE", pattern = p.key)
                        }
                        progress.value = (i + 1f) / cands.size
                        delay(300)
                    }
                }
            } finally {
                c.recorder.stop()
                running.value = false
                job = null
            }
        }
    }

    suspend fun exportCsv(dir: File): File = withContext(Dispatchers.IO) {
        File(dir, "exports").mkdirs()
        File(File(dir, "exports"), "bench_${System.currentTimeMillis()}.csv").apply { writeText(BenchCsv.build(points.value)) }
    }

    override fun onCleared() { job?.cancel() }
}

@Composable
fun BenchScreen(c: AppContainer, onBack: () -> Unit) {
    val vm: BenchViewModel = viewModel { BenchViewModel(c) }
    val cond by vm.condition.collectAsState()
    val pts by vm.points.collectAsState()
    val running by vm.running.collectAsState()
    val progress by vm.progress.collectAsState()
    val context = LocalContext.current
    var lastFile by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()

    Screen(stringResource(R.string.bench_test), onBack = if (running) null else onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(stringResource(R.string.cond_table), cond == BenchCondition.TABLE, Modifier.weight(1f)) { if (!running) vm.condition.value = BenchCondition.TABLE }
            Choice(stringResource(R.string.cond_hand), cond == BenchCondition.HAND, Modifier.weight(1f)) { if (!running) vm.condition.value = BenchCondition.HAND }
            Choice(stringResource(R.string.cond_foot), cond == BenchCondition.FOOT, Modifier.weight(1f)) { if (!running) vm.condition.value = BenchCondition.FOOT }
        }
        BigButton(stringResource(R.string.sweep) + " · " + cond.label, { vm.sweep() }, enabled = !running)
        if (running) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Card {
            Text(stringResource(R.string.energy_vs_amplitude), style = MaterialTheme.typography.titleMedium)
            EnergyChart(pts, Modifier.fillMaxWidth().height(300.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (bc in BenchCondition.entries) Text("■ ${bc.label}", color = bc.color)
            }
        }
        Card {
            Text("Live energy (current condition)", style = MaterialTheme.typography.titleMedium)
            LiveBars(pts.filter { it.condition == cond }, cond.color, Modifier.fillMaxWidth().height(120.dp))
        }
        SecondaryButton(stringResource(R.string.export_csv), {
            scope.launch { lastFile = vm.exportCsv(context.filesDir) }
        }, enabled = pts.isNotEmpty() && !running)
        lastFile?.let { f ->
            Text(f.absolutePath, style = MaterialTheme.typography.bodySmall)
            SecondaryButton(stringResource(R.string.share_csv), { context.startActivity(CsvFiles.shareIntent(context, f)) })
        }
    }
}

/** Energy rise vs amplitude, one line per condition, drawn with Compose Canvas (no chart library). */
@Composable
fun EnergyChart(points: List<BenchPoint>, modifier: Modifier) {
    val maxE = (points.maxOfOrNull { it.energyRise } ?: 0.0).coerceAtLeast(1e-3)
    Canvas(modifier.semantics { contentDescription = "Energy rise versus amplitude chart" }) {
        val left = 70f; val bottom = size.height - 40f; val top = 10f; val right = size.width - 10f
        val axis = Color(0xFF14232A)
        drawLine(axis, Offset(left, top), Offset(left, bottom), 3f)
        drawLine(axis, Offset(left, bottom), Offset(right, bottom), 3f)
        val paint = android.graphics.Paint().apply { textSize = 28f; color = android.graphics.Color.DKGRAY; isAntiAlias = true }
        fun x(a: Int) = left + (a / 255f) * (right - left)
        fun y(e: Double) = bottom - (e.coerceAtLeast(0.0) / maxE).toFloat() * (bottom - top)
        for (a in listOf(1, 64, 128, 192, 255)) {
            drawLine(Color.LightGray, Offset(x(a), top), Offset(x(a), bottom), 1f)
            drawContext.canvas.nativeCanvas.drawText("$a", x(a) - 14f, size.height - 8f, paint)
        }
        drawContext.canvas.nativeCanvas.drawText("%.3f".format(maxE), 0f, top + 24f, paint)
        drawContext.canvas.nativeCanvas.drawText("0", left - 30f, bottom, paint)
        for (bc in BenchCondition.entries) {
            val ps = points.filter { it.condition == bc }.sortedBy { it.amplitude }
            if (ps.isEmpty()) continue
            val path = Path()
            ps.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.amplitude), y(p.energyRise)) else path.lineTo(x(p.amplitude), y(p.energyRise)) }
            drawPath(path, bc.color, style = Stroke(width = 5f))
            for (p in ps) drawCircle(bc.color, 6f, Offset(x(p.amplitude), y(p.energyRise)))
        }
    }
}

@Composable
private fun LiveBars(points: List<BenchPoint>, color: Color, modifier: Modifier) {
    val maxE = (points.maxOfOrNull { it.energyRise } ?: 0.0).coerceAtLeast(1e-3)
    Canvas(modifier) {
        val n = 40
        val bw = size.width / n
        points.sortedBy { it.amplitude }.forEachIndexed { i, p ->
            val h = (p.energyRise.coerceAtLeast(0.0) / maxE).toFloat() * size.height
            drawRect(color, Offset(i * bw + 1f, size.height - h), Size(bw - 2f, h))
        }
        drawLine(Brand.Ink, Offset(0f, size.height), Offset(size.width, size.height), 2f)
    }
}
