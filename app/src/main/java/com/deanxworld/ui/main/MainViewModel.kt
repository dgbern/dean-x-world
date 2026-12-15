package com.deanxworld.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.deanxworld.DeanWorldApp
import com.deanxworld.di.AppContainer
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.usecase.DigestUseCase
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

data class MainUiState(
    val snapshot: WorldSnapshot? = null,
    val events: List<SimEvent> = emptyList(),
    val commands: List<ProphetCommand> = emptyList(),
    val digest: DigestUseCase.Digest? = null,
    val lastReply: ProphetCommand? = null,
    val sending: Boolean = false,
)

/** Drives the whole app: offline catch-up on start, live ticks, the digest and decrees. */
class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val digest = MutableStateFlow<DigestUseCase.Digest?>(null)
    private val reply = MutableStateFlow<ProphetCommand?>(null)
    private val sending = MutableStateFlow(false)
    private var digestShownThisLaunch = false

    val uiState: StateFlow<MainUiState> = combine(
        combine(container.world, digest, reply, sending) { w, d, r, s -> MainUiState(w, digest = d, lastReply = r, sending = s) },
        container.worldRepository.observeRecentEvents(CHRONICLE_LIMIT),
        container.commandRepository.observeRecent(COMMAND_LIMIT),
    ) { base, events, commands -> base.copy(events = events, commands = commands) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    /** While the app is in the foreground: catch up once, show the digest, then tick live. */
    suspend fun runLiveLoop() {
        container.world.value = withContext(Dispatchers.Default) { container.catchUp().snapshot }
        if (!digestShownThisLaunch) {
            digestShownThisLaunch = true
            val d = withContext(Dispatchers.Default) { container.digest.build() }
            if (!d.summary.isEmpty) digest.value = d
        }
        while (coroutineContext.isActive) {
            delay(LIVE_TICK_MS)
            container.world.value = withContext(Dispatchers.Default) { container.catchUp(liveTick = true).snapshot }
        }
    }

    fun issue(text: String) {
        if (text.isBlank() || sending.value) return
        sending.value = true
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.Default) { container.issueCommand(text) }
                container.world.value = r.snapshot
                reply.value = r.command
            } finally {
                sending.value = false
            }
        }
    }

    fun dismissReply() { reply.value = null }

    fun openDigest() {
        viewModelScope.launch { digest.value = withContext(Dispatchers.Default) { container.digest.build() } }
    }

    fun dismissDigest() {
        digest.value = null
        viewModelScope.launch { container.world.value = withContext(Dispatchers.Default) { container.digest.markRead() } }
    }

    companion object {
        const val LIVE_TICK_MS = 5_000L
        const val CHRONICLE_LIMIT = 300
        const val COMMAND_LIMIT = 50

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as DeanWorldApp
                MainViewModel(app.container)
            }
        }
    }
}
