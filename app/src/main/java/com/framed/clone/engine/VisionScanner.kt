package com.framed.clone.engine

import android.graphics.Bitmap
import android.util.Base64
import com.framed.clone.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class SceneScan(
    val subject: String,
    val framingTip: String,
    val bestSpot: String,
    val shotIdea: String
)

object VisionScanner {

    private const val URL_TEMPLATE =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent"

    private const val PROMPT =
        "You are Framed, an elite photography coach. Analyze this scene for composition. " +
        "Return ONLY valid JSON with keys: " +
        "subject (string: what the main subject is), " +
        "framingTip (string: one short rule-of-thirds or framing move), " +
        "bestSpot (string: where the photographer should move/tilt/zoom), " +
        "shotIdea (string: one crisp creative shot idea). " +
        "No markdown, no extra text."

    suspend fun scan(bitmap: Bitmap): SceneScan? = withContext(Dispatchers.IO) {
        val key = BuildConfig.GEMINI_API_KEY
        if (key.isBlank()) return@withContext null

        try {
            val w = 640
            val h = (bitmap.height * (w.toFloat() / bitmap.width)).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 75, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

            val body = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", PROMPT) })
                            put(JSONObject().apply {
                                put("inline_data", JSONObject().apply {
                                    put("mime_type", "image/jpeg")
                                    put("data", b64)
                                })
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                    put("responseMimeType", "application/json")
                })
            }

            val conn = (URL("$URL_TEMPLATE?key=$key").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 30000
                readTimeout = 30000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream.bufferedReader().readText()
            if (code !in 200..299) return@withContext null

            val root = JSONObject(text)
            val content = root
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            val clean = content.substring(content.indexOf('{'), content.lastIndexOf('}') + 1)
            val obj = JSONObject(clean)
            SceneScan(
                subject = obj.optString("subject"),
                framingTip = obj.optString("framingTip"),
                bestSpot = obj.optString("bestSpot"),
                shotIdea = obj.optString("shotIdea")
            )
        } catch (_: Exception) {
            null
        }
    }
}
