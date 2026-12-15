package com.deanxworld.domain

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.prophet.ArtifactDraft
import com.deanxworld.domain.prophet.ArtifactRequest
import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.DigestSummary
import com.deanxworld.domain.prophet.FallbackProphetRepository
import com.deanxworld.domain.prophet.LocalProphetRepository
import com.deanxworld.domain.prophet.ProphetContext
import com.deanxworld.domain.prophet.ProphetRepository
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.ArtifactUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** A stand-in for Gemini that records what it was asked. */
class RecordingProphet(var fail: Boolean = false) : ProphetRepository {
    val composed = ArrayList<ArtifactRequest>()
    override suspend fun interpret(text: String, context: ProphetContext): Decree {
        if (fail) throw IOException("offline")
        return Decree.Create("poem", "the sea", "Remote heard you.")
    }
    override suspend fun brief(digest: DigestSummary, context: ProphetContext): String {
        if (fail) throw IOException("offline")
        return "Remote brief"
    }
    override suspend fun compose(request: ArtifactRequest): ArtifactDraft {
        if (fail) throw IOException("offline")
        composed += request
        return ArtifactDraft("Remote v${request.version}", "Remote content v${request.version}", request.format, "GEMINI")
    }
    override suspend fun extractPreferences(critique: String, subject: String, existing: List<String>): List<String> {
        if (fail) throw IOException("offline")
        return listOf("Prefer five-stanza poems", "Go deeper")
    }
}

class Phase4Test {
    private val year = 365 * TimeScale.DAY_MS
    private val remote = RecordingProphet()
    private val fallback = FallbackProphetRepository(remote = { remote })
    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val session = WorldSession(repo, SimulationEngine(), FakeClock(1_700_000_000_000L), commands, fallback)
    private val catchUp = CatchUpUseCase(session)
    private val advance = AdvanceUseCase(session)
    private val artifacts = ArtifactUseCase(session)
    private val revise = ReviseUseCase(session)

    // ---- Eras 3–5 ----

    @Test fun `catalog reaches era 5 with valid prerequisites and specialists`() {
        val byId = TechCatalog.byId
        assertEquals(5, TechCatalog.nodes.maxOf { it.era })
        TechCatalog.nodes.forEachIndexed { i, n ->
            for (p in n.prerequisites) {
                val pre = byId.getValue(p)
                assertTrue("${n.id} needs ${p} defined earlier", TechCatalog.nodes.indexOf(pre) < i)
                assertTrue("${n.id} prerequisite era", pre.era <= n.era)
            }
            n.specialistRoleId?.let { assertTrue("$it is a recipe", it in SynthesisCatalog.byId) }
            n.retrySpecialistRoleId?.let { assertTrue(it in SynthesisCatalog.byId) }
        }
        for (role in listOf("SOFTWARE_ENGINEER", "SYSTEMS_ENGINEER", "AI_ARCHITECT", "ROCKET_SCIENTIST", "MEGASTRUCTURE_BUILDER")) {
            assertTrue(role, TechCatalog.nodes.any { it.specialistRoleId == role })
        }
        assertTrue(TechCatalog.nodes.count { it.era >= 3 && it.isPrototype } >= 10)
        // Every recipe's parents exist, and tiers are finite.
        SynthesisCatalog.recipes.forEach { assertTrue(SynthesisCatalog.tier(it.id) in 1..4) }
    }

    @Test fun `a world that finished the old tree opens Era 3 on load`() {
        val g = SeedGenerator.genesis(seed = 5, nowRealMs = 0).snapshot
        // Simulate a Phase 3 save: only the 30 old techs, all unlocked.
        // (Phase 6B's medicine and utility branches did not exist then: they open alongside, lowest era first.)
        val sixB = TechCatalog.medicineIds + TechCatalog.utilityIds
        val old = TechCatalog.nodes.filter { it.era <= 2 && it.id !in sixB }.map { TechState(it.id, TechStatus.UNLOCKED, 0) }
        val s = g.copy(techStates = old, world = g.world.copy(currentEra = 2))
        val r = SimulationEngine().advance(s, s.world.worldTimeMs + 2 * year)
        val st = r.snapshot.techStates.associateBy { it.techId }
        assertEquals(TechCatalog.nodes.size, st.size)
        val electricity = st.getValue("ELECTRICITY").status
        assertTrue("Electricity opened, was $electricity", electricity != TechStatus.LOCKED)
        assertEquals(TechStatus.LOCKED, st.getValue("SPACE_ELEVATOR").status)
        assertTrue(r.events.none { it.type == SimEventType.TECH_UNLOCKED && TechCatalog.byId.getValue(it.refId!!).era >= 4 })
    }

    // ---- Prophet fallback ----

    @Test fun `remote failure falls back to the local prophet`() = runTest {
        remote.fail = true
        val d = fallback.interpret("Research steam power", session.context(SeedGenerator.genesis(1, 0).snapshot))
        assertTrue(d is Decree.Research)
        assertEquals(false, fallback.status.value.lastRemoteOk)
        assertEquals("offline", fallback.status.value.lastError)
        remote.fail = false
        assertTrue(fallback.interpret("anything", session.context(SeedGenerator.genesis(1, 0).snapshot)) is Decree.Create)
        assertEquals(true, fallback.status.value.lastRemoteOk)
    }

    @Test fun `no remote configured uses local without error`() = runTest {
        val f = FallbackProphetRepository(remote = { null })
        assertTrue(f.interpret("Build a tower", session.context(SeedGenerator.genesis(1, 0).snapshot)) is Decree.Build)
        assertFalse(f.status.value.remoteConfigured)
    }

    // ---- Artifacts and revision ----

    private suspend fun finishedPoem(): Long {
        catchUp()
        IssueCommandUseCase(session)("Write a poem about the sea")
        repeat(10) { if (commands.all.value.first().status == CommandStatus.ACTIVE) advance(year) }
        val c = commands.all.value.first()
        assertEquals(CommandStatus.COMPLETED, c.status)
        assertEquals(ArtifactStatus.PENDING, c.artifactStatus)
        assertNull("no network work inside catch-up", c.artifact)
        assertEquals(1, artifacts.generatePending())
        return c.id
    }

    @Test fun `finished decree gets a real artifact with world context`() = runTest {
        val id = finishedPoem()
        val c = commands.byId(id)!!
        assertEquals(ArtifactStatus.READY, c.artifactStatus)
        assertEquals("Remote content v1", c.artifact)
        val req = remote.composed.single()
        assertEquals(ArtifactFormat.VERSE, req.format)
        assertEquals("poem", req.form)
        assertTrue(req.team.isNotEmpty())
        assertTrue(req.dominantStyle.contains(" and "))
        assertNull(req.previousDraft)
        assertEquals(1, commands.artifacts(id).single().version)
        assertEquals(0, artifacts.generatePending())
        assertTrue(repo.events.value.any { it.type == SimEventType.ARTIFACT_READY })
    }

    @Test fun `revision uses bandwidth, passes draft and critique, and learns preferences`() = runTest {
        val id = finishedPoem()
        val r = revise(id, "Too simple, make it 5 stanzas and deeper")
        assertNull(r.error)
        val rev = r.command!!
        assertEquals(CommandIntent.REVISE, rev.intent)
        assertEquals(id, rev.parentCommandId)
        val project = r.snapshot!!.projects.single { it.id == rev.projectId }
        assertEquals(ProjectKind.CREATIVE, project.kind)
        assertTrue("revision is staffed", r.snapshot!!.assignments.any { it.projectId == project.id })
        // Preferences learned and kept.
        assertEquals(listOf("Prefer five-stanza poems", "Go deeper"), commands.activePreferences().map { it.rule })
        // A second revision while one is running is refused.
        assertTrue(revise(id, "again").error != null)

        repeat(10) { if (commands.byId(rev.id)!!.status == CommandStatus.ACTIVE) advance(year) }
        assertEquals(CommandStatus.COMPLETED, commands.byId(rev.id)!!.status)
        artifacts.generatePending()
        val req = remote.composed.last()
        assertEquals(2, req.version)
        assertEquals("Remote content v1", req.previousDraft)
        assertEquals("Too simple, make it 5 stanzas and deeper", req.critique)
        assertEquals(listOf("Prefer five-stanza poems", "Go deeper"), req.context.preferences)
        assertEquals(listOf(1, 2), commands.artifacts(id).map { it.version })
        assertEquals("Remote content v2", commands.byId(id)!!.artifact)
    }

    @Test fun `offline artifacts still arrive, marked local`() = runTest {
        remote.fail = true
        val id = finishedPoem()
        val a = commands.artifacts(id).single()
        assertEquals(LocalProphetRepository.SOURCE, a.source)
        assertTrue(a.content.contains("the sea"))
    }

    @Test fun `a busy remote holds the work back for retries, then settles for offline`() = runTest {
        var clock = 0L
        val held = ArtifactUseCase(session, remoteConfigured = { true }, nowMs = { clock })
        catchUp()
        IssueCommandUseCase(session)("Write a poem about rain")
        repeat(10) { if (commands.all.value.first().status == CommandStatus.ACTIVE) advance(year) }
        remote.fail = true
        assertEquals(0, held.generatePending())
        assertEquals(ArtifactStatus.PENDING, commands.all.value.first().artifactStatus)
        assertEquals(0, held.generatePending()) // backing off
        repeat(ArtifactUseCase.MAX_REMOTE_ATTEMPTS) { clock += 10 * ArtifactUseCase.RETRY_BACKOFF_MS; held.generatePending() }
        assertEquals(ArtifactStatus.READY, commands.all.value.first().artifactStatus)
        assertEquals(LocalProphetRepository.SOURCE, commands.artifacts(commands.all.value.first().id).single().source)
    }

    @Test fun `a recovered remote delivers the real work on retry`() = runTest {
        var clock = 0L
        val held = ArtifactUseCase(session, remoteConfigured = { true }, nowMs = { clock })
        catchUp()
        IssueCommandUseCase(session)("Write a poem about rain")
        repeat(10) { if (commands.all.value.first().status == CommandStatus.ACTIVE) advance(year) }
        remote.fail = true
        held.generatePending()
        remote.fail = false
        clock += 10 * ArtifactUseCase.RETRY_BACKOFF_MS
        assertEquals(1, held.generatePending())
        assertEquals("GEMINI", commands.artifacts(commands.all.value.first().id).single().source)
    }

    @Test fun `code decrees become software work and code artifacts`() = runTest {
        catchUp()
        val r = IssueCommandUseCase(session).let { uc ->
            // The local parser decides here.
            remote.fail = true
            uc("Write a program that sorts names")
        }
        val p = r.snapshot.projects.single { it.id == r.command.projectId }
        assertEquals(ProjectKind.SOFTWARE, p.kind)
        repeat(10) { if (commands.all.value.first().status == CommandStatus.ACTIVE) advance(year) }
        remote.fail = false
        artifacts.generatePending()
        assertEquals(ArtifactFormat.CODE, remote.composed.single().format)
    }

    @Test fun `research decrees get a thesis`() = runTest {
        catchUp()
        IssueCommandUseCase(session).let { remote.fail = true; it("Research writing") }
        remote.fail = false
        repeat(40) { if (commands.all.value.first().status == CommandStatus.ACTIVE) advance(year) }
        artifacts.generatePending()
        val req = remote.composed.single()
        assertEquals("thesis", req.form)
        assertEquals(ArtifactFormat.PROSE, req.format)
        assertEquals("Writing", req.subject)
    }

    @Test fun `local parser handles code and thesis forms`() {
        val p = LocalProphetRepository()
        assertTrue((p.parse("Write a program that sorts names") as Decree.Create).isCode)
        assertEquals("thesis", (p.parse("Write a thesis on fusion") as Decree.Create).form)
        assertTrue(p.parse("Research artificial intelligence") is Decree.Research)
    }
}
