package com.deanxworld.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.deanxworld.ui.debug.DebugScreen
import com.deanxworld.ui.debug.DebugViewModel
import com.deanxworld.ui.theme.DeanWorldTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: DebugViewModel by viewModels { DebugViewModel.Factory }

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
                Scaffold(Modifier.fillMaxSize()) { padding ->
                    DebugScreen(
                        state = state,
                        onAdvanceDays = viewModel::advanceDays,
                        onPretendAway = viewModel::pretendAway,
                        onReset = viewModel::reset,
                        onSetCap = viewModel::setPopulationCap,
                        onRaiseNeed = viewModel::raiseNeed,
                        onNextTrial = viewModel::setNextTrial,
                        modifier = Modifier.padding(padding),
                    )
                }
            }
        }
    }
}
