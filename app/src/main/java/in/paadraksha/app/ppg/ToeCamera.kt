package `in`.paadraksha.app.ppg

import kotlin.math.roundToInt
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** What the camera reported about itself; saved in the Pulse lab CSV and device-info. */
data class ToeCameraInfo(
    val torch: Boolean,
    val fpsRanges: String,
    val fixed30: Boolean,
    val aeLockAvailable: Boolean,
    val awbLockAvailable: Boolean,
    val analysisSize: String,
)

/**
 * Back camera + torch for toe PPG: ~320×240 YUV with negotiated frame timing,
 * autofocus off, exposure and white balance locked after the torch has settled (so the camera's
 * auto-exposure does not "follow" and cancel the pulse). Each frame is reduced to the mean red and
 * green of the centre half of the image, with its sensor timestamp.
 */
@ExperimentalCamera2Interop
class ToeCamera(private val context: Context) {
    private val executor = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var activeAnalysis: ImageAnalysis? = null

    suspend fun start(owner: LifecycleOwner, onFrame: (PpgFrame) -> Unit): ToeCameraInfo {
        val p = withContext(Dispatchers.IO) { ProcessCameraProvider.getInstance(context).get(10, java.util.concurrent.TimeUnit.SECONDS) }
        provider = p
        val builder = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(Size(320, 240), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                ).build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
        // Let CameraX negotiate supported exposure and focus modes.
        // Pulse analysis measures actual timestamps rather than assuming a fixed frame rate.
        val analysis = builder.build()
        var size = "?"
        analysis.setAnalyzer(executor) { img ->
            size = "${img.width}x${img.height}"
            runCatching { reduce(img).also { lastClip = it.clippedFraction; onFrame(it) } }
            img.close()
        }
        val cam = withContext(Dispatchers.Main) {
            activeAnalysis?.let { p.unbind(it) }
            activeAnalysis = analysis
            p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
        }
        camera = cam
        val c2 = Camera2CameraInfo.from(cam.cameraInfo)
        val ranges = cam.cameraInfo.supportedFrameRateRanges
        val info = ToeCameraInfo(
            torch = cam.cameraInfo.hasFlashUnit(),
            fpsRanges = ranges.joinToString(" ") { "[${it.lower},${it.upper}]" },
            fixed30 = ranges.any { it.lower == 30 && it.upper == 30 },
            aeLockAvailable = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == true,
            awbLockAvailable = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE) == true,
            analysisSize = size,
        )
        if (info.torch) cam.cameraControl.enableTorch(true)
        lastInfo = info
        return info.copy(analysisSize = size)
    }

    private var lastInfo: ToeCameraInfo? = null

    /**
     * Call once the toe covers the lens (not before: locking exposure on an open room gives a
     * wrong exposure for the toe). Lets auto-exposure settle under the torch, steps exposure down
     * while red saturates, then locks exposure and white balance.
     */
    suspend fun settleAndLock() {
        val cam = camera ?: return
        val info = lastInfo ?: return
        delay(1200)
        // Real phones often saturate red under the torch with the toe pressed on the lens. Step the
        // exposure down (1 EV at a time, up to the camera's limit) until < 10 % of red pixels clip.
        runCatching {
            val es = cam.cameraInfo.exposureState
            if (es.isExposureCompensationSupported) {
                val stepsPerEv = (1f / es.exposureCompensationStep.toFloat()).roundToInt().coerceAtLeast(1)
                var idx = es.exposureCompensationIndex
                var tries = 0
                while (lastClip > 0.10 && idx > es.exposureCompensationRange.lower && tries < 6) {
                    idx = (idx - stepsPerEv).coerceAtLeast(es.exposureCompensationRange.lower)
                    cam.cameraControl.setExposureCompensationIndex(idx)
                    delay(600); tries++
                }
                exposureEv = idx.toFloat() / stepsPerEv
            }
        }
        runCatching {
            Camera2CameraControl.from(cam.cameraControl).addCaptureRequestOptions(
                CaptureRequestOptions.Builder()
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, info.aeLockAvailable)
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, info.awbLockAvailable)
                    .build(),
            )
        }
        delay(300)
    }

    /** Share of saturated red pixels in the latest frame (camera thread → coroutine). */
    @Volatile private var lastClip = 0.0
    /** Exposure compensation applied before the lock, in EV (0 = none). */
    @Volatile var exposureEv = 0f
        private set

    fun stop() {
        runCatching { camera?.cameraControl?.enableTorch(false) }
        // A delayed disposal must never unbind the photo screen that follows this step.
        val previous = activeAnalysis
        activeAnalysis = null
        val boundProvider = provider
        if (previous != null) {
            previous.clearAnalyzer()
            ContextCompat.getMainExecutor(context).execute { runCatching { boundProvider?.unbind(previous) } }
        }
        camera = null
    }

    fun close() { stop(); executor.shutdown() }

    companion object {
        /** Centre half of the frame, every 2nd pixel: mean red, mean green, share of saturated red. */
        fun reduce(img: ImageProxy): PpgFrame {
            val y = img.planes[0]; val u = img.planes[1]; val v = img.planes[2]
            val w = img.width; val h = img.height
            var sr = 0.0; var sg = 0.0; var n = 0; var clip = 0
            val yb = y.buffer; val ub = u.buffer; val vb = v.buffer
            var row = h / 4
            while (row < 3 * h / 4) {
                var col = w / 4
                while (col < 3 * w / 4) {
                    val yy = (yb.get(row * y.rowStride + col * y.pixelStride).toInt() and 0xFF).toDouble()
                    val ci = (row / 2) * u.rowStride + (col / 2) * u.pixelStride
                    val cu = (ub.get(ci).toInt() and 0xFF) - 128.0
                    val cv = (vb.get((row / 2) * v.rowStride + (col / 2) * v.pixelStride).toInt() and 0xFF) - 128.0
                    val r = (yy + 1.402 * cv).coerceIn(0.0, 255.0)
                    val g = (yy - 0.344 * cu - 0.714 * cv).coerceIn(0.0, 255.0)
                    sr += r; sg += g; n++
                    if (r >= 250.0) clip++
                    col += 2
                }
                row += 2
            }
            return PpgFrame(img.imageInfo.timestamp, sr / n, sg / n, clip.toDouble() / n)
        }
    }
}
