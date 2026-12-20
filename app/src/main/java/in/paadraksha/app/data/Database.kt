package `in`.paadraksha.app.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** One point of the per-phone calibration curve (phone flat on a table). */
@Entity(tableName = "calibration")
data class CalibrationPoint(
    @PrimaryKey val amplitude: Int,
    /** Median energy rise across sweeps (relative units, m/s² RMS after 20 Hz high-pass). */
    val energyRise: Double,
    val sampleRateHz: Double,
    val createdAtMillis: Long,
)

/** One measured pulse-train pattern (duty-cycle mode calibration, phone flat on a table). */
@Entity(tableName = "duty_calibration", primaryKeys = ["onMs", "offMs"])
data class DutyCalibrationPoint(
    val onMs: Int,
    val offMs: Int,
    /** Median energy rise across sweeps (same relative units as amplitude calibration). */
    val energyRise: Double,
    val sampleRateHz: Double,
    val createdAtMillis: Long,
)

/**
 * One screening. Privacy: patients are stored by an ID number only — there is no name column,
 * no phone number, no location. Nothing leaves the phone except a CSV the worker chooses to share.
 */
@Entity(tableName = "screening")
data class Screening(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: String,
    val foot: String,
    val createdAtMillis: Long,
    val pastUlcer: Boolean,
    val pastAmputation: Boolean,
    val numbness: Boolean,
    val burning: Boolean,
    val outcome: String,
    val thresholdLevel: Double?,
    val thresholdAmplitude: Double?,
    val ci95Low: Double?,
    val ci95High: Double?,
    val acceptedTrials: Int,
    val blankTrials: Int,
    val falseAlarms: Int,
    val repeats: Int,
    /** null = photo check not done. */
    val woundFlag: Boolean?,
    val woundScore: Double?,
    val category: String,
    val reasons: String,
    val nextCheckIso: String,
    val isDemo: Boolean,
    // ---- v2 ----
    /** AMPLITUDE or DUTY_CYCLE. */
    val hapticMode: String = "AMPLITUDE",
    val ladderLevels: Int = 40,
    val ladderLimited: Boolean = false,
    /** Nerve sub-result (old Normal / Monitor / Refer logic). */
    val nerveCategory: String = "",
    /** IWGDF risk level 0–3, or -1 when it could not be decided. */
    val riskLevel: Int = -1,
    val lops: Boolean? = null,
    val pad: Boolean? = null,
    val deformity: Boolean = false,
    /** Deformity checklist items ticked, `|`-separated. */
    val deformities: String = "",
    val kidneyFailure: Boolean = false,
    /** YES / NO / NOT_SURE / null. */
    val pulsesFelt: String? = null,
    /** Toe pulse: WARNING / NO_WARNING / CANNOT_READ / NOT_DONE. */
    val toePulseResult: String = "NOT_DONE",
    val toePulseLeftPi: Double? = null,
    val toePulseRightPi: Double? = null,
    val toePulseCorrelation: Double? = null,
    val activeWound: Boolean = false,
    val actions: String = "",
    // ---- v3 ----
    /** Phone model the screening ran on. Thresholds from different phones are never pooled. */
    val deviceModel: String? = null,
    /** Vibration motor capabilities at the time of the test. */
    val vibratorInfo: String? = null,
    /** null = full screening; NERVE_ONLY = reference-comparison run of the nerve test alone. */
    val sessionKind: String? = null,
)

/**
 * One toe-pulse recording with its raw signal, stored on the phone only.
 * [series] holds every camera frame as "t_ms,red,green,saturated_share" lines (real frames, never generated).
 * [referenceBpm] is a fingertip pulse-oximeter reading typed by the worker during the recording, if any.
 */
@Entity(tableName = "ppg_recording")
data class PpgRecording(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Screening this recording belongs to; null for a Pulse lab / reference recording. */
    val screeningId: Long? = null,
    val patientId: String,
    /** LEFT / RIGHT / OTHER. */
    val side: String,
    val createdAtMillis: Long,
    /** GOOD / POOR / INCONCLUSIVE. */
    val status: String,
    val problem: String? = null,
    /** RED / GREEN: the channel the analysis used. */
    val channel: String? = null,
    /** Measured from the frame timestamps. */
    val frameRateHz: Double,
    val droppedFrames: Int,
    val durationS: Double,
    /** Only present for a GOOD recording. */
    val heartRateBpm: Double? = null,
    val perfusionIndexPct: Double? = null,
    val sqi: Double,
    val qualityScore: Int,
    /** Every quality indicator with its value and limit. */
    val indicators: String,
    val series: String,
    val deviceModel: String,
    val referenceBpm: Double? = null,
    val referenceDevice: String? = null,
)

/** A reference exam result entered by the worker for one screening's nerve test (same foot). */
@Entity(tableName = "nerve_reference")
data class NerveReference(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val screeningId: Long,
    val createdAtMillis: Long,
    /** 10 g monofilament: sites tested and sites where it was felt. null = not done. */
    val monofilamentSitesTested: Int? = null,
    val monofilamentSitesFelt: Int? = null,
    /** 128 Hz tuning fork felt at the big toe. null = not done. */
    val tuningForkFelt: Boolean? = null,
    /** Reading from a clinic vibration meter, in that device's units. null = not available. */
    val vibrationMeterValue: Double? = null,
    /** Loss of protective sensation according to the reference exam. */
    val referenceLops: Boolean,
)

/** A stored pulse-rate pair: this app against a fingertip oximeter. */
data class PulsePairRow(
    val id: Long, val patientId: String, val side: String, val createdAtMillis: Long,
    val heartRateBpm: Double, val referenceBpm: Double, val referenceDevice: String?, val deviceModel: String,
    val channel: String?, val frameRateHz: Double, val qualityScore: Int,
)

/** Every trial of a screening, for audit and for setting the provisional cut-offs later. */
@Entity(tableName = "trial")
data class TrialRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val screeningId: Long,
    val position: Int,
    val attempt: Int,
    val level: Int?,
    /** What was played at this level, e.g. "amp 120" or "duty 8/12 ms"; null for blanks. */
    val stimulus: String?,
    val response: String,
    val verdict: String,
    val feedback: String,
    val energyRise: Double,
    val gyroRms: Double,
    val accelLowP2p: Double,
    val sampleRateHz: Double,
    val reactionMs: Long?,
)

@Dao
interface CalibrationDao {
    @Query("SELECT * FROM calibration ORDER BY amplitude")
    suspend fun all(): List<CalibrationPoint>

    @Query("SELECT * FROM calibration ORDER BY amplitude")
    fun observe(): Flow<List<CalibrationPoint>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAll(points: List<CalibrationPoint>)

    @Query("DELETE FROM calibration")
    suspend fun clear()

    @androidx.room.Transaction
    suspend fun replaceAll(points: List<CalibrationPoint>) {
        require(points.isNotEmpty() && points.all { it.energyRise.isFinite() && it.sampleRateHz.isFinite() })
        clear()
        putAll(points)
    }
}

@Dao
interface DutyCalibrationDao {
    @Query("SELECT * FROM duty_calibration")
    suspend fun all(): List<DutyCalibrationPoint>

    @Query("SELECT * FROM duty_calibration")
    fun observe(): Flow<List<DutyCalibrationPoint>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAll(points: List<DutyCalibrationPoint>)

    @Query("DELETE FROM duty_calibration")
    suspend fun clear()

    @androidx.room.Transaction
    suspend fun replaceAll(points: List<DutyCalibrationPoint>) {
        require(points.isNotEmpty() && points.all { it.energyRise.isFinite() && it.sampleRateHz.isFinite() })
        clear()
        putAll(points)
    }
}

@Dao
interface ScreeningDao {
    @Insert
    suspend fun insert(s: Screening): Long

    @Insert
    suspend fun insertTrials(t: List<TrialRow>)

    @Query("SELECT * FROM screening ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<Screening>>

    @Query("SELECT * FROM screening ORDER BY createdAtMillis DESC")
    suspend fun all(): List<Screening>

    @Query("SELECT * FROM screening WHERE id = :id")
    suspend fun byId(id: Long): Screening?

    @Query("SELECT * FROM trial WHERE screeningId = :id ORDER BY id")
    suspend fun trials(id: Long): List<TrialRow>
}

@Dao
interface ReferenceDao {
    @Insert
    suspend fun insertRecording(r: PpgRecording): Long

    @Insert
    suspend fun insertRecordings(r: List<PpgRecording>)

    @Query("SELECT COUNT(*) FROM ppg_recording")
    suspend fun recordingCount(): Int

    @Query("SELECT COUNT(*) FROM ppg_recording WHERE referenceBpm IS NOT NULL")
    suspend fun referenceRecordingCount(): Int

    /** Only GOOD recordings carry a pulse rate, so only those can form a pair. */
    @Query(
        "SELECT id, patientId, side, createdAtMillis, heartRateBpm, referenceBpm, referenceDevice, deviceModel, channel, frameRateHz, qualityScore " +
            "FROM ppg_recording WHERE referenceBpm IS NOT NULL AND heartRateBpm IS NOT NULL ORDER BY createdAtMillis",
    )
    suspend fun pulsePairs(): List<PulsePairRow>

    @Query("SELECT * FROM ppg_recording WHERE screeningId = :screeningId ORDER BY id")
    suspend fun recordingsOf(screeningId: Long): List<PpgRecording>

    @Insert
    suspend fun insertNerveReference(r: NerveReference): Long

    @Query("SELECT * FROM nerve_reference ORDER BY createdAtMillis")
    suspend fun nerveReferences(): List<NerveReference>
}

@Database(
    entities = [
        CalibrationPoint::class, DutyCalibrationPoint::class, Screening::class, TrialRow::class,
        PpgRecording::class, NerveReference::class,
    ],
    version = 3,
    // v2 → v3 adds two tables and three nullable screening columns; saved screenings are kept.
    autoMigrations = [AutoMigration(from = 2, to = 3)],
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun calibration(): CalibrationDao
    abstract fun dutyCalibration(): DutyCalibrationDao
    abstract fun screenings(): ScreeningDao
    abstract fun reference(): ReferenceDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "paadraksha.db")
                .addMigrations(LegacyMigration)
                .build()
    }
}
