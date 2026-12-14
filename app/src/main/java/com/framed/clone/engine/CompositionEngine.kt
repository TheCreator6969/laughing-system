package com.framed.clone.engine

import kotlin.math.abs

data class RectF(
    val left: Float, val top: Float,
    val right: Float, val bottom: Float
) {
    val width get() = right - left
    val height get() = bottom - top
    val cx get() = (left + right) / 2f
    val cy get() = (top + bottom) / 2f
}

data class CompositionResult(
    val score: Float,
    val subjectCenterX: Float,
    val subjectCenterY: Float,
    val ruleOfThirdsHit: Boolean,
    val suggestion: String,
    val subjectBox: RectF,
    val targetBox: RectF
)

object CompositionEngine {
    private val thirdsX = floatArrayOf(1f / 3f, 2f / 3f)
    private val thirdsY = floatArrayOf(1f / 3f, 2f / 3f)

    fun analyze(subject: RectF?): CompositionResult {
        if (subject == null) {
            val empty = RectF(0f, 0f, 0f, 0f)
            return CompositionResult(0f, 0.5f, 0.5f, false, "point at a subject", empty, empty)
        }
        val box = subject
        val cx = box.cx
        val cy = box.cy

        val nearestTx = thirdsX.minBy { abs(it - cx) }
        val nearestTy = thirdsY.minBy { abs(it - cy) }
        val dist = abs(nearestTx - cx) + abs(nearestTy - cy)
        val thirdsHit = dist < 0.06f

        val area = box.width * box.height
        val sizeScore = when {
            area < 0.04f -> 0.4f
            area > 0.45f -> 0.5f
            else -> 0.9f
        }
        val thirdsScore = if (thirdsHit) 1f else (1f - dist.coerceAtMost(0.4f) * 2f)
        val score = (thirdsScore * 0.55f + sizeScore * 0.45f).coerceIn(0f, 1f)

        val dx = nearestTx - cx
        val dy = nearestTy - cy
        val suggestion = buildString {
            if (abs(dx) > 0.07f) append(if (dx > 0) "shift right " else "shift left ")
            if (abs(dy) > 0.07f) append(if (dy > 0) "tilt up" else "tilt down")
            if (isEmpty()) append("locked — fire")
        }

        return CompositionResult(
            score = score,
            subjectCenterX = cx,
            subjectCenterY = cy,
            ruleOfThirdsHit = thirdsHit,
            suggestion = suggestion,
            subjectBox = box,
            targetBox = RectF(
                nearestTx - box.width / 2f,
                nearestTy - box.height / 2f,
                nearestTx + box.width / 2f,
                nearestTy + box.height / 2f
            )
        )
    }

    fun arrowVector(res: CompositionResult): Pair<Float, Float> {
        val dx = res.targetBox.cx - res.subjectCenterX
        val dy = res.targetBox.cy - res.subjectCenterY
        val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(0.0001f)
        return (dx / len) to (dy / len)
    }
}
