package `in`.paadraksha.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.room.Room
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LegacyMigrationTest {
    @Test fun oldRecordsSurviveBothUpgrades() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "legacy-test.db"
        context.deleteDatabase(name)
        context.openOrCreateDatabase(name,0,null).use { db ->
            db.execSQL("CREATE TABLE `calibration` (`amplitude` INTEGER NOT NULL, `energyRise` REAL NOT NULL, `sampleRateHz` REAL NOT NULL, `createdAtMillis` INTEGER NOT NULL, PRIMARY KEY(`amplitude`))")
            db.execSQL("CREATE TABLE `screening` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `patientId` TEXT NOT NULL, `foot` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `pastUlcer` INTEGER NOT NULL, `pastAmputation` INTEGER NOT NULL, `numbness` INTEGER NOT NULL, `burning` INTEGER NOT NULL, `outcome` TEXT NOT NULL, `thresholdLevel` REAL, `thresholdAmplitude` REAL, `ci95Low` REAL, `ci95High` REAL, `acceptedTrials` INTEGER NOT NULL, `blankTrials` INTEGER NOT NULL, `falseAlarms` INTEGER NOT NULL, `repeats` INTEGER NOT NULL, `woundFlag` INTEGER, `woundScore` REAL, `category` TEXT NOT NULL, `reasons` TEXT NOT NULL, `nextCheckIso` TEXT NOT NULL, `isDemo` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE `trial` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `screeningId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `attempt` INTEGER NOT NULL, `level` INTEGER, `amplitude` INTEGER, `response` TEXT NOT NULL, `verdict` TEXT NOT NULL, `feedback` TEXT NOT NULL, `energyRise` REAL NOT NULL, `gyroRms` REAL NOT NULL, `accelLowP2p` REAL NOT NULL, `sampleRateHz` REAL NOT NULL, `reactionMs` INTEGER)")
            db.execSQL("INSERT INTO calibration VALUES (7, 7, 7, 7)")
            db.execSQL("INSERT INTO screening VALUES (7, 'test', 'test', 7, 7, 7, 7, 7, 'test', 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 'test', 'test', 'test', 7)")
            db.execSQL("INSERT INTO trial VALUES (7, 7, 7, 7, 7, 7, 'test', 'test', 'test', 7, 7, 7, 7, 7)")
            db.version = 1
        }
        val upgraded = Room.databaseBuilder(context,AppDatabase::class.java,name)
            .addMigrations(LegacyMigration).allowMainThreadQueries().build()
        try {
            val db = upgraded.openHelper.writableDatabase
            db.query("SELECT patientId,stimulus,riskLevel FROM screening JOIN trial ON screening.id=trial.screeningId").use {
                check(it.moveToFirst() && it.getString(0)=="test" && it.getInt(1)==7 && it.getInt(2)==-1)
            }
            db.query("SELECT amplitude FROM calibration").use { check(it.moveToFirst() && it.getInt(0)==7) }
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }
}
