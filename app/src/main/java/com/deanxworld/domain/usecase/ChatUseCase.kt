package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.ChatRole
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.ProphetMessage
import com.deanxworld.domain.model.RemodelStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.BuildingFact
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.ChatTurn
import com.deanxworld.domain.prophet.CitizenFact
import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.LiveWorld
import com.deanxworld.domain.prophet.WorkFact

/**
 * Phase 5.2: one turn of the conversation with the Prophet. The Creator's words and the
 * Prophet's reply are saved; the Prophet sees the last ten turns and a compact live world;
 * any action it chose launches real work through the same decree and revision paths as before.
 * Runs on user action only, never inside the simulation loop.
 */
class ChatUseCase(
    private val session: WorldSession,
    private val issue: IssueCommandUseCase,
    private val revise: ReviseUseCase,
) {
    data class Result(val reply: ProphetMessage, val snapshot: WorldSnapshot?)

    suspend fun send(text: String): Result {
        val chat = session.chat
        val history = chat.recentMessages(HISTORY).map { ChatTurn(it.role == ChatRole.CREATOR, it.text) }
        val (world, worldMs) = session.locked {
            val s = session.loadOrCreate()
            liveWorld(s, text) to s.world.worldTimeMs
        }
        chat.insertMessage(ProphetMessage(role = ChatRole.CREATOR, text = text.trim(), createdAtWorldMs = worldMs, createdAtRealMs = session.clock.nowMs()))

        // The network call happens outside the world lock: live ticks never wait on it.
        val answer = session.prophet.converse(ChatRequest(text.trim(), history, world))

        var commandId: Long? = null
        var snapshot: WorldSnapshot? = null
        var note = ""
        var deliverable: com.deanxworld.domain.prophet.ResearchAnswer? = null
        when (val a = answer.action) {
            ChatAction.Converse -> {}
            is ChatAction.Answer -> {
                // Phase 5.3: the clean deliverable is written by a second call, kept apart from the in-character reply.
                deliverable = session.prophet.research(
                    com.deanxworld.domain.prophet.ResearchRequest(text.trim(), a.topic, history.takeLast(4), world.context.preferences),
                )
            }
            is ChatAction.Revise -> {
                val r = revise(a.commandId, a.critique)
                commandId = r.command?.id
                snapshot = r.snapshot
                r.error?.let { note = " ($it)" }
            }
            else -> {
                val r = issue.decree(text.trim(), decreeOf(a, answer.reply))
                commandId = r.command.id
                snapshot = r.snapshot
                if (r.command.status == CommandStatus.COMPLETED && a is ChatAction.Research) note = " (${r.command.prophetReply})"
                // Phase 6A: name the government the decree goes to, unless the Prophet already did.
                val gov = r.snapshot.civic.government
                if (r.command.status == CommandStatus.ACTIVE && gov != null && gov.leaderName.isNotEmpty() &&
                    !answer.reply.contains(gov.leaderName.substringBefore(' '))
                ) com.deanxworld.domain.engine.Governance.relay(gov)?.let { note += " $it" }
            }
        }
        learn(answer.tasteRules, commandId, worldMs)
        // Phase 6B: the Creator steers the research frontier; Gemini's field, else the offline reading of their words.
        val focus = answer.frontierFocus ?: com.deanxworld.domain.prophet.FrontierFocus.parse(text)
        if (focus != null) {
            val changed = session.locked {
                val old = session.loadOrCreate().world.frontierFocusTags
                if (old != focus.toSet()) { session.repository.setFrontierFocus(focus.toSet()); true } else false
            }
            if (changed) note += " (" + SystemsView.focusNote(focus) + ")"
        }

        val msg = ProphetMessage(
            role = ChatRole.PROPHET, text = answer.reply + note, source = deliverable?.source ?: answer.source, actionType = answer.action.type,
            commandId = commandId, createdAtWorldMs = snapshot?.world?.worldTimeMs ?: worldMs, createdAtRealMs = session.clock.nowMs(),
            title = deliverable?.title, body = deliverable?.body,
        )
        val id = chat.insertMessage(msg)
        return Result(msg.copy(id = id), snapshot)
    }

    private fun decreeOf(a: ChatAction, reply: String): Decree = when (a) {
        is ChatAction.Remodel -> Decree.Remodel(a.targetKey, a.targetName, a.motif, a.projectTitle ?: "${a.targetName} as a ${a.motif.label}", reply)
        ChatAction.Beautify -> Decree.Beautify("the island", reply)
        is ChatAction.Build -> Decree.Build(a.structure, reply)
        is ChatAction.Research -> Decree.Research(a.techId, a.techName, reply)
        is ChatAction.Create -> Decree.Create(a.form, a.topic, reply)
        is ChatAction.Commission -> Decree.Commission(a.deliverable, a.topic, reply)
        ChatAction.Converse, is ChatAction.Revise, is ChatAction.Answer -> error("not a decree")
    }

    private suspend fun learn(rules: List<String>, commandId: Long?, worldMs: Long) {
        if (rules.isEmpty()) return
        val existing = session.commands.activePreferences().map { it.rule.lowercase() }
        for (r in rules) if (r.lowercase() !in existing) {
            session.commands.insertPreference(DivinePreference(rule = r, sourceCommandId = commandId, createdAtWorldMs = worldMs))
        }
    }

    /** Must be called under the world lock. */
    suspend fun liveWorld(s: WorldSnapshot, text: String): LiveWorld {
        val ctx = session.prophetContext(s)
        val projects = s.projects.associateBy { it.id }
        fun pct(id: Long) = projects[id]?.let { p -> if (p.workRequired <= 0) 0 else (p.workDone * 100 / p.workRequired).toInt().coerceIn(0, 100) } ?: 0
        val byCitizen = s.assignments.groupBy { it.citizenId }
        fun fact(c: com.deanxworld.domain.model.Citizen): CitizenFact {
            val work = byCitizen[c.id].orEmpty().mapNotNull { projects[it.projectId] }.filter { it.kind != ProjectKind.ARCHIVE }
            val doing = if (work.isEmpty()) "Studying freely in the Knowledge Archive"
            else work.joinToString(" and ") { "${it.title.replace("Build: ", "Building ").replace("Remodel: ", "Remodeling ")} (${pct(it.id)}%)" }
            return CitizenFact(c.fullName, SynthesisCatalog.name(c.roleId), c.skillLevel, doing,
                "${c.methodStyle.name.lowercase()}, ${c.scaleStyle.name.lowercase()}")
        }
        val words = text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.length >= 3 }.toSet()
        val mentioned = s.citizens.filter { c -> c.fullName.lowercase().split(' ').any { it in words } }.take(5).map(::fact)
        val notable = s.citizens.sortedByDescending { it.skillLevel }.take(6).map(::fact)

        val active = s.projects.filter { it.status == ProjectStatus.ACTIVE && it.kind != ProjectKind.ARCHIVE }
            .sortedWith(compareByDescending<com.deanxworld.domain.model.Project> { it.priority }.thenByDescending { pct(it.id) })
            .take(10).map { "${it.title} ${pct(it.id)}%" }
        val activeDecrees = session.commands.active().map { c -> "\"${c.text}\"" + (c.projectId?.let { " ${pct(it)}%" } ?: "") }

        val completed = session.commands.completedSince(-1)
        val works = completed.filter { it.artifactStatus == ArtifactStatus.READY }.takeLast(8).map { c ->
            WorkFact(c.id, session.commands.artifacts(c.id).lastOrNull()?.title ?: c.subject, ArtifactUseCase.formOf(c))
        }
        val names = completed.filter { it.intent == CommandIntent.BUILD && it.projectId != null }
            .associate { c -> c.projectId!! to (session.commands.artifacts(c.id).lastOrNull()?.title?.removePrefix("Dedication of the ") ?: c.subject) }

        val remodels = session.chat.remodels()
        fun building(key: String, name: String, aliases: List<String>): BuildingFact {
            val mine = remodels.filter { it.targetKey == key }
            val done = mine.filter { it.status == RemodelStatus.DONE || projects[it.projectId]?.status == ProjectStatus.COMPLETED }
            val busy = mine.firstOrNull { it !in done }
            return BuildingFact(key, name, aliases, done.lastOrNull()?.motif, done.size, busy?.let { it.motif to pct(it.projectId) })
        }
        val buildings = ArrayList<BuildingFact>()
        buildings += building(SANCTUARY, "Prophet's Sanctuary", listOf("sanctuary", "santuwaryo", "santuaryo", "temple", "templo", "dambana", "prophet's sanctuary", "the prophet's home"))
        buildings += building(RESEARCH_HUB, "Research Hub", listOf("research hub", "hub", "university", "unibersidad", "laboratory", "lab"))
        buildings += building(ARCHIVE, "Great Library", listOf("library", "great library", "archive", "knowledge archive", "aklatan", "silid-aklatan"))
        buildings += building(MAKER_YARDS, "Maker Yards", listOf("maker yards", "maker yard", "workshop", "forge", "pagawaan"))
        for (p in s.projects) {
            if (p.kind != ProjectKind.CONSTRUCTION || p.origin != ProjectOrigin.USER_COMMAND || p.status != ProjectStatus.COMPLETED) continue
            if (p.title.startsWith(BEAUTIFY_PREFIX) || p.title.startsWith(REMODEL_PREFIX)) continue
            val n = names[p.id] ?: p.title.removePrefix("Build: ")
            buildings += building("$LANDMARK_PREFIX${p.id}", n, listOf(n.lowercase().removePrefix("the ")))
        }

        val day = TimeScale.calendar(s.world.worldTimeMs).second
        val season = listOf("spring", "summer", "autumn", "winter")[(((day - 1) * 4) / TimeScale.DAYS_PER_YEAR).toInt().coerceIn(0, 3)]
        val events = session.repository.eventsSince(s.world.worldTimeMs - 3 * TimeScale.DAY_MS).takeLast(5).map { it.message.take(140) }
        val beauty = s.projects.count { it.title.startsWith(BEAUTIFY_PREFIX) && it.status == ProjectStatus.COMPLETED }.coerceAtMost(5)
        val civic = CivicView.facts(s, session.repository.notableElders(3), session.repository.elderCount())
        return LiveWorld(ctx, season, active, activeDecrees, notable, mentioned, buildings, beauty, works, events, civic, SystemsView.facts(s), CultureView.facts(s), CultureView.motifs(s),
            com.deanxworld.domain.prophet.CreationFacts.of(s))
    }

    companion object {
        const val HISTORY = 10
        const val SANCTUARY = "SANCTUARY"
        const val RESEARCH_HUB = "RESEARCH_HUB"
        const val ARCHIVE = "ARCHIVE"
        const val MAKER_YARDS = "MAKER_YARDS"
        const val LANDMARK_PREFIX = "LANDMARK:"
        const val BEAUTIFY_PREFIX = "Beautify: "
        const val REMODEL_PREFIX = "Remodel: "
    }
}
