package com.framed.clone.engine
import android.graphics.Bitmap
import android.graphics.ImageFormat
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.*
import java.nio.ByteBuffer
class FrameAnalyzer(
    private val scope: CoroutineScope,
    private val detector: SubjectDetector,
    private val onResult: (CompositionResult) -> Unit
) : ImageAnalysis.Analyzer {
    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mi = imageProxy.image
        if (mi == null || mi.format != ImageFormat.YUV_420_888) { imageProxy.close(); return }
        val bmp = mi.toLumaBitmap(320)
        imageProxy.close()
        if (bmp == null) return
        scope.launch(Dispatchers.Default) {
            onResult(CompositionEngine.analyze(detector.detectLargest(bmp)))
        }
    }
    private fun android.media.Image.toLumaBitmap(tw: Int): Bitmap? {
        val plane = planes[0]; val buf: ByteBuffer = plane.buffer
        val rs = plane.rowStride; val ps = plane.pixelStride
        val w = width; val h = height
        val y = ByteArray(buf.remaining()); buf.get(y)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * h)
        for (r in 0 until h) { val off = r * rs
            for (c in 0 until w) {
                val v = y[off + c * ps].toInt() and 0xFF
                px[r * w + c] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return if (w > tw) Bitmap.createScaledBitmap(bmp, tw, h * tw / w, true) else bmp
    }
}
