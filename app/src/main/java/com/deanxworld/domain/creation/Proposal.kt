package com.deanxworld.domain.creation

import com.deanxworld.domain.model.CreationKind
import com.deanxworld.domain.model.CultureEntityType
import com.deanxworld.domain.model.OriginSource

enum class ProposalKind { CREATION, TERRAFORM, CULTURE }

/**
 * One idea the people (or, in 8B, the AI Imagination Mind on their behalf) want to realize. Every
 * proposal, whatever its source, goes through [WorldSafetyValidator] and [BlueprintSanitizer]
 * before it becomes a real project; nothing here is trusted until then.
 */
data class CreationProposal(
    val kind: ProposalKind,
    val title: String,
    val summary: String,
    val blueprint: VisualBlueprint? = null,
    val rules: List<Rule> = emptyList(),
    val creationKind: CreationKind = CreationKind.STRUCTURE,
    val terrain: TerrainKind? = null,
    val terrainTiles: Int = 0,
    val cultureType: CultureEntityType? = null,
    /** Citizen ids of the designers (resolved to names when enqueued). */
    val designerIds: List<Long> = emptyList(),
    val inspiration: String? = null,
    val linkedDiscoveryId: String? = null,
    val siteKey: String? = null,
    val origin: OriginSource = OriginSource.LOCAL,
    val inspirationSummary: String? = null,
) {
    companion object {
        const val MAX_TITLE = 60
        const val MAX_SUMMARY = 280

        /**
         * Reads an untrusted JSON proposal (8B). Returns null for anything it cannot use: the caller
         * silently drops it and falls back to local imagination. Never throws.
         */
        fun fromJson(json: String?, key: Long, origin: OriginSource): CreationProposal? = runCatching {
            val text = json?.trim()?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim()
            val m = MiniJson.parseOrNull(text) as? Map<*, *> ?: return null
            val kind = ProposalKind.entries.firstOrNull { it.name.equals(m.str("kind"), ignoreCase = true) } ?: return null
            val title = m.str("title")?.take(MAX_TITLE) ?: return null
            val summary = (m.str("summary") ?: m.str("description") ?: "").take(MAX_SUMMARY)
            val rules = Rule.parseList(m["rules"])
            val bp = (m["blueprint"] as? Map<*, *>)?.let { BlueprintSanitizer.sanitize(it, key) }
            CreationProposal(
                kind = kind, title = title, summary = summary,
                blueprint = if (kind == ProposalKind.CREATION) bp ?: BlueprintSanitizer.fallback(key, 2, 2, BlueprintPalette.MARBLE) else bp,
                rules = rules,
                terrain = TerrainKind.entries.firstOrNull { it.name.equals(m.str("terrain"), ignoreCase = true) }
                    ?: rules.firstOrNull { it.type == RuleType.TERRAIN_SHAPING }?.terrain,
                terrainTiles = (m.int("tiles") ?: rules.firstOrNull { it.type == RuleType.TERRAIN_SHAPING }?.amount ?: 12).coerceIn(4, 40),
                cultureType = CultureEntityType.entries.firstOrNull { it.name.equals(m.str("cultureType") ?: m.str("type"), ignoreCase = true) },
                inspiration = m.str("inspiration")?.take(MAX_SUMMARY),
                origin = origin,
                inspirationSummary = m.str("inspirationSummary")?.take(MAX_SUMMARY) ?: m.str("inspiration")?.take(MAX_SUMMARY),
            )
        }.getOrNull()
    }
}
