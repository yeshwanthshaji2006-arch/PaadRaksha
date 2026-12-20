package `in`.paadraksha.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.data.Csv
import `in`.paadraksha.app.data.CsvFiles
import `in`.paadraksha.app.data.PpgRecording
import `in`.paadraksha.app.ppg.LiveAdvice
import `in`.paadraksha.app.ppg.PpgConfig
import `in`.paadraksha.app.ppg.PpgFrame
import `in`.paadraksha.app.ppg.PpgGrade
import `in`.paadraksha.app.ppg.PpgQualityModel
import `in`.paadraksha.app.ppg.PpgSignal
import `in`.paadraksha.app.ppg.ToeCamera
import `in`.paadraksha.app.ppg.ToeCameraInfo
import `in`.paadraksha.app.ppg.ToeCaptureSession
import `in`.paadraksha.app.ppg.ToeComparison
import `in`.paadraksha.app.ppg.ToeReading
import `in`.paadraksha.app.rules.ToePulseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

fun adviceText(a: LiveAdvice): Int = when (a) {
    LiveAdvice.COVER_CAMERA -> R.string.adv_cover
    LiveAdvice.PRESS_LIGHTER -> R.string.adv_lighter
    LiveAdvice.HOLD_STILL -> R.string.adv_still
    LiveAdvice.FOOT_TOO_COLD -> R.string.adv_cold
    LiveAdvice.WAITING -> R.string.adv_waiting
    LiveAdvice.GOOD -> R.string.adv_good
    LiveAdvice.LOW_FRAME_RATE -> R.string.adv_low_fps
    LiveAdvice.INTERRUPTED -> R.string.adv_interrupted
    LiveAdvice.INCONCLUSIVE -> R.string.adv_inconclusive
}

private enum class ToePhase { INTRO, CAPTURE, ANALYSING, DONE, NO_TORCH }

/** One finished toe recording: the reading with its quality, the CNN score, and every camera frame. */
data class ToeCapture(
    val reading: ToeReading,
    val score: PpgQualityModel.Score?,
    val frames: List<PpgFrame>,
    val startedAtMillis: Long,
)

/** The stored form of a recording: measured timing, quality indicators and the raw camera series. */
fun ToeCapture.toRecording(
    patientId: String, side: String, deviceModel: String,
    referenceBpm: Double? = null, referenceDevice: String? = null,
): PpgRecording {
    val t = PpgSignal.timing(frames)
    val t0 = frames.firstOrNull()?.tNs ?: 0L
    val series = buildString {
        append("t_ms,red,green,saturated_share\n")
        for (f in frames) append(String.format(Locale.US, "%d,%.2f,%.2f,%.3f\n", (f.tNs - t0) / 1_000_000, f.red, f.green, f.clippedFraction))
    }
    val q = reading.quality
    return PpgRecording(
        patientId = patientId, side = side, createdAtMillis = startedAtMillis,
        status = (q?.grade ?: PpgGrade.POOR).name, problem = reading.problem?.name, channel = reading.channel?.name,
        frameRateHz = t.frameRateHz, droppedFrames = t.droppedFrames, durationS = t.durationS,
        heartRateBpm = reading.heartRateBpm, perfusionIndexPct = reading.perfusionIndexPct, sqi = reading.sqi,
        qualityScore = q?.score ?: 0, indicators = q?.describe() ?: "", series = series, deviceModel = deviceModel,
        referenceBpm = referenceBpm, referenceDevice = referenceDevice,
    )
}

/**
 * One toe: camera + live loop + analysis. Returns null when the phone has no torch.
 * If frames stop arriving (app sent to the background, camera taken away or failed) the recording
 * ends as INTERRUPTED instead of waiting forever.
 */
@ExperimentalCamera2Interop
internal suspend fun captureToe(
    camera: ToeCamera, owner: androidx.lifecycle.LifecycleOwner, cfg: PpgConfig, model: PpgQualityModel?,
    onLive: (ToeCaptureSession.Live) -> Unit, onInfo: (ToeCameraInfo) -> Unit,
): ToeCapture? {
    val startedAt = System.currentTimeMillis()
    val session = ToeCaptureSession(cfg)
    val info = camera.start(owner) { session.add(it) }
    onInfo(info)
    if (!info.torch) { camera.stop(); return null }
    var interrupted = false
    // 1. Wait until the toe covers the lens (≈1 s of contact), showing "cover the camera" meanwhile.
    //    Bound it to the configured capture length: a toe that never covers the lens used to wait a
    //    silent 90 s, which reads as "stuck".
    val waitStart = System.nanoTime()
    while (!session.hasContact()) {
        delay(250)
        if (session.stalled()) { interrupted = true; break }
        onLive(withContext(Dispatchers.Default) { session.tick() })
        if ((System.nanoTime() - waitStart) / 1e9 > cfg.captureSeconds) break
    }
    // 2. Only now settle and lock exposure on the toe, then start the real recording from scratch.
    if (!interrupted && session.hasContact()) {
        camera.settleAndLock()
        session.reset()
    }
    while (!interrupted) {
        delay(250)
        if (session.stalled()) { interrupted = true; break }
        val l = withContext(Dispatchers.Default) { session.tick() }
        onLive(l)
        if (l.done || l.timedOut) break
    }
    camera.stop()
    return withContext(Dispatchers.Default) {
        val all = session.snapshot()
        if (interrupted) return@withContext ToeCapture(PpgSignal.interrupted(all, cfg), null, all, startedAt)
        val seg = session.bestSegment()
        val r = PpgSignal.analyse(seg, cfg)
        // The CNN scores the same channel the rule analysis used.
        val s = runCatching { model?.score(seg, r.channel ?: PpgSignal.chooseChannel(seg, cfg)) }.getOrNull()
        val q = PpgSignal.quality(seg, r, cfg, s?.takeIf { it.windows > 0 }?.goodShare)
        ToeCapture(PpgSignal.finalise(r, q), s, all, startedAt)
    }
}

@ExperimentalCamera2Interop
@Composable
fun ToePulseScreen(c: AppContainer, onDone: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val cfg = remember { PpgConfig() }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var model by remember { mutableStateOf<PpgQualityModel?>(null) }
    val camera = remember { ToeCamera(context) }
    DisposableEffect(Unit) { onDispose { camera.close(); model?.close(); c.speaker.stop() } }
    KeepScreenOn()
    LaunchedEffect(Unit) { model = withContext(Dispatchers.IO) { PpgQualityModel.load(context) } }

    ToePulseContent(c, granted, { askPermission.launch(Manifest.permission.CAMERA) }, onDone) { update ->
        try {
            kotlinx.coroutines.withTimeoutOrNull((2L * cfg.captureSeconds + 15L) * 1000L) {
                captureToe(camera, owner, cfg, model, onLive = update, onInfo = {})
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            android.util.Log.w("ToePulse", "Camera capture failed", error)
            null
        } finally {
            camera.stop()
        }
    }
}

@Composable
internal fun ToePulseContent(
    c: AppContainer,
    granted: Boolean,
    requestPermission: () -> Unit,
    onDone: () -> Unit,
    capture: suspend ((ToeCaptureSession.Live) -> Unit) -> ToeCapture?,
) {
    val cfg = remember { PpgConfig() }
    fun skip() {
        c.draft = c.draft.copy(
            toePulse = ToePulseResult.NOT_DONE, toePulseLeftPi = null, toePulseRightPi = null,
            toePulseCorrelation = null, toeRecordings = emptyList(),
        )
        onDone()
    }
    var phase by remember { mutableStateOf(ToePhase.INTRO) }
    var left by remember { mutableStateOf(true) }
    /** True while one toe is being repeated on its own (the other toe's recording is kept). */
    var single by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf<ToeCaptureSession.Live?>(null) }
    var leftCap by remember { mutableStateOf<ToeCapture?>(null) }
    var rightCap by remember { mutableStateOf<ToeCapture?>(null) }
    var comparison by remember { mutableStateOf<ToeComparison?>(null) }
    var autoStart by remember { mutableIntStateOf(0) }
    val introLeft = stringResource(R.string.toe_intro_left)
    val introRight = stringResource(R.string.toe_intro_right)
    LaunchedEffect(phase, left, granted) {
        if (!granted) return@LaunchedEffect
        if (phase == ToePhase.INTRO) {
            c.speaker.speak(if (left) introLeft else introRight, c.prefs.language)
            if (!left && !single) {
                // Right toe follows automatically after a short countdown.
                for (s in 6 downTo 1) { autoStart = s; delay(1000) }
                autoStart = 0
                phase = ToePhase.CAPTURE
                return@LaunchedEffect
            }
        }
        if (phase == ToePhase.CAPTURE) {
            val cap = capture { live = it }
            if (cap == null) { phase = ToePhase.NO_TORCH; return@LaunchedEffect }
            live = null
            if (left) leftCap = cap else rightCap = cap
            if (left && !single) {
                left = false; phase = ToePhase.INTRO
            } else {
                phase = ToePhase.ANALYSING
            }
        }
    }

    // Changing phase cancels the capture effect. Persist both recordings in a new effect.
    LaunchedEffect(phase) {
        if (phase != ToePhase.ANALYSING) return@LaunchedEffect
        val l = leftCap; val r = rightCap
        val cmp = if (l != null && r != null) PpgSignal.compare(l.reading, r.reading) else null
        val recordings = withContext(Dispatchers.Default) {
            listOfNotNull(
                l?.toRecording(c.draft.patientId, "LEFT", c.deviceModel),
                r?.toRecording(c.draft.patientId, "RIGHT", c.deviceModel),
            )
        }
        comparison = cmp
        c.draft = c.draft.copy(
            toePulse = cmp?.result ?: ToePulseResult.CANNOT_READ,
            toePulseLeftPi = l?.reading?.perfusionIndexPct, toePulseRightPi = r?.reading?.perfusionIndexPct,
            toePulseCorrelation = cmp?.shapeCorrelation, toeRecordings = recordings,
        )
        phase = ToePhase.DONE
    }

    Screen(
        stringResource(R.string.toe_title),
        footer = if (granted && phase == ToePhase.DONE) {
            { BigButton(stringResource(R.string.next), onDone) }
        } else null,
    ) {
        Stepper(Step.BLOOD)
        when {
            !granted -> {
                // No camera permission: the toe pulse cannot be tested. Nothing is guessed.
                Banner(stringResource(R.string.toe_cant_test_camera), BannerKind.WARN)
                BigButton(stringResource(R.string.allow), requestPermission)
                SecondaryButton(stringResource(R.string.toe_skip), { skip() })
            }
            phase == ToePhase.NO_TORCH -> {
                Card {
                    Text(stringResource(R.string.toe_no_torch), style = MaterialTheme.typography.titleMedium, color = Brand.Red)
                }
                BigButton(stringResource(R.string.next), { skip() })
            }
            phase == ToePhase.INTRO -> {
                Surface(shape = CircleShape, color = Brand.TealSoft) {
                    Text(
                        stringResource(if (left) R.string.toe_left else R.string.toe_right),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Brand.DeepTeal,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                PlacementGuide(Placement.TOE)
                Card {
                    Text(if (left) introLeft else introRight, style = MaterialTheme.typography.bodyLarge)
                    if (autoStart > 0) {
                        Banner(stringResource(R.string.toe_auto_start, autoStart), BannerKind.INFO)
                    }
                }
                if (left || single) BigButton(stringResource(R.string.toe_start), { phase = ToePhase.CAPTURE })
                SecondaryButton(stringResource(R.string.toe_skip), { skip() })
            }
            phase == ToePhase.CAPTURE -> {
                Surface(shape = CircleShape, color = Brand.TealSoft) {
                    Text(
                        stringResource(if (left) R.string.toe_left else R.string.toe_right),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Brand.DeepTeal,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                LivePanel(live, cfg)
                SecondaryButton(stringResource(R.string.toe_skip), { skip() })
            }
            phase == ToePhase.ANALYSING -> Card {
                Text(stringResource(R.string.toe_analysing), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            }
            phase == ToePhase.DONE -> {
                val cmp = comparison
                val captured = cmp?.result == ToePulseResult.CAPTURED
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier.size(34.dp).background(if (captured) Brand.TealSoft else Brand.OrangeSoft, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (captured) "✓" else "!", color = if (captured) Brand.Teal else Brand.Ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            stringResource(if (captured) R.string.toe_captured else R.string.toe_insufficient),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (captured) Brand.Teal else Brand.Ink,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Both toes were clean but on different colour channels: not comparable, so not compared.
                    if (!captured && leftCap?.reading?.readable == true && rightCap?.reading?.readable == true) {
                        Text(stringResource(R.string.toe_not_comparable), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                when (cmp?.result) {
                    ToePulseResult.FLAT -> Banner(stringResource(R.string.toe_flat), BannerKind.WARN)
                    ToePulseResult.ONE_SIDED -> Banner(stringResource(R.string.toe_one_sided), BannerKind.WARN)
                    else -> {}
                }
                ToeLine(stringResource(R.string.toe_left), leftCap)
                ToeLine(stringResource(R.string.toe_right), rightCap)
                val ratio = cmp?.asymmetryRatio
                val shape = cmp?.shapeCorrelation
                if (captured && ratio != null && shape != null) {
                    Text(stringResource(R.string.toe_observation, ratio, shape), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
                }
                // Never reassurance: a clean waveform says nothing about whether circulation is normal.
                Banner(stringResource(R.string.toe_disclaimer), BannerKind.INFO)
                Text(stringResource(R.string.toe_seek_care), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecondaryButton(stringResource(R.string.toe_repeat_left), { single = true; left = true; comparison = null; phase = ToePhase.INTRO }, Modifier.weight(1f))
                    SecondaryButton(stringResource(R.string.toe_repeat_right), { single = true; left = false; comparison = null; phase = ToePhase.INTRO }, Modifier.weight(1f))
                }
            }
        }
    }
}

/** One toe on the result card: quality grade, pulse rate (GOOD only), and what was measured. */
@Composable
private fun ToeLine(name: String, cap: ToeCapture?) {
    val r = cap?.reading
    val grade = r?.quality?.grade
    val hr = r?.heartRateBpm
    val text = when {
        r == null -> "$name: " + stringResource(R.string.pad_not_done)
        grade == PpgGrade.GOOD && hr != null -> stringResource(R.string.toe_line_good, name, hr.roundToInt())
        grade == PpgGrade.INCONCLUSIVE -> stringResource(R.string.toe_line_inconclusive, name)
        else -> stringResource(R.string.toe_line_poor, name, stringResource(adviceText(r.problem ?: LiveAdvice.FOOT_TOO_COLD)))
    }
    Card {
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        r?.quality?.let { q ->
            Text(
                stringResource(R.string.toe_quality) + ": ${q.score} / 100" +
                    (r.channel?.let { " · ${it.name}" } ?: "") + " · %.0f fps".format(Locale.US, r.frameRateHz),
                style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal,
            )
        }
    }
}

/** Waveform, quality meter, and either the countdown (good signal) or what to fix. */
@Composable
private fun LivePanel(live: ToeCaptureSession.Live?, cfg: PpgConfig) {
    val advice = live?.advice ?: LiveAdvice.WAITING
    val good = advice == LiveAdvice.GOOD
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (good) Brand.Teal else Brand.Orange,
        shadowElevation = 2.dp,
    ) {
        Text(
            (if (good) "✓ " else "⚠ ") + stringResource(adviceText(advice)) +
                if (good && live != null) "  ·  " + stringResource(R.string.toe_seconds_left, (cfg.goodSecondsNeeded - live.goodSeconds).toInt().coerceAtLeast(0)) else "",
            style = MaterialTheme.typography.titleMedium,
            color = if (good) Color.White else Brand.Ink,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(14.dp),
        )
    }
    Card {
        CaptureTrack(live?.elapsedSeconds ?: 0.0, cfg.captureSeconds)
        val desc = stringResource(R.string.toe_waveform_desc)
        val wave = live?.waveform ?: FloatArray(0)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Brand.Background.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, Brand.CardBorder),
        ) {
            Canvas(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = desc }) {
                // Subtle baseline and quarter gridlines
                drawLine(Brand.CardBorder, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.5f)
                drawLine(Brand.CardBorder.copy(alpha = 0.5f), Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.25f), strokeWidth = 1f)
                drawLine(Brand.CardBorder.copy(alpha = 0.5f), Offset(0f, size.height * 0.75f), Offset(size.width, size.height * 0.75f), strokeWidth = 1f)
                if (wave.size < 2) return@Canvas
                val p = Path()
                wave.forEachIndexed { i, v ->
                    val x = i * size.width / (wave.size - 1)
                    val y = size.height / 2 - v * size.height * 0.40f
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, Brand.DeepTeal, style = Stroke(width = 5f, cap = StrokeCap.Round))
            }
        }
        val sqiVal = (live?.sqi ?: 0.0).toFloat().coerceIn(0f, 1f)
        val meterColor = when {
            good || sqiVal >= 0.7f -> Brand.Teal
            sqiVal >= 0.4f -> Brand.Orange
            else -> Brand.Red
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.toe_quality), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                if (live?.sqiMeasured == true) "%d%%".format((live.sqi * 100).toInt()) else "–",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = meterColor,
            )
        }
        LinearProgressIndicator(
            progress = { sqiVal },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
            color = meterColor,
            trackColor = Brand.Sand,
        )
        if (live != null) Text(
            stringResource(R.string.toe_light_line, live.red.toInt(), live.green.toInt(), (live.clipped * 100).toInt()) +
                " · ${live.channel.name} · %.0f fps".format(Locale.US, live.frameRateHz),
            style = MaterialTheme.typography.bodySmall,
            color = Brand.DeepTeal,
        )
    }
}

/** Developer screen: one toe or finger, every number, CSV export of raw frames and features. */
@ExperimentalCamera2Interop
@Composable
fun PulseLabScreen(c: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val cfg = remember { PpgConfig() }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var running by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf<ToeCaptureSession.Live?>(null) }
    var result by remember { mutableStateOf<ToeCapture?>(null) }
    var patientId by remember { mutableStateOf("") }
    var side by remember { mutableStateOf("LEFT") }
    var refBpm by remember { mutableStateOf("") }
    var savedId by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<ToeCameraInfo?>(null) }
    var model by remember { mutableStateOf<PpgQualityModel?>(null) }
    var cnnMs by remember { mutableStateOf<Long?>(null) }
    val camera = remember { ToeCamera(context) }
    DisposableEffect(Unit) { onDispose { camera.close(); model?.close() } }
    LaunchedEffect(Unit) { model = withContext(Dispatchers.IO) { PpgQualityModel.load(context) } }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        result = captureToe(camera, owner, cfg, model, onLive = { live = it }, onInfo = { info = it })
        // On-phone CNN inference time for one 10 s window.
        model?.let { m -> cnnMs = withContext(Dispatchers.Default) { val w = DoubleArray(300) { kotlin.math.sin(it / 5.0) }; m.probability(w); val t = System.nanoTime(); repeat(10) { m.probability(w) }; (System.nanoTime() - t) / 10_000_000 } }
        running = false
    }
    Screen(stringResource(R.string.pulse_lab), onBack = onBack) {
        Text(stringResource(R.string.pulse_lab_hint), style = MaterialTheme.typography.bodyMedium)
        if (!granted) { BigButton(stringResource(R.string.allow), { askPermission.launch(Manifest.permission.CAMERA) }); return@Screen }
        Text("CNN model: " + if (model != null) "installed" else "not installed", style = MaterialTheme.typography.bodySmall)
        info?.let { Text("torch=${it.torch} fixed30=${it.fixed30} aeLock=${it.aeLockAvailable} awbLock=${it.awbLockAvailable} size=${it.analysisSize}\nfps ranges ${it.fpsRanges}", style = MaterialTheme.typography.bodySmall) }
        if (running) LivePanel(live, cfg) else BigButton(stringResource(R.string.toe_start), { result = null; savedId = null; running = true })
        result?.let { cap ->
            val r = cap.reading
            val s = cap.score
            val frames = cap.frames
            Card {
                val fps = PpgSignal.timing(frames).frameRateHz
                Text(stringResource(if (r.readable) R.string.toe_readable else R.string.toe_unreadable) + (r.problem?.let { " ($it)" } ?: ""), fontWeight = FontWeight.Bold)
                Text(
                    "frames ${frames.size}, %.1f fps\nHR %s bpm · PI %s %% · rise %s s · width %s s\nsharpness %s /s · notch %s · SQI %.2f · beats %d (good %d)\nCNN good windows %s · CNN %s ms/window".format(
                        fps, r.heartRateBpm.f(0), r.perfusionIndexPct.f(2), r.riseTimeS.f(2), r.widthS.f(2), r.sharpness.f(1),
                        r.dicroticNotch?.toString() ?: "–", r.sqi, r.beats, r.goodBeats,
                        s?.let { "${it.goodWindows}/${it.windows}" } ?: "–", cnnMs?.toString() ?: "–",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                r.quality?.let { q ->
                    Text("Quality ${q.grade} · score ${q.score}/100 · channel ${r.channel ?: "–"} · missing frames ${r.droppedFrames}", fontWeight = FontWeight.Bold)
                    for (i in q.indicators) {
                        Text(
                            "${i.name}: ${i.value?.let { "%.3f".format(Locale.US, it) } ?: "n/a"}  [${i.limit}]  ${when (i.ok) { true -> "ok"; false -> "FAIL"; null -> "info" }}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                SecondaryButton(stringResource(R.string.share_csv), {
                    val csv = buildString {
                        appendLine("# PaadRaksha pulse lab; " + Csv.row("readable", r.readable, "problem", r.problem, "hr", r.heartRateBpm, "pi", r.perfusionIndexPct,
                            "rise", r.riseTimeS, "width", r.widthS, "sharpness", r.sharpness, "notch", r.dicroticNotch, "sqi", r.sqi,
                            "cnn_good", s?.goodWindows, "cnn_windows", s?.windows, "camera", info?.toString()))
                        appendLine(Csv.row("t_ns", "red", "green", "clipped_fraction"))
                        for (f in frames) appendLine(Csv.row(f.tNs, "%.3f".format(f.red), "%.3f".format(f.green), "%.4f".format(f.clippedFraction)))
                    }
                    val file = CsvFiles.write(context, "pulse_lab_${System.currentTimeMillis()}.csv", csv)
                    context.startActivity(CsvFiles.shareIntent(context, file))
                })
            }
            // Reference comparison: store this real recording, with an oximeter reading if one was taken.
            Card {
                Text("Save, with a reference reading", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
                Text(
                    "Type the pulse rate a fingertip pulse oximeter showed during this recording. Leave it empty to save the recording without a reference.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(patientId, { v -> patientId = v.filter { it.isLetterOrDigit() }.take(20) }, label = { Text("ID number (no names)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (sd in listOf("LEFT", "RIGHT", "OTHER")) SecondaryButton(if (side == sd) "● $sd" else sd, { side = sd }, Modifier.weight(1f))
                }
                OutlinedTextField(
                    refBpm, { v -> refBpm = v.filter { it.isDigit() }.take(3) }, label = { Text("Oximeter pulse rate (beats per minute)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                val bpm = refBpm.toIntOrNull()?.takeIf { it in 30..220 }
                if (refBpm.isNotEmpty() && bpm == null) Text("Enter a value from 30 to 220.", color = Brand.Red)
                if (bpm != null && r.heartRateBpm == null) {
                    Text("This recording is not GOOD, so it has no pulse rate and cannot form a pair. It is still saved.", style = MaterialTheme.typography.bodySmall)
                }
                BigButton(
                    savedId?.let { "Saved (recording $it)" } ?: "Save recording",
                    {
                        scope.launch {
                            savedId = withContext(Dispatchers.IO) {
                                c.db.reference().insertRecording(
                                    cap.toRecording(patientId.ifBlank { "LAB" }, side, c.deviceModel, bpm?.toDouble(), if (bpm != null) "fingertip pulse oximeter" else null),
                                )
                            }
                        }
                    },
                    enabled = savedId == null && (refBpm.isEmpty() || bpm != null),
                )
            }
        }
    }
}

private fun Double?.f(d: Int): String = this?.let { "%.${d}f".format(it) } ?: "–"
