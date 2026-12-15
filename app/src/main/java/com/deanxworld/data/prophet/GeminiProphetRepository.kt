package com.deanxworld.data.prophet

import com.deanxworld.domain.prophet.ArtifactDraft
import com.deanxworld.domain.prophet.ArtifactRequest
import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.DigestSummary
import com.deanxworld.domain.prophet.ProphetContext
import com.deanxworld.domain.prophet.ProphetRepository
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
        GeminiProtocol.parseDecree(call(GeminiProtocol.interpretBody(text, context), INTERPRET_TIMEOUT_MS))

    override suspend fun brief(digest: DigestSummary, context: ProphetContext): String =
        call(GeminiProtocol.briefBody(digest, context), BACKGROUND_TIMEOUT_MS).take(1500)

    override suspend fun compose(request: ArtifactRequest): ArtifactDraft =
        GeminiProtocol.parseDraft(call(GeminiProtocol.composeBody(request), COMPOSE_TIMEOUT_MS), request)

    override suspend fun extractPreferences(critique: String, subject: String, existing: List<String>): List<String> =
        GeminiProtocol.parseRules(call(GeminiProtocol.preferencesBody(critique, subject, existing), BACKGROUND_TIMEOUT_MS))

    /** Busy (429/503) answers are retried twice with a short backoff, within the same timeout. */
    private suspend fun call(body: JSONObject, timeoutMs: Long): String = withTimeout(timeoutMs) {
        var attempt = 0
        while (true) {
            try {
                return@withTimeout once(body, timeoutMs)
            } catch (e: BusyException) {
                if (++attempt > 2) throw e
                delay(2_000L * attempt)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private class BusyException(message: String) : IOException(message)

    private suspend fun once(body: JSONObject, timeoutMs: Long): String =
        withContext(Dispatchers.IO) {
            val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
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
                    val msg = runCatching { JSONObject(text).optJSONObject("error")?.optString("message") }.getOrNull()
                    val m = "HTTP $code${msg?.let { ": " + it.take(160) } ?: ""}"
                    throw if (code == 429 || code == 503) BusyException(m) else IOException(m)
                }
                GeminiProtocol.replyText(text)
            } finally {
                conn.disconnect()
            }
        }

    companion object {
        const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent"
        /** The user is waiting on the decree bar: past this the offline parser answers instead. */
        const val INTERPRET_TIMEOUT_MS = 15_000L
        /** Digest speech and taste rules arrive in the background; nobody waits on them. */
        const val BACKGROUND_TIMEOUT_MS = 120_000L
        /** Finished works can be long; they are written in the background. */
        const val COMPOSE_TIMEOUT_MS = 240_000L
    }
}
