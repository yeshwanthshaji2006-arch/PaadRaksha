package `in`.paadraksha.app.vision

import android.graphics.ImageDecoder
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.ByteBuffer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalPhotoTest {
    @Test fun gateStopsInferenceBeforeBlurredOrDarkFrames() {
        for (colour in listOf(0xff000000.toInt(),0xffd89d79.toInt())) {
            val bmp = android.graphics.Bitmap.createBitmap(180,240,android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(colour)
            check(SkinSample(bmp).evaluate(bmp) { error("Unexpected inference") } == null)
        }
    }

    @Test fun scoreFixtures() {
        val root = File(checkNotNull(System.getProperty("paadraksha.root")))
        val folder = File(root, "test_photos")
        val files = listOf("healthy","marked","web","synthetic","development","synthetic_dev","wound_dev").flatMap { group ->
            File(folder,group).walkTopDown().filter { it.isFile && it.extension.lowercase() in
                setOf("jpg","jpeg","png","webp","heic") }.sortedBy { it.path }.map { group to it }.toList()
        }
        if (files.isEmpty()) return
        val proc = ProcessBuilder(File(root,".venv/Scripts/python.exe").path, "ml/fixture_worker.py")
            .directory(root).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            val reader = proc.inputStream.bufferedReader()
            File(folder,"scores.csv").printWriter().use { out ->
                println("group,index,score,quality,edgeSensitive,patch,staticReplay,x,y")
                out.println("group,index,score,quality,edgeSensitive,patch,staticReplay,x,y")
                val counts = mutableMapOf<String,Int>()
                for ((group,file) in files) {
                    val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d,_,_ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    val sample = SkinSample(bmp)
                    val q = sample.quality
                    fun infer(input: android.graphics.Bitmap): WoundClassifier.Result {
                        val pixels = IntArray(224*224)
                        WoundClassifier.modelInput(input).getPixels(pixels,0,224,0,0,224,224)
                        val r = WoundClassifier.reviewEdges(pixels) { px ->
                            val data = ByteBuffer.allocate(px.size*4)
                            data.asIntBuffer().put(px)
                            proc.outputStream.write(data.array())
                            proc.outputStream.flush()
                            WoundClassifier.checkedResult(checkNotNull(reader.readLine()).toFloat())
                        }
                        return r
                    }
                    val index = (counts[group] ?: 0) + 1
                    counts[group] = index
                    val gate = q.problem?.name ?: if (q.checkCentreFocus || q.unevenLight) "RETAKE" else "PASS"
                    val frame = sample.evaluate(bmp,::infer)
                    val r = frame?.model ?: infer(bmp)
                    // Deterministic replay tests the decision code, never temporal stability.
                    val vote = frame?.let { f -> BurstReview.decide(List(5) { f }) }
                    val label = when (vote?.reading?.flagged) {
                        true -> "MARK"
                        false -> "CLEAR"
                        null -> "RETAKE"
                    }
                    val line = "$group,$index,${r.score},$gate,${r.edgeSensitive},${frame?.patch != null},$label,${frame?.patch?.left},${frame?.patch?.top}"
                    println(line)
                    out.println(line)
                    bmp.recycle()
                }
            }
        } finally {
            proc.outputStream.close()
            proc.destroy()
        }
    }
}
