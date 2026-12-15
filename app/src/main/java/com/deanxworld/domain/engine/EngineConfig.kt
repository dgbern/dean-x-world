package com.deanxworld.domain.engine

/** Tunables for the Phase 1 engine. All work math is integer for exact determinism. */
data class EngineConfig(
    /** Max research projects running at once. */
    val maxConcurrentResearch: Int = 4,
    /** Max citizens on one research project. */
    val maxAssigneesPerProject: Int = 40,
    /** Work points per day for a level-1 citizen of the matching discipline. */
    val baseRate: Long = 100,
    /** Extra work points per day per level above 1. */
    val ratePerLevel: Long = 10,
    /** Helpers from other disciplines work at rate / helperDivisor. */
    val helperDivisor: Long = 2,
    /** XP per day on research / on the knowledge archive. */
    val researchXpPerDay: Long = 2,
    val archiveXpPerDay: Long = 1,
    /** XP needed to go from level L to L+1 is xpPerLevel * L. */
    val xpPerLevel: Long = 100,
    val maxLevel: Int = 100,
    /** Level-ups are applied on absolute world days that are multiples of this. */
    val reviewIntervalDays: Long = 30,
)
