package com.deanxworld.domain.usecase

import com.deanxworld.domain.model.BulletinArticle
import com.deanxworld.domain.prophet.ResearchRequest

/**
 * Phase 7: the full newspaper article behind a bulletin, on the Creator's tap only (never in the
 * simulation or catch-up). Same Flash-Lite clean-deliverable path as Phase 5.3 and the frontier
 * papers; a Gemini article is cached in Room forever, and offline an honest local edition is
 * shown (not cached), so a later tap can still fetch the full article.
 */
class BulletinUseCase(private val session: WorldSession) {
    data class Article(val title: String, val markdown: String, val source: String, val cached: Boolean)

    suspend fun expand(b: CultureView.Bulletin): Article {
        session.repository.bulletinArticle(b.periodKey)?.let { return Article(it.title, it.content, it.source, cached = true) }
        val answer = runCatching { session.prophet.research(ResearchRequest(prompt(b), b.headline.lowercase())) }.getOrNull()
        if (answer != null && answer.source == FrontierPaperUseCase.GEMINI) {
            val title = b.headline.lowercase().replaceFirstChar { it.uppercase() }
            session.repository.saveBulletinArticle(BulletinArticle(b.periodKey, title, answer.body, answer.source), System.currentTimeMillis())
            return Article(title, answer.body, answer.source, cached = false)
        }
        return Article(b.headline, CultureView.offlineArticle(b), FrontierPaperUseCase.LOCAL, cached = false)
    }

    companion object {
        fun prompt(b: CultureView.Bulletin): String =
            "Write a warm, readable ${if (b.radio) "radio news bulletin script" else "newspaper front-page article"} for \"${b.masthead}\", " +
                "the islanders' own ${if (b.radio) "radio station" else "newspaper"} in the pixel-art island world of Dean x World, dated ${b.dateLine}. " +
                "Headline: \"${b.headline}\". Report ONLY these facts from the island's Chronicle, in order of importance, without inventing " +
                "names, numbers or events: " + (listOf(b.headline) + b.items).joinToString(" | ") + ". " +
                "Use Markdown: a title, a dateline, 3-6 short paragraphs, and a 'Also this month' list. 250-450 words. Peaceful, civic tone."
    }
}
