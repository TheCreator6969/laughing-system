package com.framed.clone.engine
data class RectF(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left; val height get() = bottom - top
    val cx get() = (left + right) / 2f; val cy get() = (top + bottom) / 2f
}
data class CompositionResult(val score: Float, val suggestion: String)
object CompositionEngine {
    fun analyze(subject: RectF?): CompositionResult {
        val b = subject ?: RectF(0.4f, 0.4f, 0.6f, 0.6f)
        return CompositionResult(0.7f, if (b.cx > 0.6f) "shift left" else "shift right")
    }
}
