package com.framed.clone

import android.Manifest
import android.content.pm.PackageManager
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.framed.clone.engine.*
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.Executors

@Composable
fun CameraScreen(onCaptured: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { hasPerm = it }

    LaunchedEffect(Unit) {
        if (!hasPerm) launcher.launch(Manifest.permission.CAMERA)
    }

    if (!hasPerm) {
        Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
            Text("Camera permission needed", color = Paper)
        }
        return
    }

    val detector = remember { SubjectDetector(context) }
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    DisposableEffect(Unit) { onDispose { detector.close(); scope.cancel() } }

    var rawSubject by remember { mutableStateOf<RectF?>(null) }
    var lockedTarget by remember { mutableStateOf<RectF?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<CompositionResult?>(null) }
    var lastResult by remember { mutableStateOf<CompositionResult?>(null) }
    var lastSeenAt by remember { mutableLongStateOf(0L) }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(4f) }
    var currentZoom by remember { mutableFloatStateOf(1f) }

    // Subject feed from analyzer
    val subjectState = remember { mutableStateOf<RectF?>(null) }
    LaunchedEffect(subjectState.value) {
        rawSubject = subjectState.value
        val now = System.currentTimeMillis()
        if (rawSubject != null) lastSeenAt = now

        result = when {
            scanning -> {
                val r = CompositionEngine.scan(rawSubject)
                if (r.hasSubject && lockedTarget == null) {
                    lockedTarget = r.targetFrame
                }
                r
            }
            lockedTarget != null -> {
                CompositionEngine.track(rawSubject, lockedTarget)
            }
            else -> null
        }
        if (result != null) lastResult = result
    }

    // Auto zoom while locked
    LaunchedEffect(lockedTarget, result?.alignment) {
        val cam = camera ?: return@LaunchedEffect
        val r = result ?: return@LaunchedEffect
        if (!r.hasSubject) return@LaunchedEffect
        if (r.alignment > 0.85f) return@LaunchedEffect
        val subject = r.subjectBox
        val target = r.targetFrame
        if (subject.width <= 0f) return@LaunchedEffect
        val desiredZoom = (target.width / subject.width).coerceIn(0.85f, 1.25f)
        val next = (currentZoom * (1f + (desiredZoom - 1f) * 0.12f))
            .coerceIn(minZoom, maxZoom)
        currentZoom = next
        try { cam.cameraControl.setZoomRatio(next) } catch (_: Exception) {}
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    LaunchedEffect(Unit) {
        val pf = ProcessCameraProvider.getInstance(context)
        pf.addListener({
            val provider = pf.get()
            val preview = Preview.Builder()
                .setTargetRotation(Surface.ROTATION_0)
                .build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setTargetRotation(Surface.ROTATION_0)
                .build()

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .setTargetRotation(Surface.ROTATION_0)
                .build()
                .also {
                    it.setAnalyzer(
                        Executors.newSingleThreadExecutor(),
                        FrameAnalyzer(scope, detector) { r ->
                            subjectState.value = if (r.hasSubject) r.subjectBox else null
                        }
                    )
                }
            provider.unbindAll()
            val bound = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis,
                imageCapture
            )
            camera = bound
            val zs = bound.cameraInfo.zoomState.value
            minZoom = zs?.minZoomRatio ?: 1f
            maxZoom = zs?.maxZoomRatio ?: 4f
            currentZoom = zs?.zoomRatio ?: 1f
        }, ContextCompat.getMainExecutor(context))
    }

    val aligned = (result?.alignment ?: 0f) >= 0.85f && result?.hasSubject == true
    val showOverlay = result ?: lastResult

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        CompositionOverlay(result = showOverlay, locked = lockedTarget != null, Modifier.fillMaxSize())

        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom
        ) {
            // guidance text
            result?.suggestion?.let { s ->
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        s,
                        color = if (aligned) Amber else Paper,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Scan button
                Button(
                    onClick = {
                        scanning = true
                        lockedTarget = null
                        scope.launch {
                            val r = CompositionEngine.scan(subjectState.value)
                            if (r.hasSubject) lockedTarget = r.targetFrame
                            result = r
                            lastResult = r
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Paper.copy(alpha = 0.15f),
                        contentColor = Paper
                    )
                ) {
                    Text(if (lockedTarget == null) "Scan ✦" else "Re-scan")
                }

                // Shutter
                Button(
                    onClick = {
                        val ic = imageCapture ?: return@Button
                        val file = File(context.cacheDir, "captures/${System.currentTimeMillis()}.jpg")
                        file.parentFile?.mkdirs()
                        val opts = ImageCapture.OutputFileOptions.Builder(file).build()
                        ic.takePicture(
                            opts,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(o: ImageCapture.OutputFileResults) {
                                    onCaptured(file.absolutePath)
                                }
                                override fun onError(e: ImageCaptureException) {}
                            }
                        )
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (aligned) Amber else Color.DarkGray,
                        contentColor = if (aligned) Ink else Paper.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.size(76.dp)
                ) {
                    Text("✦", fontSize = 30.sp)
                }

                // Zoom readout + reset
                TextButton(onClick = {
                    lockedTarget = null
                    scanning = false
                    result = null
                    lastResult = null
                    camera?.let {
                        scope.launch {
                            try { it.cameraControl.setZoomRatio(1f) } catch (_: Exception) {}
                        }
                    }
                    currentZoom = 1f
                }) {
                    Text("Reset", color = Paper.copy(alpha = 0.7f), fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun CompositionOverlay(result: CompositionResult?, locked: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height

        // thirds grid
        val grid = Color.White.copy(alpha = 0.14f)
        drawLine(grid, Offset(w / 3, 0f), Offset(w / 3, h))
        drawLine(grid, Offset(2 * w / 3, 0f), Offset(2 * w / 3, h))
        drawLine(grid, Offset(0f, h / 3), Offset(w, h / 3))
        drawLine(grid, Offset(0f, 2 * h / 3), Offset(w, 2 * h / 3))

        val r = result ?: return@Canvas
        if (!r.hasSubject) return@Canvas

        // Current subject box — thin white
        val sb = r.subjectBox
        drawRect(
            color = Color.White.copy(alpha = 0.65f),
            topLeft = Offset(sb.left * w, sb.top * h),
            size = Size(sb.width * w, sb.height * h),
            style = Stroke(2f)
        )

        // Target frame — amber, dashed
        val tb = r.targetFrame
        val dash = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
        drawRect(
            color = Amber,
            topLeft = Offset(tb.left * w, tb.top * h),
            size = Size(tb.width * w, tb.height * h),
            style = Stroke(width = 3.5f, pathEffect = dash)
        )

        // Arrow when not aligned
        if (r.alignment < 0.85f) {
            val (vx, vy) = CompositionEngine.arrowVector(r)
            val cx = sb.cx * w
            val cy = sb.cy * h
            val len = 110f
            drawLine(
                color = Ember,
                start = Offset(cx, cy),
                end = Offset(cx + vx * len, cy + vy * len),
                strokeWidth = 5f
            )
            drawCircle(Ember, radius = 7f, center = Offset(cx + vx * len, cy + vy * len))
        }
    }
}
