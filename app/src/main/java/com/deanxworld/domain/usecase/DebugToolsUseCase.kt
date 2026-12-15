package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.model.NeedReason
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.RoleNeed
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TrialOverride
import com.deanxworld.domain.model.WorldSnapshot

/** Debug Screen controls for Phase 2: population cap, forced needs, and the next prototype roll. */
class DebugToolsUseCase(private val session: WorldSession) {

    suspend fun setPopulationCap(cap: Int): WorldSnapshot = session.locked {
        val s = session.loadOrCreate()
        val updated = s.copy(world = s.world.copy(populationCap = cap.coerceAtLeast(1)))
        session.repository.saveSnapshot(updated, emptyList())
        updated
    }

    /** Queues a PENDING need for a matrix role; the next 30-day review acts on it. */
    suspend fun raiseNeed(roleId: String): WorldSnapshot = session.locked {
        require(SynthesisCatalog.isSynthesized(roleId)) { "$roleId is not in the Role-Synthesis Matrix" }
        val s = session.loadOrCreate()
        if (s.needs.any { it.roleId == roleId && it.status == NeedStatus.PENDING }) return@locked s
        val need = RoleNeed(roleId, NeedReason.DEBUG, null, s.world.worldTimeMs, NeedStatus.PENDING)
        val updated = s.copy(needs = s.needs.filterNot { it.roleId == roleId } + need)
        val event = SimEvent(
            worldTimeMs = s.world.worldTimeMs, type = SimEventType.NEED_RAISED, refId = roleId,
            message = "Need raised: ${SynthesisCatalog.name(roleId)} (debug)",
        )
        session.repository.saveSnapshot(updated, listOf(event))
        updated
    }

    fun setNextTrial(override: TrialOverride?) {
        session.pendingTrialOverride = override
    }

    fun nextTrial(): TrialOverride? = session.pendingTrialOverride
}
