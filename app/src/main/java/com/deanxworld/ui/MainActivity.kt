package com.deanxworld.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.deanxworld.ui.debug.DebugScreen
import com.deanxworld.ui.debug.ProphetCard
import com.deanxworld.ui.debug.DebugViewModel
import com.deanxworld.ui.main.MainScreen
import com.deanxworld.ui.main.MainViewModel
import com.deanxworld.ui.theme.DeanWorldTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }
    private val debugViewModel: DebugViewModel by viewModels { DebugViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Offline catch-up on every start, then live ticks until the app leaves the foreground.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.runLiveLoop() }
        }

        setContent {
            DeanWorldTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                MainScreen(
                    state = state,
                    onIssue = viewModel::issue,
                    onDismissReply = viewModel::dismissReply,
                    onOpenChat = viewModel::openChat,
                    onCloseChat = viewModel::closeChat,
                    onOpenDigest = viewModel::openDigest,
                    onDismissDigest = viewModel::dismissDigest,
                    onOpenWork = viewModel::openWork,
                    onRevise = viewModel::revise,
                    onForgetPreference = viewModel::forgetPreference,
                    onDismissNotice = viewModel::dismissNotice,
                    loadElders = viewModel::elders,
                    countElders = viewModel::elderCount,
                    frontier = com.deanxworld.ui.tech.FrontierUi(viewModel::frontierPage, viewModel::expandPaper),
                    expandBulletin = viewModel::expandBulletin,
                    onCanopy = viewModel::reportCanopy,
                    readNote = viewModel::creationNote,
                    debugContent = { modifier ->
                        val debug by debugViewModel.uiState.collectAsStateWithLifecycle()
                        DebugScreen(
                            state = debug,
                            onAdvanceDays = debugViewModel::advanceDays,
                            onPretendAway = debugViewModel::pretendAway,
                            onReset = debugViewModel::reset,
                            onSetCap = debugViewModel::setPopulationCap,
                            onRaiseNeed = debugViewModel::raiseNeed,
                            onNextTrial = debugViewModel::setNextTrial,
                            modifier = modifier,
                            header = {
                                val settings by viewModel.prophetSettings.collectAsStateWithLifecycle()
                                val status by viewModel.prophetStatus.collectAsStateWithLifecycle()
                                androidx.compose.foundation.layout.Column {
                                    ProphetCard(settings, status, viewModel::setGeminiEnabled, viewModel::setKeyOverride, viewModel::testProphet)
                                    val imagination by viewModel.imagination.collectAsStateWithLifecycle()
                                    val thinking by viewModel.thinking.collectAsStateWithLifecycle()
                                    com.deanxworld.ui.debug.ImaginationCard(imagination, thinking, viewModel::setImaginationEnabled,
                                        viewModel::setImaginationLimit, viewModel::thinkNow)
                                }
                            },
                        )
                    },
                )
            }
        }
    }
}
