package `in`.paadraksha.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.NerveCutoffs
import `in`.paadraksha.app.data.Csv
import `in`.paadraksha.app.data.CsvFiles
import `in`.paadraksha.app.data.NerveReference
import `in`.paadraksha.app.data.PulsePairRow
import `in`.paadraksha.app.data.Screening
import `in`.paadraksha.app.validation.Agreement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A nerve result with the reference exam entered for it. */
data class NervePair(val screening: Screening, val reference: NerveReference)

/** Everything the Reference comparison screen shows, computed only from stored pairs. */
data class ReferenceData(
    val recordingCount: Int,
    val pulsePairs: List<PulsePairRow>,
    val pulse: Agreement.PulseRate,
    /** Nerve results that have no reference exam yet, newest first. */
    val waiting: List<Screening>,
    val nervePairs: List<NervePair>,
    val nerve: Agreement.Classification,
    val referAbove: Double,
    val repeatPairs: List<Pair<Double, Double>>,
    val repeat: Agreement.Repeatability,
    val proposal: Agreement.Cutoffs?,
)

object ReferenceReport {
    const val NOT_ENOUGH = "not enough data"

    fun num(v: Double?, digits: Int = 1, unit: String = ""): String =
        v?.let { String.format(Locale.US, "%.${digits}f", it) + unit } ?: NOT_ENOUGH

    /** Builds the report from the stored rows. Demo runs and unfinished nerve tests are never used. */
    fun build(
        screenings: List<Screening>, references: List<NerveReference>, pulsePairs: List<PulsePairRow>,
        recordingCount: Int, referAbove: Double,
    ): ReferenceData {
        val usable = screenings.filter { !it.isDemo && it.outcome == "OK" && it.thresholdLevel != null }
        // If a reference was entered twice for one screening, the latest entry is used.
        val refs = references.sortedBy { it.createdAtMillis }.associateBy { it.screeningId }
        val pairs = usable.mapNotNull { s -> refs[s.id]?.let { NervePair(s, it) } }
        val repeats = Agreement.repeatPairs(usable.map { Agreement.NerveRun(it.patientId, it.foot, it.createdAtMillis, it.thresholdLevel!!) })
        return ReferenceData(
            recordingCount = recordingCount,
            pulsePairs = pulsePairs,
            pulse = Agreement.pulseRate(pulsePairs.map { it.heartRateBpm to it.referenceBpm }),
            waiting = usable.filter { it.id !in refs }.sortedByDescending { it.createdAtMillis },
            nervePairs = pairs,
            nerve = Agreement.classification(pairs.map { (it.screening.thresholdLevel!! > referAbove) to it.reference.referenceLops }),
            referAbove = referAbove,
            repeatPairs = repeats,
            repeat = Agreement.repeatability(repeats),
            proposal = Agreement.proposeCutoffs(pairs.map { it.screening.thresholdLevel!! to it.reference.referenceLops }),
        )
    }

    /** (statistic, value, sample size) rows: the same numbers the screen shows. */
    fun rows(d: ReferenceData): List<Triple<String, String, Int>> = listOf(
        Triple("pulse_rate_mean_absolute_error_bpm", num(d.pulse.mae), d.pulse.n),
        Triple("pulse_rate_bias_bpm_app_minus_reference", num(d.pulse.bias), d.pulse.n),
        Triple("pulse_rate_rmse_bpm", num(d.pulse.rmse), d.pulse.n),
        Triple("pulse_rate_limit_of_agreement_low_bpm", num(d.pulse.loaLow), d.pulse.n),
        Triple("pulse_rate_limit_of_agreement_high_bpm", num(d.pulse.loaHigh), d.pulse.n),
        Triple("nerve_agreement_with_reference", num(d.nerve.agreement?.times(100), 0, " %"), d.nerve.n),
        Triple("nerve_sensitivity", num(d.nerve.sensitivity?.times(100), 0, " %"), d.nerve.referencePositives),
        Triple("nerve_specificity", num(d.nerve.specificity?.times(100), 0, " %"), d.nerve.referenceNegatives),
        Triple("nerve_repeat_mean_absolute_difference_levels", num(d.repeat.meanAbsDiff), d.repeat.n),
        Triple("nerve_repeat_sd_of_difference_levels", num(d.repeat.sdDiff), d.repeat.n),
        Triple("nerve_repeat_largest_difference_levels", num(d.repeat.maxAbsDiff), d.repeat.n),
        Triple("proposed_normal_max_level", num(d.proposal?.normalMax), d.nerve.n),
        Triple("proposed_refer_above_level", num(d.proposal?.referAbove), d.nerve.n),
    )

    fun csv(d: ReferenceData, deviceModel: String, nowMillis: Long): String = buildString {
        appendLine("# PaadRaksha reference comparison. Stored pairs only; not a clinical validation.")
        appendLine("# " + Csv.row("device_model", deviceModel, "exported_at_ms", nowMillis, "refer_above_level_in_use", d.referAbove))
        appendLine("# pulse_pairs")
        appendLine(Csv.row("recording_id", "patient_id", "side", "created_at_ms", "app_bpm", "reference_bpm", "reference_device", "device_model", "channel", "frame_rate_hz", "quality_score"))
        for (p in d.pulsePairs) appendLine(Csv.row(p.id, p.patientId, p.side, p.createdAtMillis, num(p.heartRateBpm), num(p.referenceBpm), p.referenceDevice, p.deviceModel, p.channel, num(p.frameRateHz), p.qualityScore))
        appendLine("# nerve_pairs")
        appendLine(Csv.row("screening_id", "patient_id", "foot", "created_at_ms", "threshold_level", "app_lops", "reference_lops", "monofilament_sites_tested", "monofilament_sites_felt", "tuning_fork_felt", "vibration_meter_value", "haptic_mode", "ladder_levels", "device_model", "vibrator"))
        for (p in d.nervePairs) {
            val s = p.screening; val r = p.reference
            appendLine(Csv.row(s.id, s.patientId, s.foot, s.createdAtMillis, num(s.thresholdLevel, 2), s.thresholdLevel!! > d.referAbove, r.referenceLops, r.monofilamentSitesTested, r.monofilamentSitesFelt, r.tuningForkFelt, r.vibrationMeterValue, s.hapticMode, s.ladderLevels, s.deviceModel, s.vibratorInfo))
        }
        appendLine("# repeat_pairs")
        appendLine(Csv.row("first_run_level", "second_run_level"))
        for ((a, b) in d.repeatPairs) appendLine(Csv.row(num(a, 2), num(b, 2)))
        appendLine("# report")
        appendLine(Csv.row("statistic", "value", "n"))
        for ((name, value, n) in rows(d)) appendLine(Csv.row(name, value, n))
    }
}

/**
 * Developer screen: compares this phone's readings with reference devices, offline, by ID number only.
 * Pulse rate against a fingertip oximeter; nerve result against a monofilament, tuning fork or
 * vibration meter; repeat runs of the nerve test; cut-offs proposed from the stored pairs.
 */
@Composable
fun ReferenceScreen(c: AppContainer, onBack: () -> Unit, onNerveOnly: (id: String, foot: String) -> Unit, onPulseLab: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<ReferenceData?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var cutoffs by remember { mutableStateOf(c.prefs.nerveCutoffs) }

    var runId by remember { mutableStateOf("") }
    var runFoot by remember { mutableStateOf("LEFT") }

    var selected by remember { mutableStateOf<Screening?>(null) }
    var monoFelt by remember { mutableStateOf<Int?>(null) }
    var forkFelt by remember { mutableStateOf<Boolean?>(null) }
    var meter by remember { mutableStateOf("") }

    LaunchedEffect(reload, cutoffs) {
        data = withContext(Dispatchers.IO) {
            ReferenceReport.build(
                c.db.screenings().all(), c.db.reference().nerveReferences(), c.db.reference().pulsePairs(),
                c.db.reference().recordingCount(), c.config().referAboveLevel,
            )
        }
    }
    val df = remember { SimpleDateFormat("d MMM HH:mm", Locale.US) }
    fun n(v: Double?, digits: Int = 1, unit: String = "") = ReferenceReport.num(v, digits, unit)

    Screen("Reference comparison", onBack = onBack) {
        Banner(
            "Compares this phone with reference devices. Every number comes from pairs stored on this phone. " +
                "A small sample is not a validation, so each figure shows its sample size.",
            BannerKind.INFO,
        )
        Text("Phone: ${c.deviceModel} · ${c.hapticMode.name} · ${c.vibratorInfo}", style = MaterialTheme.typography.bodySmall)
        val d = data
        if (d == null) { Text("Loading…"); return@Screen }

        // ---- 1. Pulse rate ----
        Card {
            Text("1 · Pulse rate against a fingertip oximeter", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            Text("Stored recordings: ${d.recordingCount} · pairs with a GOOD recording and an oximeter reading: ${d.pulse.n}")
            Text("Mean absolute error: ${n(d.pulse.mae, 1, " bpm")}")
            Text("Bias (app − oximeter): ${n(d.pulse.bias, 1, " bpm")}")
            Text("RMSE: ${n(d.pulse.rmse, 1, " bpm")}")
            Text("95 % limits of agreement: " + if (d.pulse.loaLow != null && d.pulse.loaHigh != null) "${n(d.pulse.loaLow)} to ${n(d.pulse.loaHigh)} bpm" else ReferenceReport.NOT_ENOUGH)
            Text("Needs ${Agreement.MIN_PAIRS} pairs for the errors and ${Agreement.MIN_PAIRS_LOA} for the limits.", style = MaterialTheme.typography.bodySmall)
            SecondaryButton("Record a toe and enter the oximeter reading", onPulseLab)
        }

        // ---- 2. Nerve test ----
        Card {
            Text("2 · Nerve test against a reference exam", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            Text("Pairs: ${d.nerve.n} (reference loss of sensation: ${d.nerve.referencePositives}, none: ${d.nerve.referenceNegatives}) · refer cut-off in use: level ${n(d.referAbove, 1)}")
            Text("Agreement: ${n(d.nerve.agreement?.times(100), 0, " %")}")
            Text("Sensitivity: ${n(d.nerve.sensitivity?.times(100), 0, " %")} · Specificity: ${n(d.nerve.specificity?.times(100), 0, " %")}")
            Text(
                "Needs ${Agreement.MIN_PAIRS} pairs for agreement and ${Agreement.MIN_PER_CLASS} cases of a class for its figure. " +
                    "If the cut-off was set from these same pairs, the figures are optimistic.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Card {
            Text("Run the nerve test only", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            Text("Saves a nerve result without the other checks. Run it twice on the same ID and foot to measure repeatability.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(runId, { v -> runId = v.filter { it.isLetterOrDigit() }.take(20) }, label = { Text("ID number (no names)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (f in listOf("LEFT", "RIGHT")) SecondaryButton(if (runFoot == f) "● $f" else f, { runFoot = f }, Modifier.weight(1f))
            }
            BigButton("Run nerve test only", { onNerveOnly(runId, runFoot) }, enabled = runId.isNotBlank() && c.haptics.hasVibrator)
        }
        Card {
            Text("Enter a reference exam for a nerve result", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            val sel = selected
            if (sel == null) {
                if (d.waiting.isEmpty()) Text("No nerve result is waiting for a reference exam.")
                for (s in d.waiting.take(8)) {
                    SecondaryButton(
                        "ID ${s.patientId} · ${s.foot} · level ${n(s.thresholdLevel, 1)} · ${df.format(Date(s.createdAtMillis))}",
                        { selected = s; monoFelt = null; forkFelt = null; meter = "" },
                    )
                }
            } else {
                Text("ID ${sel.patientId} · ${sel.foot} foot · level ${n(sel.thresholdLevel, 1)}", fontWeight = FontWeight.Bold)
                Text("10 g monofilament, 3 sites on the same foot: at how many was it felt?")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecondaryButton(if (monoFelt == null) "● Not done" else "Not done", { monoFelt = null }, Modifier.weight(1.6f))
                    for (k in 0..3) SecondaryButton(if (monoFelt == k) "● $k" else "$k", { monoFelt = k }, Modifier.weight(1f))
                }
                Text("128 Hz tuning fork at the big toe")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecondaryButton(if (forkFelt == null) "● Not done" else "Not done", { forkFelt = null }, Modifier.weight(1f))
                    SecondaryButton(if (forkFelt == true) "● Felt" else "Felt", { forkFelt = true }, Modifier.weight(1f))
                    SecondaryButton(if (forkFelt == false) "● Not felt" else "Not felt", { forkFelt = false }, Modifier.weight(1f))
                }
                OutlinedTextField(
                    meter, { v -> meter = v.filter { it.isDigit() || it == '.' }.take(6) }, label = { Text("Vibration meter reading (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                val lops = Agreement.referenceLops(if (monoFelt != null) 3 else null, monoFelt, forkFelt)
                Text(
                    when (lops) {
                        null -> "Enter the monofilament or the tuning fork result."
                        true -> "Reference result: loss of protective sensation."
                        false -> "Reference result: sensation present."
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                BigButton("Save reference exam", {
                    val ref = NerveReference(
                        screeningId = sel.id, createdAtMillis = System.currentTimeMillis(),
                        monofilamentSitesTested = if (monoFelt != null) 3 else null, monofilamentSitesFelt = monoFelt,
                        tuningForkFelt = forkFelt, vibrationMeterValue = meter.toDoubleOrNull(), referenceLops = lops == true,
                    )
                    scope.launch { withContext(Dispatchers.IO) { c.db.reference().insertNerveReference(ref) }; selected = null; reload++ }
                }, enabled = lops != null)
                SecondaryButton("Cancel", { selected = null })
            }
        }

        // ---- 3. Repeatability ----
        Card {
            Text("3 · Repeatability of the nerve test", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            Text("Repeat pairs (same ID, same foot, same day): ${d.repeat.n}")
            Text("Mean absolute difference: ${n(d.repeat.meanAbsDiff, 1, " levels")}")
            Text("SD of the difference: ${n(d.repeat.sdDiff, 1, " levels")} · largest: ${n(d.repeat.maxAbsDiff, 1, " levels")}")
        }

        // ---- 4. Cut-offs ----
        Card {
            Text("4 · Nerve cut-offs", style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            val cur = cutoffs
            Text(
                if (cur == null) "In use: provisional defaults. The result screen labels the nerve result as provisional."
                else "In use: normal up to ${n(cur.normalMax)}, refer above ${n(cur.referAbove)}, set from ${cur.pairs} pairs on this phone.",
            )
            val p = d.proposal
            if (p == null) {
                Text("Proposal: ${ReferenceReport.NOT_ENOUGH}. Needs ${Agreement.MIN_PER_CLASS_CUTOFF} reference-positive and ${Agreement.MIN_PER_CLASS_CUTOFF} reference-negative pairs (now ${d.nerve.referencePositives} and ${d.nerve.referenceNegatives}).")
            } else {
                Text("Proposal: normal up to ${n(p.normalMax)}, refer above ${n(p.referAbove)}", fontWeight = FontWeight.Bold)
                Text("On the ${p.positives + p.negatives} pairs it was chosen from: sensitivity ${n(p.sensitivity * 100, 0, " %")}, specificity ${n(p.specificity * 100, 0, " %")}. These are optimistic; check them on new pairs.", style = MaterialTheme.typography.bodySmall)
                BigButton("Apply proposed cut-offs on this phone", {
                    val v = NerveCutoffs(p.normalMax, p.referAbove, p.positives + p.negatives)
                    c.prefs.nerveCutoffs = v; cutoffs = v
                })
            }
            if (cur != null) SecondaryButton("Go back to the provisional defaults", { c.prefs.nerveCutoffs = null; cutoffs = null })
        }

        SecondaryButton("Share comparison data and report (CSV)", {
            val file = CsvFiles.write(context, "reference_${System.currentTimeMillis()}.csv", ReferenceReport.csv(d, c.deviceModel, System.currentTimeMillis()))
            context.startActivity(CsvFiles.shareIntent(context, file))
        })
    }
}
