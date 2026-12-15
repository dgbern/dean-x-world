package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.TrialOverride
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.LocalProphetRepository
import com.deanxworld.domain.prophet.ProphetContext
import com.deanxworld.domain.prophet.ProphetRepository
import com.deanxworld.domain.repository.CommandRepository
import com.deanxworld.domain.repository.WorldRepository
import com.deanxworld.domain.seed.SeedGenerator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared by the use cases: one lock so catch-up, live ticks and debug actions never interleave,
 * and lazy genesis when no world exists yet.
 */
class WorldSession(
    val repository: WorldRepository,
    val engine: SimulationEngine,
    val clock: Clock,
    val commands: CommandRepository = CommandRepository.None,
    val prophet: ProphetRepository = LocalProphetRepository(),
    /** Phase 5.2: the conversation and building remodels. */
    val chat: com.deanxworld.domain.repository.ChatRepository = com.deanxworld.domain.repository.InMemoryChatRepository(),
) {
    private val mutex = Mutex()

    /** Debug: forced outcome for the next prototype roll. Held in memory only, never saved. */
    @Volatile var pendingTrialOverride: TrialOverride? = null

    /** Runs the engine with any pending override, and clears the override once a roll spends it. */
    fun advance(snapshot: WorldSnapshot, targetWorldMs: Long): SimulationEngine.AdvanceResult {
        val result = engine.advance(snapshot, targetWorldMs, pendingTrialOverride)
        if (result.overrideUsed) pendingTrialOverride = null
        return result
    }

    suspend fun <T> locked(block: suspend () -> T): T = mutex.withLock { block() }

    /** Must be called while holding the lock. Attaches the techs that active decrees focus on. */
    suspend fun loadOrCreate(): WorldSnapshot {
        val loaded = repository.loadSnapshot() ?: run {
            val now = clock.nowMs()
            val genesis = SeedGenerator.genesis(seed = now, nowRealMs = now)
            repository.replaceWorld(genesis.snapshot, genesis.events)
            genesis.snapshot
        }
        val focus = commands.active().mapNotNull { it.targetTechId }.toSet()
        return if (focus == loaded.focusTechIds) loaded else loaded.copy(focusTechIds = focus)
    }

    /**
     * Phase 3: marks decrees fulfilled once their tech is unlocked or their project completed,
     * asks the Prophet for the finished work, and returns the events to save. Runs outside the engine.
     */
    suspend fun settleCommands(snapshot: WorldSnapshot): Pair<WorldSnapshot, List<SimEvent>> {
        val active = commands.active()
        if (active.isEmpty()) return snapshot to emptyList()
        val unlocked = snapshot.techStates.filter { it.status == TechStatus.UNLOCKED }.map { it.techId }.toSet()
        val projects = snapshot.projects.associateBy { it.id }
        val events = ArrayList<SimEvent>()
        var focus = snapshot.focusTechIds
        for (c in active) {
            val done = when (c.intent) {
                CommandIntent.RESEARCH -> c.targetTechId in unlocked
                CommandIntent.BUILD, CommandIntent.CREATE, CommandIntent.REVISE, CommandIntent.BEAUTIFY, CommandIntent.REMODEL, CommandIntent.COMMISSION ->
                    projects[c.projectId]?.status == ProjectStatus.COMPLETED
                CommandIntent.UNKNOWN -> false
            }
            if (!done) continue
            // Phase 4: the finished work is written afterwards, off the simulation path
            // (ArtifactUseCase), so catch-up never waits on the network.
            commands.update(
                c.copy(
                    status = CommandStatus.COMPLETED,
                    completedAtWorldMs = snapshot.world.worldTimeMs,
                    artifactStatus = ArtifactStatus.PENDING,
                ),
            )
            c.targetTechId?.let { focus = focus - it }
            if (c.intent == CommandIntent.REMODEL) {
                chat.remodels().filter { it.commandId == c.id && it.status != com.deanxworld.domain.model.RemodelStatus.DONE }.forEach {
                    chat.updateRemodel(it.copy(status = com.deanxworld.domain.model.RemodelStatus.DONE, completedAtWorldMs = snapshot.world.worldTimeMs))
                }
            }
            events += SimEvent(
                worldTimeMs = snapshot.world.worldTimeMs, type = SimEventType.COMMAND_COMPLETED,
                refId = c.id.toString(), message = "Decree fulfilled: \"${c.text}\"",
            )
        }
        return snapshot.copy(focusTechIds = focus) to events
    }

    /** Context plus the Creator's learned preferences, for any Prophet call. */
    suspend fun prophetContext(s: WorldSnapshot): ProphetContext =
        context(s).copy(preferences = commands.activePreferences().map { it.rule })

    fun context(s: WorldSnapshot): ProphetContext {
        val status = s.techStates.associate { it.techId to it.status }
        return ProphetContext(
            era = s.world.currentEra,
            eraName = TechCatalog.eraName(s.world.currentEra),
            worldYear = TimeScale.calendar(s.world.worldTimeMs).first,
            population = s.citizens.size,
            unlockedTechNames = TechCatalog.nodes.filter { status[it.id] == TechStatus.UNLOCKED }.map { it.name },
            availableTechNames = TechCatalog.nodes.filter { status[it.id] == TechStatus.AVAILABLE }.map { it.name },
            openTechs = TechCatalog.nodes.filter { status[it.id] != TechStatus.UNLOCKED }.map { it.id to it.name },
            roleCounts = s.citizens.groupingBy { it.roleId }.eachCount()
                .map { (id, n) -> SynthesisCatalog.name(id) to n }.sortedByDescending { it.second },
        )
    }
}
