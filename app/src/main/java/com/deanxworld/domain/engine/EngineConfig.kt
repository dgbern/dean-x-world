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

    // --- Phase 2: Role-Synthesis ---
    /** Seeding stops when population would pass this share of the cap; upskilling takes over. */
    val seedingThresholdPct: Int = 90,
    val cohortSize: Int = 10,
    val maxCohortsPerReview: Int = 2,
    /** Each parent role needs this many citizens at [parentMinLevel] or higher. */
    val parentMinCount: Int = 3,
    val parentMinLevel: Int = 5,
    /** Near the cap, a role with no citizens gets this many cross-trained parent-role citizens. */
    val crossTrainCount: Int = 2,

    // --- Phase 2: Trial-and-error (basis points, 10_000 = 100%) ---
    val trialBaseBp: Int = 5_000,
    val trialEraStepBp: Int = 1_500,
    val trialSkillPerLevelBp: Int = 150,
    val trialSkillCapBp: Int = 2_500,
    val trialSpecialistBonusBp: Int = 1_500,
    val trialSpecialistAbsentBp: Int = -2_000,
    val trialMinBp: Int = 1_000,
    val trialMaxBp: Int = 9_500,
    /** Share of the cost redone after a failed prototype. */
    val reworkPct: Int = 30,
    /** Below this average discipline level a failure is a skill gap. */
    val skillGapLevel: Int = 5,
    // Phase 3 — decrees
    /** A decreed project may take twice the usual team. */
    val decreeMaxAssignees: Int = 80,
)
