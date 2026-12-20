package `in`.paadraksha.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Minimal RFC 4180 CSV writer (pure, unit-tested). */
object Csv {
    fun escape(v: Any?): String {
        val s = v?.toString() ?: ""
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    fun row(vararg values: Any?): String = values.joinToString(",") { escape(it) }

    fun screenings(list: List<Screening>): String = buildString {
        appendLine(row("id", "patient_id", "foot", "created_at_ms", "past_ulcer", "past_amputation", "numbness", "burning",
            "outcome", "threshold_level", "threshold_amplitude", "ci95_low", "ci95_high", "accepted_trials", "blank_trials",
            "false_alarms", "repeats", "wound_flag", "wound_score", "category", "reasons", "next_check", "demo",
            "risk_level", "pulses_felt", "toe_pulse_exploratory", "haptic_mode", "ladder_levels", "device_model", "vibrator", "session_kind"))
        for (s in list) {
            appendLine(row(s.id, s.patientId, s.foot, s.createdAtMillis, s.pastUlcer, s.pastAmputation, s.numbness, s.burning,
                s.outcome, s.thresholdLevel, s.thresholdAmplitude, s.ci95Low, s.ci95High, s.acceptedTrials, s.blankTrials,
                s.falseAlarms, s.repeats, s.woundFlag, s.woundScore, s.category, s.reasons, s.nextCheckIso, s.isDemo,
                s.riskLevel, s.pulsesFelt, s.toePulseResult, s.hapticMode, s.ladderLevels, s.deviceModel, s.vibratorInfo, s.sessionKind))
        }
    }
}

/** Writes CSVs into the app's private outgoing cache and shares them through a FileProvider. */
object CsvFiles {
    fun write(context: Context, name: String, content: String): File {
        require(name.endsWith(".csv") && File(name).name == name)
        val dir = File(context.cacheDir, "outgoing").apply { mkdirs() }
        prune(dir, System.currentTimeMillis())
        val file = File.createTempFile(name.removeSuffix(".csv") + "-", ".csv", dir)
        try {
            file.writeText(content)
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    internal fun prune(dir: File, now: Long) {
        dir.listFiles()?.filter { it.isFile && it.extension == "csv" && now - it.lastModified() > 86_400_000L }
            ?.forEach { it.delete() }
    }

    fun shareIntent(context: Context, file: File): Intent {
        val outgoing = File(context.cacheDir, "outgoing").canonicalFile
        val copy = if (file.canonicalFile.parentFile == outgoing) file else {
            require(file.canonicalFile.parentFile == File(context.filesDir,"exports").canonicalFile)
            write(context, file.name, file.readText())
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", copy)
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            file.name,
        )
    }
}
