package com.deanxworld.domain.prophet

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the last Prophet call did, for the Debug screen. */
data class ProphetStatus(
    val remoteConfigured: Boolean = false,
    val lastCall: String? = null,
    /** true = the remote Prophet answered; false = the local one stood in. */
    val lastRemoteOk: Boolean? = null,
    val lastError: String? = null,
)

/**
 * Tries the remote Prophet (Phase 4: Gemini) and falls back to the local one on any failure:
 * no key, no network, timeout, HTTP error or a reply that doesn't parse. The app never breaks
 * because the network did.
 */
class FallbackProphetRepository(
    /** Returns the remote Prophet, or null when it is switched off or has no key. */
    private val remote: () -> ProphetRepository?,
    private val local: ProphetRepository = LocalProphetRepository(),
) : ProphetRepository {

    private val _status = MutableStateFlow(ProphetStatus())
    val status: StateFlow<ProphetStatus> = _status

    private suspend fun <T> attempt(call: String, onRemote: suspend (ProphetRepository) -> T, onLocal: suspend () -> T): T {
        val r = remote()
        if (r == null) {
            _status.value = ProphetStatus(remoteConfigured = false, lastCall = call, lastRemoteOk = false, lastError = "Gemini off or no API key")
            return onLocal()
        }
        return try {
            onRemote(r).also { _status.value = ProphetStatus(true, call, true, null) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _status.value = ProphetStatus(true, call, false, (e.message ?: e::class.simpleName ?: "error").take(200))
            onLocal()
        }
    }

    override suspend fun interpret(text: String, context: ProphetContext): Decree =
        attempt("interpret", { it.interpret(text, context) }, { local.interpret(text, context) })

    override suspend fun brief(digest: DigestSummary, context: ProphetContext): String =
        attempt("brief", { it.brief(digest, context) }, { local.brief(digest, context) })

    override suspend fun compose(request: ArtifactRequest): ArtifactDraft =
        attempt("compose", { it.compose(request) }, { local.compose(request) })

    override suspend fun converse(request: ChatRequest): ChatReply =
        attempt("chat", { it.converse(request) }, { local.converse(request) })

    override suspend fun research(request: ResearchRequest): ResearchAnswer =
        attempt("research", { it.research(request) }, { local.research(request) })

    override suspend fun extractPreferences(critique: String, subject: String, existing: List<String>): List<String> =
        attempt("preferences", { it.extractPreferences(critique, subject, existing) }, { local.extractPreferences(critique, subject, existing) })
}
