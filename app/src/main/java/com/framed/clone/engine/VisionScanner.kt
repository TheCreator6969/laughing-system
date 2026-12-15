package com.framed.clone.engine

import android.graphics.Bitmap
import android.util.Base64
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

    // Framed's own public proxy worker (from their bundle).
    // If it rejects without app auth, switch USE_DIRECT_GEMINI = true + your key.
    private const val WORKER_URL = "https://framed-vision-proxy.shootframed.workers.dev"
    private const val GEMINI_URL =
        "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"

    private const val USE_DIRECT_GEMINI = false
    private const val GEMINI_KEY = "YOUR_GEMINI_API_KEY"

    private const val SYSTEM_PROMPT =
        "You are Framed, a photography coach. Look at the scene and return STRICT JSON: " +
        "{\"subject\":\"what is the main subject\",\"framingTip\":\"one short rule-of-thirds/composition move\",\"bestSpot\":\"where to move/angle\",\"shotIdea\":\"one crisp idea for the shot\"}. " +
        "No markdown. No extra text."

    suspend fun scan(bitmap: Bitmap): SceneScan? = withContext(Dispatchers.IO) {
        try {
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * 640f / bitmap.height).toInt().coerceAtLeast(1),
                640, true
            )
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 75, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

            val payload = JSONObject().apply {
                put("model", "gemini-2.0-flash")
                put("temperature", 0.2)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", SYSTEM_PROMPT)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", "text")
                                put("text", "Scan this scene and find the shot.")
                            })
                            put(JSONObject().apply {
                                put("type", "image_url")
                                put("image_url", JSONObject().apply {
                                    put("url", "data:image/jpeg;base64,$b64")
                                })
                            })
                        })
                    })
                })
            }

            val endpoint = if (USE_DIRECT_GEMINI) GEMINI_URL else WORKER_URL
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                if (USE_DIRECT_GEMINI) setRequestProperty("Authorization", "Bearer $GEMINI_KEY")
                connectTimeout = 25000
                readTimeout = 25000
                doOutput = true
            }

            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream.bufferedReader().readText()
            if (code !in 200..299) return@withContext null

            val json = JSONObject(body)
            val content = json
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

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
