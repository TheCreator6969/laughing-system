package com.framed.clone.engine

import android.content.Context
import android.media.Image
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class SubjectDetector(context: Context) {

    private val poseDetector = PoseDetection.getClient(
        PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
            .build()
    )

    suspend fun detect(mediaImage: Image, rotationDegrees: Int): RectF? {
        val poseBox = detectPoseBody(mediaImage, rotationDegrees)
        if (poseBox != null) return poseBox
        return null
    }

    private suspend fun detectPoseBody(image: Image, rot: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            poseDetector.process(InputImage.fromMediaImage(image, rot))
                .addOnSuccessListener { pose ->
                    val landmarks = pose.allPoseLandmarks.filter {
                        it.inFrameLikelihood > 0.35f
                    }
                    if (landmarks.size < 5) {
                        cont.resume(null)
                        return@addOnSuccessListener
                    }

                    val (w, h) = upright(image, rot)
                    val minX = landmarks.minOf { it.position.x } / w
                    val maxX = landmarks.maxOf { it.position.x } / w
                    val minY = landmarks.minOf { it.position.y } / h
                    val maxY = landmarks.maxOf { it.position.y } / h

                    // expand slightly for head/feet margin
                    val padX = (maxX - minX) * 0.15f
                    val padTop = (maxY - minY) * 0.12f
                    val padBottom = (maxY - minY) * 0.18f

                    cont.resume(
                        RectF(
                            (minX - padX).coerceIn(0f, 1f),
                            (minY - padTop).coerceIn(0f, 1f),
                            (maxX + padX).coerceIn(0f, 1f),
                            (maxY + padBottom).coerceIn(0f, 1f)
                        )
                    )
                }
                .addOnFailureListener { cont.resume(null) }
        }

    private fun upright(image: Image, rot: Int): Pair<Float, Float> {
        val w = image.width.toFloat()
        val h = image.height.toFloat()
        return if (rot == 90 || rot == 270) h to w else w to h
    }

    fun close() = poseDetector.close()
}
