package com.framed.clone.engine

import kotlin.math.abs
import kotlin.math.hypot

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
    val hasSubject: Boolean,
    val subjectBox: RectF,
    val targetFrame: RectF,
    val alignment: Float,        // 0..1
    val suggestion: String,
    val zoomTarget: Float
)

object CompositionEngine {
    private val thirdsX = floatArrayOf(1f / 3f, 2f / 3f)
    private val thirdsY = floatArrayOf(1f / 3f, 2f / 3f)

    fun empty() = CompositionResult(
        hasSubject = false,
        subjectBox = RectF(0f, 0f, 0f, 0f),
        targetFrame = RectF(0.33f, 0.33f, 0.66f, 0.66f),
        alignment = 0f,
        suggestion = "tap scan",
        zoomTarget = 1f
    )

    /** Computes ideal target frame from current subject box. */
    fun scan(subject: RectF?): CompositionResult {
        if (subject == null || subject.width <= 0f) return empty()

        val cx = subject.cx
        val cy = subject.cy
        val nearestTx = thirdsX.minBy { abs(it - cx) }
        val nearestTy = thirdsY.minBy { abs(it - cy) }

        // target frame keeps same aspect as subject, anchored at thirds
        val w = subject.width.coerceIn(0.18f, 0.6f)
        val h = subject.height.coerceIn(0.18f, 0.75f)
        val target = RectF(
            (nearestTx - w / 2f).coerceIn(0f, 1f - w),
            (nearestTy - h / 2f).coerceIn(0f, 1f - h),
            (nearestTx + w / 2f).coerceIn(w, 1f),
            (nearestTy + h / 2f).coerceIn(h, 1f)
        )

        val dist = hypot(target.cx - cx, target.cy - cy)
        val sizeDiff = abs(target.width - subject.width) + abs(target.height - subject.height)
        val align = (1f - (dist * 2.2f + sizeDiff * 1.5f)).coerceIn(0f, 1f)

        val dx = target.cx - cx
        val dy = target.cy - cy
        val dw = target.width - subject.width

        val parts = mutableListOf<String>()
        if (abs(dx) > 0.04f) parts.add(if (dx > 0) "pan right" else "pan left")
        if (abs(dy) > 0.04f) parts.add(if (dy > 0) "tilt down" else "tilt up")
        if (dw > 0.05f) parts.add("step closer")
        if (dw < -0.05f) parts.add("step back")

        val suggestion = when {
            align >= 0.85f -> "locked — fire"
            parts.isEmpty() -> "hold steady"
            else -> parts.joinToString(" · ")
        }

        val zoomTarget = (0.22f / (subject.width * subject.height).coerceAtLeast(0.01f))
            .let { kotlin.math.sqrt(it).coerceIn(0.8f, 3.0f) }

        return CompositionResult(
            hasSubject = true,
            subjectBox = subject,
            targetFrame = target,
            alignment = align,
            suggestion = suggestion,
            zoomTarget = zoomTarget
        )
    }

    /** Live update: recompute alignment against the locked target frame. */
    fun track(subject: RectF?, lockedTarget: RectF?): CompositionResult {
        if (subject == null || subject.width <= 0f) {
            val t = lockedTarget ?: RectF(0.33f, 0.33f, 0.66f, 0.66f)
            return CompositionResult(
                false, RectF(0f, 0f, 0f, 0f), t, 0f, "find subject", 1f
            )
        }
        val target = lockedTarget ?: return scan(subject)

        val dist = hypot(target.cx - subject.cx, target.cy - subject.cy)
        val sizeDiff = abs(target.width - subject.width) + abs(target.height - subject.height)
        val align = (1f - (dist * 2.2f + sizeDiff * 1.5f)).coerceIn(0f, 1f)

        val dx = target.cx - subject.cx
        val dy = target.cy - subject.cy
        val parts = mutableListOf<String>()
        if (abs(dx) > 0.04f) parts.add(if (dx > 0) "pan right" else "pan left")
        if (abs(dy) > 0.04f) parts.add(if (dy > 0) "tilt down" else "tilt up")

        val suggestion = when {
            align >= 0.85f -> "locked — fire"
            parts.isEmpty() -> "hold steady"
            else -> parts.joinToString(" · ")
        }

        return CompositionResult(true, subject, target, align, suggestion, 1f)
    }

    fun arrowVector(res: CompositionResult): Pair<Float, Float> {
        val dx = res.targetFrame.cx - res.subjectBox.cx
        val dy = res.targetFrame.cy - res.subjectBox.cy
        val len = hypot(dx, dy).coerceAtLeast(0.0001f)
        return (dx / len) to (dy / len)
    }
}
