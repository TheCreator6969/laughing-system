package com.framed.clone.engine

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class SubjectDetector(context: Context) {
    private val detector = ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
    )

    suspend fun detectLargest(bitmap: Bitmap, rotationDegrees: Int): RectF? =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, rotationDegrees)
            detector.process(image)
                .addOnSuccessListener { objects ->
                    val w = bitmap.width.toFloat()
                    val h = bitmap.height.toFloat()

                    // Filter noise: require a classification label or solid area
                    val valid = objects.filter { obj ->
                        val bb = obj.boundingBox
                        val area = (bb.width().toFloat() / w) * (bb.height().toFloat() / h)
                        val hasLabel = obj.labels.isNotEmpty()
                        area > 0.025f && area < 0.75f && (hasLabel || area > 0.08f)
                    }

                    if (valid.isEmpty()) {
                        cont.resume(null)
                        return@addOnSuccessListener
                    }

                    val best = valid.maxBy {
                        it.boundingBox.width() * it.boundingBox.height()
                    }
                    val bb = best.boundingBox

                    // ML Kit with InputImage.fromBitmap(bitmap, rotationDegrees)
                    // already rotates the bounding box into upright coordinates
                    // relative to the rotated bitmap. Since we pass rotationDegrees,
                    // width/height are swapped when 90/270.
                    val swapped = rotationDegrees == 90 || rotationDegrees == 270
                    val normW = if (swapped) h else w
                    val normH = if (swapped) w else h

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

    fun close() = detector.close()
}
