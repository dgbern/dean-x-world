package com.deanxworld.data.imagination

import com.deanxworld.data.prophet.GeminiProphetRepository
import com.deanxworld.data.prophet.GeminiProtocol
import com.deanxworld.domain.imagination.ImaginationMind
import com.deanxworld.domain.imagination.MindException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Phase 8B: one Gemini Flash-Lite call per thought. Deliberately its own small client with no
 * retries and no shared state: a rate limit here rests only the imagination mind, never the
 * Prophet's chat or research (their quota bookkeeping lives in [GeminiProphetRepository]).
 */
class GeminiImaginationMind(private val apiKey: String, private val model: String = GeminiProphetRepository.LITE) : ImaginationMind {
    override suspend fun imagine(system: String, prompt: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject()
                .put("temperature", 1.0)
                .put("maxOutputTokens", 1400)
                .put("responseMimeType", "application/json")
                .put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal")))
        val conn = try {
            (URL(GeminiProphetRepository.endpoint(model)).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("X-goog-api-key", apiKey)
            }
        } catch (e: IOException) { throw MindException(MindException.Kind.NETWORK, "no connection") }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val err = runCatching { JSONObject(text).optJSONObject("error") }.getOrNull()
                if (code == 429) {
                    GeminiProphetRepository.quotaRetryMs(err)?.let { throw MindException(MindException.Kind.QUOTA_DAY, "daily quota", it) }
                    throw MindException(MindException.Kind.BUSY, "rate limited")
                }
                if (code == 503 || code == 500) throw MindException(MindException.Kind.BUSY, "busy")
                throw MindException(MindException.Kind.BAD_REPLY, "HTTP $code")
            }
            runCatching { GeminiProtocol.replyText(text) }.getOrElse { throw MindException(MindException.Kind.BAD_REPLY, "unreadable reply") }
        } catch (e: IOException) {
            throw MindException(MindException.Kind.NETWORK, "network")
        } finally {
            conn.disconnect()
        }
    }
}
