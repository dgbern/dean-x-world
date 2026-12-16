package com.deanxworld.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.deanxworld.DeanWorldApp
import com.deanxworld.data.prophet.ProphetSettings
import com.deanxworld.di.AppContainer
import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.ProphetContext
import com.deanxworld.domain.prophet.ProphetStatus
import com.deanxworld.domain.usecase.DigestUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class MainUiState(
    val snapshot: WorldSnapshot? = null,
    val events: List<SimEvent> = emptyList(),
    val commands: List<ProphetCommand> = emptyList(),
    val digest: DigestUseCase.Digest? = null,
    val lastReply: ProphetCommand? = null,
    val sending: Boolean = false,
    // Phase 4
    val preferences: List<DivinePreference> = emptyList(),
    val openCommandId: Long? = null,
    val openArtifacts: List<Artifact> = emptyList(),
    val notice: String? = null,
    // Phase 5: decreed buildings on the island, by project id, with their latest work.
    val landmarkWorks: Map<Long, com.deanxworld.ui.world.island.LandmarkWork> = emptyMap(),
    // Phase 5.2: the conversation with the Prophet and building remodels.
    val messages: List<com.deanxworld.domain.model.ProphetMessage> = emptyList(),
    val remodels: List<com.deanxworld.domain.model.BuildingRemodel> = emptyList(),
    val chatOpen: Boolean = false,
    /** The Prophet's latest reply, shown above the input bar while the chat sheet is closed. */
    val lastProphet: com.deanxworld.domain.model.ProphetMessage? = null,
)

/** Drives the whole app: offline catch-up on start, live ticks, the digest, decrees and finished works. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val digest = MutableStateFlow<DigestUseCase.Digest?>(null)
    private val reply = MutableStateFlow<ProphetCommand?>(null)
    private val sending = MutableStateFlow(false)
    private val openCommand = MutableStateFlow<Long?>(null)
    private val notice = MutableStateFlow<String?>(null)
    private val chatOpen = MutableStateFlow(false)
    private val lastProphet = MutableStateFlow<com.deanxworld.domain.model.ProphetMessage?>(null)
    private var digestShownThisLaunch = false

    val prophetStatus: StateFlow<ProphetStatus> = container.prophet.status
    val prophetSettings: StateFlow<ProphetSettings.State> = container.prophetSettings.state

    private val openArtifacts = openCommand.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else container.commandRepository.observeArtifacts(id)
    }

    private val landmarkNames = container.commandRepository.observeRecent(COMMAND_LIMIT).map { cmds ->
        cmds.filter { it.intent == CommandIntent.BUILD && it.artifactStatus == ArtifactStatus.READY && it.projectId != null }
            .mapNotNull { c ->
                container.commandRepository.artifacts(c.id).lastOrNull()?.let {
                    c.projectId!! to com.deanxworld.ui.world.island.LandmarkWork(c.id, it.title, c.text, it.content)
                }
            }
            .toMap()
    }.distinctUntilChanged()

    val uiState: StateFlow<MainUiState> = combine(
        combine(container.world, digest, reply, sending, notice) { w, d, r, s, n ->
            MainUiState(w, digest = d, lastReply = r, sending = s, notice = n)
        },
        container.worldRepository.observeRecentEvents(CHRONICLE_LIMIT),
        container.commandRepository.observeRecent(COMMAND_LIMIT),
        container.commandRepository.observePreferences(),
        combine(
            combine(openCommand, openArtifacts, landmarkNames) { id, a, n -> Triple(id, a, n) },
            container.chatRepository.observeMessages(CHAT_LIMIT),
            container.chatRepository.observeRemodels(),
            chatOpen,
            lastProphet,
        ) { open, msgs, rem, chat, last -> Chat(open, msgs, rem, chat, last) },
    ) { base, events, commands, prefs, c ->
        base.copy(
            events = events, commands = commands, preferences = prefs,
            openCommandId = c.open.first, openArtifacts = c.open.second, landmarkWorks = c.open.third,
            messages = c.messages, remodels = c.remodels, chatOpen = c.chatOpen, lastProphet = c.last,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    /** While the app is in the foreground: catch up once, show the digest, then tick live. */
    suspend fun runLiveLoop() = kotlinx.coroutines.coroutineScope {
        // Phase 8B: the imagination mind thinks only while the app is in front (this loop's lifetime).
        launch { imaginationLoop() }
        container.world.value = withContext(Dispatchers.Default) { container.catchUp().snapshot }
        container.generateArtifactsInBackground()
        if (!digestShownThisLaunch) {
            digestShownThisLaunch = true
            val d = withContext(Dispatchers.Default) { container.digest.build() }
            if (!d.summary.isEmpty) {
                digest.value = d
                upgradeSpeech(d)
            }
        }
        while (isActive) {
            delay(LIVE_TICK_MS)
            container.world.value = withContext(Dispatchers.Default) { container.catchUp(liveTick = true).snapshot }
            container.generateArtifactsInBackground()
        }
    }

    /** Phase 8B: one citizen thought every 3-5 real minutes, in the foreground, online, within today's budget. */
    private suspend fun imaginationLoop() {
        val rnd = kotlin.random.Random(System.nanoTime())
        while (kotlin.coroutines.coroutineContext.isActive) {
            delay(rnd.nextLong(com.deanxworld.domain.imagination.ImaginationBudget.LOOP_MIN_MS, com.deanxworld.domain.imagination.ImaginationBudget.LOOP_MAX_MS))
            if (sending.value) continue // never compete with a chat turn
            val o = withContext(Dispatchers.Default) { runCatching { container.imagination.think() }.getOrNull() }
            if (o is com.deanxworld.domain.usecase.ImaginationUseCase.Outcome.Adopted) container.world.value = o.snapshot
        }
    }

    /** Phase 8B: Settings. */
    val imagination: StateFlow<com.deanxworld.domain.imagination.ImaginationBudget> =
        container.imaginationPrefs.state.map { container.imagination.budget() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), container.imagination.budget())
    val thinking = MutableStateFlow(false)

    fun setImaginationEnabled(on: Boolean) = container.imagination.setEnabled(on)
    fun setImaginationLimit(n: Int) = container.imagination.setLimit(n)
    fun thinkNow() {
        if (thinking.value) return
        thinking.value = true
        viewModelScope.launch {
            try {
                val o = withContext(Dispatchers.Default) { container.imagination.think(manual = true) }
                if (o is com.deanxworld.domain.usecase.ImaginationUseCase.Outcome.Adopted) container.world.value = o.snapshot
                notice.value = "Citizen thought: " + o.note
            } finally { thinking.value = false }
        }
    }

    /** Phase 8B: a creation's Story & Design Note (Gemini, cached; offline note otherwise). */
    suspend fun creationNote(ref: String): com.deanxworld.domain.usecase.CreationNoteUseCase.Note? =
        withContext(Dispatchers.Default) { runCatching { container.creationNotes.note(ref) }.getOrNull() }

    /** Swap in the remote Prophet's words when they arrive; the local speech shows meanwhile. */
    private fun upgradeSpeech(d: DigestUseCase.Digest) {
        viewModelScope.launch {
            val speech = withContext(Dispatchers.Default) { container.digest.speak(d.summary) }
            if (digest.value?.summary == d.summary) digest.value = d.copy(speech = speech)
        }
    }

    private data class Chat(
        val open: Triple<Long?, List<Artifact>, Map<Long, com.deanxworld.ui.world.island.LandmarkWork>>,
        val messages: List<com.deanxworld.domain.model.ProphetMessage>,
        val remodels: List<com.deanxworld.domain.model.BuildingRemodel>,
        val chatOpen: Boolean,
        val last: com.deanxworld.domain.model.ProphetMessage?,
    )

    /** Phase 5.2: every word to the Prophet is a conversation turn; actions launch from it. */
    fun issue(text: String) {
        if (text.isBlank() || sending.value) return
        sending.value = true
        lastProphet.value = null
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.Default) { container.chat.send(text) }
                r.snapshot?.let { container.world.value = it }
                lastProphet.value = r.reply
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                notice.value = "The Prophet could not answer: ${e.message ?: "unknown error"}"
            } finally {
                sending.value = false
            }
        }
    }

    fun dismissReply() { reply.value = null; lastProphet.value = null }

    fun openChat() { chatOpen.value = true; lastProphet.value = null }
    fun closeChat() { chatOpen.value = false }

    fun openDigest() {
        viewModelScope.launch {
            val d = withContext(Dispatchers.Default) { container.digest.build() }
            digest.value = d
            if (!d.summary.isEmpty) upgradeSpeech(d)
        }
    }

    fun dismissDigest() {
        digest.value = null
        viewModelScope.launch { container.world.value = withContext(Dispatchers.Default) { container.digest.markRead() } }
    }

    // ---- Phase 4: finished works, revisions, preferences ----

    fun openWork(commandId: Long?) { openCommand.value = commandId }

    /** Phase 6A: the Hall of Elders, a page at a time (never the whole table). */
    suspend fun elders(limit: Int, offset: Int): List<com.deanxworld.domain.model.Elder> = container.worldRepository.elders(limit, offset)
    suspend fun elderCount(): Int = container.worldRepository.elderCount()

    /** Phase 6B: the Research Frontier, a page at a time, and a paper on the Creator's tap (never in the sim loop). */
    suspend fun frontierPage(d: com.deanxworld.domain.model.FrontierDiscipline, limit: Int, offset: Int) = container.frontier.page(d, limit, offset)
    suspend fun expandPaper(id: String): com.deanxworld.domain.usecase.FrontierPaperUseCase.Paper? =
        runCatching { container.frontier.expand(id) }.getOrNull()

    /** Phase 7: a bulletin's full article, on the Creator's tap only (cached once written by Gemini). */
    suspend fun expandBulletin(b: com.deanxworld.domain.usecase.CultureView.Bulletin): com.deanxworld.domain.usecase.BulletinUseCase.Article? =
        runCatching { container.bulletins.expand(b) }.getOrNull()

    fun revise(commandId: Long, critique: String) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { container.revise(commandId, critique) }
            r.snapshot?.let { container.world.value = it }
            notice.value = r.error ?: "Revision decreed. The people are reworking it now."
        }
    }

    fun dismissNotice() { notice.value = null }

    /** Phase 8A: the island measured its green canopy (per mille); the people steer their free will by it. */
    fun reportCanopy(permille: Int) {
        viewModelScope.launch { runCatching { container.reportCanopy(permille) } }
    }

    fun forgetPreference(id: Long) {
        viewModelScope.launch { container.commandRepository.setPreferenceActive(id, false) }
    }

    fun setGeminiEnabled(on: Boolean) = container.prophetSettings.setEnabled(on)

    fun setKeyOverride(key: String?) = container.prophetSettings.setOverride(key)

    /** A real round trip to the Prophet, so the Debug card can show whether Gemini answers. */
    fun testProphet() {
        viewModelScope.launch {
            withContext(Dispatchers.Default) {
                container.prophet.interpret(
                    "Research electricity",
                    ProphetContext(
                        era = 0, eraName = "Test", worldYear = 1, population = 1,
                        unlockedTechNames = emptyList(), availableTechNames = emptyList(),
                        openTechs = listOf("ELECTRICITY" to "Electricity"),
                    ),
                )
            }
        }
    }

    companion object {
        const val LIVE_TICK_MS = 5_000L
        const val CHRONICLE_LIMIT = 300
        const val COMMAND_LIMIT = 50
        const val CHAT_LIMIT = 200

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as DeanWorldApp
                MainViewModel(app.container)
            }
        }
    }
}
