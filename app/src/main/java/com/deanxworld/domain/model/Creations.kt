package com.deanxworld.domain.model

import com.deanxworld.domain.creation.Rule
import com.deanxworld.domain.creation.TerrainKind
import com.deanxworld.domain.creation.VisualBlueprint

/** Phase 8A/8B: who imagined it. Both are the citizens' own ideas; AI_MIND ones came through the 8B Imagination Mind. */
enum class OriginSource(val label: String) { LOCAL("Citizen-Conceived"), AI_MIND("Citizen-Conceived (AI Imagination)") }

enum class CreationKind(val label: String) {
    STRUCTURE("Citizen-conceived structure"),
    SIGNATURE("Signature work of a Frontier discovery"),
    RENEWAL("Urban renewal of an ordinary lot"),
}

/** BUILDING is staged on the island (scaffold or dredgers); STANDING is committed and baked into the map. */
enum class CreationStatus { BUILDING, STANDING }

/** Phase 8A (DESIGN.md §13): something the people conceived and built of their own free will. */
data class CustomCreation(
    val id: Long,
    val kind: CreationKind,
    val title: String,
    val summary: String,
    val blueprint: VisualBlueprint,
    val rules: List<Rule>,
    val status: CreationStatus,
    val projectId: Long?,
    /** Full names of the citizens who conceived it. */
    val designers: String,
    /** Who taught the lead designer, when known. */
    val lineage: String? = null,
    val inspiration: String? = null,
    val linkedDiscoveryId: String? = null,
    val proposedAtWorldMs: Long,
    val completedAtWorldMs: Long? = null,
    /** Trial and error: the build attempt this is on (1 = first). */
    val attempt: Int = 1,
    /** Urban renewal bumps the version of the same row instead of adding rows. */
    val version: Int = 1,
    /** Where the island places it: "D:<District>", "Z:<CivicKey>", "LOT:<n>" (renewal) or "COAST". */
    val siteKey: String? = null,
    val originSource: OriginSource = OriginSource.LOCAL,
    /** Phase 8B: the one-line spark the AI Imagination Mind gave, if any. */
    val inspirationSummary: String? = null,
    /** Phase 8B: the cached "Story & Design Note". */
    val cachedNoteMarkdown: String? = null,
)

/** Phase 8A: an additive terrain project (never a change to the generated island itself). */
data class TerrainMod(
    val id: Long,
    val kind: TerrainKind,
    val name: String,
    val status: CreationStatus,
    val projectId: Long?,
    /** Approximate size in tiles; the island shapes it inside the safety masks. */
    val tiles: Int,
    val rules: List<Rule> = emptyList(),
    val siteKey: String? = null,
    val creationId: Long? = null,
    val designers: String,
    val proposedAtWorldMs: Long,
    val completedAtWorldMs: Long? = null,
    val originSource: OriginSource = OriginSource.LOCAL,
    val inspirationSummary: String? = null,
    val cachedNoteMarkdown: String? = null,
    /** Dredging and building can fall short too: the season this is on (1 = first). */
    val attempt: Int = 1,
)

enum class CultureEntityType(val label: String) { PROFESSION("Profession"), GUILD("Guild"), TRADITION("Tradition"), POLICY("Civic charter") }

/** Phase 8A: a profession, guild, tradition or civic charter the people invented. */
data class CustomCultureEntity(
    val id: Long,
    val type: CultureEntityType,
    val name: String,
    val description: String,
    val rules: List<Rule>,
    /** BUILDING while the people still debate and draft it; STANDING once founded. */
    val status: CreationStatus = CreationStatus.STANDING,
    val projectId: Long? = null,
    val founder: String,
    /** PROFESSION and GUILD: the discipline it grew out of. */
    val roleId: String? = null,
    /** PROFESSION: who holds the title now (passed down through mentorship). */
    val holderId: Long? = null,
    val holderName: String? = null,
    val foundedAtWorldMs: Long,
    /** TRADITION: when it was last held. */
    val lastHeldWorldMs: Long = 0,
    val creationId: Long? = null,
    val originSource: OriginSource = OriginSource.LOCAL,
    val inspirationSummary: String? = null,
    val cachedNoteMarkdown: String? = null,
)

/** Everything free will has made so far (bounded by the planner's caps). */
data class CreationState(
    val creations: List<CustomCreation> = emptyList(),
    val terrain: List<TerrainMod> = emptyList(),
    val culture: List<CustomCultureEntity> = emptyList(),
) {
    val standing get() = creations.filter { it.status == CreationStatus.STANDING }
    val building get() = creations.filter { it.status == CreationStatus.BUILDING }
}
