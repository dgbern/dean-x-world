package com.deanxworld.domain

import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.repository.CommandRepository

import com.deanxworld.domain.model.NeedReason
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.RoleNeed
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.repository.WorldRepository
import com.deanxworld.domain.usecase.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeClock(var now: Long) : Clock {
    override fun nowMs() = now
}

class InMemoryWorldRepository : WorldRepository {
    var snapshot: WorldSnapshot? = null
    val events = MutableStateFlow<List<SimEvent>>(emptyList())
    var saves = 0

    override suspend fun loadSnapshot() = snapshot
    val trials = MutableStateFlow<List<PrototypeTrial>>(emptyList())

    val elders = ArrayList<com.deanxworld.domain.model.Elder>()

    override suspend fun saveSnapshot(
        snapshot: WorldSnapshot, newEvents: List<SimEvent>, newTrials: List<PrototypeTrial>, newElders: List<com.deanxworld.domain.model.Elder>,
    ) {
        elders += newElders
        this.snapshot = snapshot
        events.value = events.value + newEvents
        trials.value = trials.value + newTrials
        saves++
    }
    override suspend fun replaceWorld(snapshot: WorldSnapshot, newEvents: List<SimEvent>) {
        events.value = emptyList()
        trials.value = emptyList()
        saveSnapshot(snapshot, newEvents, emptyList())
    }
    override fun observeRecentEvents(limit: Int): Flow<List<SimEvent>> = events.map { it.takeLast(limit).reversed() }
    override suspend fun setCanopy(permille: Int) {
        snapshot = snapshot?.let { it.copy(world = it.world.copy(canopyPermille = permille)) }
    }
    override suspend fun saveCreationNote(kind: String, id: Long, markdown: String) {
        val s = snapshot ?: return
        val c = s.creations
        snapshot = s.copy(creations = when (kind) {
            "C" -> c.copy(creations = c.creations.map { if (it.id == id) it.copy(cachedNoteMarkdown = markdown) else it })
            "T" -> c.copy(terrain = c.terrain.map { if (it.id == id) it.copy(cachedNoteMarkdown = markdown) else it })
            else -> c.copy(culture = c.culture.map { if (it.id == id) it.copy(cachedNoteMarkdown = markdown) else it })
        })
    }
    override suspend fun eventsSince(worldMs: Long): List<SimEvent> = events.value.filter { it.worldTimeMs > worldMs }
    override fun observeRecentTrials(limit: Int): Flow<List<PrototypeTrial>> = trials.map { it.takeLast(limit).reversed() }
    override suspend fun elders(limit: Int, offset: Int) = elders.sortedByDescending { it.retiredAtWorldMs }.drop(offset).take(limit)
    override suspend fun notableElders(limit: Int) = elders.sortedByDescending { it.level }.take(limit)
    override suspend fun elderCount() = elders.size
    override suspend fun elder(id: Long) = elders.firstOrNull { it.id == id }

    // Phase 6B: frontier rows and cached papers, as Room keeps them.
    val papers = HashMap<String, Pair<String, String>>()
    override suspend fun frontierNode(id: String): com.deanxworld.domain.model.FrontierRecord? {
        val f = snapshot?.frontier ?: return null
        val r = (f.open + f.recent + f.changed).firstOrNull { it.id == id } ?: return null
        return papers[id]?.let { (p, src) -> r.copy(paper = p, paperSource = src) } ?: r
    }
    override suspend fun saveFrontierPaper(id: String, paper: String, source: String) { papers[id] = paper to source }
    val articles = HashMap<String, com.deanxworld.domain.model.BulletinArticle>()
    override suspend fun bulletinArticle(periodKey: String) = articles[periodKey]
    override suspend fun saveBulletinArticle(a: com.deanxworld.domain.model.BulletinArticle, realMs: Long) { articles[a.periodKey] = a }
    override suspend fun setFrontierFocus(tags: Set<String>) {
        snapshot = snapshot?.let { it.copy(world = it.world.copy(frontierFocusTags = tags)) }
    }
}

/** Phase 2 helpers. */
fun WorldSnapshot.withNeeds(vararg roleIds: String): WorldSnapshot = copy(
    needs = needs + roleIds.mapIndexed { i, id ->
        RoleNeed(id, NeedReason.DEBUG, null, world.worldTimeMs + i, NeedStatus.PENDING)
    },
)

fun WorldSnapshot.withCap(cap: Int) = copy(world = world.copy(populationCap = cap))

fun WorldSnapshot.withLevel(level: Int) = copy(citizens = citizens.map { it.copy(skillLevel = level) })

class InMemoryCommandRepository : CommandRepository {
    val all = MutableStateFlow<List<ProphetCommand>>(emptyList())
    val arts = MutableStateFlow<List<Artifact>>(emptyList())
    val prefs = MutableStateFlow<List<DivinePreference>>(emptyList())
    private var nextId = 1L
    override suspend fun active() = all.value.filter { it.status == CommandStatus.ACTIVE }
    override suspend fun completedSince(worldMs: Long) =
        all.value.filter { it.status == CommandStatus.COMPLETED && (it.completedAtWorldMs ?: 0) > worldMs }
    override suspend fun insert(command: ProphetCommand): Long {
        val id = nextId++
        all.value = all.value + command.copy(id = id)
        return id
    }
    override suspend fun update(command: ProphetCommand) {
        all.value = all.value.map { if (it.id == command.id) command else it }
    }
    override suspend fun deleteAll() { all.value = emptyList() }
    override fun observeRecent(limit: Int): Flow<List<ProphetCommand>> = all.map { it.takeLast(limit).reversed() }
    override suspend fun byId(id: Long) = all.value.firstOrNull { it.id == id }
    override suspend fun pendingArtifacts() = all.value.filter { it.artifactStatus == ArtifactStatus.PENDING }
    override suspend fun artifacts(commandId: Long) = arts.value.filter { it.commandId == commandId }.sortedBy { it.version }
    override suspend fun insertArtifact(artifact: Artifact): Long {
        val id = arts.value.size + 1L
        arts.value = arts.value + artifact.copy(id = id)
        return id
    }
    override fun observeArtifacts(commandId: Long): Flow<List<Artifact>> = arts.map { l -> l.filter { it.commandId == commandId } }
    override suspend fun activePreferences() = prefs.value.filter { it.active }
    override suspend fun insertPreference(preference: DivinePreference): Long {
        val id = prefs.value.size + 1L
        prefs.value = prefs.value + preference.copy(id = id)
        return id
    }
    override suspend fun setPreferenceActive(id: Long, active: Boolean) {
        prefs.value = prefs.value.map { if (it.id == id) it.copy(active = active) else it }
    }
    override fun observePreferences(): Flow<List<DivinePreference>> = prefs.map { l -> l.filter { it.active } }
}
