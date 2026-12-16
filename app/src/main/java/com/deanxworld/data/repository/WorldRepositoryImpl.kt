package com.deanxworld.data.repository

import androidx.room.withTransaction
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.mapper.toDomain
import com.deanxworld.data.mapper.toEntity
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.repository.WorldRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed repository. Keeps the last snapshot in memory so live ticks don't re-read
 * every row; Room stays the source of truth across process death.
 */
class WorldRepositoryImpl(private val db: AppDatabase) : WorldRepository {

    @Volatile private var cache: WorldSnapshot? = null

    override suspend fun loadSnapshot(): WorldSnapshot? {
        cache?.let { return it }
        val loaded = db.withTransaction {
            val world = db.worldStateDao().get() ?: return@withTransaction null
            WorldSnapshot(
                world = world.toDomain(),
                roles = db.roleDao().getAll().map { it.toDomain() },
                citizens = db.citizenDao().getAll().map { it.toDomain() },
                techStates = db.techDao().getAll().map { it.toDomain() },
                projects = db.projectDao().getAll().map { it.toDomain() },
                assignments = db.assignmentDao().getAll().map { it.toDomain() },
                needs = db.roleNeedDao().getAll().map { it.toDomain() },
                civic = com.deanxworld.domain.model.CivicState(
                    government = db.civicDao().government()?.toDomain(),
                    works = db.civicDao().works().map { it.toDomain() },
                    policies = db.civicDao().policies().map { it.toDomain() },
                    lessons = db.civicDao().lessons().map { it.toDomain() },
                ),
                frontier = loadFrontier(),
                expeditions = db.expeditionDao().recent(com.deanxworld.domain.model.Expedition.KEEP).map { it.toDomain() },
                creations = com.deanxworld.domain.model.CreationState(
                    db.creationDao().creations().map { it.toDomain() },
                    db.creationDao().terrain().mapNotNull { it.toDomain() },
                    db.creationDao().culture().map { it.toDomain() },
                ),
            )
        }
        cache = loaded
        return loaded
    }

    override suspend fun saveSnapshot(
        snapshot: WorldSnapshot, newEvents: List<SimEvent>, newTrials: List<PrototypeTrial>, newElders: List<com.deanxworld.domain.model.Elder>,
    ) {
        db.withTransaction {
            if (newElders.isNotEmpty()) {
                db.elderDao().insertAll(newElders.map { it.toEntity() })
                newElders.map { it.id }.chunked(500).forEach { db.citizenDao().deleteIds(it) }
            }
            write(snapshot, newEvents, newTrials)
        }
        cache = snapshot
    }

    /** Bounded: open rows, the latest five, and GROUP BY aggregates; never the whole history. */
    private suspend fun loadFrontier(): com.deanxworld.domain.model.FrontierState {
        val dao = db.frontierDao()
        return com.deanxworld.domain.model.FrontierState(
            open = dao.open().map { it.toDomain() },
            recent = dao.recent(5).map { it.toDomain() },
            depths = dao.depths().associate { "${it.pairId}|${it.mechanism}" to it.depth },
            pairCounts = dao.pairCounts().associate { it.pairId to it.n },
            effectPoints = dao.effectCounts().mapNotNull { e ->
                runCatching { com.deanxworld.domain.model.FrontierEffect.valueOf(e.effect) }.getOrNull()?.let { it to e.n }
            }.toMap(),
        )
    }

    override suspend fun frontierPage(discipline: com.deanxworld.domain.model.FrontierDiscipline, limit: Int, offset: Int) =
        db.frontierDao().page(discipline.name, limit.coerceIn(1, 100), offset.coerceAtLeast(0)).map { it.toDomain() }

    override suspend fun frontierNode(id: String) = db.frontierDao().byId(id)?.toDomain()

    override suspend fun saveFrontierPaper(id: String, paper: String, source: String) {
        db.frontierDao().setPaper(id, paper, source)
        cache = cache?.let { c ->
            fun fix(l: List<com.deanxworld.domain.model.FrontierRecord>) = l.map { if (it.id == id) it.copy(paper = paper, paperSource = source) else it }
            c.copy(frontier = c.frontier.copy(recent = fix(c.frontier.recent), changed = fix(c.frontier.changed)))
        }
    }

    override suspend fun setFrontierFocus(tags: Set<String>) {
        db.withTransaction {
            val w = db.worldStateDao().get() ?: return@withTransaction
            db.worldStateDao().upsert(w.copy(frontierFocusTags = tags.sorted().joinToString(",")))
        }
        cache = cache?.let { it.copy(world = it.world.copy(frontierFocusTags = tags)) }
    }

    override suspend fun elders(limit: Int, offset: Int) = db.elderDao().page(limit.coerceIn(1, 100), offset.coerceAtLeast(0)).map { it.toDomain() }
    override suspend fun notableElders(limit: Int) = db.elderDao().notable(limit.coerceIn(1, 20)).map { it.toDomain() }
    override suspend fun elderCount() = db.elderDao().count()
    override suspend fun elder(id: Long) = db.elderDao().byId(id)?.toDomain()

    override suspend fun replaceWorld(snapshot: WorldSnapshot, newEvents: List<SimEvent>) {
        db.withTransaction {
            db.assignmentDao().deleteAll()
            db.prototypeTrialDao().deleteAll()
            db.roleNeedDao().deleteAll()
            db.prophetCommandDao().deleteAll()
            db.artifactDao().deleteAll()
            db.prophetMessageDao().deleteAll()
            db.buildingRemodelDao().deleteAll()
            db.civicDao().deleteGovernment()
            db.civicDao().deleteWorks()
            db.civicDao().deletePolicies()
            db.civicDao().deleteLessons()
            db.elderDao().deleteAll()
            db.frontierDao().deleteAll()
            db.expeditionDao().deleteAll()
            db.bulletinDao().deleteAll()
            db.creationDao().deleteCreations()
            db.creationDao().deleteTerrain()
            db.creationDao().deleteCulture()
            db.projectDao().deleteAll()
            db.citizenDao().deleteAll()
            db.techDao().deleteAll()
            db.roleDao().deleteAll()
            db.simEventDao().deleteAll()
            db.worldStateDao().deleteAll()
            write(snapshot, newEvents, emptyList())
        }
        cache = snapshot
    }

    private suspend fun write(snapshot: WorldSnapshot, newEvents: List<SimEvent>, newTrials: List<PrototypeTrial>) {
        db.worldStateDao().upsert(snapshot.world.toEntity())
        db.roleDao().upsertAll(snapshot.roles.map { it.toEntity() })
        db.citizenDao().upsertAll(snapshot.citizens.map { it.toEntity() })
        db.techDao().upsertAll(snapshot.techStates.map { it.toEntity() })
        db.projectDao().upsertAll(snapshot.projects.map { it.toEntity() })
        db.assignmentDao().deleteAll()
        db.assignmentDao().insertAll(snapshot.assignments.map { it.toEntity() })
        db.roleNeedDao().upsertAll(snapshot.needs.map { it.toEntity() })
        val civic = snapshot.civic
        civic.government?.let { db.civicDao().upsertGovernment(it.toEntity()) } ?: db.civicDao().deleteGovernment()
        if (civic.works.isNotEmpty()) db.civicDao().upsertWorks(civic.works.map { it.toEntity() })
        if (civic.policies.isNotEmpty()) db.civicDao().upsertPolicies(civic.policies.map { it.toEntity() })
        if (civic.lessons.isNotEmpty()) db.civicDao().upsertLessons(civic.lessons.map { it.toEntity() })
        // Phase 6B: only frontier rows this advance created or changed (papers are written separately and kept).
        val rows = (snapshot.frontier.open + snapshot.frontier.changed).distinctBy { it.id }.mapNotNull { r ->
            r.toEntity()?.let { e -> if (e.paper == null) db.frontierDao().byId(e.id)?.let { old -> e.copy(paper = old.paper, paperSource = old.paperSource) } ?: e else e }
        }
        if (rows.isNotEmpty()) db.frontierDao().upsertAll(rows)
        // Phase 7: a handful of rows at most; only those this advance could have changed.
        val prev = cache?.expeditions
        val exp = if (prev == null) snapshot.expeditions else snapshot.expeditions.filter { it !in prev }
        if (exp.isNotEmpty()) {
            db.expeditionDao().upsertAll(exp.map { it.toEntity() })
            db.expeditionDao().pruneTo(com.deanxworld.domain.model.Expedition.KEEP)
        }
        // Phase 8A: only rows this advance created or changed (a few at most; notes are written separately).
        val pc = cache?.creations
        val cs = snapshot.creations
        fun <T> changed(now: List<T>, before: List<T>?): List<T> = if (before == null) now else HashSet(before).let { old -> now.filter { it !in old } }
        changed(cs.creations, pc?.creations).takeIf { it.isNotEmpty() }?.let { l -> db.creationDao().upsertCreations(l.map { it.toEntity() }) }
        changed(cs.terrain, pc?.terrain).takeIf { it.isNotEmpty() }?.let { l -> db.creationDao().upsertTerrain(l.map { it.toEntity() }) }
        changed(cs.culture, pc?.culture).takeIf { it.isNotEmpty() }?.let { l -> db.creationDao().upsertCulture(l.map { it.toEntity() }) }
        if (newEvents.isNotEmpty()) db.simEventDao().insertAll(newEvents.map { it.toEntity() })
        if (newTrials.isNotEmpty()) db.prototypeTrialDao().insertAll(newTrials.map { it.toEntity() })
        // Phase 3: cap the logs so they never grow without bound.
        if (newEvents.isNotEmpty()) db.simEventDao().pruneTo(EVENT_CAP)
        if (newTrials.isNotEmpty()) db.prototypeTrialDao().pruneTo(TRIAL_CAP)
    }

    override suspend fun saveCreationNote(kind: String, id: Long, markdown: String) {
        when (kind) {
            "C" -> db.creationDao().setCreationNote(id, markdown)
            "T" -> db.creationDao().setTerrainNote(id, markdown)
            else -> db.creationDao().setCultureNote(id, markdown)
        }
        cache = cache?.let { c ->
            val cs = c.creations
            c.copy(creations = when (kind) {
                "C" -> cs.copy(creations = cs.creations.map { if (it.id == id) it.copy(cachedNoteMarkdown = markdown) else it })
                "T" -> cs.copy(terrain = cs.terrain.map { if (it.id == id) it.copy(cachedNoteMarkdown = markdown) else it })
                else -> cs.copy(culture = cs.culture.map { if (it.id == id) it.copy(cachedNoteMarkdown = markdown) else it })
            })
        }
    }

    override suspend fun setCanopy(permille: Int) {
        val v = permille.coerceIn(0, 1000)
        if (cache?.world?.canopyPermille == v) return
        db.creationDao().setCanopy(v)
        cache = cache?.let { it.copy(world = it.world.copy(canopyPermille = v)) }
    }

    override suspend fun bulletinArticle(periodKey: String) = db.bulletinDao().get(periodKey)?.let {
        com.deanxworld.domain.model.BulletinArticle(it.periodKey, it.title, it.content, it.source)
    }

    override suspend fun saveBulletinArticle(a: com.deanxworld.domain.model.BulletinArticle, realMs: Long) {
        db.bulletinDao().upsert(com.deanxworld.data.db.entity.BulletinArticleEntity(a.periodKey, a.title, a.content, a.source, realMs))
    }

    override fun observeRecentEvents(limit: Int): Flow<List<SimEvent>> =
        db.simEventDao().observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun eventsSince(worldMs: Long): List<SimEvent> =
        db.simEventDao().since(worldMs).map { it.toDomain() }

    override fun observeRecentTrials(limit: Int): Flow<List<PrototypeTrial>> =
        db.prototypeTrialDao().observeRecent(limit).map { list -> list.map { it.toDomain() } }

    companion object {
        const val EVENT_CAP = 5_000
        const val TRIAL_CAP = 1_000
    }
}
