package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Direct pass-through Gemini REST client strictly for end-user BYOK (Bring Your Own Key) mode.
 * When a power user supplies their own Gemini API key in Settings, requests go directly to
 * Google's Gemini endpoint billed to the user's own account ($0 cost to the developer).
 * Standard Free / Pro / Credit Pack users continue routing via Firebase AI Logic (`Firebase.ai`).
 */
object ByokGeminiClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 55_000

    /**
     * Generates structured estimate JSON using the user's own Gemini API key.
     */
    suspend fun generateStructuredEstimateJson(
        apiKey: String,
        modelName: String,
        promptText: String,
        bitmaps: List<Bitmap>
    ): String = withContext(Dispatchers.IO) {
        val parts = JSONArray()
        bitmaps.forEach { bmp ->
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", bitmapToJpegBase64(bmp))
                )
            )
        }
        parts.put(JSONObject().put("text", promptText))

        val body = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts)
                )
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", buildEstimateJsonSchema())
            )

        val responseJson = executePost(apiKey, modelName, body)
        extractFirstTextPart(responseJson)
            ?: throw IOException("BYOK Gemini returned an empty JSON response.")
    }

    /**
     * Generates a Quote Scope Advisor reply using a sliding context window and the user's API key.
     */
    suspend fun generateAdvisorReply(
        apiKey: String,
        modelName: String,
        systemContext: String,
        historyTurns: List<Pair<String, String>>,
        userMessage: String
    ): String = withContext(Dispatchers.IO) {
        val contents = JSONArray()
        historyTurns.forEach { (role, text) ->
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
        )

        val body = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemContext))
                )
            )
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("maxOutputTokens", 512)
                    .put("temperature", 0.35)
            )

        val responseJson = executePost(apiKey, modelName, body)
        extractFirstTextPart(responseJson)
            ?: throw IOException("BYOK Gemini returned an empty advisor reply.")
    }

    /**
     * Generates an edited "Before & After" finish preview image using the user's own API key.
     */
    suspend fun generateEditedImage(
        apiKey: String,
        modelName: String,
        inputBitmap: Bitmap?,
        editInstruction: String
    ): Bitmap? = withContext(Dispatchers.IO) {
        val parts = JSONArray()
        if (inputBitmap != null) {
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", bitmapToJpegBase64(inputBitmap))
                )
            )
        }
        parts.put(JSONObject().put("text", editInstruction))

        val body = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts)
                )
            )
            .put(
                "generationConfig",
                JSONObject().put("responseModalities", JSONArray().put("IMAGE"))
            )

        val responseJson = executePost(apiKey, modelName, body)
        extractFirstImagePart(responseJson)
    }

    private fun executePost(
        apiKey: String,
        modelName: String,
        payload: JSONObject
    ): JSONObject {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            throw IllegalStateException("BYOK API key is blank.")
        }
        val endpoint = URL("$BASE_URL/$modelName:generateContent")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", trimmedKey)
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }
            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()

            if (statusCode == 429) {
                throw IOException("HTTP 429 RESOURCE_EXHAUSTED: $raw")
            }
            if (statusCode !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw IOException("HTTP $statusCode ${errMsg.ifBlank { "BYOK Gemini error" }}")
            }
            return JSONObject(raw)
        } finally {
            conn.disconnect()
        }
    }

    private fun extractFirstTextPart(root: JSONObject): String? {
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val text = parts.optJSONObject(i)?.optString("text").orEmpty()
            if (text.isNotBlank()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(text)
            }
        }
        return sb.toString().takeIf { it.isNotBlank() }
    }

    private fun extractFirstImagePart(root: JSONObject): Bitmap? {
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val inlineData = part.optJSONObject("inlineData")
                ?: part.optJSONObject("inline_data")
                ?: continue
            val b64 = inlineData.optString("data")
            if (b64.isNotBlank()) {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) return bmp
            }
        }
        return null
    }

    private fun bitmapToJpegBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun buildEstimateJsonSchema(): JSONObject {
        val lineItemProps = JSONObject()
            .put("name", JSONObject().put("type", "STRING"))
            .put(
                "category",
                JSONObject()
                    .put("type", "STRING")
                    .put("enum", JSONArray().put("MATERIAL").put("LABOR"))
            )
            .put("skuCode", JSONObject().put("type", "STRING"))
            .put("quantity", JSONObject().put("type", "NUMBER"))
            .put("unit", JSONObject().put("type", "STRING"))
            .put("unitPrice", JSONObject().put("type", "NUMBER"))
            .put("notes", JSONObject().put("type", "STRING"))

        val lineItemSchema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", lineItemProps)
            .put(
                "required",
                JSONArray().put("name").put("category").put("skuCode").put("quantity")
                    .put("unit").put("unitPrice").put("notes")
            )

        val rootProps = JSONObject()
            .put("projectTitle", JSONObject().put("type", "STRING"))
            .put("inferredLengthFt", JSONObject().put("type", "INTEGER"))
            .put("inferredWidthFt", JSONObject().put("type", "INTEGER"))
            .put("inferredCeilingFt", JSONObject().put("type", "INTEGER"))
            .put("surfaceInspectionSummary", JSONObject().put("type", "STRING"))
            .put(
                "lineItems",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", lineItemSchema)
            )
            .put(
                "scopeExclusions",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", JSONObject().put("type", "STRING"))
            )

        return JSONObject()
            .put("type", "OBJECT")
            .put("properties", rootProps)
            .put(
                "required",
                JSONArray()
                    .put("projectTitle")
                    .put("inferredLengthFt")
                    .put("inferredWidthFt")
                    .put("inferredCeilingFt")
                    .put("surfaceInspectionSummary")
                    .put("lineItems")
                    .put("scopeExclusions")
            )
    }
}
