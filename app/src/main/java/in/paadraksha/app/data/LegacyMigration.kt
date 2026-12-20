package `in`.paadraksha.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Frozen schema 2 SQL from the exported Room snapshots. Keep legacy trial links and IDs. */
internal object LegacyMigration : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE `screening_v2` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `patientId` TEXT NOT NULL, `foot` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `pastUlcer` INTEGER NOT NULL, `pastAmputation` INTEGER NOT NULL, `numbness` INTEGER NOT NULL, `burning` INTEGER NOT NULL, `outcome` TEXT NOT NULL, `thresholdLevel` REAL, `thresholdAmplitude` REAL, `ci95Low` REAL, `ci95High` REAL, `acceptedTrials` INTEGER NOT NULL, `blankTrials` INTEGER NOT NULL, `falseAlarms` INTEGER NOT NULL, `repeats` INTEGER NOT NULL, `woundFlag` INTEGER, `woundScore` REAL, `category` TEXT NOT NULL, `reasons` TEXT NOT NULL, `nextCheckIso` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `hapticMode` TEXT NOT NULL, `ladderLevels` INTEGER NOT NULL, `ladderLimited` INTEGER NOT NULL, `nerveCategory` TEXT NOT NULL, `riskLevel` INTEGER NOT NULL, `lops` INTEGER, `pad` INTEGER, `deformity` INTEGER NOT NULL, `deformities` TEXT NOT NULL, `kidneyFailure` INTEGER NOT NULL, `pulsesFelt` TEXT, `toePulseResult` TEXT NOT NULL, `toePulseLeftPi` REAL, `toePulseRightPi` REAL, `toePulseCorrelation` REAL, `activeWound` INTEGER NOT NULL, `actions` TEXT NOT NULL)")
        db.execSQL("INSERT INTO screening_v2 SELECT id, patientId, foot, createdAtMillis, pastUlcer, pastAmputation, numbness, burning, outcome, thresholdLevel, thresholdAmplitude, ci95Low, ci95High, acceptedTrials, blankTrials, falseAlarms, repeats, woundFlag, woundScore, category, reasons, nextCheckIso, isDemo, 'UNKNOWN', 0, 1, 'UNKNOWN', -1, NULL, NULL, 0, '', 0, NULL, 'NOT_DONE', NULL, NULL, NULL, 0, '' FROM screening")
        db.execSQL("DROP TABLE screening")
        db.execSQL("ALTER TABLE screening_v2 RENAME TO screening")
        db.execSQL("CREATE TABLE `trial_v2` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `screeningId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `attempt` INTEGER NOT NULL, `level` INTEGER, `stimulus` TEXT, `response` TEXT NOT NULL, `verdict` TEXT NOT NULL, `feedback` TEXT NOT NULL, `energyRise` REAL NOT NULL, `gyroRms` REAL NOT NULL, `accelLowP2p` REAL NOT NULL, `sampleRateHz` REAL NOT NULL, `reactionMs` INTEGER)")
        db.execSQL("INSERT INTO trial_v2 SELECT id, screeningId, position, attempt, level, amplitude, response, verdict, feedback, energyRise, gyroRms, accelLowP2p, sampleRateHz, reactionMs FROM trial")
        db.execSQL("DROP TABLE trial")
        db.execSQL("ALTER TABLE trial_v2 RENAME TO trial")
        db.execSQL("CREATE TABLE `duty_calibration` (`onMs` INTEGER NOT NULL, `offMs` INTEGER NOT NULL, `energyRise` REAL NOT NULL, `sampleRateHz` REAL NOT NULL, `createdAtMillis` INTEGER NOT NULL, PRIMARY KEY(`onMs`, `offMs`))")
    }
}
