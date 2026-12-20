package `in`.paadraksha.app.ui

import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.ai.SelfTests
import `in`.paadraksha.app.data.Csv
import `in`.paadraksha.app.data.CsvFiles
import `in`.paadraksha.app.explain.GemmaEval
import `in`.paadraksha.app.explain.OutputValidator
import `in`.paadraksha.app.ppg.PpgQualityModel
import `in`.paadraksha.app.vision.WoundClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.random.Random

/** Recorded on the development machine (see STATUS.md "AI layer report"); shown next to the live self-test. */
private val recorded = mapOf(
    "quest" to "Simulated, 1000 patients + 1000 guessers: amplitude bias −0.04, RMSE 0.98, ≤30 trials, guessers flagged 96 %; duty (20 levels) bias −0.06, RMSE 1.02, guessers flagged 96 %.",
    "buzz" to "Synthetic traces: 400 Hz detection 97.3 %, false alarms 0.3 %; 200 Hz detection 96.0 %, false alarms 0.8 %.",
    "ppg" to "BUT PPG, subject-grouped 5-fold CV: accuracy 0.823, sensitivity (good) 0.787, specificity (poor) 0.832. Trained on fingertip and ear recordings; toe performance not yet measured.",
    "photo" to "No real-world accuracy. Dataset is source-confounded: a colour-only baseline scores 0.961 on a grouped split (ml/runs/wound_honest.json). Quality gate: dark / bright / blurred / no sole.",
    "gemma" to "20 synthetic cases check output rules only. See the latest device result below.",
)

@Composable
fun AiLayersScreen(c: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val live = remember { mutableStateMapOf<String, String>() }
    var gemmaCsv by remember { mutableStateOf<File?>(null) }
    fun last(layer: String) = live[layer] ?: c.prefs.aiReport(layer) ?: "–"
    fun run(layer: String, block: suspend () -> String) {
        busy[layer] = true
        scope.launch {
            val r = runCatching { block() }.getOrElse { "error: ${it.message}" }
            live[layer] = r; c.prefs.setAiReport(layer, r); busy[layer] = false
        }
    }

    Screen("AI layers", onBack = onBack) {
        Layer("1 · QUEST adaptive threshold", "built-in algorithm (psychophysics/Quest.kt)", recorded.getValue("quest"), last("quest"), busy["quest"] == true) {
            run("quest") {
                withContext(Dispatchers.Default) {
                    listOf(40, 20).joinToString("\n") { SelfTests.quest(ladderLevels = it, patients = 200, guessers = 200).toString() }
                }
            }
        }
        Layer("2 · Buzz Check (sensor verification)", "built-in (sensing/SignalPipeline.kt, TrialQuality.kt)", recorded.getValue("buzz"), last("buzz"), busy["buzz"] == true) {
            run("buzz") { withContext(Dispatchers.Default) { listOf(400.0, 200.0).joinToString("\n") { SelfTests.buzz(traces = 200, sampleRateHz = it).toString() } } }
        }
        val ppgInstalled = remember { runCatching { context.assets.openFd(PpgQualityModel.ASSET).use { it.length } }.getOrNull() }
        Layer("3 · Toe-pulse quality CNN", "assets/${PpgQualityModel.ASSET}: " + (ppgInstalled?.let { "${it / 1024} KB" } ?: "not installed"),
            recorded.getValue("ppg"), last("ppg"), busy["ppg"] == true) {
            run("ppg") {
                withContext(Dispatchers.Default) {
                    val m = PpgQualityModel.load(context) ?: return@withContext "model not installed"
                    m.use {
                        val r = Random(3)
                        val pulse = DoubleArray(300) { i -> 180 - 1.5 * pulseShape(i / 30.0 * 1.2) + r.nextDouble(-0.05, 0.05) }
                        val noise = DoubleArray(300) { 180 + r.nextDouble(-1.0, 1.0) }
                        it.probability(pulse)
                        val t0 = System.nanoTime()
                        repeat(20) { _ -> it.probability(pulse) }
                        val ms = (System.nanoTime() - t0) / 20 / 1e6
                        "synthetic pulse p(good)=%.2f · white noise p(good)=%.2f · %.1f ms per 10 s window on this phone".format(it.probability(pulse), it.probability(noise), ms)
                    }
                }
            }
        }
        val photoInstalled = remember { WoundClassifier.isInstalled(context) }
        Layer("4 · Foot-photo check", "assets/${WoundClassifier.ASSET}: " + if (photoInstalled) "installed" else "not installed",
            recorded.getValue("photo"), last("photo"), busy["photo"] == true) {
            run("photo") {
                withContext(Dispatchers.Default) {
                    val m = WoundClassifier.load(context) ?: return@withContext "model not installed"
                    m.use {
                        val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(AColor.rgb(200, 160, 140)) }
                        it.classify(bmp)
                        val t0 = System.nanoTime()
                        repeat(5) { _ -> it.classify(bmp) }
                        "inference %.0f ms per photo on this phone (plain skin-colour test image, score %.2f)".format((System.nanoTime() - t0) / 5 / 1e6, it.classify(bmp).score)
                    }
                }
            }
        }
        val g = c.gemma
        val file = remember { g.modelFile() }
        Layer(
            "5 · Gemma 4 E2B explanation",
            (file?.let { "${it.name}, ${it.length() / 1_000_000} MB" } ?: "model file not found") +
                "\nloaded: ${g.isLoaded}, backend: ${g.backendName ?: "–"}, load ${g.lastLoadMs} ms" +
                (if (g.initErrors.isNotEmpty()) "\nbackend errors: ${g.initErrors.joinToString()}" else "") +
                (g.lastStats?.let { "\nlast: ${it.chunks} chunks in ${it.genMs} ms (first after ${it.firstChunkMs} ms), %.1f/s".format(it.chunksPerSecond) } ?: ""),
            recorded.getValue("gemma"), last("gemma"), busy["gemma"] == true, enabled = file != null,
        ) {
            run("gemma") {
                val rows = ArrayList<String>()
                rows += Csv.row("case", "language", "result", "ms", "chunks", "ok", "problems", "text")
                var ok = 0; var mismatch = 0; var empty = 0
                GemmaEval.cases.forEachIndexed { i, case ->
                    var text = ""
                    val t0 = System.currentTimeMillis()
                    withTimeoutOrNull(180_000) { runCatching { g.explainRisk(case).collect { text = it } } }
                    val ms = System.currentTimeMillis() - t0
                    val shown = OutputValidator.firstSentences(text, 3)
                    val v = OutputValidator.validate(shown, case.language, case.status)
                    if (v.ok) ok++
                    if (OutputValidator.Problem.STATUS_MISMATCH in v.problems) mismatch++
                    if (OutputValidator.Problem.EMPTY in v.problems) empty++
                    rows += Csv.row(i + 1, case.language.tag, case.status?.name ?: "REPEAT", ms, g.lastStats?.chunks, v.ok, v.problems.joinToString("|"), text)
                    live["gemma"] = "running ${i + 1}/20 · passed $ok"
                }
                val f = CsvFiles.write(context, "gemma_eval_${System.currentTimeMillis()}.csv", rows.joinToString("\n"))
                gemmaCsv = f
                "validator pass ${ok}/20 (${ok * 5} %), result changes caught: $mismatch, empty: $empty, backend ${g.backendName}. Target: ≥ 90 % pass, 0 changes shown (rejected text is never shown)."
            }
        }
        gemmaCsv?.let { f -> SecondaryButton("Share Gemma evaluation CSV", { context.startActivity(CsvFiles.shareIntent(context, f)) }) }
    }
}

private fun pulseShape(beats: Double): Double {
    val ph = beats - kotlin.math.floor(beats)
    return kotlin.math.exp(-((ph - 0.2) / 0.1).let { it * it }) + 0.4 * kotlin.math.exp(-((ph - 0.5) / 0.1).let { it * it })
}

@Composable
private fun Layer(title: String, model: String, recorded: String, last: String, busy: Boolean, enabled: Boolean = true, onRun: () -> Unit) {
    Card {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(model, style = MaterialTheme.typography.bodySmall)
        Text("Recorded: $recorded", style = MaterialTheme.typography.bodySmall)
        Text("Last self-test on this phone: $last", style = MaterialTheme.typography.bodyMedium)
        SecondaryButton(if (busy) "Running…" else "Run self-test", onRun, enabled = enabled && !busy)
    }
}

