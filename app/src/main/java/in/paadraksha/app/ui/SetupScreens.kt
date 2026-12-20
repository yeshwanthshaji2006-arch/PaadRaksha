package `in`.paadraksha.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.data.Csv
import `in`.paadraksha.app.data.CsvFiles
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.haptics.DutyPattern
import `in`.paadraksha.app.haptics.HapticMode
import `in`.paadraksha.app.haptics.MeasuredPattern
import `in`.paadraksha.app.rules.Deformity
import `in`.paadraksha.app.sensing.CalibrationRunner
import `in`.paadraksha.app.sensing.DutyCalibrationRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun LanguageScreen(onPick: (AppLanguage) -> Unit) {
    Screen(title = "PaadRaksha") {
        ScreeningIntro()
        Text(stringResource(R.string.choose_language), style = MaterialTheme.typography.titleLarge, color = Brand.DeepTeal)
        LanguageChoice("EN", "English") { onPick(AppLanguage.EN) }
        LanguageChoice("த", "தமிழ்  (Tamil)") { onPick(AppLanguage.TA) }
        LanguageChoice("हि", "हिन्दी  (Hindi)") { onPick(AppLanguage.HI) }
        LanguageChoice("తె", "తెలుగు  (Telugu)") { onPick(AppLanguage.TE) }
        LanguageChoice("ಕ", "ಕನ್ನಡ  (Kannada)") { onPick(AppLanguage.KN) }
        LanguageChoice("മ", "മലയാളം  (Malayalam)") { onPick(AppLanguage.ML) }
        Text(stringResource(R.string.screening_only), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Phone readiness, shared by Home (one line) and Settings (full card). */
private data class Readiness(val canTest: Boolean, val duty: Boolean, val calibrated: Boolean, val ladderCount: Int, val tooFewLevels: Boolean, val loading: Boolean) {
    val ready: Boolean get() = canTest && calibrated && !tooFewLevels
}

@Composable
private fun readiness(container: AppContainer): Readiness {
    val ampData by container.db.calibration().observe().collectAsState(initial = null)
    val ampCalib = ampData.orEmpty()
    val dutyData by container.db.dutyCalibration().observe().collectAsState(initial = null)
    val dutyCalib = dutyData.orEmpty()
    val duty = container.hapticMode == HapticMode.DUTY_CYCLE
    val ladderCount = if (!duty) ampCalib.size else remember(dutyCalib) {
        DutyCalibrationRunner.ladderFrom(dutyCalib.map { MeasuredPattern(DutyPattern(it.onMs, it.offMs), it.energyRise) }, container.config()).count
    }
    val calibrated = if (duty) dutyCalib.isNotEmpty() else ampCalib.isNotEmpty()
    // Duty-cycle mode (no amplitude control) still runs the test; only a phone with no vibrator cannot.
    return Readiness(container.haptics.hasVibrator, duty, calibrated, ladderCount, duty && calibrated && ladderCount < container.config().minUsableLadderLevels, if (duty) dutyData == null else ampData == null)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onNewScreening: () -> Unit,
    onToday: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onDev: () -> Unit,
) {
    val r = readiness(container)
    val all by container.db.screenings().observeAll().collectAsState(initial = emptyList())
    val startOfDay = remember { java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
    val today = all.count { it.createdAtMillis >= startOfDay && !it.isDemo }
    Screen(title = stringResource(R.string.app_name)) {
        ScreeningIntro()
        Text(stringResource(R.string.visit_prep), style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal)
        if (!r.ready) {
            Banner(stringResource(if (!r.canTest || r.tooFewLevels) R.string.cannot_run_test else R.string.home_not_ready), BannerKind.WARN)
            if (r.canTest && !r.tooFewLevels) BigButton(stringResource(R.string.open_settings), onSettings, color = Brand.DeepTeal)
        } else if (r.duty && r.ladderCount < container.config().minFullLadderLevels) {
            Banner(stringResource(R.string.mode_limited, r.ladderCount), BannerKind.WARN)
        }
        val warm by container.warmup.collectAsState()
        if (warm == AppContainer.Warmup.LOADING) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.semantics(mergeDescendants = true) {}) {
                // Static icon, no endless animation: calm, and it lets the UI go idle.
                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_schedule), contentDescription = null, tint = Brand.Teal, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.getting_ready), style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal)
            }
        }
        BigButton(stringResource(R.string.start_screening), onNewScreening, enabled = r.ready, modifier = Modifier.heightIn(min = 60.dp))
        Card {
            Surface(
                onClick = onToday,
                shape = RoundedCornerShape(12.dp),
                color = Brand.Background.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Brand.CardBorder),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.todays_screenings),
                        style = MaterialTheme.typography.titleSmall,
                        color = Brand.DeepTeal,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(shape = CircleShape, color = Brand.TealSoft) {
                        Text(
                            stringResource(R.string.today_count, today),
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.DeepTeal,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            SecondaryButton(stringResource(R.string.history), onHistory)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onSettings, modifier = Modifier.heightIn(min = 56.dp)) {
                GearIcon(color = Brand.DeepTeal)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            }
            // Developer tools are hidden: long-press the version text.
            Text(
                stringResource(R.string.version_label, `in`.paadraksha.app.BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = Brand.DeepTeal.copy(alpha = 0.8f),
                modifier = Modifier.heightIn(min = 48.dp)
                    .combinedClickable(onClick = {}, onLongClick = onDev)
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun StatusLine(ok: Boolean, text: String, warn: Boolean = false) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val (bg, fg, sym) = when {
            ok -> Triple(Brand.TealSoft, Brand.Teal, "✓")
            warn -> Triple(Brand.OrangeSoft, Brand.Amber, "!")
            else -> Triple(Brand.RedSoft, Brand.Red, "✗")
        }
        Box(
            Modifier.padding(top = 2.dp).size(24.dp).background(bg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(sym, color = fg, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (!ok && !warn) Brand.Red else Brand.Ink,
            fontWeight = if (ok || !warn) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit, onLanguage: () -> Unit, onCalibrate: () -> Unit, onInfo: () -> Unit) {
    val r = readiness(container)
    val cfg = container.config()
    val accel = container.recorder.hasAccelerometer
    val gyro = container.recorder.hasGyroscope
    val limited = r.duty && r.ladderCount in 1 until cfg.minFullLadderLevels
    var expanded by remember { mutableStateOf(false) }
    Screen(stringResource(R.string.settings), onBack = onBack) {
        if (LocalContext.current.packageName.endsWith(".screeningqa")) {
            Banner(stringResource(R.string.qa_storage), BannerKind.WARN)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(
                androidx.compose.ui.graphics.Brush.linearGradient(listOf(Brand.DeepTeal, Color(0xFF07675F)))
            ).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(Color.White.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
                    GearIcon(color = Color.White)
                }
                Text(stringResource(R.string.phone_check), style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.weight(1f))
            }
            HorizontalDivider(color = Color.White.copy(alpha = .24f))
            Text(when {
                r.loading -> stringResource(R.string.getting_ready)
                !r.canTest || r.tooFewLevels -> stringResource(R.string.cannot_run_test)
                !r.calibrated -> stringResource(R.string.not_calibrated)
                limited -> stringResource(R.string.mode_limited, r.ladderCount)
                else -> stringResource(R.string.calibrated, r.ladderCount)
            }, color = Color.White, style = MaterialTheme.typography.titleMedium)
            if (!r.loading && r.canTest && !r.calibrated) {
                Text(stringResource(R.string.calibrate_instructions), color = Brand.TealSoft, style = MaterialTheme.typography.bodyMedium)
            }
            if (!r.loading && (!r.canTest || r.tooFewLevels)) {
                Text(stringResource(R.string.cannot_run_test_detail), color = Color.White)
            }
            if (!r.loading && r.canTest) SecondaryButton(stringResource(R.string.calibrate), onCalibrate)
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.device_sensors), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal, modifier = Modifier.weight(1f))
                androidx.compose.material3.IconButton(onClick = { expanded = !expanded }) {
                    val label = stringResource(if (expanded) R.string.details_hide else R.string.details_show)
                    Box(Modifier.size(32.dp).background(Brand.TealSoft, CircleShape).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                        Text(if (expanded) "−" else "+", color = Brand.Teal, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            val present = stringResource(R.string.present)
            val missing = stringResource(R.string.missing)
            StatusLine(accel, stringResource(R.string.check_accel, if (accel) present else missing))
            StatusLine(gyro, stringResource(R.string.check_gyro, if (gyro) present else missing))
            androidx.compose.animation.AnimatedVisibility(expanded) {
                Text(stringResource(when {
                    !r.canTest -> R.string.cannot_run_test
                    r.duty -> R.string.mode_duty
                    else -> R.string.check_vibration_ok
                }), style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal)
            }
        }
        GemmaModelCard(container)
        Card {
            SettingsLink(stringResource(R.string.choose_language), onLanguage)
            HorizontalDivider(color = Brand.Divider)
            SettingsLink(stringResource(R.string.about_screening), onInfo)
        }
    }
}

@Composable
private fun SettingsLink(title: String, action: () -> Unit) {
    Surface(onClick = action, color = Color.White, shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Brand.DeepTeal)
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_arrow_forward), null, tint = Brand.Teal)
        }
    }
}

/**
 * Installs the Gemma model from a file the user picks (e.g. Downloads), for phones where the
 * app's Android/data folder cannot be reached from a computer and USB debugging is not available.
 * The file is copied into the app's own storage; nothing leaves the phone.
 */
@Composable
private fun GemmaModelCard(c: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installedMb by remember { mutableStateOf(c.gemma.modelFile()?.length()?.div(1_000_000)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner, c) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                installedMb = c.gemma.modelFile()?.length()?.div(1_000_000)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        error = null; progress = 0f
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val total = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
                    require(total > 100_000_000L) { "This is not the Gemma model file (too small)." }
                    val dir = java.io.File(context.getExternalFilesDir(null), "models").apply { mkdirs() }
                    val tmp = java.io.File.createTempFile("model-", ".part", dir)
                    try {
                    val dest = java.io.File(dir, `in`.paadraksha.app.explain.GemmaEngine.MODEL_FILE)
                    require(dir.usableSpace > total + 50_000_000L) { "Not enough free space on the phone (need ${total / 1_000_000 + 50} MB)." }
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(1 shl 20); var done = 0L; var n: Int
                            while (input.read(buf).also { n = it } >= 0) {
                                require(n.toLong() <= total - done)
                                out.write(buf, 0, n); done += n
                                val f = (done.toFloat() / total).coerceIn(0f, 1f)
                                withContext(Dispatchers.Main) { progress = f }
                            }
                        }
                    }
                    require(tmp.length() == total) { "Copy incomplete, please try again." }
                    android.system.Os.rename(tmp.absolutePath, dest.absolutePath)
                    dest.length() / 1_000_000
                    } finally { tmp.delete() }
                }
            }
            progress = null
            result.onSuccess { installedMb = it }.onFailure { error = it.message ?: it.toString() }
        }
    }
    Card {
        Text(stringResource(R.string.gemma_model_title), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
        HorizontalDivider(color = Brand.Divider)
        StatusLine(
            ok = installedMb != null, warn = true,
            text = if (installedMb != null) stringResource(R.string.gemma_model_installed, installedMb!!.toInt())
            else stringResource(R.string.gemma_model_missing),
        )
        progress?.let {
            LinearProgressIndicator(
                progress = { it },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = Brand.Teal,
                trackColor = Brand.Sand,
            )
            Text(stringResource(R.string.gemma_model_copying, (it * 100).toInt()), style = MaterialTheme.typography.bodySmall)
        }
        error?.let { Text(it, color = Brand.Red, style = MaterialTheme.typography.bodySmall) }
        if (progress == null) SecondaryButton(stringResource(R.string.gemma_model_import), { pick.launch(arrayOf("*/*")) })
    }
}

@Composable
fun CalibrationScreen(container: AppContainer, onBack: () -> Unit) {
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(1) }
    var failed by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Screen(stringResource(R.string.calibrate), onBack = if (running) null else onBack) {
        Card {
            Text(stringResource(R.string.calibrate_instructions), style = MaterialTheme.typography.bodyLarge)
            if (running) {
                HorizontalDivider(color = Brand.Divider)
                Text(stringResource(R.string.calibrating, done, total), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
                LinearProgressIndicator(
                    progress = { done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                    color = Brand.Teal,
                    trackColor = Brand.Sand,
                )
            }
        }
        if (failed) Banner(stringResource(R.string.calibration_retry), BannerKind.WARN)
        if (finished) Banner(stringResource(R.string.calibration_done), BannerKind.GOOD)
        if (!running) {
            BigButton(stringResource(R.string.start), {
                running = true; finished = false; failed = false; done = 0
                scope.launch {
                    try {
                        kotlinx.coroutines.withContext(Dispatchers.Default) {
                            if (container.hapticMode == HapticMode.AMPLITUDE) {
                                val runner = CalibrationRunner(container.probe, container.recorder, container.db.calibration())
                                runner.run(container.config(), container.levels()) { d, t, _, _ -> done = d; total = t }
                            } else {
                                val runner = DutyCalibrationRunner(container.probe, container.recorder, container.db.dutyCalibration())
                                runner.run(container.config()) { d, t -> done = d; total = t }
                            }
                        }
                        finished = true
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        failed = true
                    } finally {
                        running = false
                    }
                }
            })
        }
    }
}

@Composable
fun PatientScreen(container: AppContainer, onBack: () -> Unit, onNext: () -> Unit) {
    var id by remember { mutableStateOf(container.draft.patientId) }
    var foot by remember { mutableStateOf<String?>(null) }
    Screen(stringResource(R.string.patient), onBack = onBack) {
        Stepper(Step.PATIENT)
        Card {
            OutlinedTextField(
                value = id,
                onValueChange = { v -> id = v.filter { it.isDigit() }.take(12) },
                label = { Text(stringResource(R.string.patient_id)) },
                supportingText = { Text(stringResource(R.string.patient_id_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Brand.Teal,
                    unfocusedBorderColor = Brand.CardBorder,
                    focusedLabelColor = Brand.DeepTeal,
                ),
                textStyle = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.fillMaxWidth(),
            )
            HorizontalDivider(color = Brand.Divider)
            Text(stringResource(R.string.which_foot), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Brand.DeepTeal)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice(stringResource(R.string.left_foot), foot == "LEFT", Modifier.weight(1f)) { foot = "LEFT" }
                Choice(stringResource(R.string.right_foot), foot == "RIGHT", Modifier.weight(1f)) { foot = "RIGHT" }
            }
        }
        BigButton(stringResource(R.string.next), {
            container.draft = `in`.paadraksha.app.Draft(patientId = id, foot = foot!!)
            // Load Gemma in the background during the tests, so the result screen does not wait for it.
            container.gemma.preload(container.appScope)
            onNext()
        }, enabled = id.isNotBlank() && foot != null)
    }
}

fun deformityLabel(d: Deformity): Int = when (d) {
    Deformity.CLAW_HAMMER_TOES -> R.string.def_claw
    Deformity.BUNION -> R.string.def_bunion
    Deformity.CHARCOT -> R.string.def_charcot
    Deformity.PROMINENT_BONES_CALLUS -> R.string.def_callus
    Deformity.LIMITED_TOE_MOVEMENT -> R.string.def_limited
}

@Composable
fun InfoScreen(onBack: () -> Unit) {
    Screen(stringResource(R.string.info_title), onBack = onBack) {
        Banner(stringResource(R.string.screening_only), BannerKind.INFO)
        stringResource(R.string.info_body).split("\n\n").forEach { paragraph ->
            Card { Text(paragraph, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
fun HistoryScreen(container: AppContainer, onBack: () -> Unit, todayOnly: Boolean = false) {
    val all by container.db.screenings().observeAll().collectAsState(initial = emptyList())
    val startOfDay = remember { java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
    val list = if (todayOnly) all.filter { it.createdAtMillis >= startOfDay } else all
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val df = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Screen(stringResource(if (todayOnly) R.string.todays_screenings else R.string.history), onBack = onBack) {
        if (list.isEmpty()) {
            Card {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                        VibrationRings(Modifier.size(88.dp), color = Brand.Teal.copy(alpha = 0.6f))
                        FootprintIcon(Modifier.size(36.dp), color = Brand.DeepTeal.copy(alpha = 0.7f))
                    }
                    Text(
                        stringResource(if (todayOnly) R.string.no_screenings_today else R.string.history_empty),
                        style = MaterialTheme.typography.titleMedium,
                        color = Brand.DeepTeal,
                        textAlign = TextAlign.Center,
                    )
                    if (!todayOnly) Text(stringResource(R.string.empty_history_hint),
                        style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal,
                        textAlign = TextAlign.Center)
                }
            }
        }
        if (list.isNotEmpty()) {
            BigButton(stringResource(R.string.share_csv), {
                scope.launch {
                    val f = withContext(Dispatchers.IO) {
                        CsvFiles.write(context, "paadraksha_history.csv", Csv.screenings(list))
                    }
                    context.startActivity(CsvFiles.shareIntent(context, f))
                }
            })
        }
        for (s in list) {
            Card {
                val isHigh = s.category == "REFER"
                val isWarn = s.category != "NORMAL" && !isHigh
                val badgeBg = when {
                    isHigh -> Brand.RedSoft
                    isWarn -> Brand.OrangeSoft
                    else -> Brand.TealSoft
                }
                val badgeFg = when {
                    isHigh -> Brand.Red
                    isWarn -> Brand.Amber
                    else -> Brand.Teal
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("ID ${s.patientId}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Surface(shape = CircleShape, color = badgeBg) {
                        Text(
                            when (s.category) {
                                "NORMAL" -> stringResource(R.string.disp_routine)
                                "MONITOR" -> stringResource(R.string.disp_monitor)
                                "REFER" -> stringResource(R.string.disp_refer)
                                "REPEAT" -> stringResource(R.string.disp_repeat)
                                else -> s.category
                            },
                            color = badgeFg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
                HorizontalDivider(color = Brand.Divider)
                Text("${df.format(Date(s.createdAtMillis))} · ${stringResource(if (s.foot == "RIGHT") R.string.right_foot else R.string.left_foot)}${if (s.isDemo) " · DEMO" else ""}", style = MaterialTheme.typography.bodySmall)
                if (s.nextCheckIso.isNotBlank() && s.category != "REPEAT") Text(stringResource(R.string.next_check, s.nextCheckIso), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
            }
        }
    }
}

/** Effective config: defaults, switches from the developer menu, and nerve cut-offs applied from reference data (if any). */
fun AppContainer.config(demo: Boolean = false) =
    (if (demo) `in`.paadraksha.app.config.TestConfig.Demo else `in`.paadraksha.app.config.TestConfig.Default)
        .copy(footContactCheckEnabled = prefs.footContactCheck)
        .let { cfg -> prefs.nerveCutoffs?.let { cfg.copy(normalMaxLevel = it.normalMax, referAboveLevel = it.referAbove) } ?: cfg }

@Composable
fun LaunchOnce(block: suspend () -> Unit) = LaunchedEffect(Unit) { block() }
