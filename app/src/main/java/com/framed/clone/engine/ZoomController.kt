package com.framed.clone.engine

import kotlin.math.pow

/**
 * Computes target zoom ratio from subject box area.
 * Goal: subject fills ~22% of frame area when locked.
 * Clamped to camera min/max zoom.
 */
object ZoomController {

    fun targetZoom(subjectBox: RectF, minZoom: Float, maxZoom: Float): Float {
        val area = subjectBox.width * subjectBox.height
        if (area <= 0.001f) return 1f
        val idealArea = 0.22f
        val factor = kotlin.math.sqrt(idealArea / area).coerceIn(0.5f, 2.5f)
        return (factor * 1.0f).coerceIn(minZoom, maxZoom)
    }

    fun smooth(current: Float, target: Float, factor: Float = 0.15f): Float =
        current + (target - current) * factor
}
