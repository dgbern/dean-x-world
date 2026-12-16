package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.FrontierEffect
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot

/**
 * Phase 6B: what the grid, the institutions and medicine need to know about a world. [SimState]
 * implements it inside the engine; [SnapshotView] lets the UI and the Prophet read the same numbers.
 * Every call is O(1) or bounded by the static catalogs.
 */
interface WorldView {
    val population: Int
    fun unlocked(techId: String): Boolean
    fun established(key: CivicKey): Boolean
    fun hasPolicy(key: String): Boolean
    fun roleCount(roleId: String): Int
    fun effectPoints(effect: FrontierEffect): Int
    /** Phase 7: the 30-day weather average (calm when unknown). */
    fun weather(): WeatherAvg = WeatherAvg.CALM
    /** Phase 7: an expedition's rare minerals are still speeding research. */
    fun mineralBoost(): Boolean = false
    /** Phase 8A: the persisted, clamped aggregate of standing creations' system modifiers. */
    fun mods(): com.deanxworld.domain.creation.SystemMods = com.deanxworld.domain.creation.SystemMods.NONE
}

class SnapshotView(private val s: WorldSnapshot) : WorldView {
    private val unlockedIds = s.techStates.filter { it.status == TechStatus.UNLOCKED }.mapTo(HashSet()) { it.techId }
    private val roles = s.citizens.groupingBy { it.roleId }.eachCount()
    override val population get() = s.citizens.size
    override fun unlocked(techId: String) = techId in unlockedIds
    override fun established(key: CivicKey) = s.civic.established(key)
    override fun hasPolicy(key: String) = s.civic.hasPolicy(key)
    override fun roleCount(roleId: String) = roles[roleId] ?: 0
    override fun effectPoints(effect: FrontierEffect) = s.frontier.effectPoints[effect] ?: 0
    private val avg by lazy { Weather.forGrid(s.world.rngSeed, TimeScale.worldDay(s.world.worldTimeMs)) }
    override fun weather() = avg
    override fun mineralBoost() = s.world.mineralBoostUntilWorldMs > s.world.worldTimeMs
    override fun mods() = s.world.systemMods
}

/** Saturating curve: approaches [max] but never reaches it. Integer, deterministic. */
internal fun saturate(points: Long, max: Long, half: Long): Long = if (points <= 0) 0 else max * points / (points + half)

/**
 * Phase 6B grid (DESIGN.md §11.A). Power in kW, water and cooling in m³/day. The pre-6B grid
 * (steam, coal, early hydro on the old Electric Grid) always covers the people's own needs with
 * headroom, so a migrated world never browns out on its first tick; only new 6B facilities add
 * high loads. A shortfall throttles research gently, never below half speed.
 */
data class GridStatus(
    val powerKnown: Boolean,
    val supplyKw: Long,
    val demandKw: Long,
    val waterKnown: Boolean,
    val waterCapacity: Long,
    val waterLoad: Long,
    val computeKnown: Boolean,
    val computeLoadPct: Int,
    /** Research speed under the current shortfall, 5_000..10_000 basis points. */
    val throttleBp: Int,
    /** Phase 7: what this month's weather adds on top of [supplyKw] - weather (never negative). */
    val weatherKw: Long = 0,
) {
    val powerShort get() = powerKnown && demandKw > supplyKw
    val waterShort get() = waterKnown && waterLoad > waterCapacity
    val strained get() = throttleBp < 10_000
    /** Phase 7: short even in the calmest weather. Alerts use this, so weather alone never raises one. */
    val calmPowerShort get() = powerKnown && demandKw > supplyKw - weatherKw
    val calmStrained get() = calmPowerShort || waterShort
}

object Grid {
    const val CIVIC_KW_PER_PERSON = 10L
    const val LEGACY_HEADROOM_KW = 5_000L
    const val WATER_PER_PERSON = 2L
    const val LEGACY_WATER_HEADROOM = 300L
    const val MIN_THROTTLE_BP = 5_000

    /** Demand (kW) each facility adds once it stands. */
    val loadKw = mapOf(
        CivicKey.WATER_PLANT to 2_000L, CivicKey.DATA_CENTER to 40_000L, CivicKey.TEACHING_HOSPITAL to 6_000L,
        CivicKey.ISLAND_AI to 35_000L, CivicKey.CLOUD_ARCHIVE to 4_000L,
    )
    /** Generation (kW) each plant adds. */
    val genKw = mapOf(CivicKey.HYDRO_DAM to 60_000L, CivicKey.NUCLEAR_PLANT to 250_000L)
    /** Phase 7: transport draws a little power (trams, harbor cranes, the airport's lights and tower). */
    val transportKw = mapOf(CivicKey.TRAMWAY to 1_500L, CivicKey.SEAPORT to 800L, CivicKey.AIRPORT to 1_500L)
    /** Phase 7: wind and solar, of which [RENEWABLE_FLOOR_PCT] % is guaranteed in any weather. */
    const val RENEWABLE_KW = 20_000L
    const val RENEWABLE_FLOOR_PCT = 60L
    /** Cooling and process water (m³/day). */
    val coolingM3 = mapOf(CivicKey.DATA_CENTER to 1_500L, CivicKey.ISLAND_AI to 600L, CivicKey.TEACHING_HOSPITAL to 100L)
    const val WATER_PLANT_M3 = 4_000L

    /** Frontier bonuses saturate: at most −35% demand, +25% generation, +30% water capacity. */
    const val MAX_DEMAND_CUT_PCT = 35L
    const val MAX_GEN_GAIN_PCT = 25L
    const val MAX_WATER_GAIN_PCT = 30L

    fun demandCutPct(w: WorldView) = saturate(w.effectPoints(FrontierEffect.DEMAND).toLong(), MAX_DEMAND_CUT_PCT, 8)
    fun genGainPct(w: WorldView) = saturate(w.effectPoints(FrontierEffect.GENERATION).toLong(), MAX_GEN_GAIN_PCT, 8)
    fun waterGainPct(w: WorldView) = saturate(w.effectPoints(FrontierEffect.WATER).toLong(), MAX_WATER_GAIN_PCT, 8)

    fun status(w: WorldView, extraLoadKw: Long = 0): GridStatus {
        val pop = w.population.toLong()
        val powerKnown = w.unlocked("ELECTRIC_GRID")
        val civicKw = pop * CIVIC_KW_PER_PERSON
        var supply = if (powerKnown) civicKw * 13 / 10 + LEGACY_HEADROOM_KW else 0L
        for ((k, kw) in genKw) if (w.established(k)) supply += kw
        // Phase 7: weather only ever adds (a wet month for the dam, wind and sun for renewables).
        val renewables = powerKnown && w.unlocked("WIND_SOLAR")
        if (renewables) supply += RENEWABLE_KW * RENEWABLE_FLOOR_PCT / 100
        val avg = if (powerKnown && (renewables || w.established(CivicKey.HYDRO_DAM))) w.weather() else WeatherAvg.CALM
        var weather = 0L
        if (w.established(CivicKey.HYDRO_DAM)) weather += genKw.getValue(CivicKey.HYDRO_DAM) * avg.damBonusPct / 100
        if (renewables) weather += RENEWABLE_KW * avg.renewableBonusPct / 100
        val gain = genGainPct(w)
        supply += supply * gain / 100
        weather += weather * gain / 100
        supply += weather
        // Phase 8A: citizen-built clean generation only ever adds (never negative, capped).
        val creationKw = if (powerKnown) w.mods().power.toLong().coerceIn(0L, com.deanxworld.domain.creation.ModTarget.POWER.total.toLong()) else 0L
        supply += creationKw
        var demand = civicKw + extraLoadKw
        for ((k, kw) in loadKw) if (w.established(k)) demand += kw
        for ((k, kw) in transportKw) if (w.established(k)) demand += kw
        demand -= demand * demandCutPct(w) / 100

        val waterKnown = w.unlocked("WATER_TREATMENT") || coolingM3.keys.any { w.established(it) }
        val civicWater = pop * WATER_PER_PERSON
        var water = civicWater * 13 / 10 + LEGACY_WATER_HEADROOM
        if (w.established(CivicKey.WATER_PLANT)) water += WATER_PLANT_M3 * (if (w.unlocked("WATER_RECYCLING")) 130 else 100) / 100
        water += water * waterGainPct(w) / 100
        water += w.mods().water.toLong().coerceIn(0L, com.deanxworld.domain.creation.ModTarget.WATER.total.toLong())
        var load = civicWater
        for ((k, m3) in coolingM3) if (w.established(k)) load += m3

        val computeKnown = w.established(CivicKey.DATA_CENTER)
        val compute = if (!computeKnown) 0 else (20 + (if (w.established(CivicKey.ISLAND_AI)) 55 else 0) + (if (w.established(CivicKey.CLOUD_ARCHIVE)) 15 else 0)).coerceAtMost(100)

        var throttle = 10_000L
        if (powerKnown && demand > supply) throttle = minOf(throttle, supply * 10_000 / demand)
        if (waterKnown && load > water) throttle = minOf(throttle, water * 10_000 / load)
        return GridStatus(
            powerKnown, supply, demand, waterKnown, water, load, computeKnown, compute,
            throttle.coerceIn(MIN_THROTTLE_BP.toLong(), 10_000L).toInt(), weather,
        )
    }
}

/**
 * Phase 6B: how much faster the people research thanks to their institutions. Every source adds
 * raw points; the total saturates towards +200% (3.0×) and can never reach it (DESIGN.md §11.B).
 */
object Institutions {
    const val MAX_BONUS_BP = 20_000L
    const val HALF_BP = 15_000L
    const val MINERAL_BP = 2_000L

    fun rawBp(w: WorldView): Long {
        var r = 0L
        if (w.established(CivicKey.GRAND_LIBRARY)) r += 1_500
        if (w.hasPolicy(CivicPlanner.APPRENTICESHIP)) r += 1_000
        if (w.established(CivicKey.TECH_DISTRICT)) r += 2_500
        if (w.established(CivicKey.TEACHING_HOSPITAL)) r += 1_000
        if (w.established(CivicKey.ISLAND_AI)) r += 6_000
        if (w.established(CivicKey.CLOUD_ARCHIVE)) r += 3_000
        r += saturate(w.effectPoints(FrontierEffect.RESEARCH).toLong(), 4_000, 10)
        // Phase 7: rare minerals from an expedition, for a while; the total still saturates under 3x.
        if (w.mineralBoost()) r += MINERAL_BP
        // Phase 8A: reading arbors, star spires and charters; clamped, and the total still saturates under 3x.
        r += w.mods().research.toLong().coerceIn(0L, com.deanxworld.domain.creation.ModTarget.RESEARCH.total.toLong())
        return r
    }

    /** Research speed in basis points: 10_000 (1.0×) up to, never reaching, 30_000 (3.0×). */
    fun speedBp(w: WorldView): Int = (10_000 + saturate(rawBp(w), MAX_BONUS_BP, HALF_BP)).toInt()

    /** The island's own AI trims prototype waste: better odds (still under the novel floor) and less rework. */
    const val AI_TRIAL_BONUS_BP = 500
    const val AI_REWORK_PCT = 20
}

/** Phase 6B: the Medical Index (0..99, saturating) and the bounded, forward-only longevity it buys. */
object Medicine {
    private val weights = mapOf(
        "ANATOMY" to 1L, "MICROBIOLOGY" to 1L, "SURGERY" to 1L, "VACCINES" to 2L, "TEACHING_HOSPITALS" to 2L,
        "GENETICS" to 2L, "LONGEVITY_MEDICINE" to 3L,
    )
    const val MAX_LONGEVITY_YEARS = 15L

    fun known(w: WorldView) = w.unlocked("ANATOMY")

    /** Monotonic: only knowledge and buildings, never headcount, so lifespans never shrink back. */
    private fun lasting(w: WorldView): Long =
        weights.entries.sumOf { (id, wt) -> if (w.unlocked(id)) wt else 0L } +
            (if (w.established(CivicKey.TEACHING_HOSPITAL)) 3 else 0) + w.effectPoints(com.deanxworld.domain.model.FrontierEffect.MEDICAL) +
            w.mods().medical.coerceIn(0, com.deanxworld.domain.creation.ModTarget.MEDICAL.total)

    fun index(w: WorldView): Int {
        if (!known(w)) return 0
        val pop = maxOf(1, w.population)
        val staffing = minOf(30L, w.roleCount(SynthesisCatalog.PHYSICIAN) * 1_000L / pop) / 10 // 0..3
        val m = lasting(w) + staffing
        return saturate(m, 100, 10).toInt().coerceIn(0, 100)
    }

    /** Extra healthy years before retirement; grows with medicine, capped at 15, never decreases. */
    fun longevityYears(w: WorldView): Int {
        if (!known(w)) return 0
        val m = lasting(w) + if (w.unlocked("LONGEVITY_MEDICINE")) 10 else 0
        return saturate(m, MAX_LONGEVITY_YEARS, 15).toInt()
    }
}
