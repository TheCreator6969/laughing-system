package com.framed.clone.engine

import android.content.Context
import android.graphics.Rect
import android.media.Image
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class SubjectDetector(context: Context) {

    private val objectDetector = ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
    )

    private val faceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.08f)
            .build()
    )

    /**
     * Feeds real YUV mediaImage directly to ML Kit (full color, no luma hack).
     * Face has strict priority; object detection only used when no face.
     */
    suspend fun detect(mediaImage: Image, rotationDegrees: Int): RectF? {
        val faceBox = detectFace(mediaImage, rotationDegrees)
        if (faceBox != null) return faceBox
        return detectObject(mediaImage, rotationDegrees)
    }

    private suspend fun detectFace(image: Image, rot: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            val input = InputImage.fromMediaImage(image, rot)
            faceDetector.process(input)
                .addOnSuccessListener { faces ->
                    if (faces.isEmpty()) { cont.resume(null); return@addOnSuccessListener }
                    // ML Kit coords are in upright rotated image space
                    val upright = uprightSize(image, rot)
                    val w = upright.first
                    val h = upright.second

                    val best = faces.maxBy { f ->
                        f.boundingBox.width() * f.boundingBox.height()
                    }
                    val b = best.boundingBox
                    // expand face to human subject box
                    val left = (b.left - b.width() * 0.9f) / w
                    val top = (b.top - b.height() * 0.5f) / h
                    val right = (b.right + b.width() * 0.9f) / w
                    val bottom = (b.bottom + b.height() * 2.5f) / h
                    cont.resume(
                        RectF(
                            left.coerceIn(0f, 1f),
                            top.coerceIn(0f, 1f),
                            right.coerceIn(0f, 1f),
                            bottom.coerceIn(0f, 1f)
                        )
                    )
                }
                .addOnFailureListener { cont.resume(null) }
        }

    private suspend fun detectObject(image: Image, rot: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            val input = InputImage.fromMediaImage(image, rot)
            objectDetector.process(input)
                .addOnSuccessListener { objects ->
                    val upright = uprightSize(image, rot)
                    val w = upright.first.toFloat()
                    val h = upright.second.toFloat()

                    val valid = objects.filter { obj ->
                        val bb = obj.boundingBox
                        val area = (bb.width() / w) * (bb.height() / h)
                        val topLabel = obj.labels.maxByOrNull { it.confidence }
                        val confident = topLabel != null && topLabel.confidence > 0.65f
                        area in 0.03f..0.70f && confident
                    }
                    if (valid.isEmpty()) { cont.resume(null); return@addOnSuccessListener }

                    val best = valid.maxBy { it.boundingBox.width() * it.boundingBox.height() }
                    val bb = best.boundingBox
                    cont.resume(
                        RectF(
                            (bb.left / w).coerceIn(0f, 1f),
                            (bb.top / h).coerceIn(0f, 1f),
                            (bb.right / w).coerceIn(0f, 1f),
                            (bb.bottom / h).coerceIn(0f, 1f)
                        )
                    )
                }
                .addOnFailureListener { cont.resume(null) }
        }

    private fun uprightSize(image: Image, rot: Int): Pair<Int, Int> {
        val w = image.width
        val h = image.height
        return if (rot == 90 || rot == 270) h to w else w to h
    }

    fun close() {
        objectDetector.close()
        faceDetector.close()
    }
}
