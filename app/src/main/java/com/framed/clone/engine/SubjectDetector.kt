package com.framed.clone.engine

import android.content.Context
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
            .enableMultipleObjects().enableClassification().build()
    )
    private val faceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.08f)
            .build()
    )

    suspend fun detect(mediaImage: Image, rotationDegrees: Int): RectF? {
        val face = detectFace(mediaImage, rotationDegrees)
        if (face != null) return face
        return detectObject(mediaImage, rotationDegrees)
    }

    private suspend fun detectFace(image: Image, rot: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            faceDetector.process(InputImage.fromMediaImage(image, rot))
                .addOnSuccessListener { faces ->
                    if (faces.isEmpty()) { cont.resume(null); return@addOnSuccessListener }
                    val (w, h) = upright(image, rot)
                    val best = faces.maxBy { it.boundingBox.width() * it.boundingBox.height() }
                    val b = best.boundingBox
                    cont.resume(
                        RectF(
                            ((b.left - b.width() * 0.9f) / w).coerceIn(0f, 1f),
                            ((b.top - b.height() * 0.5f) / h).coerceIn(0f, 1f),
                            ((b.right + b.width() * 0.9f) / w).coerceIn(0f, 1f),
                            ((b.bottom + b.height() * 2.5f) / h).coerceIn(0f, 1f)
                        )
                    )
                }
                .addOnFailureListener { cont.resume(null) }
        }

    private suspend fun detectObject(image: Image, rot: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            objectDetector.process(InputImage.fromMediaImage(image, rot))
                .addOnSuccessListener { objects ->
                    val (w, h) = upright(image, rot)
                    val valid = objects.filter { obj ->
                        val bb = obj.boundingBox
                        val area = (bb.width() / w) * (bb.height() / h)
                        val conf = obj.labels.maxByOrNull { it.confidence }?.confidence ?: 0f
                        area in 0.03f..0.70f && conf > 0.65f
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

    private fun upright(image: Image, rot: Int): Pair<Float, Float> {
        val w = image.width.toFloat()
        val h = image.height.toFloat()
        return if (rot == 90 || rot == 270) h to w else w to h
    }

    fun close() {
        objectDetector.close()
        faceDetector.close()
    }
}
