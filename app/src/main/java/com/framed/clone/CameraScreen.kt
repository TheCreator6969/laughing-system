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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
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

    var rawResult by remember { mutableStateOf<CompositionResult?>(null) }
    var smoothResult by remember { mutableStateOf<CompositionResult?>(null) }
    var lastSeenAt by remember { mutableLongStateOf(0L) }

    var autoZoom by remember { mutableStateOf(true) }
    var manualZoom by remember { mutableFloatStateOf(1f) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(4f) }
    var currentZoom by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(rawResult) {
        val r = rawResult ?: return@LaunchedEffect
        val now = System.currentTimeMillis()
        val valid = r.subjectBox.width > 0f
        if (!valid) {
            if (now - lastSeenAt > 700L) smoothResult = null
            return@LaunchedEffect
        }
        lastSeenAt = now
        val prev = smoothResult
        smoothResult = if (prev == null || prev.subjectBox.width == 0f) r else {
            val a = 0.25f
            val sb = prev.subjectBox
            val nb = r.subjectBox
            val tb = prev.targetBox
            val ntb = r.targetBox
            r.copy(
                subjectCenterX = prev.subjectCenterX * (1 - a) + r.subjectCenterX * a,
                subjectCenterY = prev.subjectCenterY * (1 - a) + r.subjectCenterY * a,
                subjectBox = RectF(
                    sb.left * (1 - a) + nb.left * a,
                    sb.top * (1 - a) + nb.top * a,
                    sb.right * (1 - a) + nb.right * a,
                    sb.bottom * (1 - a) + nb.bottom * a
                ),
                targetBox = RectF(
                    tb.left * (1 - a) + ntb.left * a,
                    tb.top * (1 - a) + ntb.top * a,
                    tb.right * (1 - a) + ntb.right * a,
                    tb.bottom * (1 - a) + ntb.bottom * a
                )
            )
        }
    }

    // Auto-zoom effect
    LaunchedEffect(smoothResult, autoZoom) {
        val cam = camera ?: return@LaunchedEffect
        if (!autoZoom) return@LaunchedEffect
        val r = smoothResult ?: return@LaunchedEffect
        if (r.subjectBox.width == 0f) return@LaunchedEffect
        val target = ZoomController.targetZoom(r.subjectBox, minZoom, maxZoom)
        val next = ZoomController.smooth(currentZoom, target)
        val clamped = next.coerceIn(minZoom, maxZoom)
        currentZoom = clamped
        try {
            cam.cameraControl.setZoomRatio(clamped)
        } catch (_: Exception) {}
    }

    // Manual zoom effect
    LaunchedEffect(manualZoom) {
        val cam = camera ?: return@LaunchedEffect
        if (autoZoom) return@LaunchedEffect
        try {
            cam.cameraControl.setZoomRatio(manualZoom.coerceIn(minZoom, maxZoom))
        } catch (_: Exception) {}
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
                        FrameAnalyzer(scope, detector) { r -> rawResult = r }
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
            val zoomState = bound.cameraInfo.zoomState.value
            minZoom = zoomState?.minZoomRatio ?: 1f
            maxZoom = zoomState?.maxZoomRatio ?: 4f
            currentZoom = zoomState?.zoomRatio ?: 1f
            manualZoom = currentZoom
        }, ContextCompat.getMainExecutor(context))
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        CompositionOverlay(smoothResult, Modifier.fillMaxSize())

        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom
        ) {
            // Zoom controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            ) {
                Text("AUTO", color = if (autoZoom) Amber else Paper.copy(alpha = 0.5f), fontSize = 12.sp)
                Switch(
                    checked = autoZoom,
                    onCheckedChange = { autoZoom = it },
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Slider(
                    value = if (autoZoom) currentZoom else manualZoom,
                    onValueChange = {
                        autoZoom = false
                        manualZoom = it
                    },
                    valueRange = minZoom..maxZoom,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Amber,
                        activeTrackColor = Amber
                    )
                )
                Text(
                    String.format("%.1fx", if (autoZoom) currentZoom else manualZoom),
                    color = Paper,
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.height(8.dp))
            smoothResult?.suggestion?.let {
                Text(it, color = Paper, fontSize = 16.sp)
                Spacer(Modifier.height(12.dp))
            }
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
                colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink),
                modifier = Modifier.size(72.dp)
            ) { Text("✦", fontSize = 28.sp) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun CompositionOverlay(result: CompositionResult?, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val line = Color.White.copy(alpha = 0.18f)
        drawLine(color = line, start = Offset(w / 3, 0f), end = Offset(w / 3, h))
        drawLine(color = line, start = Offset(2 * w / 3, 0f), end = Offset(2 * w / 3, h))
        drawLine(color = line, start = Offset(0f, h / 3), end = Offset(w, h / 3))
        drawLine(color = line, start = Offset(0f, 2 * h / 3), end = Offset(w, 2 * h / 3))

        val r = result ?: return@Canvas
        if (r.subjectBox.width == 0f) return@Canvas

        val sb = r.subjectBox
        drawRect(
            color = Color.White.copy(alpha = 0.75f),
            topLeft = Offset(sb.left * w, sb.top * h),
            size = Size(sb.width * w, sb.height * h),
            style = Stroke(2f)
        )

        val tb = r.targetBox
        drawRect(
            color = Amber,
            topLeft = Offset(tb.left * w, tb.top * h),
            size = Size(tb.width * w, tb.height * h),
            style = Stroke(3f)
        )

        val (vx, vy) = CompositionEngine.arrowVector(r)
        val cx = r.subjectCenterX * w
        val cy = r.subjectCenterY * h
        drawLine(
            color = Ember,
            start = Offset(cx, cy),
            end = Offset(cx + vx * 90f, cy + vy * 90f),
            strokeWidth = 4f
        )
        drawCircle(
            color = Ember,
            radius = 6f,
            center = Offset(cx + vx * 90f, cy + vy * 90f)
        )
    }
}
