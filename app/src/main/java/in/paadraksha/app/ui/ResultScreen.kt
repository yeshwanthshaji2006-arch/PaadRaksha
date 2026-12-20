package `in`.paadraksha.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.data.Screening
import `in`.paadraksha.app.explain.AppLanguage
import `in`.paadraksha.app.explain.OutputValidator
import `in`.paadraksha.app.explain.RiskExplainInput
import `in`.paadraksha.app.explain.RiskText
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import `in`.paadraksha.app.explain.Listener
import `in`.paadraksha.app.psychophysics.TestOutcome
import `in`.paadraksha.app.rules.Category
import `in`.paadraksha.app.rules.RuleDecision
import `in`.paadraksha.app.rules.RuleEngine
import `in`.paadraksha.app.rules.Reason
import `in`.paadraksha.app.rules.RuleInput
import `in`.paadraksha.app.rules.Action
import `in`.paadraksha.app.rules.Answer
import `in`.paadraksha.app.rules.Disposition
import `in`.paadraksha.app.rules.Finding
import `in`.paadraksha.app.rules.RiskDecision
import `in`.paadraksha.app.rules.RiskEngine
import `in`.paadraksha.app.rules.RiskInput
import `in`.paadraksha.app.rules.ToePulseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.room.withTransaction
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class ResultViewModel(private val c: AppContainer) : ViewModel() {
    val lang: AppLanguage = c.prefs.language
    val config = c.config(demo = c.draft.demo)
    val draft = c.draft.let {
        // Preserve a prior positive. Never present an uncertain negative as clear.
        if (it.woundFlag == false && (it.photoConflict || it.photoEdgeSensitive))
            it.copy(woundFlag = null) else it
    }
    /** Normal / Monitor / Refer and actions: fixed rules, see RiskEngine. */
    val risk: RiskDecision = RiskEngine.decide(
        RiskInput(
            nerveOutcome = draft.result?.outcome,
            thresholdLevel = draft.result?.thresholdLevel,
            acceptedNerveTrials = draft.result?.acceptedTrials ?: 0,
            isRepeatAttempt = draft.attempts >= 2,
            // The camera toe pulse can only raise the result to Monitor (weak, one-sided or missing), never lower it.
            pulsesFelt = draft.pulsesFelt, deformities = draft.deformities,
            toePulse = draft.toePulse, photoDone = draft.woundFlag != null,
            pastUlcer = draft.pastUlcer, pastAmputation = draft.pastAmputation, kidneyFailure = draft.kidneyFailure,
            photoFlag = draft.woundFlag == true, symptomsUncertain = draft.symptomsUncertain,
            numbness = draft.numbness, burning = draft.burning,
        ),
        config, LocalDate.now(),
    )
    /** Overall Normal/Monitor/Refer/Repeat (old table incl. history and photo), used for the explanation text. */
    val decision: RuleDecision = RuleEngine.decide(
        RuleInput(
            outcome = draft.result?.outcome,
            thresholdLevel = draft.result?.thresholdLevel,
            acceptedNerveTrials = draft.result?.acceptedTrials ?: 0,
            isRepeatAttempt = draft.attempts >= 2,
            woundFlag = draft.woundFlag,
            pastUlcer = draft.pastUlcer, pastAmputation = draft.pastAmputation,
            numbness = draft.numbness, burning = draft.burning,
        ),
        config, LocalDate.now(),
    )
    val dateText: String = risk.nextCheck.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(lang.tag)))
    val explainInput = RiskExplainInput.of(risk, draft.woundFlag, draft.ladderLimited, dateText, lang, draft.toePulse)
    /** Fixed text, shown immediately. Never replaced by Gemma. */
    val fallback: String = RiskText.summary(explainInput)
    val safetyLines: List<String> = risk.actions.map { RiskText.safetyLine(it, lang) }
    /** Nerve cut-offs applied from reference pairs on this phone; null = provisional defaults in use. */
    val cutoffs = c.prefs.nerveCutoffs

    enum class GemmaState { ABSENT, WORKING, SHOWN, REJECTED }
    /** Gemma's "More explanation" underneath; only text that passed OutputValidator is ever put here. */
    val more = MutableStateFlow("")
    val gemmaState = MutableStateFlow(if (!lang.supportsGemma || c.gemma.modelFile() == null) GemmaState.ABSENT else GemmaState.WORKING)
    private var genJob: Job? = null
    enum class Write { IDLE, SAVING, SAVED, FAILED }
    val write = MutableStateFlow(Write.IDLE)

    fun explainWithGemma() {
        if (!lang.supportsGemma || c.gemma.modelFile() == null || risk.disposition == Disposition.REPEAT) { gemmaState.value = GemmaState.ABSENT; return }
        genJob = viewModelScope.launch {
            var last = ""
            var rejected = false
            withTimeoutOrNull(GEMMA_TIMEOUT_MS) {
                runCatching {
                    c.gemma.explainRisk(explainInput).collect { partial ->
                        val t = OutputValidator.firstSentences(partial, 3)
                        // Each partial is checked; a bad word or script stops generation and hides the text.
                        if (!OutputValidator.validate(t, lang, risk.status).ok && t.isNotBlank()) { rejected = true; throw CancellationException("rejected") }
                        last = t; more.value = t
                    }
                }
            }
            val final = OutputValidator.validate(last, lang, risk.status)
            if (rejected || !final.ok) { more.value = ""; gemmaState.value = GemmaState.REJECTED; Log.w("PaadRaksha", "Gemma text rejected: ${final.problems}") }
            else gemmaState.value = GemmaState.SHOWN
        }
    }

    fun ask(q: String, onAnswer: (String) -> Unit) {
        if (q.isBlank()) return
        if (!lang.supportsGemma || c.gemma.modelFile() == null) { onAnswer(fallback); return }
        viewModelScope.launch {
            var last = ""
            withTimeoutOrNull(GEMMA_TIMEOUT_MS) { runCatching { c.gemma.ask(q, lang).collect { last = it } } }
            onAnswer(if (OutputValidator.validate(last, lang, null).ok) OutputValidator.firstSentences(last, 3) else fallback)
        }
    }

    fun speak(photoNotice: String?): Boolean = c.speaker.speak(
        (listOf(fallback) + safetyLines + listOfNotNull(photoNotice, more.value.takeIf { gemmaState.value == GemmaState.SHOWN })).joinToString(" "), lang,
    )

    fun save() {
        if (write.value == Write.SAVING || write.value == Write.SAVED) return
        write.value = Write.SAVING
        val r = draft.result
        val valid = r?.takeIf { risk.lops != Finding.UNKNOWN }
        val levels = c.levels(config)
        // The raw toe recordings are saved with this screening once; a repeated nerve test does not save them again.
        val recordings = draft.toeRecordings
        c.appScope.launch(Dispatchers.Main) {
            try {
                c.db.withTransaction {
                    val id = c.db.screenings().insert(
                        Screening(
                            patientId = draft.patientId, foot = draft.foot, createdAtMillis = System.currentTimeMillis(),
                            pastUlcer = draft.pastUlcer, pastAmputation = draft.pastAmputation, numbness = draft.numbness, burning = draft.burning,
                            outcome = r?.outcome?.name ?: "NOT_RUN",
                            thresholdLevel = valid?.thresholdLevel, thresholdAmplitude = if (draft.hapticMode == "AMPLITUDE") valid?.thresholdLevel?.let { levels.amplitudeAt(it) } else null,
                            ci95Low = valid?.ci95Low, ci95High = valid?.ci95High,
                            acceptedTrials = r?.acceptedTrials ?: 0, blankTrials = r?.blankTrials ?: 0, falseAlarms = r?.falseAlarms ?: 0,
                            repeats = r?.repeats ?: 0, woundFlag = draft.woundFlag, woundScore = draft.woundScore?.toDouble(),
                            category = risk.status?.name ?: "REPEAT", reasons = (decision.reasons.map { it.name } + listOfNotNull("SYMPTOMS_UNCERTAIN".takeIf { draft.symptomsUncertain })).joinToString("|"),
                            nextCheckIso = risk.nextCheck.toString(), isDemo = draft.demo,
                            hapticMode = draft.hapticMode, ladderLevels = draft.ladderLevels, ladderLimited = draft.ladderLimited,
                            nerveCategory = risk.nerve.category.name,
                            riskLevel = if (risk.disposition == Disposition.REPEAT) -1 else risk.level,
                            lops = risk.lops.asBool(), pad = risk.pad.asBool(),
                            deformity = risk.deformity, deformities = draft.deformities.joinToString("|") { it.name },
                            kidneyFailure = draft.kidneyFailure, pulsesFelt = draft.pulsesFelt?.name,
                            toePulseResult = draft.toePulse.name, toePulseLeftPi = draft.toePulseLeftPi,
                            toePulseRightPi = draft.toePulseRightPi, toePulseCorrelation = draft.toePulseCorrelation,
                            activeWound = false, actions = risk.actions.joinToString("|") { it.name },
                            deviceModel = c.deviceModel, vibratorInfo = c.vibratorInfo,
                            sessionKind = if (draft.nerveOnly) "NERVE_ONLY" else null,
                        ),
                    )
                    c.db.screenings().insertTrials(draft.trials.map { it.copy(screeningId = id) })
                    if (recordings.isNotEmpty()) c.db.reference().insertRecordings(recordings.map { it.copy(screeningId = id) })
                }
                if (c.draft === draft) c.draft = draft.copy(toeRecordings = emptyList())
                write.value = Write.SAVED
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                write.value = Write.FAILED
            }
        }
    }

    override fun onCleared() {
        c.speaker.stop()
        // Free Gemma's memory when the result screen is left.
        c.appScope.launch { c.gemma.unload() }
    }

    companion object { const val GEMMA_TIMEOUT_MS = 120_000L }
}

private fun Finding.asBool(): Boolean? = when (this) { Finding.PRESENT -> true; Finding.ABSENT -> false; Finding.UNKNOWN -> null }

fun dispositionLabel(d: Disposition): Int = when (d) {
    Disposition.ROUTINE -> R.string.disp_routine
    Disposition.MONITOR -> R.string.disp_monitor
    Disposition.REFER -> R.string.disp_refer
    Disposition.REFER_NOW -> R.string.disp_refer_now
    Disposition.REPEAT -> R.string.disp_repeat
}

fun dispositionColor(d: Disposition): Color = when (d) {
    Disposition.ROUTINE -> Brand.Teal
    Disposition.MONITOR -> Brand.Amber
    Disposition.REFER, Disposition.REFER_NOW -> Brand.Red
    Disposition.REPEAT -> Brand.DeepTeal
}

/** Colour, soft colour and icon for each result. Text and icon always go with the colour. */
private data class StatusLook(val color: Color, val soft: Color, val icon: Int, val word: Int, val sub: Int)

private fun lookOf(risk: RiskDecision): StatusLook = when (risk.disposition) {
    Disposition.ROUTINE -> StatusLook(Brand.Teal, Brand.TealSoft, R.drawable.ic_check_circle, R.string.disp_routine, R.string.status_normal_sub)
    Disposition.MONITOR -> StatusLook(Brand.Amber, Brand.AmberSoft, R.drawable.ic_visibility, R.string.disp_monitor, R.string.status_monitor_sub)
    Disposition.REFER -> StatusLook(Brand.Red, Brand.RedSoft, R.drawable.ic_error, R.string.disp_refer, R.string.status_refer_sub)
    Disposition.REFER_NOW -> StatusLook(Brand.Red, Brand.RedSoft, R.drawable.ic_error, R.string.disp_refer_now, R.string.status_refer_now_sub)
    Disposition.REPEAT -> StatusLook(Brand.DeepTeal, Brand.Sand, R.drawable.ic_refresh, R.string.disp_repeat, R.string.status_repeat_sub)
}

/** The hero: one large card with the result word, its icon, what it means and the next check. */
@Composable
fun StatusHero(risk: RiskDecision, dateText: String, limited: Boolean) {
    val look = lookOf(risk)
    val word = stringResource(look.word)
    val sub = stringResource(if (Action.WOUND_REFER_NOW in risk.actions && risk.disposition != Disposition.REFER_NOW) R.string.skin_today else look.sub)
    val next = if (risk.disposition != Disposition.REPEAT) stringResource(R.string.next_check, dateText) else null
    val fg = look.color
    Surface(
        shape = MaterialTheme.shapes.large,
        color = look.soft,
        border = BorderStroke(1.dp, look.color.copy(alpha = 0.36f)),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = listOfNotNull(word, sub, next).joinToString(". ")
        },
    ) {
        Column(Modifier.padding(Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Icon(painterResource(look.icon), contentDescription = null, tint = fg, modifier = Modifier.size(32.dp))
                Text(word, style = MaterialTheme.typography.headlineMedium, color = fg, modifier = Modifier.weight(1f))
            }
            Text(sub, style = MaterialTheme.typography.titleMedium, color = Brand.Ink)
            if (next != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Icon(painterResource(R.drawable.ic_schedule), contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                    Text(next, style = MaterialTheme.typography.titleSmall, color = Brand.DeepTeal)
                }
            }
            if (limited) LimitedBadge(onDark = false)
        }
    }
    if (risk.incomplete && risk.disposition != Disposition.REPEAT) Banner(stringResource(R.string.result_incomplete), BannerKind.WARN)
}

/** "Limited mode" chip: the phone's motor has too few strength steps, so the nerve result is coarse. */
@Composable
fun LimitedBadge(onDark: Boolean = false) {
    Surface(shape = CircleShape, color = if (onDark) Color.White.copy(alpha = 0.18f) else Brand.OrangeSoft) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = if (onDark) Color.White else Brand.Amber, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.badge_limited), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = if (onDark) Color.White else Brand.Amber)
        }
    }
}

/** Three one-line reasons (nerves, blood flow, skin) and "What to do". Text and icons, never colour alone. */
@Composable
fun RiskSummary(risk: RiskDecision, draft: `in`.paadraksha.app.Draft, photoText: String, safetyLines: List<String>) {
    Card {
        val nerveText = when {
            risk.lops == Finding.PRESENT -> R.string.cat_refer
            Reason.THRESHOLD_BELOW_RANGE in risk.nerve.reasons -> R.string.nerve_below_range
            risk.nerve.category == Category.REPEAT -> R.string.cat_repeat
            risk.lops == Finding.UNKNOWN -> R.string.threshold_unavailable
            risk.nerve.category == Category.MONITOR -> R.string.cat_monitor
            else -> R.string.cat_normal
        }
        val nerveSummary = if (nerveText == R.string.nerve_below_range) {
            val lowest = draft.trials.filter {
                it.position >= 0 && it.level == 0 && it.verdict == "OK" && it.feedback == "ACCEPTED" &&
                    (it.response == "FELT" || it.response == "NOT_FELT")
            }
            if (lowest.isEmpty()) stringResource(nerveText)
            else stringResource(R.string.nerve_lowest_report, lowest.count { it.response == "FELT" }, lowest.size)
        } else stringResource(nerveText)
        ResultRow(stringResource(R.string.row_nerves), nerveSummary, warn = risk.lops != Finding.ABSENT || risk.nerve.category != Category.NORMAL)
        HorizontalDivider(color = Brand.Divider)
        // Blood flow: the worker's pulse check, then the camera toe pulse on a second line.
        val blood = when (draft.pulsesFelt) {
            Answer.NO -> R.string.pad_not_felt
            Answer.YES -> R.string.pad_felt
            Answer.NOT_SURE -> R.string.pad_not_sure
            null -> R.string.pad_not_done
        }
        val toe = when (draft.toePulse) {
            ToePulseResult.CAPTURED, ToePulseResult.NO_WARNING -> R.string.toe_captured
            ToePulseResult.WARNING -> R.string.toe_row_unreadable
            ToePulseResult.ONE_SIDED -> R.string.toe_row_one_sided
            ToePulseResult.FLAT -> R.string.toe_row_flat
            ToePulseResult.CANNOT_READ -> R.string.toe_row_unreadable
            ToePulseResult.NOT_DONE -> R.string.pad_not_done
        }
        val toeOk = draft.toePulse == ToePulseResult.CAPTURED
        ResultRow(
            stringResource(R.string.row_blood), stringResource(blood),
            warn = risk.pad != Finding.ABSENT || !toeOk,
            second = stringResource(R.string.row_toe) + ": " + stringResource(toe),
        )
        if (!draft.nerveOnly && !draft.demo) {
            HorizontalDivider(color = Brand.Divider)
            ResultRow(stringResource(R.string.row_skin), photoText,
                warn = draft.woundFlag != false || draft.photoEdgeSensitive || draft.photoConflict,
                second = photoReviewNotice(draft))
        }
    }
    Card {
        Text(stringResource(R.string.what_to_do), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal, modifier = Modifier.semantics { heading() })
        risk.actions.zip(safetyLines).forEachIndexed { i, (a, line) ->
            if (i == 0 && a != Action.DAILY_FOOT_CHECK) {
                // The one action to take now: the orange accent, or red for a wound.
                val urgent = a == Action.WOUND_REFER_NOW
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (urgent) Brand.RedSoft else Brand.OrangeSoft,
                    border = BorderStroke(1.5.dp, if (urgent) Brand.Red else Brand.Orange),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Top) {
                        Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = null, tint = if (urgent) Brand.Red else Brand.Ink, modifier = Modifier.size(24.dp))
                        Text(line, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = if (urgent) Brand.Red else Brand.Ink, modifier = Modifier.weight(1f))
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 11.dp).size(7.dp).background(Brand.Teal, CircleShape))
                    Text(line, style = MaterialTheme.typography.bodyLarge, color = Brand.Ink, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun photoReviewNotice(draft: `in`.paadraksha.app.Draft): String? =
    listOfNotNull(
        if (draft.photoConflict) stringResource(R.string.photo_conflict) else null,
        if (draft.photoEdgeSensitive) stringResource(R.string.photo_edge_review) else null,
    ).joinToString(" ").ifBlank { null }

@Composable
private fun ResultRow(label: String, value: String, warn: Boolean?, second: String? = null) {
    // warn = null: information only, neither a warning nor a reassurance.
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(when (warn) { true -> R.drawable.ic_warning; false -> R.drawable.ic_check_circle; null -> R.drawable.ic_info }),
            contentDescription = null,
            tint = when (warn) { true -> Brand.Amber; false -> Brand.Teal; null -> Brand.DeepTeal },
            modifier = Modifier.size(28.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal, fontWeight = FontWeight.SemiBold)
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (second != null) Text(second, style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
        }
    }
}

@Composable
fun ResultScreen(c: AppContainer, onRepeat: () -> Unit, onFinish: () -> Unit) {
    val vm: ResultViewModel = viewModel { ResultViewModel(c) }
    val more by vm.more.collectAsState()
    val gemmaState by vm.gemmaState.collectAsState()
    var voiceMissing by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val listener = remember { Listener(context) }
    DisposableEffect(Unit) { onDispose { listener.stop() } }
    val write by vm.write.collectAsState()
    val repeat = vm.risk.disposition == Disposition.REPEAT

    val photoText = when (vm.draft.woundFlag) {
        true -> stringResource(R.string.photo_flagged)
        false -> stringResource(R.string.photo_clear)
        null -> if (vm.draft.photoInstalled) stringResource(R.string.photo_not_done) else stringResource(R.string.photo_not_installed)
    }
    val photoNotice = photoReviewNotice(vm.draft)
    LaunchedEffect(Unit) { vm.explainWithGemma(); if (!repeat) vm.save() }

    Screen(stringResource(R.string.result_title)) {
        when {
            vm.draft.demo -> Banner(stringResource(R.string.demo_mode_banner), BannerKind.WARN)
            // Developer reference run: say plainly that only the nerve test was done.
            vm.draft.nerveOnly -> Banner("Nerve test only (reference comparison). The other checks were not done.", BannerKind.WARN)
            else -> Stepper(Step.RESULT)
        }
        Text(
            "ID ${vm.draft.patientId} · ${stringResource(if (vm.draft.foot == "RIGHT") R.string.right_foot else R.string.left_foot)}",
            style = MaterialTheme.typography.titleSmall, color = Brand.DeepTeal,
        )
        StatusHero(vm.risk, vm.dateText, vm.draft.ladderLimited)
        if (vm.draft.symptomsUncertain) Banner(stringResource(R.string.uncertain_sensation),BannerKind.WARN)
        if (vm.risk.lops == Finding.UNKNOWN) {
            val r = vm.draft.result
            val explanation = when {
                Reason.THRESHOLD_BELOW_RANGE in vm.risk.nerve.reasons -> R.string.nerve_below_explanation
                r?.outcome == TestOutcome.UNRELIABLE -> R.string.unreliable
                else -> R.string.threshold_unavailable
            }
            Banner(stringResource(explanation), BannerKind.WARN)
            if (r != null) {
                Text(stringResource(R.string.nerve_counts, r.acceptedTrials, r.repeats),
                    style = MaterialTheme.typography.bodyMedium)
                val cause = vm.draft.trials.mapNotNull {
                    when {
                        it.verdict == "MOVED" -> R.string.nerve_motion
                        it.verdict == "NO_FOOT_CONTACT" -> R.string.nerve_contact
                        it.verdict == "SENSOR_PROBLEM" -> R.string.nerve_sensor
                        it.response == "TOO_FAST" -> R.string.nerve_fast
                        it.verdict == "NOT_DELIVERED" -> R.string.nerve_delivery
                        else -> null
                    }
                }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                if (cause != null && r.outcome == TestOutcome.CANNOT_TEST) Text(stringResource(cause))
            }
        }
        RiskSummary(vm.risk, vm.draft, photoText, vm.safetyLines)
        if (repeat) {
            val saving = write == ResultViewModel.Write.SAVING
            LaunchedEffect(write) {
                if (write == ResultViewModel.Write.SAVED) onFinish()
            }
            BigButton(stringResource(R.string.repeat_nerve), onRepeat, enabled = !saving,
                color = Brand.Orange, leadingIcon = { Icon(painterResource(R.drawable.ic_refresh), null) })
            if (write == ResultViewModel.Write.FAILED) Banner(stringResource(R.string.save_failed_local), BannerKind.WARN)
            if (!saving) {
                SecondaryButton(stringResource(R.string.save_incomplete), { vm.save() })
                SecondaryButton(stringResource(R.string.cancel), onFinish)
            }
            Text(stringResource(R.string.screening_only), style = MaterialTheme.typography.bodyMedium)
            return@Screen
        }
        BigButton(
            stringResource(R.string.result_play),
            { voiceMissing = !vm.speak(photoNotice) },
            color = Brand.DeepTeal,
            leadingIcon = { Icon(painterResource(R.drawable.ic_volume_up), contentDescription = null, modifier = Modifier.size(26.dp)) },
        )
        if (voiceMissing) Banner(stringResource(R.string.voice_not_available), BannerKind.WARN)
        if (write == ResultViewModel.Write.FAILED) Banner(stringResource(R.string.save_failed_local), BannerKind.WARN)
        BigButton(stringResource(if (write == ResultViewModel.Write.FAILED) R.string.retry else R.string.save_and_finish),
            { if (write == ResultViewModel.Write.SAVED) onFinish() else vm.save() },
            enabled = write == ResultViewModel.Write.SAVED || write == ResultViewModel.Write.FAILED, color = Brand.Teal)
        if (!vm.draft.demo && !vm.draft.nerveOnly) {
            ReportButton(
                stringResource(lookOf(vm.risk).word),
                listOf(
                    stringResource(if (vm.draft.foot == "RIGHT") R.string.right_foot else R.string.left_foot),
                    stringResource(R.string.next_check, vm.dateText),
                    vm.fallback, photoText,
                ) + listOfNotNull(photoNotice) + vm.safetyLines + stringResource(R.string.screening_only),
            )
        }
        SecondaryButton(stringResource(if (details) R.string.details_hide else R.string.details_show), { details = !details })
        AnimatedVisibility(details, enter = expandVertically(calm()) + fadeIn(calm()), exit = shrinkVertically(calm()) + fadeOut(calm())) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                Card {
                    val r = vm.draft.result
                    if (r != null && vm.risk.lops != Finding.UNKNOWN) {
                        Text(stringResource(R.string.felt_level, r.thresholdLevel), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
                        LevelBar(r.thresholdLevel, vm.config.normalMaxLevel, vm.config.referAboveLevel)
                        Text(stringResource(R.string.normal_range, vm.config.normalMaxLevel, vm.config.referAboveLevel), style = MaterialTheme.typography.bodySmall)
                        // Until cut-offs have been set from reference exams on this phone, the nerve result is provisional.
                        val cut = vm.cutoffs
                        if (cut == null) Banner(stringResource(R.string.cutoffs_provisional), BannerKind.WARN)
                        else Banner(stringResource(R.string.cutoffs_from_data, cut.pairs), BannerKind.INFO)
                    } else {
                        Text(
                            when {
                                Reason.THRESHOLD_BELOW_RANGE in vm.risk.nerve.reasons -> stringResource(R.string.nerve_below_explanation)
                                r?.outcome == TestOutcome.UNRELIABLE -> stringResource(R.string.unreliable)
                                else -> stringResource(R.string.threshold_unavailable)
                            },
                            style = MaterialTheme.typography.titleMedium, color = Brand.Red,
                        )
                    }
                    if (vm.draft.ladderLimited) Banner(stringResource(R.string.limited_note), BannerKind.WARN)
                    Text(stringResource(R.string.toe_disclaimer), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
                }
                Card {
                    Text(stringResource(R.string.explanation), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
                    Text(vm.fallback, style = MaterialTheme.typography.bodyLarge)
                    if (gemmaState == ResultViewModel.GemmaState.WORKING) {
                        Text(stringResource(R.string.more_explanation_working), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
                    }
                    if (more.isNotBlank()) {
                        HorizontalDivider(color = Brand.Divider)
                        Text(stringResource(R.string.more_explanation), style = MaterialTheme.typography.titleSmall, color = Brand.DeepTeal)
                        Text(more, style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.explained_by_gemma), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
                    }
                }
                Card {
                    Text(stringResource(R.string.ask_question), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
                    OutlinedTextField(
                        question,
                        { question = it.take(300) },
                        shape = MaterialTheme.shapes.small,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Brand.Teal, unfocusedBorderColor = Brand.CardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryButton(stringResource(R.string.ask), { vm.ask(question) { answer = it } }, Modifier.weight(1f), enabled = question.isNotBlank())
                        if (listener.onDeviceAvailable()) {
                            SecondaryButton(
                                stringResource(R.string.speak_question),
                                { listener.listen(vm.lang, onText = { question = it; vm.ask(it) { a -> answer = a } }, onError = { }) },
                                Modifier.weight(1f),
                                leadingIcon = { MicIcon(color = Brand.DeepTeal) },
                            )
                        }
                    }
                    answer?.let {
                        HorizontalDivider(color = Brand.Divider)
                        Text(it, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                // Repeat only the nerve test; the toe pulse, photo and answers are kept.
                if (!vm.draft.demo && write == ResultViewModel.Write.SAVED) SecondaryButton(stringResource(R.string.repeat_nerve), onRepeat)
            }
        }
        Text(stringResource(R.string.screening_only), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
    }
}

/** Felt-buzz level against the normal / monitor / refer bands, with threshold ticks and circular pin. */
@Composable
private fun LevelBar(level: Double, normalMax: Double, referAbove: Double) {
    val desc = "Level %.1f of 40".format(level)
    Canvas(Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = desc }) {
        val w = size.width; val h = size.height
        fun x(l: Double) = (l / 39.0).coerceIn(0.0, 1.0).toFloat() * w
        val r = CornerRadius(10f, 10f)
        val top = h * 0.30f; val barH = h * 0.40f
        drawRoundRect(Brand.Teal, Offset(0f, top), Size(x(normalMax), barH), r)
        drawRect(Brand.Orange, Offset(x(normalMax), top), Size(x(referAbove) - x(normalMax), barH))
        drawRoundRect(Brand.Red, Offset(x(referAbove), top), Size(w - x(referAbove), barH), r)
        // Subtle white dividers at cut-offs
        drawLine(Color.White, Offset(x(normalMax), top), Offset(x(normalMax), top + barH), strokeWidth = 3f)
        drawLine(Color.White, Offset(x(referAbove), top), Offset(x(referAbove), top + barH), strokeWidth = 3f)
        val px = x(level).coerceIn(10f, w - 10f)
        drawLine(Brand.Ink, Offset(px, h * 0.14f), Offset(px, h * 0.86f), strokeWidth = 6f)
        drawCircle(Brand.Ink, radius = 9f, center = Offset(px, h * 0.5f))
        drawCircle(Color.White, radius = 4f, center = Offset(px, h * 0.5f))
    }
}
