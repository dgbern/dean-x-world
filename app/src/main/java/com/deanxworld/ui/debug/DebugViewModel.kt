package com.deanxworld.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.deanxworld.DeanWorldApp
import com.deanxworld.di.AppContainer
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.TechStatus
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
)

class DebugViewModel(private val container: AppContainer) : ViewModel() {

    private val snapshotState = MutableStateFlow<WorldSnapshot?>(null)
    private val busy = MutableStateFlow(false)

    val uiState: StateFlow<DebugUiState> = combine(
        snapshotState, busy, container.worldRepository.observeRecentEvents(EVENT_LIMIT),
    ) { snap, isBusy, events -> buildState(snap, isBusy, events) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebugUiState())

    /** Called while the screen is STARTED: offline catch-up once, then a live tick every few seconds. */
    suspend fun runLiveLoop() {
        snapshotState.value = withContext(Dispatchers.Default) { container.catchUp().snapshot }
        while (coroutineContext.isActive) {
            delay(LIVE_TICK_MS)
            snapshotState.value = withContext(Dispatchers.Default) { container.catchUp(liveTick = true).snapshot }
        }
    }

    fun advanceDays(days: Long) = launchBusy { container.advance(days * TimeScale.DAY_MS) }

    fun pretendAway(realMs: Long) = launchBusy { container.catchUp(pretendAwayMs = realMs).snapshot }

    fun reset() = launchBusy { container.resetWorld() }

    private fun launchBusy(block: suspend () -> WorldSnapshot) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                snapshotState.value = withContext(Dispatchers.Default) { block() }
            } finally {
                busy.value = false
            }
        }
    }

    private fun buildState(s: WorldSnapshot?, isBusy: Boolean, events: List<SimEvent>): DebugUiState {
        if (s == null) return DebugUiState(loading = true, busy = isBusy, events = events)
        val w = s.world
        val roleNames = s.roles.associate { it.id to it.name }
        val projects = s.projects.filter { it.status == ProjectStatus.ACTIVE && it.kind == ProjectKind.RESEARCH }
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
        )
    }

    companion object {
        const val LIVE_TICK_MS = 5_000L
        const val EVENT_LIMIT = 30

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as DeanWorldApp
                DebugViewModel(app.container)
            }
        }
    }
}
