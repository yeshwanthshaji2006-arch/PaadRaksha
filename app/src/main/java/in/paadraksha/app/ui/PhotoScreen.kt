package `in`.paadraksha.app.ui

import android.Manifest
import `in`.paadraksha.app.vision.SkinSample
import `in`.paadraksha.app.vision.SkinFrame
import `in`.paadraksha.app.vision.BurstReview
import `in`.paadraksha.app.vision.Patch
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.vision.recordPhoto
import `in`.paadraksha.app.vision.PhotoQuality
import `in`.paadraksha.app.vision.WoundClassifier
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PhotoScreen(c: AppContainer, onDone: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf<Boolean?>(null) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<WoundClassifier.Result?>(null) }
    var outline by remember { mutableStateOf<Patch?>(null) }
    var reason by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    var live by remember { mutableStateOf<PhotoQuality.Report?>(null) }
    var previewReady by remember { mutableStateOf(false) }
    var sessionKey by remember { mutableStateOf(0) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysis = remember {
        ImageAnalysis.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(android.util.Size(320, 240), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
    }

    val requests = remember { CaptureRequests() }
    val stability = remember { `in`.paadraksha.app.vision.PreviewStability() }
    var epoch by remember { mutableStateOf(0L) }
    var progress by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                epoch++
                requests.invalidate()
                stability.reset()
                busy = false
                live = null
            }
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    fun takePhoto() {
        if (busy || !previewReady) return
        val started = epoch
        stability.reset()
        progress = 0
        busy = true
        reason = null
        failed = false
        val frames = mutableListOf<SkinFrame>()
        val photos = mutableListOf<Bitmap>()
        val start = android.os.SystemClock.elapsedRealtime()
        fun fail() {
            if (epoch != started) return
            failed = true
            busy = false
            live = null
            previewReady = false
        }
        fun nextFrame() {
            if (epoch != started) return
            val ticket = requests.start()
            val timeout = scope.launch {
                kotlinx.coroutines.delay(10000)
                if (requests.finish(ticket)) fail()
            }
            val callback = object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    if (!requests.finish(ticket)) {
                        image.close()
                        return
                    }
                    timeout.cancel()
                    scope.launch {
                        try {
                            val bmp = withContext(Dispatchers.Default) { image.toUprightBitmap() }
                            val sample = withContext(Dispatchers.Default) { SkinSample(bmp) }
                            if (epoch != started) return@launch
                            val quality = sample.quality
                            if (!quality.ready) {
                                reason = quality.problem?.let(::problemText) ?: if (quality.checkCentreFocus)
                                    R.string.pq_blurred else R.string.photo_lighting
                                photo = bmp
                                busy = false
                                return@launch
                            }
                            val frame = withContext(Dispatchers.Default) {
                                val clf = checkNotNull(c.woundClassifier ?: WoundClassifier.load(context)?.also { c.woundClassifier = it })
                                checkNotNull(sample.evaluate(bmp) { clf.classify(it) })
                            }
                            frames.add(frame)
                            photos.add(withContext(Dispatchers.Default) {
                                val scale = minOf(1f,960f/maxOf(bmp.width,bmp.height))
                                Bitmap.createScaledBitmap(bmp,(bmp.width*scale).toInt(),(bmp.height*scale).toInt(),true)
                            })
                            if (epoch != started) return@launch
                            progress = frames.size
                            if (frames.size < 5) {
                                val due = start + frames.size * 250L
                                kotlinx.coroutines.delay((due - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(1L))
                                nextFrame()
                                return@launch
                            }
                            val vote = BurstReview.decide(frames)
                            if (vote == null) reason = R.string.pq_disagreement
                            val reading = vote?.reading
                            outline = vote?.let { frames[it.index].patch }
                            photo = photos[vote?.index ?: photos.lastIndex]
                            if (reading != null) c.draft = c.draft.recordPhoto(reading)
                            result = reading
                            busy = false
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (_: Exception) { fail() }
                    }.invokeOnCompletion { image.close() }
                }
                override fun onError(exception: ImageCaptureException) {
                    timeout.cancel()
                    if (requests.finish(ticket)) fail()
                }
            }
            try {
                capture.takePicture(ContextCompat.getMainExecutor(context), callback)
            } catch (_: RuntimeException) {
                timeout.cancel()
                if (requests.finish(ticket)) fail()
            }
        }
        nextFrame()
    }

    LaunchedEffect(Unit) {
        installed = withContext(Dispatchers.IO) { WoundClassifier.isInstalled(context) }
        c.draft = c.draft.copy(photoInstalled = installed == true)
    }

    val liveCamera = installed == true && granted && photo == null
    val screen = LocalConfiguration.current
    val frameWidth = (screen.screenHeightDp * .43f).coerceIn(185f, 440f).dp
    var help by remember { mutableStateOf(false) }
    Screen(
        stringResource(R.string.photo_title),
        footer = if (liveCamera) {
            {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    TextButton(onClick = onDone, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Text(stringResource(if (c.draft.woundFlag != null) R.string.keep_photo_result else R.string.skip_photo), color = Brand.DeepTeal)
                    }
                    if (failed && !previewReady) {
                        BigButton(stringResource(R.string.retry), { failed = false; sessionKey++ }, Modifier.weight(1.5f))
                    } else {
                        BigButton(stringResource(R.string.take_photo), { takePhoto() }, Modifier.weight(1.5f), enabled = previewReady && !busy)
                    }
                }
            }
        } else null,
    ) {
        Stepper(Step.SKIN)
        if (failed) Banner(stringResource(R.string.photo_failed), BannerKind.WARN)
        when {
            installed == false -> {
                Card {
                    Text(stringResource(R.string.photo_not_installed), style = MaterialTheme.typography.titleLarge, color = Brand.Red)
                }
                BigButton(stringResource(R.string.next), onDone)
            }
            installed == null -> Text("…")
            !granted -> {
                PlacementGuide(Placement.PHOTO)
                Card {
                    Text(stringResource(R.string.camera_permission), style = MaterialTheme.typography.bodyLarge)
                }
                BigButton(stringResource(R.string.allow), { askPermission.launch(Manifest.permission.CAMERA) })
                SecondaryButton(stringResource(if (c.draft.woundFlag != null) R.string.keep_photo_result else R.string.skip_photo), onDone)
            }
            photo != null -> {
                Surface(
                    modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = frameWidth),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, Brand.CardBorder),
                    shadowElevation = 2.dp,
                ) {
                    val displayed = checkNotNull(photo)
                    Box(Modifier.fillMaxWidth().aspectRatio(displayed.width.toFloat()/displayed.height)) {
                        Image(displayed.asImageBitmap(), contentDescription = stringResource(R.string.photo_title),
                            modifier = Modifier.fillMaxSize())
                        outline?.let { area ->
                            Canvas(Modifier.fillMaxSize()) {
                                val start = Offset(area.left*size.width, area.top*size.height)
                                val bounds = Size((area.right-area.left)*size.width,(area.bottom-area.top)*size.height)
                                drawRect(Color.Black, start,bounds,style = Stroke(4.dp.toPx()))
                                drawRect(Color(0xFFFFCE55), start,bounds,style = Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }
                val r = result
                val showMark = r != null && c.draft.woundFlag == true
                Banner(stringResource(when {
                    r == null -> R.string.skin_unclear
                    showMark -> R.string.photo_flagged
                    else -> R.string.photo_clear
                }), if (r == null || showMark) BannerKind.WARN else BannerKind.GOOD)
                if (r != null && c.draft.photoConflict) Text(stringResource(R.string.photo_conflict))
                if (r == null) reason?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge) }
                if (r != null) Text(stringResource(R.string.photo_limits),style = MaterialTheme.typography.bodyMedium)
                if (r != null) {
                    BigButton(stringResource(R.string.next), onDone)
                }
                SecondaryButton(stringResource(R.string.retake), { photo = null; outline = null; result = null; failed = false; live = null })
                if (r == null) SecondaryButton(stringResource(if (c.draft.woundFlag != null) R.string.keep_photo_result else R.string.skip_photo), onDone)
                Text(stringResource(R.string.screening_only), style = MaterialTheme.typography.bodyMedium)
            }
            else -> {
                val q = live
                val wellFramed = q != null && q.ok && !q.checkCentreFocus && !q.unevenLight
                Banner(
                    when {
                        busy -> stringResource(R.string.pq_taking) + "  $progress / 5"
                        q == null -> stringResource(R.string.photo_guide)
                        q.checkCentreFocus -> stringResource(R.string.pq_blurred)
                        q.unevenLight -> stringResource(R.string.photo_lighting)
                        q.ok -> stringResource(R.string.pq_hold)
                        else -> stringResource(problemText(q.problem!!))
                    },
                    if (!busy && q != null && !wellFramed) BannerKind.WARN else BannerKind.INFO,
                )
                Surface(
                    modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = frameWidth),
                    color = Brand.DeepTeal,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(2.dp, if (wellFramed) Brand.Teal else Brand.CardBorder),
                    shadowElevation = 2.dp,
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(18.dp))) {
                        androidx.compose.runtime.key(sessionKey) {
                            val view = remember { PreviewView(context) }
                            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                            DisposableEffect(lifecycle, view) {
                                var active = true
                                var bound: ProcessCameraProvider? = null
                                val main = ContextCompat.getMainExecutor(context)
                                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                                val future = ProcessCameraProvider.getInstance(context)
                                future.addListener({
                                    if (active) {
                                        try {
                                            val provider = future.get()
                                            bound = provider
                                            var last = 0L
                                            analysis.setAnalyzer(analysisExecutor) { img ->
                                                try {
                                                    val now = android.os.SystemClock.elapsedRealtime()
                                                    if (now - last >= 250) {
                                                        last = now
                                                        val report = runCatching { img.toBitmap().quality() }.getOrNull()
                                                        main.execute {
                                                            if (active && !busy && photo == null) {
                                                                live = report
                                                                val resumed = lifecycle.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                                                                if (stability.offer(report.takeIf { resumed && !help }, now)) {
                                                                    takePhoto()
                                                                }
                                                            }
                                                        }
                                                    }
                                                } finally { img.close() }
                                            }
                                            val camera = try {
                                                provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                                            } catch (_: IllegalArgumentException) {
                                                provider.unbind(preview, capture, analysis)
                                                analysis.clearAnalyzer()
                                                provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                                            }
                                            previewReady = true
                                            view.post {
                                                if (active && view.width > 0 && view.height > 0) runCatching {
                                                    val point = view.meteringPointFactory.createPoint(view.width/2f,view.height/2f)
                                                    val focus = androidx.camera.core.FocusMeteringAction.Builder(point)
                                                        .setAutoCancelDuration(3,java.util.concurrent.TimeUnit.SECONDS).build()
                                                    if (camera.cameraInfo.isFocusMeteringSupported(focus)) {
                                                        camera.cameraControl.startFocusAndMetering(focus)
                                                    }
                                                }
                                            }
                                        } catch (e: Exception) {
                                            android.util.Log.w("FootPhoto", "Camera unavailable", e)
                                            failed = true
                                            previewReady = false
                                        }
                                    }
                                }, main)
                                onDispose {
                                    active = false
                                    previewReady = false
                                    live = null
                                    analysis.clearAnalyzer()
                                    bound?.unbind(preview, capture, analysis)
                                }
                            }
                        }
                        SoleGuide(Modifier.fillMaxSize(), wellFramed)
                    }
                }
                TextButton(onClick = { help = !help }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(if (help) R.string.details_hide else R.string.photo_position))
                }
                androidx.compose.animation.AnimatedVisibility(visible = help) { PlacementGuide(Placement.PHOTO) }

            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            // Release the camera and the classifier when leaving the screen (battery, memory).
            requests.invalidate()
            analysis.clearAnalyzer(); analysisExecutor.shutdown()
            c.woundClassifier?.close(); c.woundClassifier = null
        }
    }
}

/** Quality check on a filtered ~200 px copy, so preview frames and full photos are judged alike. */
internal fun Bitmap.quality(): PhotoQuality.Report = SkinSample(this).quality

private fun problemText(p: PhotoQuality.Problem) = when (p) {
    PhotoQuality.Problem.TOO_DARK -> R.string.pq_too_dark
    PhotoQuality.Problem.TOO_BRIGHT -> R.string.pq_too_bright
    PhotoQuality.Problem.BLURRED -> R.string.pq_blurred
    PhotoQuality.Problem.GLARE -> R.string.pq_glare
    PhotoQuality.Problem.NO_SOLE -> R.string.pq_no_sole
}

private fun ImageProxy.toUprightBitmap(): Bitmap {
    val b = toBitmap()
    val deg = imageInfo.rotationDegrees
    if (deg == 0) return b
    val m = Matrix().apply { postRotate(deg.toFloat()) }
    return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
}

/** Sole-shaped outline + framing corners drawn over the camera preview. */
@Composable
private fun SoleGuide(modifier: Modifier, ready: Boolean) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            cubicTo(w * 0.72f, h * 0.10f, w * 0.78f, h * 0.30f, w * 0.72f, h * 0.48f)
            cubicTo(w * 0.66f, h * 0.62f, w * 0.68f, h * 0.78f, w * 0.62f, h * 0.88f)
            cubicTo(w * 0.56f, h * 0.95f, w * 0.42f, h * 0.95f, w * 0.38f, h * 0.86f)
            cubicTo(w * 0.33f, h * 0.74f, w * 0.36f, h * 0.60f, w * 0.32f, h * 0.46f)
            cubicTo(w * 0.27f, h * 0.28f, w * 0.30f, h * 0.10f, w * 0.50f, h * 0.10f)
            close()
        }
        val shade = Path().apply {
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            addRect(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
            addPath(p)
        }
        drawPath(shade, Color.Black.copy(alpha = .32f))
        drawPath(
            p,
            if (ready) Color(0xFF6FFFD1) else Color.White,
            style = Stroke(width = 6f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f))),
        )
        // Corner framing brackets
        val pad = w * 0.08f; val len = w * 0.08f
        val bracket = Stroke(width = 6f, cap = StrokeCap.Round)
        for ((cx, sx, cy, sy) in listOf(
            listOf(pad, 1f, pad, 1f),
            listOf(w - pad, -1f, pad, 1f),
            listOf(pad, 1f, h - pad, -1f),
            listOf(w - pad, -1f, h - pad, -1f),
        )) {
            drawLine((if (ready) Color(0xFF6FFFD1) else Color.White), Offset(cx, cy), Offset(cx + sx * len, cy), strokeWidth = bracket.width, cap = StrokeCap.Round)
            drawLine((if (ready) Color(0xFF6FFFD1) else Color.White), Offset(cx, cy), Offset(cx, cy + sy * len), strokeWidth = bracket.width, cap = StrokeCap.Round)
        }
        drawRect(Color.Black.copy(alpha = 0f), size = Size(w, h))
    }
}
