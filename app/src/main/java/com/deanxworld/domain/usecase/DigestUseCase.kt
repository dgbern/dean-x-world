package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.CommandProgress
import com.deanxworld.domain.prophet.DigestSummary

/** The Prophet's Executive Digest: what happened since the user last read it. */
class DigestUseCase(private val session: WorldSession) {

    data class Digest(val summary: DigestSummary, val speech: String)

    suspend fun build(): Digest = session.locked {
        val s = session.loadOrCreate()
        val from = s.world.lastDigestWorldMs
        val events = session.repository.eventsSince(from)
        fun messages(type: SimEventType) = events.filter { it.type == type }.map { it.message }
        val summary = DigestSummary(
            elapsedWorldMs = (s.world.worldTimeMs - from).coerceAtLeast(0),
            fromWorldMs = from,
            toWorldMs = s.world.worldTimeMs,
            era = s.world.currentEra,
            eraName = TechCatalog.eraName(s.world.currentEra),
            erasEntered = events.filter { it.type == SimEventType.ERA_ADVANCED }
                .mapNotNull { it.refId?.toIntOrNull() }.map { TechCatalog.eraName(it) },
            techsUnlocked = events.filter { it.type == SimEventType.TECH_UNLOCKED }
                .mapNotNull { e -> e.refId?.let { TechCatalog.byId[it]?.name } },  // frontier breakthroughs are summarized under civic
            seeded = messages(SimEventType.SPECIALIST_SEEDED),
            upskilled = messages(SimEventType.CITIZEN_UPSKILLED),
            prototypeSuccesses = messages(SimEventType.PROTOTYPE_SUCCEEDED),
            prototypeFailures = messages(SimEventType.PROTOTYPE_FAILED),
            levelUps = events.filter { it.type == SimEventType.CITIZEN_LEVEL_UP }
                .sumOf { it.message.substringBefore(' ').toIntOrNull() ?: 0 },
            activeCommands = session.commands.active().map { progress(s, it) },
            completedCommands = session.commands.completedSince(from),
            civic = events.filter {
                it.type in setOf(
                    SimEventType.CIVIC_PROPOSED, SimEventType.CIVIC_ESTABLISHED, SimEventType.GOVERNMENT_FORMED,
                    SimEventType.GOVERNMENT_REFORMED, SimEventType.LEADER_CHOSEN,
                    SimEventType.GRID_STRAINED, SimEventType.CITIZEN_RETRAINED,
                )
            }.map { it.message } + events.filter { it.type == SimEventType.FRONTIER_BREAKTHROUGH }.let { f ->
                if (f.isEmpty()) emptyList()
                else listOf("${f.size} frontier breakthrough${if (f.size == 1) "" else "s"}, latest: ${f.last().message.removePrefix("Frontier breakthrough: ")}")
            },
            policies = messages(SimEventType.POLICY_PASSED),
            retirements = messages(SimEventType.CITIZEN_RETIRED),
            creations = events.filter {
                it.type in setOf(SimEventType.CREATION_PROPOSED, SimEventType.CREATION_COMPLETED, SimEventType.TERRAIN_SHAPED, SimEventType.CULTURE_FOUNDED)
            }.map { it.message }.takeLast(12),
            government = s.civic.government?.let { g -> "${g.form.label} under ${com.deanxworld.domain.engine.Governance.leaderLine(g)}" },
        )
        // The offline speech is instant; speak() can upgrade it with the remote Prophet afterwards.
        Digest(summary, LOCAL.brief(summary, session.context(s)))
    }

    /** Phase 4: the Prophet's own words for this digest (Gemini, or local on any failure). Outside the lock. */
    suspend fun speak(summary: DigestSummary): String {
        val ctx = session.locked { session.prophetContext(session.loadOrCreate()) }
        return session.prophet.brief(summary, ctx)
    }

    /** The user has read the digest: the next one starts from now. */
    suspend fun markRead(): WorldSnapshot = session.locked {
        val s = session.loadOrCreate()
        val updated = s.copy(world = s.world.copy(lastDigestWorldMs = s.world.worldTimeMs))
        session.repository.saveSnapshot(updated, emptyList())
        updated
    }

    companion object {
        private val LOCAL = com.deanxworld.domain.prophet.LocalProphetRepository()

        fun progress(s: WorldSnapshot, c: com.deanxworld.domain.model.ProphetCommand): CommandProgress {
            val project = s.projects.firstOrNull { it.id == c.projectId }
            return when (c.intent) {
                CommandIntent.RESEARCH -> {
                    val target = TechCatalog.byId[c.targetTechId]
                    val status = s.techStates.firstOrNull { it.techId == c.targetTechId }?.status
                    val live = s.projects.firstOrNull { it.techId == c.targetTechId && it.status.name == "ACTIVE" }
                    when {
                        status == TechStatus.UNLOCKED -> CommandProgress(c, 100, "known")
                        live != null -> CommandProgress(c, pct(live.workDone, live.workRequired), "researching ${target?.name}")
                        else -> CommandProgress(c, 0, "studying prerequisites first")
                    }
                }
                else -> if (project == null) CommandProgress(c, 0, "waiting") else
                    CommandProgress(c, pct(project.workDone, project.workRequired), project.title)
            }
        }

        private fun pct(done: Long, required: Long) =
            if (required <= 0) 0 else (done * 100 / required).toInt().coerceIn(0, 100)
    }
}
