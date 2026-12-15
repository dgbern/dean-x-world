package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.ArtifactRequest
import com.deanxworld.domain.prophet.Contributor
import com.deanxworld.domain.prophet.LocalProphetRepository
import kotlinx.coroutines.sync.Mutex

/**
 * Phase 4: writes the finished work of every completed decree, one Prophet call each, outside
 * the simulation and outside the world lock. Revisions add a new version to the original decree.
 */
class ArtifactUseCase(
    private val session: WorldSession,
    /** True when a remote Prophet is configured; then an offline draft is held back for a few retries. */
    private val remoteConfigured: () -> Boolean = { false },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val running = Mutex()
    /** commandId -> (failed remote attempts, real time of the last one). In memory: a restart retries afresh. */
    private val attempts = HashMap<Long, Pair<Int, Long>>()

    /**
     * Returns how many works were written. Safe to call every tick: if a pass is already running
     * (a slow API call), this one returns at once instead of queuing behind it.
     */
    suspend fun generatePending(): Int {
        if (!running.tryLock()) return 0
        try {
            return generate()
        } finally {
            running.unlock()
        }
    }

    private suspend fun generate(): Int {
        val jobs = session.locked {
            val s = session.loadOrCreate()
            val ctx = session.prophetContext(s)
            session.commands.pendingArtifacts().map { c -> c to request(s, c, ctx) }
        }
        var written = 0
        for ((c, req) in jobs) {
            val (failed, last) = attempts[c.id] ?: (0 to 0L)
            if (failed > 0 && nowMs() - last < RETRY_BACKOFF_MS * failed) continue
            val draft = session.prophet.compose(req)
            // The remote Prophet is configured but failed (busy, 503, timeout): try again later
            // before settling for the offline draft, so the Creator gets the real work.
            if (draft.source == LocalProphetRepository.SOURCE && remoteConfigured() && failed + 1 < MAX_REMOTE_ATTEMPTS) {
                attempts[c.id] = (failed + 1) to nowMs()
                continue
            }
            attempts.remove(c.id)
            written++
            session.locked {
                val s = session.loadOrCreate()
                val targetId = c.parentCommandId ?: c.id
                session.commands.insertArtifact(
                    Artifact(
                        commandId = targetId, version = req.version, title = draft.title, format = draft.format,
                        content = draft.content, source = draft.source, critique = req.critique,
                        createdAtWorldMs = s.world.worldTimeMs, intro = draft.intro,
                    ),
                )
                session.commands.byId(c.id)?.let {
                    session.commands.update(it.copy(artifact = draft.content, artifactStatus = ArtifactStatus.READY))
                }
                if (c.parentCommandId != null) {
                    session.commands.byId(c.parentCommandId)?.let {
                        session.commands.update(it.copy(artifact = draft.content, artifactStatus = ArtifactStatus.READY))
                    }
                }
                val what = if (req.version > 1) "${draft.title} (version ${req.version})" else draft.title
                session.repository.saveSnapshot(
                    s,
                    listOf(
                        SimEvent(
                            worldTimeMs = s.world.worldTimeMs, type = SimEventType.ARTIFACT_READY, refId = targetId.toString(),
                            message = "Finished work: \"$what\"" + if (draft.source == LocalProphetRepository.SOURCE) " (written offline)" else "",
                        ),
                    ),
                )
            }
        }
        return written
    }

    private suspend fun request(s: WorldSnapshot, c: ProphetCommand, ctx: com.deanxworld.domain.prophet.ProphetContext): ArtifactRequest {
        val target = c.parentCommandId?.let { session.commands.byId(it) } ?: c
        val previous = session.commands.artifacts(target.id)
        val form = formOf(target)
        val format = when {
            target.intent == CommandIntent.COMMISSION -> ArtifactFormat.MARKDOWN
            form in LocalProphetRepository.CODE_FORMS -> ArtifactFormat.CODE
            target.intent == CommandIntent.CREATE && form !in LocalProphetRepository.PROSE_FORMS -> ArtifactFormat.VERSE
            else -> ArtifactFormat.PROSE
        }
        val roles = rolesFor(s, target, c)
        val pool = s.citizens.filter { it.roleId in roles }
        val team = pool.sortedWith(compareByDescending<com.deanxworld.domain.model.Citizen> { it.skillLevel }.thenBy { it.id })
            .take(5).map { Contributor(it.name, SynthesisCatalog.name(it.roleId), it.skillLevel) }
        val theoretical = pool.count { it.methodStyle == MethodStyle.THEORETICAL } * 2 >= pool.size
        val monumental = pool.count { it.scaleStyle == ScaleStyle.MONUMENTAL } * 2 > pool.size
        val style = (if (theoretical) "Theoretical" else "Experimental") + " and " + (if (monumental) "Monumental" else "Minimalist")
        return ArtifactRequest(
            commandId = target.id,
            intent = target.intent,
            subject = target.subject,
            form = form,
            format = format,
            decreeText = target.text,
            context = ctx,
            team = team,
            dominantStyle = style,
            version = previous.size + 1,
            previousDraft = if (c.intent == CommandIntent.REVISE) (previous.lastOrNull()?.content ?: target.artifact) else null,
            critique = if (c.intent == CommandIntent.REVISE) c.text else null,
        )
    }

    /** The roles whose people did the work. */
    private fun rolesFor(s: WorldSnapshot, target: ProphetCommand, c: ProphetCommand): Set<String> {
        val project = s.projects.firstOrNull { it.id == (c.projectId ?: target.projectId) }
        return when {
            target.intent == CommandIntent.RESEARCH -> TechCatalog.byId[target.targetTechId]
                ?.let { setOfNotNull(it.disciplineRoleId, it.specialistRoleId) } ?: setOf(RoleCatalog.THINKER)
            target.intent == CommandIntent.BEAUTIFY -> setOf(
                SynthesisCatalog.CIVIC_PLANNER, SynthesisCatalog.ARCHITECT, RoleCatalog.BUILDER, RoleCatalog.STORYTELLER, SynthesisCatalog.ENGINEER,
            )
            project?.kind == ProjectKind.SOFTWARE -> setOf(RoleCatalog.THINKER, SynthesisCatalog.SOFTWARE_ENGINEER)
            project?.kind == ProjectKind.CONSTRUCTION || target.intent == CommandIntent.BUILD ->
                setOf(RoleCatalog.BUILDER, SynthesisCatalog.ARCHITECT)
            else -> setOf(RoleCatalog.STORYTELLER, SynthesisCatalog.LINGUIST)
        }
    }

    companion object {
        const val MAX_REMOTE_ATTEMPTS = 4
        const val RETRY_BACKOFF_MS = 60_000L

        fun formOf(c: ProphetCommand): String = when (c.intent) {
            CommandIntent.RESEARCH -> "thesis"
            CommandIntent.BUILD -> "dedication"
            CommandIntent.BEAUTIFY -> "civic chronicle"
            CommandIntent.REMODEL -> "dedication"
            CommandIntent.COMMISSION -> c.subject.substringBefore(" on ").trim().ifEmpty { "report" }
            else -> c.subject.substringBefore(" about ").trim().ifEmpty { "poem" }
        }
    }
}
