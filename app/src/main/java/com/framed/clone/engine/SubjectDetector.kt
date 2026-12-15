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
            .setMinFaceSize(0.05f)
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
        val faceCandidates = detectFaces(mediaImage, rotationDegrees)
        val objectCandidates = detectObjects(mediaImage, rotationDegrees)
        val all = faceCandidates + objectCandidates
        if (all.isEmpty()) return null

        // Score by area, prefer foreground large subject, reject skinny strips
        return all
            .filter { r ->
                val w = r.width
                val h = r.height
                val area = w * h
                val aspect = if (h > 0.001f) w / h else 0f
                area in 0.035f..0.65f &&
                    w > 0.12f && h > 0.15f &&
                    aspect in 0.35f..2.4f
            }
            .maxByOrNull { it.width * it.height }
    }

    private suspend fun detectFaces(image: Image, rot: Int): List<RectF> =
        suspendCancellableCoroutine { cont ->
            faceDetector.process(InputImage.fromMediaImage(image, rot))
                .addOnSuccessListener { faces ->
                    if (faces.isEmpty()) { cont.resume(emptyList()); return@addOnSuccessListener }
                    val (w, h) = upright(image, rot)
                    val out = faces.map { f ->
                        val b = f.boundingBox
                        RectF(
                            ((b.left - b.width() * 0.9f) / w).coerceIn(0f, 1f),
                            ((b.top - b.height() * 0.5f) / h).coerceIn(0f, 1f),
                            ((b.right + b.width() * 0.9f) / w).coerceIn(0f, 1f),
                            ((b.bottom + b.height() * 2.4f) / h).coerceIn(0f, 1f)
                        )
                    }
                    cont.resume(out)
                }
                .addOnFailureListener { cont.resume(emptyList()) }
        }

    private suspend fun detectObjects(image: Image, rot: Int): List<RectF> =
        suspendCancellableCoroutine { cont ->
            objectDetector.process(InputImage.fromMediaImage(image, rot))
                .addOnSuccessListener { objects ->
                    val (w, h) = upright(image, rot)
                    val out = objects.mapNotNull { obj ->
                        val bb = obj.boundingBox
                        val area = (bb.width() / w) * (bb.height() / h)
                        val label = obj.labels.maxByOrNull { it.confidence }
                        val conf = label?.confidence ?: 0f
                        val isPerson = label?.text?.contains("person", ignoreCase = true) == true
                        if (area in 0.035f..0.65f && (conf > 0.45f || isPerson || area > 0.08f)) {
                            RectF(
                                (bb.left / w).coerceIn(0f, 1f),
                                (bb.top / h).coerceIn(0f, 1f),
                                (bb.right / w).coerceIn(0f, 1f),
                                (bb.bottom / h).coerceIn(0f, 1f)
                            )
                        } else null
                    }
                    cont.resume(out)
                }
                .addOnFailureListener { cont.resume(emptyList()) }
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
