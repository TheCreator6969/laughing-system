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

    // Raw feed from analyzer, smoothed + held
    var rawFeed by remember { mutableStateOf<RectF?>(null) }
    var smoothSubject by remember { mutableStateOf<RectF?>(null) }
    var lastSeenAt by remember { mutableLongStateOf(0L) }

    LaunchedEffect(rawFeed) {
        val now = System.currentTimeMillis()
        val incoming = rawFeed
        if (incoming != null) {
            lastSeenAt = now
            val prev = smoothSubject
            smoothSubject = if (prev == null) incoming else {
                val a = 0.28f
                RectF(
                    prev.left * (1 - a) + incoming.left * a,
                    prev.top * (1 - a) + incoming.top * a,
                    prev.right * (1 - a) + incoming.right * a,
                    prev.bottom * (1 - a) + incoming.bottom * a
                )
            }
        } else {
            // hold last box for 700ms before clearing
            if (now - lastSeenAt > 700L) smoothSubject = null
        }
    }

    var lockedTarget by remember { mutableStateOf<RectF?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("tap scan") }
    var visionScan by remember { mutableStateOf<SceneScan?>(null) }
    var scanningVision by remember { mutableStateOf(false) }

    val liveResult: CompositionResult? = when {
        lockedTarget != null -> CompositionEngine.track(smoothSubject, lockedTarget)
        scanning && smoothSubject != null -> CompositionEngine.scan(smoothSubject)
        else -> null
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    fun captureFrame(onBitmap: (android.graphics.Bitmap) -> Unit) {
        val ic = imageCapture ?: return
        val file = File(context.cacheDir, "captures/scan_${System.currentTimeMillis()}.jpg")
        file.parentFile?.mkdirs()
        val opts = ImageCapture.OutputFileOptions.Builder(file).build()
        ic.takePicture(
            opts,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(o: ImageCapture.OutputFileResults) {
                    val bmp = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                    if (bmp != null) onBitmap(bmp)
                }
                override fun onError(e: ImageCaptureException) {}
            }
        )
    }

    fun runScan() {
        val subject = smoothSubject
        if (subject == null) {
            status = "point at a subject first"
            return
        }
        val scanned = CompositionEngine.scan(subject)
        if (!scanned.hasSubject) {
            status = "find a subject"
            return
        }
        lockedTarget = scanned.targetFrame
        scanning = false
        status = scanned.suggestion

        // Optional Gemini scene analysis on current frame
        scanningVision = true
        captureFrame { bmp ->
            scope.launch {
                val res = VisionScanner.scan(bmp)
                withContext(Dispatchers.Main) {
                    visionScan = res
                    scanningVision = false
                }
            }
        }
    }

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
                        FrameAnalyzer(scope, detector) { box -> rawFeed = box }
                    )
                }

            provider.unbindAll()
            provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis,
                imageCapture
            )
        }, ContextCompat.getMainExecutor(context))
    }

    val aligned = (liveResult?.alignment ?: 0f) >= 0.85f && liveResult?.hasSubject == true
    val guidance = when {
        liveResult?.hasSubject == true -> liveResult.suggestion
        lockedTarget != null -> "find subject"
        else -> status
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        CompositionOverlay(result = liveResult, modifier = Modifier.fillMaxSize())

        Column(
            Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom
        ) {
            if (scanningVision || visionScan != null) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        if (scanningVision) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = Amber, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Scanning scene…", color = Paper, fontSize = 14.sp)
                            }
                        } else {
                            val v = visionScan!!
                            if (v.subject.isNotBlank())
                                Text("Subject: ${v.subject}", color = Amber, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            if (v.shotIdea.isNotBlank())
                                Text(v.shotIdea, color = Paper, fontSize = 14.sp)
                            if (v.framingTip.isNotBlank())
                                Text("Frame: ${v.framingTip}", color = Paper.copy(alpha = 0.85f), fontSize = 13.sp)
                            if (v.bestSpot.isNotBlank())
                                Text("Move: ${v.bestSpot}", color = Paper.copy(alpha = 0.85f), fontSize = 13.sp)
                        }
                    }
                }
            }

            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    guidance,
                    color = if (aligned) Amber else Paper,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { runScan() },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Paper.copy(alpha = 0.15f),
                        contentColor = Paper
                    )
                ) {
                    Text(if (lockedTarget == null) "Scan ✦" else "Re-scan")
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (aligned) Amber else Color.DarkGray,
                        contentColor = if (aligned) Ink else Paper.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.size(74.dp)
                ) {
                    Text("✦", fontSize = 28.sp)
                }

                TextButton(onClick = {
                    lockedTarget = null
                    scanning = false
                    status = "tap scan"
                    visionScan = null
                }) {
                    Text("Reset", color = Paper.copy(alpha = 0.7f), fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
fun CompositionOverlay(result: CompositionResult?, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height

        val grid = Color.White.copy(alpha = 0.14f)
        drawLine(grid, Offset(w / 3, 0f), Offset(w / 3, h))
        drawLine(grid, Offset(2 * w / 3, 0f), Offset(2 * w / 3, h))
        drawLine(grid, Offset(0f, h / 3), Offset(w, h / 3))
        drawLine(grid, Offset(0f, 2 * h / 3), Offset(w, 2 * h / 3))

        val r = result ?: return@Canvas
        if (!r.hasSubject) return@Canvas

        val sb = r.subjectBox
        drawRect(
            color = Color.White.copy(alpha = 0.65f),
            topLeft = Offset(sb.left * w, sb.top * h),
            size = Size(sb.width * w, sb.height * h),
            style = Stroke(2f)
        )

        val tb = r.targetFrame
        val dash = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
        drawRect(
            color = Amber,
            topLeft = Offset(tb.left * w, tb.top * h),
            size = Size(tb.width * w, tb.height * h),
            style = Stroke(width = 3.5f, pathEffect = dash)
        )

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
