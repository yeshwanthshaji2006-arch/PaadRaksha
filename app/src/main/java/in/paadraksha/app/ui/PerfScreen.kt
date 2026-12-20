package `in`.paadraksha.app.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.data.CsvFiles
import `in`.paadraksha.app.perf.FrameStats
import `in`.paadraksha.app.perf.PerfStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Developer menu: record battery, heat, memory, CPU and frame times over a full screening, then export CSV. */
@Composable
fun PerfScreen(c: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val running by c.perf.running.collectAsState()
    val samples by c.perf.samples.collectAsState()
    var frames by remember { mutableStateOf<FrameStats?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    Screen("Performance report", onBack = onBack) {
        Text(
            "Start, go back and do one full screening (nerves, toe pulse, photo, questions, result with Gemma), then come back, stop and export. " +
                "Nothing is estimated: every value comes from the phone.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!running) BigButton("Start recording", { scope.launch { c.perf.start(); frames = null } }, color = Brand.Orange)
        else BigButton("Stop recording", { scope.launch { c.perf.stop(); frames = c.perf.frameStats() } })
        val first = samples.firstOrNull(); val last = samples.lastOrNull()
        Card {
            Text(if (running) "Recording…" else if (samples.isEmpty()) "No recording yet" else "Last recording", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            if (first != null && last != null) {
                Text("Duration: %.0f s · samples: %d".format(Locale.US, (last.tMs - first.tMs) / 1000.0, samples.size))
                Text("Battery: ${first.batteryPct ?: "?"} % → ${last.batteryPct ?: "?"} %")
                Text("Battery temperature max: ${samples.mapNotNull { it.batteryTempC }.maxOrNull() ?: "?"} °C · thermal status max: ${samples.mapNotNull { it.thermalStatus }.maxOrNull() ?: "n/a"}")
                Text("Memory (PSS) max: %.0f MB".format(Locale.US, samples.maxOf { it.pssMb }))
                Text("Gemma backend: ${c.gemma.backendName ?: "not loaded"}")
            }
            frames?.let { f ->
                Text("Frames: ${f.frames} · p50 %.1f ms · p95 %.1f ms · janky (>25 ms) %.1f %% · frozen %d".format(Locale.US, f.p50Ms, f.p95Ms, f.jankyPct, f.frozen))
            }
        }
        if (!running && samples.isNotEmpty()) {
            SecondaryButton("Export CSV", {
                scope.launch {
                    runCatching {
                        val csv = PerfStats.csv(samples, frames ?: c.perf.frameStats(), c.perf.startMs, "${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE}", c.gemma.backendName)
                        val f = withContext(Dispatchers.IO) { CsvFiles.write(context, "performance_${c.perf.startMs}.csv", csv) }
                        context.startActivity(CsvFiles.shareIntent(context, f))
                    }.onFailure { error = it.message }
                }
            })
        }
        error?.let { Banner(it, BannerKind.WARN) }
    }
}
