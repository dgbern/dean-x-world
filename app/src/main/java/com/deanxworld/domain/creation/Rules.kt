package com.deanxworld.domain.creation

/**
 * Phase 8A (DESIGN.md §13.B): composable rule primitives. Every creation, terrain project or
 * culture entity carries 1..[MAX_RULES] of them; the engine and the island interpret them. Numbers
 * are clamped per rule and again in the persisted aggregate ([SystemMods]), so no combination can
 * break the world's math.
 */
enum class RuleType(val label: String) {
    GATHERING_HUB("Gathering hub"),
    CUSTOM_TRANSIT_CRAFT("Custom transit craft"),
    TERRAIN_SHAPING("Terrain shaping"),
    CULTURAL_TRADITION("Cultural tradition"),
    EMERGENT_PROFESSION("Emergent profession"),
    BOUNDED_SYSTEM_MOD("Bounded system modifier"),
}

enum class CraftKind(val label: String, val air: Boolean) {
    GONDOLA("canal gondola", false), FERRY("harbor ferry", false), SAILBOAT("sail skiff", false),
    AIRSHIP("solar airship", true), BALLOON("lantern balloon", true), CABLE_CAR("cable car", true),
}

/** Additive terrain projects; the base island is never regenerated or reseeded. */
enum class TerrainKind(val label: String, val onWater: Boolean, val green: Boolean) {
    RECLAMATION("Land reclamation", true, true),
    SEA_WALL("Sea wall promenade", true, false),
    ISLET("Built islet", true, true),
    CANAL("Canal", false, false),
    FLOATING_PLATFORM("Floating platform", true, false),
    ECO_PARK("Eco-park", false, true),
    BIOME_GARDEN("Biome garden", false, true),
}

enum class ModTarget(val label: String, val unit: String, val perRule: Int, val total: Int) {
    RESEARCH("research speed", "bp", 800, 3_000),
    POWER("clean generation", "kW", 8_000, 30_000),
    WATER("water capacity", "m³/day", 600, 2_000),
    MEDICAL("medical knowledge", "pts", 2, 6),
}

data class Rule(
    val type: RuleType,
    /** A tradition's, guild's or profession's name, or a hub's. */
    val name: String? = null,
    /** Hub capacity, craft count, terrain size in tiles, or modifier amount (already clamped). */
    val amount: Int = 0,
    val craft: CraftKind? = null,
    val terrain: TerrainKind? = null,
    val target: ModTarget? = null,
    /** EMERGENT_PROFESSION: the discipline whose best practitioner holds the title. */
    val roleId: String? = null,
) {
    fun describe(): String = when (type) {
        RuleType.GATHERING_HUB -> "Gathering hub for up to $amount citizens"
        RuleType.CUSTOM_TRANSIT_CRAFT -> "${amount.coerceAtLeast(1)} ${craft?.label ?: "craft"}${if (amount > 1) "s" else ""}"
        RuleType.TERRAIN_SHAPING -> "${terrain?.label ?: "Terrain"} (~$amount tiles)"
        RuleType.CULTURAL_TRADITION -> "Tradition: ${name ?: "a yearly gathering"}"
        RuleType.EMERGENT_PROFESSION -> "Profession: ${name ?: "a new specialty"}"
        RuleType.BOUNDED_SYSTEM_MOD -> "+$amount ${target?.unit ?: ""} ${target?.label ?: ""}".trim()
    }

    fun toMap(): Map<String, Any?> = buildMap {
        put("type", type.name)
        name?.let { put("name", it) }
        put("amount", amount)
        craft?.let { put("craft", it.name) }
        terrain?.let { put("terrain", it.name) }
        target?.let { put("target", it.name) }
        roleId?.let { put("roleId", it) }
    }

    companion object {
        const val MAX_RULES = 3
        const val MAX_NAME = 48

        /** Clamps one rule into its safe range; null if it cannot be made sensible. */
        fun clamp(r: Rule): Rule? = when (r.type) {
            RuleType.GATHERING_HUB -> r.copy(amount = r.amount.coerceIn(10, 80), name = r.name?.take(MAX_NAME))
            RuleType.CUSTOM_TRANSIT_CRAFT -> r.copy(amount = r.amount.coerceIn(1, 2), craft = r.craft ?: CraftKind.SAILBOAT)
            RuleType.TERRAIN_SHAPING -> r.terrain?.let { r.copy(amount = r.amount.coerceIn(4, 40)) }
            RuleType.CULTURAL_TRADITION -> r.copy(name = r.name?.take(MAX_NAME))
            RuleType.EMERGENT_PROFESSION -> r.name?.let { r.copy(name = it.take(MAX_NAME)) }
            RuleType.BOUNDED_SYSTEM_MOD -> r.target?.let { t -> r.copy(amount = r.amount.coerceIn(0, t.perRule)) }?.takeIf { it.amount > 0 }
        }

        fun parseList(raw: Any?): List<Rule> = (raw as? List<*>).orEmpty().asSequence()
            .mapNotNull { (it as? Map<*, *>)?.let(::parse) }.mapNotNull(::clamp).take(MAX_RULES).toList()

        fun parse(m: Map<*, *>): Rule? {
            val type = RuleType.entries.firstOrNull { it.name.equals(m.str("type") ?: m.str("t"), ignoreCase = true) } ?: return null
            return Rule(
                type = type,
                name = m.str("name"),
                amount = m.int("amount") ?: m.int("capacity") ?: m.int("count") ?: m.int("tiles") ?: 0,
                craft = CraftKind.entries.firstOrNull { it.name.equals(m.str("craft"), ignoreCase = true) },
                terrain = TerrainKind.entries.firstOrNull { it.name.equals(m.str("terrain"), ignoreCase = true) },
                target = ModTarget.entries.firstOrNull { it.name.equals(m.str("target"), ignoreCase = true) },
                roleId = m.str("roleId"),
            )
        }

        fun encode(rules: List<Rule>): String = MiniJson.write(rules.map { it.toMap() })
        fun decode(json: String?): List<Rule> = parseList(MiniJson.parseOrNull(json))
    }
}

/**
 * The persisted O(1) aggregate of every standing creation's [RuleType.BOUNDED_SYSTEM_MOD]: updated
 * once when a creation is committed, read by the grid, the institutions and medicine. Each total
 * is clamped to its [ModTarget.total]; nothing is ever negative.
 */
data class SystemMods(val research: Int = 0, val power: Int = 0, val water: Int = 0, val medical: Int = 0) {
    operator fun get(t: ModTarget) = when (t) {
        ModTarget.RESEARCH -> research; ModTarget.POWER -> power; ModTarget.WATER -> water; ModTarget.MEDICAL -> medical
    }

    fun plus(rules: List<Rule>): SystemMods {
        var m = this
        for (r in rules) {
            val t = r.target ?: continue
            if (r.type != RuleType.BOUNDED_SYSTEM_MOD) continue
            val add = r.amount.coerceIn(0, t.perRule)
            m = when (t) {
                ModTarget.RESEARCH -> m.copy(research = (m.research + add).coerceIn(0, t.total))
                ModTarget.POWER -> m.copy(power = (m.power + add).coerceIn(0, t.total))
                ModTarget.WATER -> m.copy(water = (m.water + add).coerceIn(0, t.total))
                ModTarget.MEDICAL -> m.copy(medical = (m.medical + add).coerceIn(0, t.total))
            }
        }
        return m
    }

    fun clamped() = SystemMods(
        research.coerceIn(0, ModTarget.RESEARCH.total), power.coerceIn(0, ModTarget.POWER.total),
        water.coerceIn(0, ModTarget.WATER.total), medical.coerceIn(0, ModTarget.MEDICAL.total),
    )

    fun encode() = "R=$research,P=$power,W=$water,M=$medical"
    val isEmpty get() = research == 0 && power == 0 && water == 0 && medical == 0

    companion object {
        val NONE = SystemMods()
        fun decode(s: String?): SystemMods {
            if (s.isNullOrBlank()) return NONE
            val m = s.split(',').mapNotNull { p -> p.split('=').takeIf { it.size == 2 }?.let { it[0].trim() to (it[1].trim().toIntOrNull() ?: 0) } }.toMap()
            return SystemMods(m["R"] ?: 0, m["P"] ?: 0, m["W"] ?: 0, m["M"] ?: 0).clamped()
        }
    }
}
