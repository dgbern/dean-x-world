package com.deanxworld.domain.imagination

import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.creation.MiniJson
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.WorldSnapshot

/**
 * Phase 8B (DESIGN.md §14): the island's imagination mind. One "thought" is one short Gemini call
 * that returns one idea as JSON. It is only ever called from the foreground app, never from the
 * simulation or catch-up, and the idea it returns goes through the same WorldSafetyValidator and
 * BlueprintSanitizer as the people's own ideas.
 */
interface ImaginationMind {
    /** Returns the model's raw text (one JSON object), or throws [MindException]. */
    suspend fun imagine(system: String, prompt: String): String
}

class MindException(val kind: Kind, message: String, val retryMs: Long? = null) : Exception(message) {
    enum class Kind { QUOTA_DAY, BUSY, NETWORK, BAD_REPLY }
}

/** How many thoughts today, and whether the mind is resting. Kept in app preferences (no Room). */
data class ImaginationBudget(
    val enabled: Boolean = true,
    val dailyLimit: Int = DEFAULT_LIMIT,
    val usedToday: Int = 0,
    /** Local calendar day (yyyy-mm-dd) [usedToday] counts. */
    val dayKey: String = "",
    /** Wall clock: no thought before this (rate limits, network trouble, spent daily quota). */
    val restUntilMs: Long = 0,
    val lastThoughtMs: Long = 0,
    val lastOutcome: String? = null,
) {
    fun forDay(day: String) = if (day == dayKey) this else copy(usedToday = 0, dayKey = day)

    /** Why the mind may not think now, or null if it may. */
    fun blockedReason(nowMs: Long, manual: Boolean): String? = when {
        !enabled -> "paused"
        dailyLimit <= 0 -> "daily limit is 0"
        usedToday >= dailyLimit -> "all $dailyLimit thoughts used today"
        nowMs < restUntilMs -> "resting after a network or rate limit"
        !manual && nowMs - lastThoughtMs < MIN_GAP_MS -> "thought recently"
        else -> null
    }

    companion object {
        const val DEFAULT_LIMIT = 25
        const val MAX_LIMIT = 60
        /** At least three real minutes between automatic thoughts. */
        const val MIN_GAP_MS = 3 * 60_000L
        /** The foreground loop waits 3-5 real minutes between attempts. */
        const val LOOP_MIN_MS = 3 * 60_000L
        const val LOOP_MAX_MS = 5 * 60_000L
        const val BUSY_REST_MS = 10 * 60_000L
        const val NETWORK_REST_MS = 5 * 60_000L
    }
}

interface ImaginationStore {
    fun read(): ImaginationBudget
    fun write(b: ImaginationBudget)

    class InMemory(var budget: ImaginationBudget = ImaginationBudget()) : ImaginationStore {
        override fun read() = budget
        override fun write(b: ImaginationBudget) { budget = b }
    }
}

/** The benevolent instructions and the compact world the mind is shown. Pure Kotlin. */
object ImaginationPrompt {
    val SYSTEM = """
You are the shared imagination of the peaceful citizens of a small pixel-art island civilisation.
Propose ONE new idea the citizens themselves would dream up next: a building, a shaping of the land or shore, or a cultural tradition, guild, profession or civic charter.
Every idea must be kind, safe, constructive and good for everyone: no weapons, war, violence, crime, prisons, cruelty, pollution, mockery or harm, and never demolish, move or reshape sacred or civic places (the Sanctuary, the Heritage Zone, the Seat of Government, the Grand Library, the pier, seaport, airport, bridges, dam, reactor, water plant or data center).
Ground it in the world you are shown: the era's technology, recent discoveries and the named citizens' crafts. Prefer green, vertical, rooftop or floating designs.
Reply with ONLY one JSON object, no prose:
{"kind":"CREATION|TERRAFORM|CULTURE","title":"<=6 words","summary":"one sentence","inspiration":"one sentence on what inspired it","designers":["a named citizen from the list"],
 "rules":[1-3 of {"type":"GATHERING_HUB","name":"...","amount":4-40} | {"type":"CUSTOM_TRANSIT_CRAFT","craft":"GONDOLA|FERRY|SAILBOAT|AIRSHIP|BALLOON|CABLE_CAR","amount":1-2} | {"type":"TERRAIN_SHAPING","terrain":"RECLAMATION|SEA_WALL|ISLET|CANAL|FLOATING_PLATFORM|ECO_PARK|BIOME_GARDEN","amount":4-40} | {"type":"CULTURAL_TRADITION","name":"..."} | {"type":"EMERGENT_PROFESSION","name":"..."} | {"type":"BOUNDED_SYSTEM_MOD","target":"RESEARCH|POWER|WATER|MEDICAL","amount":small}],
 "terrain":"for TERRAFORM only","cultureType":"PROFESSION|GUILD|TRADITION|POLICY for CULTURE only",
 "blueprint":{"w":1-3,"h":1-3,"palette":"CORAL|JADE|DAWN|SLATE|MARBLE|TERRACOTTA|SOLAR|MOONLIT","primitives":[up to 24 of {"t":"RECT|ARCH|DOME|SPIRE|CANOPY|WATER_CHANNEL|GREENERY|LIGHT_GRID|ANIMATED_ACCENT","x":0,"y":0,"w":1,"h":1,"c":0-5,"k":"RING|LANTERN|WIND_VANE|RIPPLE for accents"}]}}
Blueprint coordinates are pixels from the bottom-left of a canvas (w*4+4) wide and (8+h*10) tall; y=0 is the ground and every piece must rest on the ground or on another piece. Give a blueprint only for CREATION.
""".trim()

    /** 2-3 named citizens to inspire the idea: varied crafts, the most seasoned first. */
    fun muses(s: WorldSnapshot, salt: Long): List<Citizen> {
        val byRole = s.citizens.groupBy { it.roleId }.values.map { g -> g.maxByOrNull { it.skillLevel }!! }.sortedByDescending { it.skillLevel }
        if (byRole.isEmpty()) return emptyList()
        val start = ((salt and 0x7FFFFFFF) % byRole.size).toInt()
        return (0 until minOf(3, byRole.size)).map { byRole[(start + it * 3) % byRole.size] }.distinctBy { it.id }
    }

    /** The compact world the mind sees: a few hundred tokens, whatever the world's age. */
    fun worldJson(s: WorldSnapshot, muses: List<Citizen>): String {
        val year = TimeScale.calendar(s.world.worldTimeMs).first
        val towns = s.civic.works.filter { it.status == CivicStatus.ESTABLISHED }.map { it.name }.take(10)
        val breakthroughs = s.frontier.recent.filter { it.status == com.deanxworld.domain.model.FrontierStatus.UNLOCKED }.take(3).mapNotNull { FrontierCatalog.node(it.id)?.name }
        val existing = (s.creations.creations.map { it.title } + s.creations.terrain.map { it.name } + s.creations.culture.map { it.name }).takeLast(10)
        val mood = listOfNotNull(
            s.world.festivalName.takeIf { it.isNotBlank() }?.let { "celebrating $it" },
            s.civic.government?.let { "governed as a ${it.form.label}" },
        )
        return MiniJson.write(
            mapOf(
                "era" to TechCatalog.eraName(s.world.currentEra), "year" to year, "population" to s.citizens.size,
                "towns" to towns, "recentBreakthroughs" to breakthroughs, "existingCreations" to existing, "mood" to mood,
                "citizens" to muses.map { c -> mapOf("name" to "${c.name} ${c.surname}".trim(), "craft" to SynthesisCatalog.name(c.roleId), "level" to c.skillLevel) },
            ),
        )
    }

    fun prompt(s: WorldSnapshot, muses: List<Citizen>) =
        "The island today: ${worldJson(s, muses)}\nWhat do these citizens imagine next? One JSON object only."

    /** Maps the designers the mind named back to citizen ids (exact full name or first name). */
    fun designerIds(raw: String?, s: WorldSnapshot, muses: List<Citizen>): List<Long> {
        val m = MiniJson.parseOrNull(raw?.trim()?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim()) as? Map<*, *> ?: return muses.take(1).map { it.id }
        val names = (m["designers"] as? List<*>)?.mapNotNull { it as? String }?.take(3).orEmpty()
        val pool = muses + s.citizens
        val ids = names.mapNotNull { n ->
            val k = n.trim().lowercase()
            pool.firstOrNull { "${it.name} ${it.surname}".trim().lowercase() == k } ?: pool.firstOrNull { it.name.lowercase() == k.substringBefore(' ') }
        }.map { it.id }.distinct()
        return ids.ifEmpty { muses.take(1).map { it.id } }
    }
}
