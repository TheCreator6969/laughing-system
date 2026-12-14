package com.framed.clone.engine
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
class FrameAnalyzer(private val onResult: (CompositionResult) -> Unit) : ImageAnalysis.Analyzer {
    override fun analyze(image: ImageProxy) {
        image.close()
        onResult(CompositionEngine.analyze(null))
    }
}
