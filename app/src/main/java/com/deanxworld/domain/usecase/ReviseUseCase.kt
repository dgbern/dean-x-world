package com.deanxworld.domain.usecase

import com.deanxworld.domain.engine.DecreePlanner
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.LocalProphetRepository

/**
 * Phase 4 revision loop: the Creator critiques a finished work. That opens a Revision project
 * that uses citizen bandwidth; when it completes, the Prophet rewrites the draft with the critique
 * (ArtifactUseCase). The critique's lasting taste rules are saved as Divine Preferences.
 */
class ReviseUseCase(private val session: WorldSession) {

    data class Result(val command: ProphetCommand?, val snapshot: WorldSnapshot?, val error: String? = null)

    suspend operator fun invoke(commandId: Long, critique: String): Result {
        val text = critique.trim()
        if (text.isEmpty()) return Result(null, null, "Say what to change.")
        val result = session.locked { open(commandId, text) }
        if (result.command != null) learn(result.command.parentCommandId ?: commandId, text)
        return result
    }

    private suspend fun open(commandId: Long, critique: String): Result {
        val parent = session.commands.byId(commandId) ?: return Result(null, null, "No such decree.")
        if (parent.status != CommandStatus.COMPLETED || parent.artifactStatus != ArtifactStatus.READY) {
            return Result(null, null, "That work is not finished yet.")
        }
        if (session.commands.active().any { it.parentCommandId == parent.id }) {
            return Result(null, null, "A revision of this work is already under way.")
        }
        val loaded = session.loadOrCreate()
        val now = loaded.world.worldTimeMs
        val version = session.commands.artifacts(parent.id).size + 1
        val form = ArtifactUseCase.formOf(parent)
        val kind = if (form in LocalProphetRepository.CODE_FORMS) ProjectKind.SOFTWARE else ProjectKind.CREATIVE
        val (planned, project) = DecreePlanner.addProject(loaded, kind, "Revise: ${parent.subject} (v$version)", revision = true)
        val advanced = session.advance(planned, now)
        val reply = "The makers take up the draft again. Version $version is under way."
        val command = ProphetCommand(
            text = critique, intent = CommandIntent.REVISE, subject = parent.subject, targetTechId = null,
            projectId = project.id, status = CommandStatus.ACTIVE, prophetReply = reply, createdAtWorldMs = now,
            parentCommandId = parent.id,
        )
        val id = session.commands.insert(command)
        session.repository.saveSnapshot(
            advanced.snapshot,
            advanced.events + SimEvent(
                worldTimeMs = now, type = SimEventType.COMMAND_ISSUED, refId = id.toString(),
                message = "Revision of \"${parent.subject}\" decreed: \"$critique\"",
            ),
            advanced.trials, advanced.retired,
        )
        return Result(command.copy(id = id), advanced.snapshot)
    }

    /** Ask the Prophet for the critique's lasting rules (outside the lock) and keep the new ones. */
    private suspend fun learn(sourceCommandId: Long, critique: String) {
        val (existing, subject) = session.locked {
            session.commands.activePreferences() to (session.commands.byId(sourceCommandId)?.subject ?: "")
        }
        val rules = session.prophet.extractPreferences(critique, subject, existing.map { it.rule })
            .map { it.trim().take(MAX_RULE_LENGTH) }
            .filter { it.length >= 4 }
            .distinctBy { it.lowercase() }
            .filter { r -> existing.none { it.rule.equals(r, ignoreCase = true) } }
            .take(3)
        if (rules.isEmpty()) return
        session.locked {
            val s = session.loadOrCreate()
            for (r in rules) {
                session.commands.insertPreference(DivinePreference(rule = r, sourceCommandId = sourceCommandId, createdAtWorldMs = s.world.worldTimeMs))
            }
            // Keep the memory concise: only the newest MAX_ACTIVE rules stay active.
            val active = session.commands.activePreferences()
            active.dropLast(MAX_ACTIVE).forEach { session.commands.setPreferenceActive(it.id, false) }
            session.repository.saveSnapshot(
                s,
                rules.map {
                    SimEvent(worldTimeMs = s.world.worldTimeMs, type = SimEventType.PREFERENCE_LEARNED, refId = null, message = "The people learned: \"$it\"")
                },
            )
        }
    }

    companion object {
        const val MAX_ACTIVE = 25
        const val MAX_RULE_LENGTH = 160
    }
}
