package `in`.paadraksha.app.data

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ExportPrivacyTest {
    @Test fun cacheFilesAreSeparateAndOnlyStaleCopiesExpire() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val a = CsvFiles.write(ctx,"report.csv","old")
        val b = CsvFiles.write(ctx,"report.csv","new")
        check(a != b && a.readText()=="old")
        check(a.setLastModified(System.currentTimeMillis()-90_000_000))
        CsvFiles.prune(checkNotNull(a.parentFile),System.currentTimeMillis())
        check(!a.exists() && b.readText()=="new")
        check(runCatching { CsvFiles.write(ctx,"../other.csv","no") }.isFailure)
    }
}
