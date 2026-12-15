package com.deanxworld.di

import android.content.Context
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.repository.WorldRepository
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.Clock
import com.deanxworld.domain.usecase.DebugToolsUseCase
import com.deanxworld.domain.usecase.ResetWorldUseCase
import com.deanxworld.domain.usecase.WorldSession

/** Manual dependency injection: one instance of each, created on Application start. */
class AppContainer(context: Context) {
    private val database: AppDatabase = AppDatabase.build(context.applicationContext)
    val worldRepository: WorldRepository = WorldRepositoryImpl(database)
    private val engine = SimulationEngine()
    private val session = WorldSession(worldRepository, engine, Clock.SYSTEM)

    val catchUp = CatchUpUseCase(session)
    val advance = AdvanceUseCase(session)
    val resetWorld = ResetWorldUseCase(session)
    val debugTools = DebugToolsUseCase(session)
}
