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
            .enableMultipleObjects().enableClassification().build()
    )
    suspend fun detectLargest(bitmap: Bitmap): RectF? = suspendCancellableCoroutine { cont ->
        detector.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { objects ->
                if (objects.isEmpty()) { cont.resume(null); return@addOnSuccessListener }
                val w = bitmap.width.toFloat(); val h = bitmap.height.toFloat()
                val best = objects.maxBy { it.boundingBox.width() * it.boundingBox.height() }
                val bb = best.boundingBox
                cont.resume(RectF(bb.left/w, bb.top/h, bb.right/w, bb.bottom/h))
            }
            .addOnFailureListener { cont.resume(null) }
    }
    fun close() = detector.close()
}
