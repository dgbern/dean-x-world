package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CreationStatus
import com.deanxworld.domain.prophet.ResearchRequest

/**
 * Phase 8B: the "Story & Design Note" behind a creation, terrain project or tradition, on the
 * Creator's tap only. Same clean-deliverable path as Phase 5.3 (it never uses the imagination
 * quota); a Gemini note is cached in the row's `cachedNoteMarkdown` forever, and offline an honest
 * local note is shown (not cached), so a later tap can still fetch the full one.
 */
class CreationNoteUseCase(private val session: WorldSession) {
    data class Note(val title: String, val markdown: String, val source: String, val cached: Boolean)

    /** [ref] is "C:<id>", "T:<id>" or "U:<id>". */
    suspend fun note(ref: String): Note? {
        val s = session.locked { session.loadOrCreate() }
        val facts = facts(ref, s) ?: return null
        facts.cached?.let { return Note(facts.title, it, FrontierPaperUseCase.GEMINI, cached = true) }
        val answer = runCatching { session.prophet.research(ResearchRequest(prompt(facts), facts.title.lowercase())) }.getOrNull()
        if (answer != null && answer.source == FrontierPaperUseCase.GEMINI && answer.body.isNotBlank()) {
            session.repository.saveCreationNote(ref.substringBefore(':'), ref.substringAfter(':').toLong(), answer.body)
            return Note(facts.title, answer.body, answer.source, cached = false)
        }
        return Note(facts.title, local(facts), FrontierPaperUseCase.LOCAL, cached = false)
    }

    data class Facts(val title: String, val kind: String, val lines: List<Pair<String, String>>, val summary: String, val cached: String?)

    companion object {
        fun facts(ref: String, s: com.deanxworld.domain.model.WorldSnapshot): Facts? {
            val id = ref.substringAfter(':').toLongOrNull() ?: return null
            val y = { ms: Long? -> ms?.let { "Year ${TimeScale.calendar(it).first}" } ?: "still rising" }
            val cs = s.creations
            return when (ref.substringBefore(':')) {
                "C" -> cs.creations.firstOrNull { it.id == id }?.let { c ->
                    Facts(c.title, c.kind.label, listOfNotNull(
                        "Origin" to c.originSource.label, "Designers" to c.designers, c.lineage?.let { "Lineage" to it },
                        c.linkedDiscoveryId?.let { d -> "Discovery" to (FrontierCatalog.node(d)?.name ?: d) },
                        (c.inspiration ?: c.inspirationSummary)?.let { "Inspiration" to it },
                        "Design" to "${c.blueprint.palette.label} palette, ${c.blueprint.footprintW}×${c.blueprint.footprintH} tiles, " +
                            c.blueprint.primitives.groupingBy { it.type.name.lowercase().replace('_', ' ') }.eachCount().entries.joinToString(", ") { "${it.value} ${it.key}" },
                        if (c.rules.isNotEmpty()) "Rules" to c.rules.joinToString("; ") { it.describe() } else null,
                        "Completed" to (if (c.status == CreationStatus.STANDING) y(c.completedAtWorldMs) else "still rising"),
                        if (c.attempt > 1) "Attempts" to "${c.attempt}" else null,
                    ), c.summary, c.cachedNoteMarkdown)
                }
                "T" -> cs.terrain.firstOrNull { it.id == id }?.let { t ->
                    Facts(t.name, t.kind.label, listOfNotNull(
                        "Origin" to t.originSource.label, "Designers" to t.designers, "Size" to "about ${t.tiles} tiles",
                        t.inspirationSummary?.let { "Inspiration" to it },
                        "Completed" to (if (t.status == CreationStatus.STANDING) y(t.completedAtWorldMs) else "being shaped"),
                    ), "${t.kind.label}: additive land-shaping that leaves the island beneath unchanged", t.cachedNoteMarkdown)
                }
                "U" -> cs.culture.firstOrNull { it.id == id }?.let { u ->
                    Facts(u.name, u.type.label, listOfNotNull(
                        "Origin" to u.originSource.label, "Founder" to u.founder, u.holderName?.let { "Held by" to it },
                        "Founded" to y(u.foundedAtWorldMs),
                    ), u.description, u.cachedNoteMarkdown)
                }
                else -> null
            }
        }

        fun prompt(f: Facts): String =
            "Write a warm Story & Design Note for \"${f.title}\" (${f.kind.lowercase()}), something the citizens of the pixel-art island world " +
                "of Dean x World conceived and built of their own free will. Use ONLY these facts; do not invent names, dates or numbers: " +
                (listOf("Summary" to f.summary) + f.lines).joinToString(" | ") { "${it.first}: ${it.second}" } + ". " +
                "Use Markdown: a title, a short story of how the idea came to the designers (3 short paragraphs), then a 'Design notes' section " +
                "describing its form, materials and palette in plain words, and a 'What it means for the island' list. 250-400 words. Peaceful, civic tone."

        fun local(f: Facts): String = buildString {
            append("# ${f.title}\n\n")
            append("*${f.kind}, conceived by the island's own people.*\n\n")
            if (f.summary.isNotBlank()) append(f.summary.trim().removeSuffix(".") + ".\n\n")
            append("## Design notes\n\n")
            f.lines.forEach { (k, v) -> append("- **$k:** $v\n") }
            append("\n*Offline note. Tap again when online for the full story.*\n")
        }
    }
}
