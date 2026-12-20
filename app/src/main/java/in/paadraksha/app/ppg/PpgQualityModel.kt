package `in`.paadraksha.app.ppg

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/**
 * AI layer 3: 1D-CNN PPG signal-quality model (assets/ppg_quality.tflite, from ml/train_ppg_quality.py).
 * Trained on BUT PPG smartphone recordings (fingertip and ear); toe performance not yet measured.
 * It only judges whether a 10 s window is clean enough to read; it never decides a result.
 * Missing model → the rule-based quality check works alone.
 */
class PpgQualityModel private constructor(private val interpreter: Interpreter) : AutoCloseable {

    data class Score(val windows: Int, val goodWindows: Int, val meanProbability: Double) {
        val goodShare: Double get() = if (windows == 0) 0.0 else goodWindows.toDouble() / windows
    }

    /** Probability that one 300-sample window (30 Hz red) is good quality. */
    fun probability(red300: DoubleArray): Float {
        val x = preprocess(red300)
        val input = ByteBuffer.allocateDirect(4 * N).order(ByteOrder.nativeOrder())
        for (v in x) input.putFloat(v)
        input.rewind()
        val out = Array(1) { FloatArray(1) }
        interpreter.run(input, out)
        return out[0][0]
    }

    /**
     * Sliding 10 s windows, 5 s step, over a whole toe recording, on the same [channel] the rule
     * analysis used. (Scoring a saturated red channel would veto a recording that is clean on green.)
     */
    fun score(frames: List<PpgFrame>, channel: PpgChannel = PpgChannel.RED, threshold: Float = 0.5f): Score {
        val red = PpgSignal.resample(frames, FS, PpgSignal.pick(channel))
        val probs = windows(red).map { probability(it) }
        return Score(probs.size, probs.count { it >= threshold }, probs.map { it.toDouble() }.average().takeIf { !it.isNaN() } ?: 0.0)
    }

    override fun close() = interpreter.close()

    companion object {
        const val ASSET = "ppg_quality.tflite"
        const val N = 300
        const val FS = 30.0

        fun windows(red: DoubleArray): List<DoubleArray> =
            if (red.size < N) emptyList() else (0..red.size - N step N / 2).map { red.copyOfRange(it, it + N) }

        /** Same as training: band-pass 0.5–4 Hz zero-phase, z-score, clip ±5. */
        fun preprocess(red: DoubleArray): FloatArray {
            val y = PpgSignal.bandPass(red, FS, 0.5, 4.0)
            val m = y.average()
            val sd = sqrt(y.sumOf { (it - m) * (it - m) } / y.size).takeIf { it > 1e-9 } ?: 1.0
            return FloatArray(y.size) { ((y[it] - m) / sd).coerceIn(-5.0, 5.0).toFloat() }
        }

        /** Returns null when the model is not installed. Call off the main thread. */
        fun load(context: Context): PpgQualityModel? = runCatching {
            val fd = context.assets.openFd(ASSET)
            val buf = fd.createInputStream().channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            PpgQualityModel(Interpreter(buf, Interpreter.Options().setNumThreads(1)))
        }.getOrNull()
    }
}
