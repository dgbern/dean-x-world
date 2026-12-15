package com.deanxworld.domain.usecase

import com.deanxworld.domain.engine.DecreePlanner
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.Decree

/**
 * Command Input: the user's decree goes to the Prophet, who parses it (locally in Phase 3) and
 * turns it into USER_COMMAND work. The world is re-planned at the current instant so citizens
 * are reassigned straight away.
 */
class IssueCommandUseCase(private val session: WorldSession) {
    companion object {
        /** Project title prefix of an island-wide Beautify decree. */
        const val BEAUTIFY_PREFIX = "Beautify: "
        const val REMODEL_PREFIX = "Remodel: "
        const val COMMISSION_PREFIX = "Commission: "
    }

    data class Result(val command: ProphetCommand, val snapshot: WorldSnapshot)

    /** Phase 5.2: apply a decree the Prophet already understood in conversation. */
    suspend fun decree(text: String, decree: Decree): Result = session.locked { apply(text, decree) }

    suspend operator fun invoke(text: String): Result {
        // Phase 4: the Prophet may be a network call, so ask before taking the world lock;
        // live ticks and catch-up never wait on it.
        val context = session.locked { session.prophetContext(session.loadOrCreate()) }
        val decree = session.prophet.interpret(text, context)
        return session.locked { apply(text, decree) }
    }

    private suspend fun apply(text: String, decree: Decree): Result {
        val loaded = session.loadOrCreate()
        val now = loaded.world.worldTimeMs

        var snapshot = loaded
        var projectId: Long? = null
        var status = CommandStatus.ACTIVE
        var reply = decree.reply
        val (intent, subject, techId) = when (decree) {
            is Decree.Research -> Triple(CommandIntent.RESEARCH, decree.techName, decree.techId)
            is Decree.Build -> Triple(CommandIntent.BUILD, decree.structure, null)
            is Decree.Remodel -> Triple(CommandIntent.REMODEL, decree.title, null)
            is Decree.Beautify -> Triple(CommandIntent.BEAUTIFY, "Beautify ${decree.scope}", null)
            is Decree.Create -> Triple(CommandIntent.CREATE, "${decree.form} about ${decree.topic}", null)
            is Decree.Commission -> Triple(CommandIntent.COMMISSION, "${decree.deliverable} on ${decree.topic}", null)
            is Decree.Unknown -> Triple(CommandIntent.UNKNOWN, text.trim(), null)
        }

        when (decree) {
            is Decree.Research -> {
                val state = snapshot.techStates.firstOrNull { it.techId == decree.techId }?.status
                if (state == TechStatus.UNLOCKED) {
                    status = CommandStatus.COMPLETED
                    reply = "${decree.techName} is already known to the people, Creator."
                } else {
                    snapshot = snapshot.copy(focusTechIds = snapshot.focusTechIds + decree.techId)
                }
            }
            is Decree.Build -> {
                val (s, p) = DecreePlanner.addProject(snapshot, ProjectKind.CONSTRUCTION, "Build: ${decree.structure}")
                snapshot = s
                projectId = p.id
            }
            is Decree.Create -> {
                val kind = if (decree.isCode) ProjectKind.SOFTWARE else ProjectKind.CREATIVE
                val (s, p) = DecreePlanner.addProject(snapshot, kind, "Create: a $subject")
                snapshot = s
                projectId = p.id
            }
            is Decree.Beautify -> {
                // Island-wide work: no single discipline, so every free hand can join.
                val (s, p) = DecreePlanner.addProject(snapshot, ProjectKind.CONSTRUCTION, "$BEAUTIFY_PREFIX${decree.scope}")
                val open = p.copy(requiredRoleId = null)
                snapshot = s.copy(projects = s.projects.map { if (it.id == p.id) open else it })
                projectId = p.id
            }
            is Decree.Remodel -> {
                // A remodel reworks what stands: 40% of a new building's work, Builders and Architects first.
                val (s, p) = DecreePlanner.addProject(snapshot, ProjectKind.CONSTRUCTION, "$REMODEL_PREFIX${decree.title}", revision = true)
                snapshot = s
                projectId = p.id
            }
            is Decree.Commission -> {
                // Real-world research: the scholars (Thinkers) lead; code goes to the Software Engineers' kind of work.
                val code = decree.deliverable in setOf("code", "program", "script")
                val (s, p) = DecreePlanner.addProject(snapshot, if (code) ProjectKind.SOFTWARE else ProjectKind.CREATIVE,
                    "$COMMISSION_PREFIX${decree.deliverable.replaceFirstChar { it.uppercase() }} on ${decree.topic}")
                val scholars = p.copy(requiredRoleId = com.deanxworld.domain.catalog.RoleCatalog.THINKER)
                snapshot = s.copy(projects = s.projects.map { if (it.id == p.id) scholars else it })
                projectId = p.id
            }
            is Decree.Unknown -> status = CommandStatus.REJECTED
        }

        // Phase 6A: the Prophet relays the decree to the government of the day.
        if (status == CommandStatus.ACTIVE) com.deanxworld.domain.engine.Governance.relay(snapshot.civic.government)?.let { reply = "$reply $it" }

        // Re-plan at this instant: opens decreed research and drafts citizens to decreed work.
        val result = session.advance(snapshot, now)
        snapshot = result.snapshot
        if (projectId == null && techId != null) {
            projectId = snapshot.projects.firstOrNull { it.techId == techId && it.status.name == "ACTIVE" }?.id
        }

        val command = ProphetCommand(
            text = text.trim(), intent = intent, subject = subject, targetTechId = techId, projectId = projectId,
            status = status, prophetReply = reply, createdAtWorldMs = now,
            completedAtWorldMs = if (status == CommandStatus.COMPLETED) now else null,
        )
        val id = session.commands.insert(command)
        if (decree is Decree.Remodel && projectId != null) {
            val done = session.chat.remodels().count { it.targetKey == decree.targetKey && it.status == com.deanxworld.domain.model.RemodelStatus.DONE }
            session.chat.insertRemodel(
                com.deanxworld.domain.model.BuildingRemodel(
                    targetKey = decree.targetKey, targetName = decree.targetName, motif = decree.motif, tier = done + 1,
                    projectId = projectId, commandId = id, status = com.deanxworld.domain.model.RemodelStatus.ACTIVE, createdAtWorldMs = now,
                ),
            )
        }
        val events = result.events + SimEvent(
            worldTimeMs = now, type = SimEventType.COMMAND_ISSUED, refId = id.toString(),
            message = "Decree: \"${command.text}\" — ${reply}",
        )
        session.repository.saveSnapshot(snapshot, events, result.trials, result.retired)
        return Result(command.copy(id = id), snapshot)
    }
}
