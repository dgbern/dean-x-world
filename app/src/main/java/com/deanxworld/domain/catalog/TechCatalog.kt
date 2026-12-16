package com.deanxworld.domain.catalog

import com.deanxworld.domain.catalog.RoleCatalog.BUILDER
import com.deanxworld.domain.catalog.RoleCatalog.MAKER
import com.deanxworld.domain.catalog.RoleCatalog.OBSERVER
import com.deanxworld.domain.catalog.RoleCatalog.ORGANIZER
import com.deanxworld.domain.catalog.RoleCatalog.STORYTELLER
import com.deanxworld.domain.catalog.RoleCatalog.THINKER
import com.deanxworld.domain.catalog.SynthesisCatalog.LIFE_SCIENTIST
import com.deanxworld.domain.catalog.SynthesisCatalog.PHYSICIAN
import com.deanxworld.domain.model.TechNode

/**
 * Phase 1 tech tree: 30 nodes across eras 0–2.
 * Costs are in work points (100 = one focus-day of a level-1 specialist).
 */
object TechCatalog {
    val eraNames = listOf(
        "Primordial", "Foundational", "Early Industrial",
        "Electrical & Modern Engineering", "Computing, IT & AI", "Aerospace & Megastructures",
    )

    private const val ERA0 = 3_000L * 100
    private const val ERA1 = 12_000L * 100
    private const val ERA2 = 30_000L * 100
    private const val ERA3 = 150_000L * 100
    private const val ERA4 = 300_000L * 100
    private const val ERA5 = 600_000L * 100

    private fun n(id: String, name: String, era: Int, role: String, vararg pre: String): TechNode.Core {
        val cost = when (era) { 0 -> ERA0; 1 -> ERA1; 2 -> ERA2; 3 -> ERA3; 4 -> ERA4; else -> ERA5 }
        return TechNode.Core(id, name, era, cost, role, pre.toList())
    }

    /** Phase 5 eras' last cost, the base for frontier nodes. */
    const val FRONTIER_BASE_COST = ERA3

    private val baseNodes: List<TechNode.Core> = listOf(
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
        // Era 3 — Electrical & Modern Engineering (Phase 4)
        n("ELECTRICITY", "Electricity", 3, THINKER, "SCIENTIFIC_METHOD", "CHEMISTRY"),
        n("ELECTRIC_MOTORS", "Electric Motors", 3, MAKER, "ELECTRICITY", "STEAM_POWER"),
        n("ELECTRIC_GRID", "Electric Grid", 3, BUILDER, "ELECTRICITY", "CIVIL_ENGINEERING"),
        n("TELEGRAPHY", "Telegraphy", 3, STORYTELLER, "ELECTRICITY", "PRINTING"),
        n("STEEL_CONSTRUCTION", "Steel Construction", 3, BUILDER, "CIVIL_ENGINEERING", "CHEMISTRY"),
        n("INTERNAL_COMBUSTION", "Internal Combustion", 3, MAKER, "STEAM_POWER", "CHEMISTRY"),
        n("MODERN_PHYSICS", "Modern Physics", 3, THINKER, "ELECTRICITY", "UNIVERSITIES"),
        n("INDUSTRIAL_ORGANIZATION", "Industrial Organization", 3, ORGANIZER, "LOGISTICS", "UNIVERSITIES"),
        // Era 4 — Computing, IT & AI
        n("ELECTRONICS", "Electronics", 4, MAKER, "ELECTRIC_MOTORS", "MODERN_PHYSICS"),
        n("INFORMATION_THEORY", "Information Theory", 4, THINKER, "TELEGRAPHY", "MODERN_PHYSICS"),
        n("COMPUTING", "Computing", 4, THINKER, "ELECTRONICS", "INFORMATION_THEORY"),
        n("SOFTWARE_ENGINEERING", "Software Engineering", 4, THINKER, "COMPUTING"),
        n("COMPUTER_NETWORKS", "Computer Networks", 4, ORGANIZER, "COMPUTING", "ELECTRIC_GRID"),
        n("ROBOTICS", "Robotics", 4, MAKER, "ELECTRIC_MOTORS", "SOFTWARE_ENGINEERING"),
        n("MACHINE_LEARNING", "Machine Learning", 4, THINKER, "SOFTWARE_ENGINEERING", "COMPUTER_NETWORKS"),
        n("ARTIFICIAL_INTELLIGENCE", "Artificial Intelligence", 4, THINKER, "MACHINE_LEARNING", "ROBOTICS"),
        // Era 5 — Aerospace & Megastructures
        n("AERONAUTICS", "Aeronautics", 5, MAKER, "INTERNAL_COMBUSTION", "ELECTRONICS"),
        n("ROCKETRY", "Rocketry", 5, MAKER, "AERONAUTICS", "COMPUTING"),
        n("ORBITAL_SATELLITES", "Orbital Satellites", 5, OBSERVER, "ROCKETRY", "COMPUTER_NETWORKS"),
        n("FUSION_POWER", "Fusion Power", 5, THINKER, "MODERN_PHYSICS", "ARTIFICIAL_INTELLIGENCE"),
        n("SPACE_HABITATS", "Space Habitats", 5, BUILDER, "ROCKETRY", "ROBOTICS"),
        n("INTERPLANETARY_SOCIETY", "Interplanetary Society", 5, ORGANIZER, "ORBITAL_SATELLITES", "SPACE_HABITATS"),
        n("MEGASTRUCTURES", "Megastructures", 5, BUILDER, "SPACE_HABITATS", "FUSION_POWER"),
        n("SPACE_ELEVATOR", "Space Elevator", 5, BUILDER, "MEGASTRUCTURES", "STEEL_CONSTRUCTION"),
        // Phase 6B — Medicine & Life Sciences (no upper era bound: each opens when its prerequisites are known)
        n("ANATOMY", "Anatomy", 1, OBSERVER, "PHILOSOPHY", "WRITING"),
        n("MICROBIOLOGY", "Microbiology", 2, OBSERVER, "ANATOMY", "OPTICS"),
        n("SURGERY", "Surgery", 2, MAKER, "ANATOMY", "CHEMISTRY"),
        n("VACCINES", "Vaccines", 3, THINKER, "MICROBIOLOGY", "CHEMISTRY"),
        n("TEACHING_HOSPITALS", "Teaching Hospitals", 3, ORGANIZER, "SURGERY", "UNIVERSITIES"),
        n("GENETICS", "Genetics", 4, THINKER, "MICROBIOLOGY", "COMPUTING"),
        n("LONGEVITY_MEDICINE", "Longevity Medicine", 5, THINKER, "GENETICS", "TEACHING_HOSPITALS"),
        // Phase 6B — Utilities
        n("WATER_TREATMENT", "Water Treatment", 2, BUILDER, "CHEMISTRY", "CIVIL_ENGINEERING"),
        n("HYDROELECTRIC_DAM", "Hydroelectric Dams", 3, BUILDER, "ELECTRIC_GRID", "STEEL_CONSTRUCTION"),
        n("NUCLEAR_POWER", "Nuclear Power", 4, THINKER, "MODERN_PHYSICS", "ELECTRIC_GRID", "STEEL_CONSTRUCTION"),
        n("WATER_RECYCLING", "Water Recycling", 4, BUILDER, "WATER_TREATMENT", "ELECTRONICS"),
        n("DATA_CENTERS", "Data Centers", 4, ORGANIZER, "COMPUTER_NETWORKS", "ELECTRIC_GRID"),
        // Phase 7 — Transport, maritime and aviation (no upper era bound, any order the people find them)
        n("CARTWRIGHTS", "Carts & Cart Tracks", 1, BUILDER, "WHEEL", "CIVIC_PLANNING"),
        n("STONE_ROADS", "Stone Roads & Carriages", 2, BUILDER, "CARTWRIGHTS", "CIVIL_ENGINEERING"),
        n("ELECTRIC_TRAMS", "Electric Trams & Light Rail", 3, MAKER, "STONE_ROADS", "ELECTRIC_MOTORS"),
        n("MOTOR_VEHICLES", "Motorcars & Paved Highways", 3, MAKER, "STONE_ROADS", "INTERNAL_COMBUSTION"),
        n("BOATBUILDING", "Boatbuilding & Wooden Docks", 1, BUILDER, "SHELTER", "STONE_TOOLS"),
        n("NAVIGATION", "Celestial Navigation", 2, OBSERVER, "ASTRONOMY", "BOATBUILDING"),
        n("MARITIME_ENGINEERING", "Maritime Engineering & Seaports", 3, BUILDER, "BOATBUILDING", "STEEL_CONSTRUCTION", "LOGISTICS"),
        n("GLIDERS", "Aerodynamics & Gliders", 3, MAKER, "MECHANICS", "SCIENTIFIC_METHOD"),
        n("POWERED_FLIGHT", "Powered Flight", 3, MAKER, "GLIDERS", "INTERNAL_COMBUSTION"),
        n("AVIATION", "Airports & Air Traffic Control", 4, ORGANIZER, "POWERED_FLIGHT", "TELEGRAPHY"),
        // Phase 7 — Culture and weather
        n("NEWSPAPERS", "Newspapers", 2, STORYTELLER, "PRINTING", "CIVIC_PLANNING"),
        n("RADIO", "Radio Broadcasting", 3, STORYTELLER, "TELEGRAPHY", "MODERN_PHYSICS"),
        n("METEOROLOGY", "Meteorology", 3, OBSERVER, "TELEGRAPHY", "SCIENTIFIC_METHOD"),
        n("WIND_SOLAR", "Wind & Solar Power", 4, BUILDER, "ELECTRIC_GRID", "ELECTRONICS"),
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
            // Phase 4
            "ELECTRICITY" to PHYSICIST, "MODERN_PHYSICS" to PHYSICIST, "FUSION_POWER" to PHYSICIST,
            "ELECTRIC_MOTORS" to ELECTRICAL_ENGINEER, "ELECTRIC_GRID" to ELECTRICAL_ENGINEER,
            "TELEGRAPHY" to ELECTRICAL_ENGINEER, "ELECTRONICS" to ELECTRICAL_ENGINEER,
            "STEEL_CONSTRUCTION" to ARCHITECT,
            "INTERNAL_COMBUSTION" to MECHANICAL_ENGINEER,
            "INDUSTRIAL_ORGANIZATION" to CIVIC_PLANNER, "INTERPLANETARY_SOCIETY" to CIVIC_PLANNER,
            "INFORMATION_THEORY" to MATHEMATICIAN,
            "COMPUTING" to SOFTWARE_ENGINEER, "SOFTWARE_ENGINEERING" to SOFTWARE_ENGINEER,
            "COMPUTER_NETWORKS" to SYSTEMS_ENGINEER, "ROBOTICS" to SYSTEMS_ENGINEER,
            "MACHINE_LEARNING" to AI_ARCHITECT, "ARTIFICIAL_INTELLIGENCE" to AI_ARCHITECT,
            "AERONAUTICS" to AEROSPACE_ENGINEER,
            "ROCKETRY" to ROCKET_SCIENTIST, "ORBITAL_SATELLITES" to ROCKET_SCIENTIST,
            "SPACE_HABITATS" to MEGASTRUCTURE_BUILDER, "MEGASTRUCTURES" to MEGASTRUCTURE_BUILDER,
            "SPACE_ELEVATOR" to MEGASTRUCTURE_BUILDER,
            // Phase 6B
            "ANATOMY" to PHYSICIAN, "SURGERY" to PHYSICIAN, "TEACHING_HOSPITALS" to PHYSICIAN,
            "MICROBIOLOGY" to LIFE_SCIENTIST, "VACCINES" to LIFE_SCIENTIST, "GENETICS" to LIFE_SCIENTIST,
            "LONGEVITY_MEDICINE" to LIFE_SCIENTIST,
            "WATER_TREATMENT" to CHEMIST, "WATER_RECYCLING" to CHEMIST,
            "HYDROELECTRIC_DAM" to ELECTRICAL_ENGINEER, "NUCLEAR_POWER" to PHYSICIST, "DATA_CENTERS" to SYSTEMS_ENGINEER,
            // Phase 7
            "CARTWRIGHTS" to ENGINEER, "STONE_ROADS" to ARCHITECT, "ELECTRIC_TRAMS" to ELECTRICAL_ENGINEER,
            "MOTOR_VEHICLES" to MECHANICAL_ENGINEER, "BOATBUILDING" to ENGINEER, "NAVIGATION" to NATURAL_PHILOSOPHER,
            "MARITIME_ENGINEERING" to ARCHITECT, "GLIDERS" to MECHANICAL_ENGINEER, "POWERED_FLIGHT" to AEROSPACE_ENGINEER,
            "AVIATION" to CIVIC_PLANNER, "NEWSPAPERS" to LINGUIST, "RADIO" to ELECTRICAL_ENGINEER,
            "METEOROLOGY" to NATURAL_PHILOSOPHER, "WIND_SOLAR" to ELECTRICAL_ENGINEER,
        )
    }

    private val retrySpecialists: Map<String, String> = mapOf(
        "STEAM_POWER" to SynthesisCatalog.MECHANICAL_ENGINEER,
        // Phase 4: a failed launch calls for a rocket scientist; a failed AI for a systems engineer.
        "AERONAUTICS" to SynthesisCatalog.ROCKET_SCIENTIST,
        "ROCKETRY" to SynthesisCatalog.AEROSPACE_ENGINEER,
        "ARTIFICIAL_INTELLIGENCE" to SynthesisCatalog.SYSTEMS_ENGINEER,
        "SPACE_HABITATS" to SynthesisCatalog.SYSTEMS_ENGINEER,
        // Phase 6B: a meltdown scare calls for systems engineering; an overheating hall for electrical engineers.
        "NUCLEAR_POWER" to SynthesisCatalog.SYSTEMS_ENGINEER,
        "DATA_CENTERS" to SynthesisCatalog.ELECTRICAL_ENGINEER,
        "HYDROELECTRIC_DAM" to SynthesisCatalog.ARCHITECT,
        "SURGERY" to SynthesisCatalog.LIFE_SCIENTIST,
        // Phase 7: a glider that will not lift calls for an aerospace engineer; a stalled engine for a mechanical one.
        "GLIDERS" to SynthesisCatalog.AEROSPACE_ENGINEER,
        "POWERED_FLIGHT" to SynthesisCatalog.MECHANICAL_ENGINEER,
        "MARITIME_ENGINEERING" to SynthesisCatalog.MATERIALS_SCIENTIST,
        "ELECTRIC_TRAMS" to SynthesisCatalog.SYSTEMS_ENGINEER,
    )

    /** Phase 2: the 11 hands-on techs that roll for success when their work is done. */
    val prototypeIds: Set<String> = setOf(
        "POTTERY_KILNS", "METALLURGY", "WHEEL", "MASONRY", "OPTICS", "PRINTING",
        "MECHANICS", "PRECISION_TOOLS", "STEAM_POWER", "CHEMISTRY", "CIVIL_ENGINEERING",
        // Phase 4: Eras 3–5
        "ELECTRIC_MOTORS", "ELECTRIC_GRID", "STEEL_CONSTRUCTION", "INTERNAL_COMBUSTION",
        "ELECTRONICS", "COMPUTING", "ROBOTICS", "ARTIFICIAL_INTELLIGENCE",
        "AERONAUTICS", "ROCKETRY", "ORBITAL_SATELLITES", "FUSION_POWER", "SPACE_HABITATS",
        "MEGASTRUCTURES", "SPACE_ELEVATOR",
        // Phase 6B
        "SURGERY", "VACCINES", "WATER_TREATMENT", "HYDROELECTRIC_DAM", "NUCLEAR_POWER", "WATER_RECYCLING", "DATA_CENTERS",
        // Phase 7: every vehicle, hull and wing is a prototype first
        "CARTWRIGHTS", "ELECTRIC_TRAMS", "MOTOR_VEHICLES", "BOATBUILDING", "MARITIME_ENGINEERING", "GLIDERS", "POWERED_FLIGHT",
        "RADIO", "WIND_SOLAR",
    )

    val nodes: List<TechNode.Core> = baseNodes.map {
        it.copy(
            specialistRoleId = specialists[it.id],
            retrySpecialistRoleId = retrySpecialists[it.id],
            isPrototype = it.id in prototypeIds,
        )
    }

    val byId: Map<String, TechNode.Core> = nodes.associateBy { it.id }

    /** Phase 6B: the Medicine & Life Sciences and Utilities branches (for the Tech Tree's grouping). */
    val medicineIds = listOf("ANATOMY", "MICROBIOLOGY", "SURGERY", "VACCINES", "TEACHING_HOSPITALS", "GENETICS", "LONGEVITY_MEDICINE")
    val utilityIds = listOf("WATER_TREATMENT", "HYDROELECTRIC_DAM", "NUCLEAR_POWER", "WATER_RECYCLING", "DATA_CENTERS")

    /** Phase 7: Transport & Travel, and Culture & Weather (for the Tech Tree's grouping). */
    val transportIds = listOf(
        "CARTWRIGHTS", "STONE_ROADS", "ELECTRIC_TRAMS", "MOTOR_VEHICLES", "BOATBUILDING", "NAVIGATION",
        "MARITIME_ENGINEERING", "GLIDERS", "POWERED_FLIGHT", "AVIATION",
    )
    val cultureIds = listOf("NEWSPAPERS", "RADIO", "METEOROLOGY", "WIND_SOLAR")

    fun eraName(era: Int): String = eraNames.getOrElse(era) { "Era $era" }
}
