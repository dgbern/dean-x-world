package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.FrontierDiscipline
import com.deanxworld.domain.model.FrontierRecord
import com.deanxworld.domain.model.TechNode
import com.deanxworld.domain.prophet.ResearchRequest

/**
 * Phase 6B: the Research Frontier for the screens. Pages of breakthroughs come straight from Room;
 * "Expand full paper" runs on the user's tap only (never in the simulation), through the same
 * Flash-Lite clean-deliverable path as Phase 5.3. A Gemini paper is cached forever; offline, an
 * honest local write-up is shown and not cached, so a later tap can still fetch the full paper.
 */
class FrontierPaperUseCase(private val session: WorldSession) {
    data class Paper(val title: String, val markdown: String, val source: String, val cached: Boolean)

    suspend fun page(d: FrontierDiscipline, limit: Int, offset: Int): List<FrontierRecord> = session.repository.frontierPage(d, limit, offset)
    suspend fun node(id: String): FrontierRecord? = session.repository.frontierNode(id)

    suspend fun expand(id: String): Paper {
        val node = FrontierCatalog.node(id) ?: error("unknown frontier node")
        val rec = session.repository.frontierNode(id)
        rec?.paper?.let { return Paper(node.name, it, rec.paperSource ?: GEMINI, cached = true) }
        val answer = runCatching { session.prophet.research(ResearchRequest(prompt(node, rec), node.name)) }.getOrNull()
        if (answer != null && answer.source == GEMINI) {
            session.repository.saveFrontierPaper(id, answer.body, answer.source)
            return Paper(answer.title, answer.body, answer.source, cached = false)
        }
        return Paper(node.name, localPaper(node, rec), LOCAL, cached = false)
    }

    companion object {
        const val GEMINI = "GEMINI"
        const val LOCAL = "LOCAL"

        fun prompt(node: TechNode.Frontier, rec: FrontierRecord?): String {
            val m = FrontierCatalog.mechanism(node)
            return "Write a concise technical research paper about the real-world engineering topic \"${m.name}\" " +
                "(${node.disciplineA.label} × ${node.disciplineB.label}), at the stage \"${FrontierCatalog.stage(node.depth)}\". " +
                "Sections: Abstract, Background, Method, Results and Evidence, Risks and Limitations, Further Reading. " +
                "Ground every claim in established science and engineering; no science fiction. Name real fields, standards and well-known " +
                "bodies of literature, but never invent citations, authors or URLs. 600-1200 words. " +
                "Context: in the pixel-art island world of Dean x World, the islanders' own team reached this result: " +
                (rec?.abstract ?: m.finding)
        }

        fun localPaper(node: TechNode.Frontier, rec: FrontierRecord?): String {
            val m = FrontierCatalog.mechanism(node)
            val lead = SynthesisCatalog.name(node.specialistRoleId ?: node.disciplineRoleId)
            val partner = SynthesisCatalog.name(node.retrySpecialistRoleId ?: node.disciplineRoleId)
            return buildString {
                appendLine("# ${node.name}")
                appendLine()
                appendLine("_Written offline from the island's own records. Turn on Gemini and tap Expand again for the full paper._")
                appendLine()
                appendLine("## Abstract")
                appendLine(rec?.abstract ?: "${m.name}: ${m.finding}.")
                appendLine()
                appendLine("## Background")
                appendLine("This line of work joins ${node.disciplineA.label} and ${node.disciplineB.label}. It is stage ${node.depth} of the island's work on ${m.name.lowercase()} (${FrontierCatalog.stage(node.depth)}).")
                appendLine()
                appendLine("## Method")
                appendLine(
                    if (m.handsOn) "${lead}s built and tested physical prototypes, with ${partner}s reviewing each failure before the next attempt."
                    else "${lead}s and ${partner}s worked through the analysis together, checking it against what the Library already held.",
                )
                appendLine()
                appendLine("## Result")
                appendLine("- ${m.finding.replaceFirstChar { it.uppercase() }}.")
                appendLine("- Contribution to the island: ${node.effect.label}.")
                rec?.unlockedAtWorldMs?.let { appendLine("- Recorded ${TimeScale.formatWorld(it)}.") }
                appendLine()
                appendLine("## Limitations")
                appendLine("Every gain from the frontier is bounded: utilities, generation and medicine improve toward hard ceilings, never past them.")
            }
        }
    }
}
