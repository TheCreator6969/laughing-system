package com.framed.clone.engine

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

class FrameAnalyzer(
    private val scope: CoroutineScope,
    private val detector: SubjectDetector,
    private val onResult: (CompositionResult) -> Unit
) : ImageAnalysis.Analyzer {

    private val busy = AtomicBoolean(false)
    private var lastRun = 0L
    private val intervalMs = 350L

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastRun < intervalMs || !busy.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        lastRun = now

        val mediaImage = imageProxy.image
        val rotation = imageProxy.imageInfo.rotationDegrees
        if (mediaImage == null) {
            imageProxy.close()
            busy.set(false)
            return
        }

        scope.launch(Dispatchers.Default) {
            try {
                val box = detector.detect(mediaImage, rotation)
                onResult(CompositionEngine.analyze(box))
            } catch (_: Exception) {
                onResult(CompositionEngine.analyze(null))
            } finally {
                imageProxy.close()
                busy.set(false)
            }
        }
    }
}
