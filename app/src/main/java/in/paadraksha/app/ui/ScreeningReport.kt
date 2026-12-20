package `in`.paadraksha.app.ui

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import `in`.paadraksha.app.R
import kotlinx.coroutines.*
import java.io.OutputStream

/** Fixed screening text only. No patient name, image, model output or raw sensor data. */
internal fun writeScreeningReport(out: OutputStream, heading: String, paragraphs: List<String>) {
    val pdf = PdfDocument()
    try {
        val ink = Color.rgb(11, 61, 71)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 15f }
        fun start(): PdfDocument.Page {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pdf.pages.size + 1).create())
            page.canvas.drawRect(0f, 0f, 595f, 68f, Paint().apply { color = ink })
            page.canvas.drawText("PaadRaksha", 40f, 43f, TextPaint(paint).apply { color = Color.WHITE; textSize = 23f })
            return page
        }
        var page = start()
        var y = 96
        for ((index, text) in (listOf(heading) + paragraphs).withIndex()) {
            if (text.isBlank()) continue
            paint.textSize = if (index == 0) 24f else 15f
            paint.isFakeBoldText = index == 0
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 515).setLineSpacing(4f, 1f).build()
            var line = 0
            while (line < layout.lineCount) {
                val top = layout.getLineTop(line)
                var end = line
                while (end < layout.lineCount && y + layout.getLineBottom(end) - top <= 800) end++
                if (end == line) {
                    check(y > 96)
                    pdf.finishPage(page)
                    page = start()
                    y = 96
                    continue
                }
                val height = layout.getLineBottom(end - 1) - top
                page.canvas.apply {
                    save()
                    clipRect(40, y, 555, y + height)
                    translate(40f, (y - top).toFloat())
                    layout.draw(this)
                    restore()
                }
                line = end
                y += height + 16
            }
        }
        pdf.finishPage(page)
        pdf.writeTo(out)
    } finally { pdf.close() }
}

@Composable
internal fun ReportButton(heading: String, paragraphs: List<String>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val success = stringResource(R.string.report_saved)
    val failure = stringResource(R.string.report_error)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                        writeScreeningReport(it, heading, paragraphs)
                    }
                }
                success
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failure }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    SecondaryButton(stringResource(R.string.report_pdf), { save.launch("PaadRaksha.pdf") })
}
