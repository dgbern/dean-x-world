package com.deanxworld.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.deanxworld.DeanWorldApp
import com.deanxworld.di.AppContainer
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.EngineConfig
import com.deanxworld.domain.engine.Member
import com.deanxworld.domain.engine.StyleMix
import com.deanxworld.domain.engine.StyleRules
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.engine.TrialBreakdown
import com.deanxworld.domain.engine.TrialMath
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.TrialOverride
import com.deanxworld.domain.model.WorldSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class ProjectRow(val title: String, val progress: Float, val assignees: Int, val discipline: String)

data class RoleRow(val name: String, val tier: Int, val count: Int)
data class NeedRow(val role: String, val reason: String, val status: String, val note: String)
data class PrototypeRow(
    val title: String,
    val attempt: Int,
    val progress: Float,
    val breakdown: TrialBreakdown,
    val lastRootCause: String?,
)
data class TrialRow(val label: String, val detail: String, val succeeded: Boolean)
data class TeamStyleRow(val title: String, val mix: StyleMix, val ratePct: Int)

data class DebugUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val worldClock: String = "",
    val era: String = "",
    val worldDay: Long = 0,
    val population: Int = 0,
    val populationByRole: List<Pair<String, Int>> = emptyList(),
    val averageLevel: Double = 0.0,
    val techUnlocked: Int = 0,
    val techTotal: Int = TechCatalog.nodes.size,
    val lastCatchUp: String = "—",
    val archiveCount: Int = 0,
    val projects: List<ProjectRow> = emptyList(),
    val events: List<SimEvent> = emptyList(),
    // Phase 2
    val populationCap: Int = 0,
    val seedingThreshold: Int = 0,
    val seededCount: Int = 0,
    val roleRows: List<RoleRow> = emptyList(),
    val needs: List<NeedRow> = emptyList(),
    val prototypes: List<PrototypeRow> = emptyList(),
    val recentTrials: List<TrialRow> = emptyList(),
    val styleQuadrants: List<Pair<String, Int>> = emptyList(),
    val teamStyles: List<TeamStyleRow> = emptyList(),
    val nextTrial: TrialOverride? = null,
    val matrixRoles: List<Pair<String, String>> = SynthesisCatalog.recipes.map { it.id to it.name },
)

class DebugViewModel(private val container: AppContainer) : ViewModel() {

    private val snapshotState = MutableStateFlow<WorldSnapshot?>(null)
    private val busy = MutableStateFlow(false)
    private val nextTrial = MutableStateFlow(container.debugTools.nextTrial())
    private val config = EngineConfig()
    private val trialMath = TrialMath(config)

    val uiState: StateFlow<DebugUiState> = combine(
        snapshotState, busy, container.worldRepository.observeRecentEvents(EVENT_LIMIT),
        container.worldRepository.observeRecentTrials(TRIAL_LIMIT), nextTrial,
    ) { snap, isBusy, events, trials, override -> buildState(snap, isBusy, events, trials, override) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebugUiState())

    /** Called while the screen is STARTED: offline catch-up once, then a live tick every few seconds. */
    suspend fun runLiveLoop() {
        snapshotState.value = withContext(Dispatchers.Default) { container.catchUp().snapshot }
        nextTrial.value = container.debugTools.nextTrial()
        while (coroutineContext.isActive) {
            delay(LIVE_TICK_MS)
            snapshotState.value = withContext(Dispatchers.Default) { container.catchUp(liveTick = true).snapshot }
            nextTrial.value = container.debugTools.nextTrial()
        }
    }

    fun advanceDays(days: Long) = launchBusy { container.advance(days * TimeScale.DAY_MS) }

    fun pretendAway(realMs: Long) = launchBusy { container.catchUp(pretendAwayMs = realMs).snapshot }

    fun reset() = launchBusy { container.resetWorld() }

    fun setPopulationCap(cap: Int) = launchBusy { container.debugTools.setPopulationCap(cap) }

    fun raiseNeed(roleId: String) = launchBusy { container.debugTools.raiseNeed(roleId) }

    fun setNextTrial(override: TrialOverride?) {
        container.debugTools.setNextTrial(override)
        nextTrial.value = override
    }

    private fun launchBusy(block: suspend () -> WorldSnapshot) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                snapshotState.value = withContext(Dispatchers.Default) { block() }
            } finally {
                busy.value = false
                nextTrial.value = container.debugTools.nextTrial()
            }
        }
    }

    private fun buildState(
        s: WorldSnapshot?,
        isBusy: Boolean,
        events: List<SimEvent>,
        trials: List<PrototypeTrial>,
        override: TrialOverride?,
    ): DebugUiState {
        if (s == null) return DebugUiState(loading = true, busy = isBusy, events = events, nextTrial = override)
        val w = s.world
        val roleNames = s.roles.associate { it.id to it.name }
        val projects = s.projects.filter { it.status == ProjectStatus.ACTIVE && it.kind != ProjectKind.ARCHIVE }
        val assigneeCount = s.assignments.groupingBy { it.projectId }.eachCount()
        val archiveId = s.projects.firstOrNull { it.kind == ProjectKind.ARCHIVE && it.status == ProjectStatus.ACTIVE }?.id
        return DebugUiState(
            loading = false,
            busy = isBusy,
            worldClock = TimeScale.formatWorld(w.worldTimeMs),
            era = "${w.currentEra} · ${TechCatalog.eraName(w.currentEra)}",
            worldDay = TimeScale.worldDay(w.worldTimeMs),
            population = s.citizens.size,
            populationByRole = s.citizens.groupingBy { it.roleId }.eachCount()
                .map { (id, n) -> (roleNames[id] ?: id) to n }.sortedBy { it.first },
            averageLevel = s.citizens.map { it.skillLevel }.average().takeIf { !it.isNaN() } ?: 0.0,
            techUnlocked = s.techStates.count { it.status == TechStatus.UNLOCKED },
            lastCatchUp = if (w.lastCatchUpRealMs == 0L && w.lastCatchUpWorldMs == 0L) "—" else
                "Away ${TimeScale.formatRealSpan(w.lastCatchUpRealMs)} → " +
                    "${TimeScale.formatWorldSpan(w.lastCatchUpWorldMs)} in ${w.lastCatchUpDurationMs} ms",
            archiveCount = archiveId?.let { assigneeCount[it] } ?: 0,
            projects = projects.map {
                ProjectRow(
                    title = it.title,
                    progress = (it.workDone.toDouble() / it.workRequired).toFloat().coerceIn(0f, 1f),
                    assignees = assigneeCount[it.id] ?: 0,
                    discipline = roleNames[it.requiredRoleId] ?: "—",
                )
            },
            events = events,
        ).withPhase2(s, trials, override)
    }

    private fun DebugUiState.withPhase2(s: WorldSnapshot, trials: List<PrototypeTrial>, override: TrialOverride?): DebugUiState {
        val w = s.world
        val roleCounts = s.citizens.groupingBy { it.roleId }.eachCount()
        val citizenById = s.citizens.associateBy { it.id }
        val teams = s.assignments.groupBy({ it.projectId }, { citizenById.getValue(it.citizenId) })
        fun team(projectId: Long) = teams[projectId].orEmpty().map { Member(it.roleId, it.skillLevel, it.methodStyle, it.scaleStyle) }
        fun hasCitizens(roleId: String) = (roleCounts[roleId] ?: 0) > 0
        fun eligible(roleId: String) = s.citizens.count { it.roleId == roleId && it.skillLevel >= config.parentMinLevel }

        val active = s.projects.filter { it.status == ProjectStatus.ACTIVE && it.kind != ProjectKind.ARCHIVE }
        return copy(
            populationCap = w.populationCap,
            seedingThreshold = (w.populationCap.toLong() * config.seedingThresholdPct / 100).toInt(),
            seededCount = s.citizens.count { !it.isSeed },
            roleRows = s.roles.map { RoleRow(it.name, it.tier, roleCounts[it.id] ?: 0) }
                .sortedWith(compareBy({ it.tier }, { it.name })),
            needs = s.needs.sortedByDescending { it.requestedAtWorldMs }.map { n ->
                val r = SynthesisCatalog.byId[n.roleId]
                val note = if (n.status == NeedStatus.PENDING && r != null) {
                    val a = eligible(r.parentA)
                    val b = eligible(r.parentB)
                    if (a >= config.parentMinCount && b >= config.parentMinCount) "parents ready, next review"
                    else "parents at level ${config.parentMinLevel}+: " +
                        "${SynthesisCatalog.name(r.parentA)} $a/${config.parentMinCount}, " +
                        "${SynthesisCatalog.name(r.parentB)} $b/${config.parentMinCount}"
                } else ""
                NeedRow(SynthesisCatalog.name(n.roleId), n.reason.name.lowercase(), n.status.name, note)
            },
            prototypes = active.filter { it.kind == ProjectKind.PROTOTYPE }.map { p ->
                val node = TechCatalog.byId.getValue(p.techId!!)
                PrototypeRow(
                    title = p.title,
                    attempt = p.attempt,
                    progress = (p.workDone.toDouble() / p.workRequired).toFloat().coerceIn(0f, 1f),
                    breakdown = trialMath.breakdown(node, team(p.id), w.currentEra, p.retryBonusBp, ::hasCitizens),
                    lastRootCause = p.lastRootCause?.name,
                )
            },
            recentTrials = trials.map { t ->
                val name = TechCatalog.byId[t.techId]?.name ?: t.techId
                TrialRow(
                    label = "$name #${t.attempt} · ${TimeScale.formatWorld(t.worldTimeMs)}",
                    detail = "roll ${t.roll} vs ${t.chanceBp}" +
                        (t.rootCause?.let { " · ${it.name}" } ?: "") +
                        (t.missingRoleId?.let { " (${SynthesisCatalog.name(it)})" } ?: ""),
                    succeeded = t.succeeded,
                )
            },
            styleQuadrants = listOf(
                "Theoretical · Minimalist" to s.citizens.count { it.methodStyle == MethodStyle.THEORETICAL && it.scaleStyle == ScaleStyle.MINIMALIST },
                "Theoretical · Monumental" to s.citizens.count { it.methodStyle == MethodStyle.THEORETICAL && it.scaleStyle == ScaleStyle.MONUMENTAL },
                "Experimental · Minimalist" to s.citizens.count { it.methodStyle == MethodStyle.EXPERIMENTAL && it.scaleStyle == ScaleStyle.MINIMALIST },
                "Experimental · Monumental" to s.citizens.count { it.methodStyle == MethodStyle.EXPERIMENTAL && it.scaleStyle == ScaleStyle.MONUMENTAL },
            ),
            teamStyles = active.map { p ->
                val mix = StyleMix.of(team(p.id))
                TeamStyleRow(p.title, mix, StyleRules.ratePct(mix))
            },
            nextTrial = override,
        )
    }

    companion object {
        const val LIVE_TICK_MS = 5_000L
        const val EVENT_LIMIT = 60
        const val TRIAL_LIMIT = 5

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as DeanWorldApp
                DebugViewModel(app.container)
            }
        }
    }
}
