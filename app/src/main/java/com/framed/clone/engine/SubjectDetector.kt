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

    private val faceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.06f)
            .build()
    )

    private val objectDetector = ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
    )

    suspend fun detect(mediaImage: Image, rotationDegrees: Int): RectF? {
        // Face/person has strict priority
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

                    // Expand face box to approximate head-to-knee person box
                    val left = (b.left - b.width() * 0.85f) / w
                    val top = (b.top - b.height() * 0.45f) / h
                    val right = (b.right + b.width() * 0.85f) / w
                    val bottom = (b.bottom + b.height() * 2.6f) / h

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
            objectDetector.process(InputImage.fromMediaImage(image, rot))
                .addOnSuccessListener { objects ->
                    val (w, h) = upright(image, rot)
                    val valid = objects.filter { obj ->
                        val bb = obj.boundingBox
                        val area = (bb.width() / w) * (bb.height() / h)
                        val label = obj.labels.maxByOrNull { it.confidence }
                        val conf = label?.confidence ?: 0f
                        val isPerson = label?.text?.contains("person", ignoreCase = true) == true
                        area in 0.04f..0.65f && (conf > 0.78f || isPerson)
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
        faceDetector.close()
        objectDetector.close()
    }
}
