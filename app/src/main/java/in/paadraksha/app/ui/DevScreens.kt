package `in`.paadraksha.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.explain.ExplainInput
import `in`.paadraksha.app.haptics.BuzzWaveform
import `in`.paadraksha.app.haptics.MotorInfo
import `in`.paadraksha.app.rules.Category
import `in`.paadraksha.app.rules.Reason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DevMenuScreen(c: AppContainer, onBack: () -> Unit, onBench: () -> Unit, onFingerprint: () -> Unit, onDemo: () -> Unit, onGemma: () -> Unit, onPulseLab: () -> Unit = {}, onAiLayers: () -> Unit = {}, onReference: () -> Unit = {}, onPerf: () -> Unit = {}) {
    var masking by remember { mutableStateOf(c.prefs.maskingNoise) }
    var contact by remember { mutableStateOf(c.prefs.footContactCheck) }
    Screen(stringResource(R.string.dev_menu), onBack = onBack) {
        BigButton(stringResource(R.string.bench_test), onBench)
        BigButton(stringResource(R.string.device_fingerprint), onFingerprint)
        BigButton(stringResource(R.string.demo_mode), onDemo, enabled = c.haptics.hasVibrator, color = Brand.Orange)
        BigButton(stringResource(R.string.gemma_speed), onGemma)
        BigButton(stringResource(R.string.pulse_lab), onPulseLab)
        BigButton("AI layers", onAiLayers)
        BigButton("Reference comparison", onReference)
        BigButton("Performance report", onPerf)
        ToggleRow(stringResource(R.string.masking_noise), masking) { masking = it; c.prefs.maskingNoise = it }
        ToggleRow(stringResource(R.string.foot_contact_check), contact) { contact = it; c.prefs.footContactCheck = it }
    }
}

@Composable
fun FingerprintScreen(c: AppContainer, onBack: () -> Unit) {
    val info = remember { MotorInfo.read(c.haptics.vibrator) }
    var calibText by remember { mutableStateOf("…") }
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val curve = c.calibration()
        calibText = if (curve.isEmpty) "not calibrated" else curve.points.joinToString("\n") { (a, e) -> "amp %3d → %.4f".format(a, e) }
    }
    Screen(stringResource(R.string.device_fingerprint), onBack = onBack) {
        Card {
            fun f(v: Float?) = v?.let { "%.1f".format(it) } ?: "not reported"
            Text("Android API ${info.sdkInt}", style = MaterialTheme.typography.titleMedium)
            Text("Vibrator: ${info.hasVibrator} · amplitude control: ${info.hasAmplitudeControl}")
            Text("Resonant frequency: ${f(info.resonantFrequencyHz)} Hz · Q: ${f(info.qFactor)}")
            Text("Frequency range: ${f(info.minFrequencyHz)}–${f(info.maxFrequencyHz)} Hz")
            Text("Max output: ${f(info.maxOutputAccelerationGs)} g")
            Text("Envelope effects: ${info.envelopeEffectsSupported}")
            Text("Accelerometer: ${c.recorder.accelName}")
            Text("Gyroscope: ${c.recorder.gyroName}")
        }
        if (info.accelerationCurve.isNotEmpty()) {
            Card {
                Text("Frequency profile (Hz → g)", style = MaterialTheme.typography.titleMedium)
                Text(info.accelerationCurve.joinToString("\n") { (hz, g) -> "%.0f → %.2f".format(hz, g) }, fontFamily = FontFamily.Monospace)
            }
        }
        val sweep = remember { MotorInfo.frequencySweep(info) }
        if (sweep != null) {
            BigButton("Play envelope frequency sweep (Android 16+)", { c.haptics.vibrate(sweep) })
        } else {
            Text("Envelope effects not available on this phone (needs Android 16+ and motor support).", style = MaterialTheme.typography.bodySmall)
        }
        BigButton("Play test buzz (max)", {
            scope.launch(Dispatchers.Default) { c.haptics.play(BuzzWaveform.build(255, 25, 400, 25, 5)) }
        })
        Card {
            Text("Calibration curve (table)", style = MaterialTheme.typography.titleMedium)
            Text(calibText, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun GemmaSpeedScreen(c: AppContainer, onBack: () -> Unit) {
    var status by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val file = remember { c.gemma.modelFile() }
    Screen(stringResource(R.string.gemma_speed), onBack = if (busy) null else onBack) {
        Card {
            Text(if (file != null) "Model: ${file.absolutePath} (${file.length() / 1_000_000} MB)" else "Model not found. Looked in:\n" + c.gemma.candidates().joinToString("\n") { it.absolutePath })
        }
        for (lang in AppLanguage.entries.filter { it.supportsGemma }) {
            BigButton("Run sample (${lang.englishName})", {
                busy = true; output = ""; status = "Loading…"
                scope.launch {
                    try {
                        val backend = c.gemma.load()
                        status = "Backend $backend, load ${c.gemma.lastLoadMs} ms. Generating…"
                        val input = ExplainInput(Category.MONITOR, listOf(Reason.THRESHOLD_BORDERLINE), "level 23 of 40 (normal up to 20, refer above 27)", "no wound-like area", "14 March 2027", lang)
                        c.gemma.explain(input).collect { output = it }
                        val s = c.gemma.lastStats
                        status = if (s != null) "Backend ${s.backend} · load ${s.loadMs} ms · ${s.chunks} chunks in ${s.genMs} ms · ≈ %.1f tokens/s (1 streamed chunk ≈ 1 token)".format(s.chunksPerSecond) else "done"
                    } catch (t: Throwable) {
                        status = "Error: ${t.message}"
                    } finally {
                        busy = false
                    }
                }
            }, enabled = file != null && !busy)
        }
        SecondaryButton("Unload model", { scope.launch { withContext(Dispatchers.IO) { c.gemma.unload() }; status = "Unloaded" } }, enabled = !busy)
        Text(status, style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
        Text(output, style = MaterialTheme.typography.bodyLarge)
    }
}
