package `in`.paadraksha.app.ui

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReportExportTest {
    @Test fun multilingualReportOpensAndPaginates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File.createTempFile("report-test", ".pdf", context.cacheDir)
        try {
            file.outputStream().use {
                writeScreeningReport(it, "TEST", List(48) { "Screening • பாதப் பரிசோதனை • पैरों की जाँच" })
            }
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
                assertTrue(pdf.pageCount > 1)
                repeat(pdf.pageCount) { n ->
                    pdf.openPage(n).use { page ->
                        assertEquals(595, page.width)
                        assertEquals(842, page.height)
                    }
                }
            }
        } finally { file.delete() }
    }
}
