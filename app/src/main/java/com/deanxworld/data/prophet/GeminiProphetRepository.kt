package com.deanxworld.data.prophet

import com.deanxworld.domain.prophet.ArtifactDraft
import com.deanxworld.domain.prophet.ArtifactRequest
import com.deanxworld.domain.prophet.ChatReply
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.DigestSummary
import com.deanxworld.domain.prophet.ProphetContext
import com.deanxworld.domain.prophet.ProphetRepository
import com.deanxworld.domain.prophet.ResearchAnswer
import com.deanxworld.domain.prophet.ResearchRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Phase 4: the Prophet backed by Gemini (generateContent). Called only from user actions and
 * from ArtifactUseCase, never from the simulation loop. Any failure throws, and
 * FallbackProphetRepository answers with the local Prophet instead.
 */
class GeminiProphetRepository(private val apiKey: String) : ProphetRepository {

    override suspend fun interpret(text: String, context: ProphetContext): Decree =
        GeminiProtocol.parseDecree(call(GeminiProtocol.interpretBody(text, context), INTERPRET_TIMEOUT_MS, listOf(LITE)))

    override suspend fun brief(digest: DigestSummary, context: ProphetContext): String =
        call(GeminiProtocol.briefBody(digest, context), BACKGROUND_TIMEOUT_MS, listOf(LITE, FLASH)).take(1500)

    /** Finished works want the stronger model; when its daily quota is spent, Lite writes them. */
    override suspend fun compose(request: ArtifactRequest): ArtifactDraft =
        GeminiProtocol.parseDraft(call(GeminiProtocol.composeBody(request), COMPOSE_TIMEOUT_MS, listOf(FLASH, LITE)), request)

    override suspend fun extractPreferences(critique: String, subject: String, existing: List<String>): List<String> =
        GeminiProtocol.parseRules(call(GeminiProtocol.preferencesBody(critique, subject, existing), BACKGROUND_TIMEOUT_MS, listOf(LITE, FLASH)))

    /** Phase 5.2: a chat turn. Fast model, minimal thinking, one quick retry, then the offline Prophet. */
    override suspend fun converse(request: ChatRequest): ChatReply =
        GeminiChat.parse(call(GeminiChat.body(request), CHAT_TIMEOUT_MS, listOf(LITE, FLASH), busyRetries = 1), request)

    /** Phase 5.3: a direct research answer. Fast model first; a longer cap, since it writes a full deliverable. */
    override suspend fun research(request: ResearchRequest): ResearchAnswer =
        GeminiResearch.parse(call(GeminiResearch.body(request), RESEARCH_TIMEOUT_MS, listOf(LITE, FLASH), busyRetries = 2), request)

    /**
     * Tries each model in turn. A model whose daily quota is spent is skipped until its quota
     * resets (no retries: they only burned minutes in Phase 4). Busy answers (503, per-minute 429)
     * get a short, bounded retry.
     */
    private suspend fun call(body: JSONObject, timeoutMs: Long, models: List<String>, busyRetries: Int = 2): String = withTimeout(timeoutMs) {
        var last: Exception? = null
        for (model in models) {
            val until = exhaustedUntil[model]
            if (until != null && System.currentTimeMillis() < until) { last = IOException("$model daily quota used up"); continue }
            var attempt = 0
            while (true) {
                try {
                    return@withTimeout once(model, body, timeoutMs)
                } catch (e: QuotaException) {
                    exhaustedUntil[model] = System.currentTimeMillis() + e.retryMs
                    last = e
                    break
                } catch (e: BusyException) {
                    last = e
                    if (++attempt > busyRetries) break
                    delay(1_000L * attempt)
                }
            }
        }
        throw last ?: IOException("no model")
    }

    private class BusyException(message: String) : IOException(message)
    private class QuotaException(message: String, val retryMs: Long) : IOException(message)

    private suspend fun once(model: String, body: JSONObject, timeoutMs: Long): String =
        withContext(Dispatchers.IO) {
            val conn = (URL(endpoint(model)).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = timeoutMs.toInt()
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("X-goog-api-key", apiKey)
            }
            try {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val err = runCatching { JSONObject(text).optJSONObject("error") }.getOrNull()
                    val m = "HTTP $code ($model)${err?.optString("message")?.let { ": " + it.take(120) } ?: ""}"
                    if (code == 429) quotaRetryMs(err)?.let { throw QuotaException(m, it) }
                    throw if (code == 429 || code == 503) BusyException(m) else IOException(m)
                }
                GeminiProtocol.replyText(text)
            } finally {
                conn.disconnect()
            }
        }

    companion object {
        /** The strong model; on the free tier it allows about 20 requests a day. */
        const val FLASH = "gemini-flash-latest"
        /** The fast model for chat: about a second per reply with minimal thinking. */
        const val LITE = "gemini-flash-lite-latest"
        fun endpoint(model: String) = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        /** Models whose daily quota is spent, until when (wall clock). Shared by every instance. */
        private val exhaustedUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

        /** A per-day quota failure: how long until it resets. Per-minute limits return null (retry soon). */
        fun quotaRetryMs(err: JSONObject?): Long? {
            val details = err?.optJSONArray("details") ?: return null
            var perDay = false
            var retry = 3_600_000L
            for (i in 0 until details.length()) {
                val d = details.optJSONObject(i) ?: continue
                d.optJSONArray("violations")?.let { v ->
                    for (j in 0 until v.length()) if (v.optJSONObject(j)?.optString("quotaId")?.contains("PerDay") == true) perDay = true
                }
                d.optString("retryDelay").takeIf { it.endsWith("s") }?.dropLast(1)?.toDoubleOrNull()?.let { retry = (it * 1000).toLong() }
            }
            return if (perDay) retry.coerceIn(60_000L, 86_400_000L) else null
        }

        /** The user is waiting on the decree bar: past this the offline parser answers instead. */
        const val INTERPRET_TIMEOUT_MS = 12_000L
        /** A chat reply should arrive in a few seconds; past this the offline Prophet answers. */
        const val CHAT_TIMEOUT_MS = 12_000L
        const val RESEARCH_TIMEOUT_MS = 60_000L
        /** Digest speech and taste rules arrive in the background; nobody waits on them. */
        const val BACKGROUND_TIMEOUT_MS = 60_000L
        /** Finished works can be long; they are written in the background. */
        const val COMPOSE_TIMEOUT_MS = 180_000L
    }
}
