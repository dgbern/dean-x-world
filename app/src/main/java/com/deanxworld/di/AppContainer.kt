package com.deanxworld.di

import android.content.Context
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.repository.CommandRepositoryImpl
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.LocalProphetRepository
import com.deanxworld.domain.prophet.ProphetRepository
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
    /** Phase 3 ships the offline Prophet; Phase 4 swaps an LLM-backed one in here. */
    private val prophet: ProphetRepository = LocalProphetRepository()
    private val session = WorldSession(worldRepository, engine, Clock.SYSTEM, commandRepository, prophet)

    /** The latest world, shared by every screen. Updated by whoever runs a use case. */
    val world = MutableStateFlow<WorldSnapshot?>(null)

    val catchUp = CatchUpUseCase(session)
    val advance = AdvanceUseCase(session)
    val resetWorld = ResetWorldUseCase(session)
    val debugTools = DebugToolsUseCase(session)
    val issueCommand = IssueCommandUseCase(session)
    val digest = DigestUseCase(session)
}
