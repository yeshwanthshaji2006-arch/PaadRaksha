package `in`.paadraksha.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import `in`.paadraksha.app.data.*
import `in`.paadraksha.app.vision.WoundClassifier
import `in`.paadraksha.app.ppg.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReliabilityTest {
    @Test fun preservesFootExtremitiesAndRunsBundledModel() {
        val image = Bitmap.createBitmap(120, 360, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.GREEN)
        for (x in 0 until 120) for (y in 0 until 32) {
            image.setPixel(x, y, Color.RED)
            image.setPixel(x, 359-y, Color.BLUE)
        }
        val scaled = WoundClassifier.modelInput(image)
        assertEquals(Color.RED, scaled.getPixel(112, 5))
        assertEquals(Color.BLUE, scaled.getPixel(112, 215))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val model = checkNotNull(WoundClassifier.load(context))
        try {
            assertTrue(model.classify(image).score in 0f..1f)
            val samples = List(12) {
                val start = System.nanoTime()
                val result = model.classify(image)
                assertNotNull(result.edgeSensitive)
                (System.nanoTime() - start) / 1000000.0
            }
            android.util.Log.i("PaadSynthetic", "Full photo check ms " + samples.joinToString(","))
        } finally { model.close() }
    }

    @Test fun invalidModelOutputsAreNeverClear() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, -0.1f, 1.1f).forEach {
            assertTrue(runCatching { WoundClassifier.checkedResult(it) }.isFailure)
        }
        assertTrue(WoundClassifier.checkedResult(0.5f).flagged)
    }

    @Test fun invalidFramesCannotDelayTimeout() {
        val s = ToeCaptureSession(PpgConfig())
        s.add(PpgFrame(1L, 180.0, 70.0, 0.0), 1L)
        s.add(PpgFrame(2L, Double.NaN, 70.0, 0.0), 4000000000L)
        assertEquals(1, s.snapshot().size)
        assertTrue(s.stalled(4000000001L))
    }

    @Test fun calibrationRollsBackAfterFailedWrite() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val dao = db.calibration()
            val prior = CalibrationPoint(1, 2.0, 200.0, 10L)
            dao.replaceAll(listOf(prior))
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_insert BEFORE INSERT ON calibration BEGIN SELECT RAISE(ABORT,'test'); END")
            assertTrue(runCatching { dao.replaceAll(listOf(prior.copy(amplitude = 2))) }.isFailure)
            assertEquals(listOf(prior), dao.all())
        } finally { db.close() }
    }
}
