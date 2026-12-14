package com.framed.clone.engine

import android.graphics.Bitmap
import android.graphics.ImageFormat
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

class FrameAnalyzer(
    private val scope: CoroutineScope,
    private val detector: SubjectDetector,
    private val onResult: (CompositionResult) -> Unit
) : ImageAnalysis.Analyzer {

    private val busy = AtomicBoolean(false)
    private var lastRun = 0L
    private val intervalMs = 400L

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastRun < intervalMs || !busy.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        lastRun = now

        val mi = imageProxy.image
        val rotation = imageProxy.imageInfo.rotationDegrees
        if (mi == null || mi.format != ImageFormat.YUV_420_888) {
            imageProxy.close()
            busy.set(false)
            return
        }
        val bmp = mi.toLumaBitmap(320)
        imageProxy.close()

        if (bmp == null) {
            busy.set(false)
            return
        }

        scope.launch(Dispatchers.Default) {
            try {
                val box = detector.detectLargest(bmp, rotation)
                onResult(CompositionEngine.analyze(box))
            } finally {
                busy.set(false)
            }
        }
    }

    private fun android.media.Image.toLumaBitmap(targetW: Int): Bitmap? {
        val plane = planes[0]
        val buf: ByteBuffer = plane.buffer
        val rs = plane.rowStride
        val ps = plane.pixelStride
        val w = width
        val h = height
        val y = ByteArray(buf.remaining())
        buf.get(y)

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * h)
        for (r in 0 until h) {
            val off = r * rs
            for (c in 0 until w) {
                val v = y[off + c * ps].toInt() and 0xFF
                px[r * w + c] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return if (w > targetW) Bitmap.createScaledBitmap(bmp, targetW, h * targetW / w, true) else bmp
    }
}
