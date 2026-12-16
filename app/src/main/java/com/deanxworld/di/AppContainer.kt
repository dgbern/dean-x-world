package com.deanxworld.di

import android.content.Context
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.repository.CommandRepositoryImpl
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.LocalProphetRepository
import com.deanxworld.data.prophet.GeminiProphetRepository
import com.deanxworld.data.prophet.ProphetSettings
import com.deanxworld.domain.prophet.FallbackProphetRepository
import com.deanxworld.domain.usecase.ArtifactUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.deanxworld.domain.repository.CommandRepository
import com.deanxworld.domain.repository.WorldRepository
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.Clock
import com.deanxworld.domain.usecase.DebugToolsUseCase
import com.deanxworld.domain.usecase.DigestUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import com.deanxworld.domain.usecase.ResetWorldUseCase
import com.deanxworld.domain.usecase.WorldSession

/** Manual dependency injection: one instance of each, created on Application start. */
class AppContainer(context: Context) {
    private val database: AppDatabase = AppDatabase.build(context.applicationContext)
    val worldRepository: WorldRepository = WorldRepositoryImpl(database)
    private val engine = SimulationEngine()
    val commandRepository: CommandRepository = CommandRepositoryImpl(database)
    /** Phase 5.2: the conversation with the Prophet and building remodels. */
    val chatRepository: com.deanxworld.domain.repository.ChatRepository = com.deanxworld.data.repository.ChatRepositoryImpl(database)
    /** Phase 4: Gemini when switched on and keyed, the offline Prophet otherwise or on any failure. */
    val prophetSettings = ProphetSettings(context)
    val prophet = FallbackProphetRepository(
        remote = { prophetSettings.apiKey()?.takeIf { prophetSettings.enabled() }?.let { GeminiProphetRepository(it) } },
        local = LocalProphetRepository(),
    )

    /** Background work that outlives any one screen (finished works, learned preferences). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val session = WorldSession(worldRepository, engine, Clock.SYSTEM, commandRepository, prophet, chatRepository)

    /** Phase 8A: the island reports its green canopy share; written under the world lock so no tick overwrites it. */
    suspend fun reportCanopy(permille: Int) = session.locked {
        worldRepository.setCanopy(permille)
        worldRepository.loadSnapshot()?.let { s -> world.value?.let { cur -> if (cur.world.canopyPermille != s.world.canopyPermille) world.value = cur.copy(world = cur.world.copy(canopyPermille = s.world.canopyPermille)) } }
    }

    /** The latest world, shared by every screen. Updated by whoever runs a use case. */
    val world = MutableStateFlow<WorldSnapshot?>(null)

    val catchUp = CatchUpUseCase(session)
    val advance = AdvanceUseCase(session)
    val resetWorld = ResetWorldUseCase(session)
    val debugTools = DebugToolsUseCase(session)
    val issueCommand = IssueCommandUseCase(session)
    val digest = DigestUseCase(session)
    val artifacts = ArtifactUseCase(session, remoteConfigured = { prophetSettings.enabled() && prophetSettings.apiKey() != null })
    val revise = ReviseUseCase(session)
    val chat = com.deanxworld.domain.usecase.ChatUseCase(session, issueCommand, revise)
    val frontier = com.deanxworld.domain.usecase.FrontierPaperUseCase(session)
    val bulletins = com.deanxworld.domain.usecase.BulletinUseCase(session)

    /** Phase 8B: the imagination mind (its own quota in app preferences; never used by ticks or catch-up). */
    val imaginationPrefs = com.deanxworld.data.imagination.ImaginationPrefs(context)
    private val connectivity = context.applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
    val imagination = com.deanxworld.domain.usecase.ImaginationUseCase(
        session,
        mind = { prophetSettings.apiKey()?.takeIf { prophetSettings.enabled() }?.let { com.deanxworld.data.imagination.GeminiImaginationMind(it) } },
        store = imaginationPrefs,
        online = {
            runCatching {
                connectivity?.getNetworkCapabilities(connectivity.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            }.getOrDefault(false)
        },
    )
    val creationNotes = com.deanxworld.domain.usecase.CreationNoteUseCase(session)

    /** Write any finished works that are due. Never blocks the caller; failures fall back locally. */
    fun generateArtifactsInBackground() {
        appScope.launch { runCatching { artifacts.generatePending() } }
    }
}
