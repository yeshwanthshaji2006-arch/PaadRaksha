package `in`.paadraksha.app.vision

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * On-device "wound-like area vs normal skin" photo check with LiteRT (TensorFlow Lite successor).
 *
 * Model: assets/wound_classifier.tflite produced by ml/train.py (input 1×224×224×3 float32 RGB 0..255,
 * output 1×1 probability of "wound-like"). If the file is missing the app shows
 * "Photo check not installed yet" — there is never a fake result.
 *
 * The score only flags an area for a human to look at; it is not a diagnosis.
 */
class WoundClassifier private constructor(private val interpreter: Interpreter) : AutoCloseable {

    data class Result(val score: Float, val flagged: Boolean, val edgeSensitive: Boolean? = null)

    @Synchronized
    fun classify(bitmap: Bitmap, threshold: Float = DEFAULT_THRESHOLD): Result {
        val scaled = modelInput(bitmap)
        val px = IntArray(SIZE * SIZE)
        scaled.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        val input = ByteBuffer.allocateDirect(4 * SIZE * SIZE * 3).order(ByteOrder.nativeOrder())
        return reviewEdges(px) { pixels -> infer(pixels, input, threshold) }
    }

    private fun infer(px: IntArray, input: ByteBuffer, threshold: Float): Result {
        input.clear()
        for (p in px) {
            input.putFloat(((p shr 16) and 0xFF).toFloat())
            input.putFloat(((p shr 8) and 0xFF).toFloat())
            input.putFloat((p and 0xFF).toFloat())
        }
        input.rewind()
        val out = Array(1) { FloatArray(1) }
        interpreter.run(input, out)
        return checkedResult(out[0][0], threshold)
    }

    override fun close() = interpreter.close()

    companion object {
        const val ASSET = "wound_classifier.tflite"
        const val SIZE = 224
        /** PROVISIONAL decision threshold; set from validation data (ml/runs/metrics.json). */
        const val DEFAULT_THRESHOLD = 0.5f

        // Match ml/audit_packaged_skin.py. Edges can include the foot itself.
        // Only the unmodified frame supplies the score and flag for screening.
        internal fun reviewEdges(original: IntArray, classify: (IntArray) -> Result): Result {
            require(original.size == SIZE * SIZE)
            val primary = classify(original)
            val probe = original.copyOf()
            for (colour in intArrayOf(-1, 0xff000000.toInt())) {
                for (row in 0 until SIZE) {
                    val start = row * SIZE
                    if (row < 12 || row >= SIZE - 12) {
                        probe.fill(colour, start, start + SIZE)
                    } else {
                        probe.fill(colour, start, start + 12)
                        probe.fill(colour, start + SIZE - 12, start + SIZE)
                    }
                }
                val changed = try {
                    classify(probe).flagged != primary.flagged
                } catch (_: Exception) {
                    return primary
                }
                if (changed) return primary.copy(edgeSensitive = true)
            }
            return primary.copy(edgeSensitive = false)
        }

        fun isInstalled(context: Context): Boolean =
            runCatching { context.assets.openFd(ASSET).use { it.length > 0 } }.getOrDefault(false)

        /** Returns null when the model is not installed. Call off the main thread. */
        fun load(context: Context): WoundClassifier? = try {
            val buf: MappedByteBuffer = context.assets.openFd(ASSET).use { fd ->
                fd.createInputStream().use { stream ->
                    stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
            WoundClassifier(Interpreter(buf, Interpreter.Options().setNumThreads(2)))
        } catch (_: FileNotFoundException) {
            null
        } catch (_: java.io.IOException) {
            null
        }

        // Match ml/train.py: resize the whole image, retaining heel and toes.
        internal fun modelInput(bitmap: Bitmap): Bitmap =
            Bitmap.createScaledBitmap(bitmap, SIZE, SIZE, true)

        internal fun checkedResult(score: Float, threshold: Float = DEFAULT_THRESHOLD): Result {
            require(score in 0f..1f && threshold in 0f..1f)
            return Result(score, score >= threshold)
        }
    }
}
