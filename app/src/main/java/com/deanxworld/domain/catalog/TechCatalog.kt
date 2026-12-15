package com.deanxworld.domain.catalog

import com.deanxworld.domain.catalog.RoleCatalog.BUILDER
import com.deanxworld.domain.catalog.RoleCatalog.MAKER
import com.deanxworld.domain.catalog.RoleCatalog.OBSERVER
import com.deanxworld.domain.catalog.RoleCatalog.ORGANIZER
import com.deanxworld.domain.catalog.RoleCatalog.STORYTELLER
import com.deanxworld.domain.catalog.RoleCatalog.THINKER
import com.deanxworld.domain.model.TechNode

/**
 * Phase 1 tech tree: 30 nodes across eras 0–2.
 * Costs are in work points (100 = one focus-day of a level-1 specialist).
 */
object TechCatalog {
    val eraNames = listOf("Primordial", "Foundational", "Early Industrial")

    private const val ERA0 = 3_000L * 100
    private const val ERA1 = 12_000L * 100
    private const val ERA2 = 30_000L * 100

    private fun n(id: String, name: String, era: Int, role: String, vararg pre: String): TechNode {
        val cost = when (era) { 0 -> ERA0; 1 -> ERA1; else -> ERA2 }
        return TechNode(id, name, era, cost, role, pre.toList())
    }

    private val baseNodes: List<TechNode> = listOf(
        // Era 0 — Primordial
        n("SPOKEN_LANGUAGE", "Spoken Language", 0, STORYTELLER),
        n("FIRE_MASTERY", "Fire Mastery", 0, MAKER),
        n("STONE_TOOLS", "Stone Tools", 0, MAKER),
        n("SHELTER", "Shelter", 0, BUILDER),
        n("SKY_WATCHING", "Sky Watching", 0, OBSERVER),
        n("COUNTING", "Counting", 0, THINKER),
        n("GATHERINGS", "Gatherings", 0, ORGANIZER, "SPOKEN_LANGUAGE"),
        n("ORAL_TRADITION", "Oral Tradition", 0, STORYTELLER, "SPOKEN_LANGUAGE"),
        // Era 1 — Foundational
        n("WRITING", "Writing", 1, STORYTELLER, "ORAL_TRADITION", "COUNTING"),
        n("MATHEMATICS", "Mathematics", 1, THINKER, "COUNTING", "WRITING"),
        n("POTTERY_KILNS", "Pottery Kilns", 1, MAKER, "FIRE_MASTERY"),
        n("METALLURGY", "Metallurgy", 1, MAKER, "POTTERY_KILNS", "STONE_TOOLS"),
        n("MASONRY", "Masonry", 1, BUILDER, "SHELTER", "STONE_TOOLS"),
        n("CALENDAR", "Calendar", 1, OBSERVER, "SKY_WATCHING", "COUNTING"),
        n("WHEEL", "The Wheel", 1, MAKER, "STONE_TOOLS"),
        n("CIVIC_PLANNING", "Civic Planning", 1, ORGANIZER, "GATHERINGS", "WRITING"),
        n("PHILOSOPHY", "Philosophy", 1, THINKER, "WRITING"),
        n("ARCHIVES", "Archives", 1, STORYTELLER, "WRITING"),
        n("ARCHITECTURE", "Architecture", 1, BUILDER, "MASONRY", "MATHEMATICS"),
        // Era 2 — Early Industrial
        n("ASTRONOMY", "Astronomy", 2, OBSERVER, "CALENDAR", "MATHEMATICS"),
        n("OPTICS", "Optics", 2, OBSERVER, "ASTRONOMY", "METALLURGY"),
        n("SCIENTIFIC_METHOD", "Scientific Method", 2, THINKER, "PHILOSOPHY", "OPTICS"),
        n("PRINTING", "Printing", 2, STORYTELLER, "ARCHIVES", "METALLURGY"),
        n("MECHANICS", "Mechanics", 2, MAKER, "WHEEL", "MATHEMATICS"),
        n("PRECISION_TOOLS", "Precision Tools", 2, MAKER, "MECHANICS", "METALLURGY"),
        n("STEAM_POWER", "Steam Power", 2, MAKER, "PRECISION_TOOLS", "SCIENTIFIC_METHOD"),
        n("CHEMISTRY", "Chemistry", 2, THINKER, "SCIENTIFIC_METHOD", "METALLURGY"),
        n("CIVIL_ENGINEERING", "Civil Engineering", 2, BUILDER, "ARCHITECTURE", "MECHANICS"),
        n("LOGISTICS", "Logistics", 2, ORGANIZER, "CIVIC_PLANNING", "WHEEL"),
        n("UNIVERSITIES", "Universities", 2, ORGANIZER, "PRINTING", "SCIENTIFIC_METHOD"),
    )

    /** Phase 2: the synthesized specialist each tech benefits from (Era 0 has none). */
    private val specialists: Map<String, String> = with(SynthesisCatalog) {
        mapOf(
            "WHEEL" to ENGINEER, "MECHANICS" to ENGINEER, "PRECISION_TOOLS" to ENGINEER,
            "METALLURGY" to MATERIALS_SCIENTIST, "POTTERY_KILNS" to MATERIALS_SCIENTIST,
            "ARCHITECTURE" to ARCHITECT, "CIVIL_ENGINEERING" to ARCHITECT,
            "MATHEMATICS" to MATHEMATICIAN,
            "WRITING" to LINGUIST, "PRINTING" to LINGUIST,
            "ASTRONOMY" to NATURAL_PHILOSOPHER, "OPTICS" to NATURAL_PHILOSOPHER, "SCIENTIFIC_METHOD" to NATURAL_PHILOSOPHER,
            "CIVIC_PLANNING" to CIVIC_PLANNER, "LOGISTICS" to CIVIC_PLANNER,
            "STEAM_POWER" to PHYSICIST,
            "CHEMISTRY" to CHEMIST,
            "UNIVERSITIES" to EDUCATOR,
        )
    }

    private val retrySpecialists: Map<String, String> = mapOf("STEAM_POWER" to SynthesisCatalog.MECHANICAL_ENGINEER)

    /** Phase 2: the 11 hands-on techs that roll for success when their work is done. */
    val prototypeIds: Set<String> = setOf(
        "POTTERY_KILNS", "METALLURGY", "WHEEL", "MASONRY", "OPTICS", "PRINTING",
        "MECHANICS", "PRECISION_TOOLS", "STEAM_POWER", "CHEMISTRY", "CIVIL_ENGINEERING",
    )

    val nodes: List<TechNode> = baseNodes.map {
        it.copy(
            specialistRoleId = specialists[it.id],
            retrySpecialistRoleId = retrySpecialists[it.id],
            isPrototype = it.id in prototypeIds,
        )
    }

    val byId: Map<String, TechNode> = nodes.associateBy { it.id }

    fun eraName(era: Int): String = eraNames.getOrElse(era) { "Era $era" }
}
