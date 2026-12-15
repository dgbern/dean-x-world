package com.deanxworld.domain.catalog

import com.deanxworld.domain.catalog.RoleCatalog.BUILDER
import com.deanxworld.domain.catalog.RoleCatalog.MAKER
import com.deanxworld.domain.catalog.RoleCatalog.OBSERVER
import com.deanxworld.domain.catalog.RoleCatalog.ORGANIZER
import com.deanxworld.domain.catalog.RoleCatalog.STORYTELLER
import com.deanxworld.domain.catalog.RoleCatalog.THINKER
import com.deanxworld.domain.model.Role

/**
 * Role-Synthesis Matrix: two existing parent roles seed a new specialist.
 * A recipe's tier is the higher parent tier + 1. Rows reach Room only when first seeded.
 */
object SynthesisCatalog {
    const val ENGINEER = "ENGINEER"
    const val MATERIALS_SCIENTIST = "MATERIALS_SCIENTIST"
    const val ARCHITECT = "ARCHITECT"
    const val MATHEMATICIAN = "MATHEMATICIAN"
    const val LINGUIST = "LINGUIST"
    const val NATURAL_PHILOSOPHER = "NATURAL_PHILOSOPHER"
    const val CIVIC_PLANNER = "CIVIC_PLANNER"
    const val PHYSICIST = "PHYSICIST"
    const val CHEMIST = "CHEMIST"
    const val MECHANICAL_ENGINEER = "MECHANICAL_ENGINEER"
    const val EDUCATOR = "EDUCATOR"
    const val ROCKET_SCIENTIST = "ROCKET_SCIENTIST"
    const val AI_ARCHITECT = "AI_ARCHITECT"
    const val MEGASTRUCTURE_BUILDER = "MEGASTRUCTURE_BUILDER"
    // Phase 4
    const val ELECTRICAL_ENGINEER = "ELECTRICAL_ENGINEER"
    const val SOFTWARE_ENGINEER = "SOFTWARE_ENGINEER"
    const val SYSTEMS_ENGINEER = "SYSTEMS_ENGINEER"
    const val AEROSPACE_ENGINEER = "AEROSPACE_ENGINEER"
    // Phase 6B: the only two new roles
    const val PHYSICIAN = "PHYSICIAN"
    const val LIFE_SCIENTIST = "LIFE_SCIENTIST"

    data class Recipe(val id: String, val name: String, val parentA: String, val parentB: String)

    val recipes: List<Recipe> = listOf(
        Recipe(ENGINEER, "Engineer", THINKER, MAKER),
        Recipe(MATERIALS_SCIENTIST, "Materials Scientist", MAKER, OBSERVER),
        Recipe(ARCHITECT, "Architect", BUILDER, THINKER),
        Recipe(MATHEMATICIAN, "Mathematician", THINKER, ORGANIZER),
        Recipe(LINGUIST, "Linguist", STORYTELLER, THINKER),
        Recipe(NATURAL_PHILOSOPHER, "Natural Philosopher", THINKER, OBSERVER),
        Recipe(CIVIC_PLANNER, "Civic Planner", ORGANIZER, BUILDER),
        Recipe(PHYSICIST, "Physicist", NATURAL_PHILOSOPHER, MATHEMATICIAN),
        Recipe(CHEMIST, "Chemist", NATURAL_PHILOSOPHER, MATERIALS_SCIENTIST),
        Recipe(MECHANICAL_ENGINEER, "Mechanical Engineer", ENGINEER, MATERIALS_SCIENTIST),
        Recipe(EDUCATOR, "Educator", LINGUIST, CIVIC_PLANNER),
        Recipe(ROCKET_SCIENTIST, "Rocket Scientist", PHYSICIST, ENGINEER),
        Recipe(AI_ARCHITECT, "AI Architect", MATHEMATICIAN, LINGUIST),
        Recipe(MEGASTRUCTURE_BUILDER, "Megastructure Builder", MATERIALS_SCIENTIST, ARCHITECT),
        // Phase 4: Eras 3–5
        Recipe(ELECTRICAL_ENGINEER, "Electrical Engineer", PHYSICIST, ENGINEER),
        Recipe(SOFTWARE_ENGINEER, "Software Engineer", MATHEMATICIAN, ENGINEER),
        Recipe(SYSTEMS_ENGINEER, "Systems Engineer", SOFTWARE_ENGINEER, ELECTRICAL_ENGINEER),
        Recipe(AEROSPACE_ENGINEER, "Aerospace Engineer", MECHANICAL_ENGINEER, PHYSICIST),
        // Phase 6B: Medicine & Life Sciences
        Recipe(PHYSICIAN, "Physician", NATURAL_PHILOSOPHER, ORGANIZER),
        Recipe(LIFE_SCIENTIST, "Life Scientist", NATURAL_PHILOSOPHER, OBSERVER),
    )

    val byId: Map<String, Recipe> = recipes.associateBy { it.id }

    private val seedTier: Map<String, Int> = RoleCatalog.seedRoles.associate { it.id to it.tier }

    fun tier(roleId: String): Int = seedTier[roleId] ?: byId.getValue(roleId).let {
        maxOf(tier(it.parentA), tier(it.parentB)) + 1
    }

    fun isSynthesized(roleId: String) = roleId in byId

    fun name(roleId: String): String =
        byId[roleId]?.name ?: RoleCatalog.seedRoles.firstOrNull { it.id == roleId }?.name ?: roleId

    fun role(roleId: String, createdAtWorldMs: Long): Role {
        val r = byId.getValue(roleId)
        return Role(r.id, r.name, tier(r.id), r.parentA, r.parentB, createdAtWorldMs)
    }
}
