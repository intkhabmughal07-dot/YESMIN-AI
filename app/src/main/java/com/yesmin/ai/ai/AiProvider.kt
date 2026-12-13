package com.yesmin.ai.ai

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class AiException(msg: String) : Exception(msg)
class Attachment(val mime: String, val bytes: ByteArray)
data class AiTurn(val role: String, val text: String)           // role: "user" | "model"
data class AiRequest(
    val system: String, val history: List<AiTurn>, val attachments: List<Attachment> = emptyList(),
    val temperature: Float = 0.9f, val maxTokens: Int = 2048, val webSearch: Boolean = false
)

/** Implement this interface to plug in another model provider later (OpenAI, Claude, local, ...). */
interface AiProvider {
    val id: String
    val name: String
    suspend fun listModels(apiKey: String): List<String>
    suspend fun generate(apiKey: String, model: String, req: AiRequest): String
}

object Providers {
    val all: List<AiProvider> = listOf(GeminiProvider)
    fun get(id: String): AiProvider = all.firstOrNull { it.id == id } ?: all.first()
}

object GeminiProvider : AiProvider {
    override val id = "gemini"
    override val name = "Google Gemini"
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

    private fun http(url: String, key: String, body: String?): String {
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = if (body == null) "GET" else "POST"
            c.connectTimeout = 15000; c.readTimeout = 90000
            c.setRequestProperty("x-goog-api-key", key)          // header, not URL: keeps key out of logs
            c.setRequestProperty("Content-Type", "application/json")
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault(text.take(200))
                throw AiException("Gemini error $code: $msg")
            }
            return text
        } catch (e: IOException) { throw AiException("Network error: ${e.message}") }
    }

    override suspend fun listModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val arr = JSONObject(http("$BASE/models?pageSize=200", apiKey, null)).optJSONArray("models") ?: JSONArray()
        (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { m -> m.optJSONArray("supportedGenerationMethods")?.toString()?.contains("generateContent") == true }
            .map { it.getString("name").removePrefix("models/") }
            .filter { it.startsWith("gemini") }.sorted()
    }

    override suspend fun generate(apiKey: String, model: String, req: AiRequest): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", req.system))))
        val contents = JSONArray()
        req.history.forEachIndexed { i, t ->
            val parts = JSONArray().put(JSONObject().put("text", t.text))
            if (i == req.history.lastIndex) req.attachments.forEach {
                parts.put(JSONObject().put("inline_data", JSONObject()
                    .put("mime_type", it.mime).put("data", Base64.encodeToString(it.bytes, Base64.NO_WRAP))))
            }
            contents.put(JSONObject().put("role", if (t.role == "user") "user" else "model").put("parts", parts))
        }
        root.put("contents", contents)
        root.put("generationConfig", JSONObject().put("temperature", req.temperature.toDouble()).put("maxOutputTokens", req.maxTokens))
        if (req.webSearch) root.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))

        val res = JSONObject(http("$BASE/models/$model:generateContent", apiKey, root.toString()))
        val cands = res.optJSONArray("candidates")
        if (cands == null || cands.length() == 0) {
            val reason = res.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            throw AiException(if (reason.isNotBlank()) "Request blocked by Gemini safety filter ($reason)." else "Gemini returned no answer.")
        }
        val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
        (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }.trim()
    }
}
