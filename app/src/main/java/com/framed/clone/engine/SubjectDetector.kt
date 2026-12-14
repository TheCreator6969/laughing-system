package com.framed.clone.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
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
            .setMinFaceSize(0.12f)
            .build()
    )

    suspend fun detectLargest(bitmap: Bitmap, rotationDegrees: Int): RectF? {
        val faceBox = detectFace(bitmap, rotationDegrees)
        val objectBox = detectObject(bitmap, rotationDegrees)
        return when {
            faceBox != null && objectBox != null -> {
                // prefer face-centered subject if reasonable
                if (faceBox.width * faceBox.height > 0.015f) faceBox else objectBox
            }
            faceBox != null -> faceBox
            objectBox != null -> objectBox
            else -> null
        }
    }

    private suspend fun detectFace(bitmap: Bitmap, rot: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, rot)
            faceDetector.process(image)
                .addOnSuccessListener { faces ->
                    if (faces.isEmpty()) { cont.resume(null); return@addOnSuccessListener }
                    val w = bitmap.width.toFloat()
                    val h = bitmap.height.toFloat()
                    val swapped = rot == 90 || rot == 270
                    val normW = if (swapped) h else w
                    val normH = if (swapped) w else h

                    val best = faces.maxBy { f ->
                        f.boundingBox.width() * f.boundingBox.height()
                    }
                    val b = best.boundingBox
                    // expand face box to approximate upper-body subject
                    val left = (b.left - b.width() * 0.8f) / normW
                    val top = (b.top - b.height() * 0.4f) / normH
                    val right = (b.right + b.width() * 0.8f) / normW
                    val bottom = (b.bottom + b.height() * 2.2f) / normH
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

    private suspend fun detectObject(bitmap: Bitmap, rot: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, rot)
            objectDetector.process(image)
                .addOnSuccessListener { objects ->
                    val w = bitmap.width.toFloat()
                    val h = bitmap.height.toFloat()
                    val swapped = rot == 90 || rot == 270
                    val normW = if (swapped) h else w
                    val normH = if (swapped) w else h

                    val valid = objects.filter { obj ->
                        val bb = obj.boundingBox
                        val area = (bb.width().toFloat() / normW) * (bb.height().toFloat() / normH)
                        val hasLabel = obj.labels.isNotEmpty()
                        area > 0.025f && area < 0.75f && (hasLabel || area > 0.10f)
                    }
                    if (valid.isEmpty()) { cont.resume(null); return@addOnSuccessListener }

                    val best = valid.maxBy { it.boundingBox.width() * it.boundingBox.height() }
                    val bb = best.boundingBox
                    cont.resume(
                        RectF(
                            (bb.left / normW).coerceIn(0f, 1f),
                            (bb.top / normH).coerceIn(0f, 1f),
                            (bb.right / normW).coerceIn(0f, 1f),
                            (bb.bottom / normH).coerceIn(0f, 1f)
                        )
                    )
                }
                .addOnFailureListener { cont.resume(null) }
        }

    fun close() {
        objectDetector.close()
        faceDetector.close()
    }
}
