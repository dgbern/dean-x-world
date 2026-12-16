package com.deanxworld.domain.creation

import com.deanxworld.domain.model.CreationKind
import com.deanxworld.domain.model.CultureEntityType

/**
 * Phase 8A (DESIGN.md §13.C): the mandatory, deterministic gate every free-will idea passes,
 * whether the people's own or (8B) the AI Imagination Mind's. In order:
 *  1. Strictly benevolent: hostile, violent, military, weapon, crime, cruelty, pollution, sabotage
 *     and destructive concepts are rejected outright.
 *  2. Sacred Mask: no renewal or terrain project may touch the Sanctuary, the Creator's landmarks,
 *     the Heritage Zone, the Seat of Government, the Grand Library, the pier and seaport, the
 *     airport, the bridges or the utility plants. (The island enforces the same mask tile by tile.)
 *  3. Shipping lanes: terrain projects keep off the deep-water perimeter and the pier's approach
 *     (enforced tile by tile on the island; here only kinds and sizes are checked).
 *  4. Green canopy floor: when the canopy nears [CANOPY_FLOOR_PERMILLE], only green, vertical or
 *     offshore ideas pass; others are steered (a rooftop garden is added) or refused.
 *  5. Math clamps: rules are clamped one by one and again in the aggregate ([SystemMods]).
 */
object WorldSafetyValidator {
    const val CANOPY_FLOOR_PERMILLE = 220
    /** Within this margin above the floor the people already steer toward green renewal. */
    const val CANOPY_STEER_PERMILLE = 260

    data class Verdict(val ok: Boolean, val reason: String? = null, val proposal: CreationProposal? = null) {
        companion object { fun no(reason: String) = Verdict(false, reason) }
    }

    /** The world facts the gate needs (all cheap to compute). */
    data class Context(
        val canopyPermille: Int = -1,
        val existingTitles: Set<String> = emptySet(),
        /** Landmarks the Creator decreed, by name: always sacred. */
        val decreedNames: Set<String> = emptySet(),
    )

    // Whole words (exact) and stems (prefix of a word). Matching is on letters only, case-folded.
    private val HOSTILE_WORDS = setOf(
        "war", "wars", "warfare", "warship", "warships", "warlord", "warlords", "army", "armies", "armed", "armory", "armoury",
        "military", "militia", "soldier", "soldiers", "troops", "battle", "battles", "battlefield", "gun", "guns", "rifle", "rifles",
        "cannon", "cannons", "sword", "swords", "spear", "spears", "bomb", "bombs", "missile", "missiles", "kill", "kills",
        "killing", "murder", "murders", "assassin", "assassinate", "poison", "poisoned", "toxic", "pollute", "polluting", "pollution",
        "sabotage", "destroy", "destroys", "destruction", "demolish", "raze", "arson", "crime", "crimes", "criminal", "steal",
        "theft", "rob", "robbery", "smuggle", "smuggling", "torture", "cruel", "cruelty", "slave", "slavery", "slaves", "execution",
        "gallows", "guillotine", "bunker", "barracks", "arsenal", "invade", "invasion", "conquer", "conquest", "siege", "raid",
        "riot", "terror", "terrorist", "explosive", "explosives", "weapon", "weapons", "weaponry", "grenade", "landmine", "mine field",
        "slaughter", "gladiator", "gladiators", "bloodsport", "hunt", "hunting", "prison", "dungeon", "jail", "cage", "propaganda",
        "surveillance", "spy", "spies", "plague", "bioweapon", "nuke", "nukes", "smog", "sludge", "deforest", "deforestation",
        "dump", "landfill", "flood the", "drown", "fortress", "fortification", "warrior", "warriors", "combat", "assault", "attack",
        "attacks", "enemy", "enemies", "hostile", "violence", "violent", "harm", "hurt", "punish", "punishment", "exile", "oppress",
        // Filipino / Taglish
        "giyera", "digmaan", "baril", "bomba", "patayin", "pumatay", "lason", "nakaw", "magnakaw", "sirain", "wasakin",
    )
    private val HOSTILE_STEMS = listOf(
        "weapon", "militar", "milita", "bombard", "missil", "assassin", "murder", "explos", "pollut", "sabotag", "destruct",
        "demolish", "tortur", "enslav", "slaughter", "fortif", "warmong", "genocid", "massacr", "terroris", "contamina", "poison",
        "annihil", "obliterat", "incinerat", "decimat", "kidnap", "extort", "vandal", "trespass", "nuclearweapon",
    )

    /** Names of the Sacred Mask, matched in any proposal text that would renew or reshape land. */
    private val SACRED = listOf(
        "sanctuary", "still light", "heritage", "museum", "capitol", "seat of government", "council chamber", "royal court",
        "grand library", "library", "pier", "seaport", "harbor", "harbour", "dock", "airport", "runway", "bridge", "dam",
        "reactor", "nuclear", "water plant", "water treatment", "data center", "datacenter", "palace", "temple",
    )

    /** Words that mean the proposal would change what already stands. */
    private val RESHAPING = setOf(
        "renew", "renews", "renewal", "renewed", "rebuild", "rebuilds", "rebuilt", "replace", "replaces", "replaced", "replacing",
        "remodel", "remodels", "remodeled", "relocate", "relocated", "flood", "flooded", "dredge", "dredged", "pave", "paved",
        "tear", "level", "leveled", "convert", "converted", "reclaim", "reclaimed", "dig", "canal", "canals", "move", "moved",
    )

    private fun tokens(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text.lowercase()) {
            val c = when (ch) { '0' -> 'o'; '1' -> 'i'; '3' -> 'e'; '4' -> 'a'; '5' -> 's'; '7' -> 't'; '@' -> 'a'; '$' -> 's'; else -> ch }
            if (c.isLetter()) sb.append(c) else if (sb.isNotEmpty()) { out += sb.toString(); sb.setLength(0) }
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    /** True when none of [texts] carries a hostile, violent, criminal, cruel, polluting or destructive concept. */
    fun benevolent(vararg texts: String?): Verdict {
        for (t in texts) {
            if (t.isNullOrBlank()) continue
            val words = tokens(t)
            val joined = words.joinToString(" ")
            for (w in words) {
                if (w in HOSTILE_WORDS) return Verdict.no("not benevolent: \"$w\"")
                HOSTILE_STEMS.firstOrNull { w.startsWith(it) }?.let { return Verdict.no("not benevolent: \"$w\"") }
            }
            // Two-word phrases in the list (e.g. "mine field", "flood the").
            HOSTILE_WORDS.firstOrNull { ' ' in it && " $joined ".contains(" $it ") }?.let { return Verdict.no("not benevolent: \"$it\"") }
            // Spelled-out letters ("w e a p o n", "b-o-m-b").
            // Any run of 3+ single letters is read as one word, wherever it sits in the text.
            var i = 0
            while (i < words.size) {
                if (words[i].length != 1) { i++; continue }
                var j = i
                while (j < words.size && words[j].length == 1) j++
                if (j - i >= 3) {
                    val squashed = words.subList(i, j).joinToString("")
                    if (HOSTILE_WORDS.any { ' ' !in it && squashed.contains(it) && it.length >= 3 } || HOSTILE_STEMS.any { squashed.contains(it) })
                        return Verdict.no("not benevolent")
                }
                i = j
            }
        }
        return Verdict(true)
    }

    private fun textOf(p: CreationProposal) = listOfNotNull(p.title, p.summary, p.inspiration, p.inspirationSummary) +
        p.rules.mapNotNull { it.name }

    /** Mentions a Sacred Mask place together with a word that would reshape or replace it. */
    fun touchesSacred(p: CreationProposal, ctx: Context = Context()): Boolean {
        val words = textOf(p).flatMap { tokens(it) }
        val line = " " + words.joinToString(" ") + " "
        val sacred = SACRED + ctx.decreedNames.map { tokens(it).joinToString(" ") }.filter { it.length >= 4 }
        val named = sacred.any { n ->
            if (' ' in n) line.contains(" $n") else if (n.length >= 5) words.any { it.startsWith(n) } else words.any { it == n || it == n + "s" }
        }
        if (!named) return false
        if (p.kind == ProposalKind.TERRAFORM || p.creationKind == CreationKind.RENEWAL) return true
        return words.any { it in RESHAPING }
    }

    fun sacredSiteKey(key: String?): Boolean {
        if (key == null) return false
        if (key.startsWith("LANDMARK:") || key == "D:SANCTUARY") return true
        val z = key.removePrefix("Z:")
        return z in SACRED_KEYS
    }

    val SACRED_KEYS = setOf(
        "HERITAGE_ZONE", "CAPITOL", "GRAND_LIBRARY", "WOODEN_DOCK", "SEAPORT", "AIRPORT", "HYDRO_DAM", "NUCLEAR_PLANT", "WATER_PLANT", "DATA_CENTER",
    )

    /**
     * The whole gate. On success the returned [Verdict.proposal] is the clamped, sanitized and (if
     * the canopy is near its floor) greened proposal to enqueue; on failure it is null.
     */
    fun validate(p0: CreationProposal, ctx: Context = Context(), key: Long = 0L): Verdict {
        if (p0.title.isBlank()) return Verdict.no("untitled")
        benevolent(*textOf(p0).toTypedArray()).let { if (!it.ok) return it }
        if (touchesSacred(p0, ctx)) return Verdict.no("touches the Sacred Mask")
        if (sacredSiteKey(p0.siteKey)) return Verdict.no("site is sacred")
        if (p0.title.trim().lowercase() in ctx.existingTitles.map { it.lowercase() }) return Verdict.no("already exists")
        val rules = p0.rules.mapNotNull(Rule::clamp).take(Rule.MAX_RULES)
        if (rules.isEmpty()) return Verdict.no("no rules")
        var p = p0.copy(title = p0.title.trim().take(CreationProposal.MAX_TITLE), summary = p0.summary.take(CreationProposal.MAX_SUMMARY), rules = rules)
        val near = ctx.canopyPermille in 0 until CANOPY_STEER_PERMILLE
        val below = ctx.canopyPermille in 0 until CANOPY_FLOOR_PERMILLE
        when (p.kind) {
            ProposalKind.CREATION -> {
                val bp = BlueprintSanitizer.sanitize(p.blueprint ?: BlueprintSanitizer.fallback(key, 2, 2, BlueprintPalette.MARBLE), key)
                // Canopy floor: near it, every new building carries a rooftop garden; below it, only small green ones.
                val greened = if (near && bp.greenery == 0) roofGarden(bp, key) else bp
                if (below && greened.footprintW * greened.footprintH > 4) return Verdict.no("canopy floor: too large")
                p = p.copy(blueprint = greened)
                p.rules.firstOrNull { it.type == RuleType.TERRAIN_SHAPING }?.terrain?.let { t ->
                    if (near && !t.green && !t.onWater) return Verdict.no("canopy floor: land would lose green")
                }
            }
            ProposalKind.TERRAFORM -> {
                val t = p.terrain ?: rules.firstOrNull { it.type == RuleType.TERRAIN_SHAPING }?.terrain ?: return Verdict.no("no terrain kind")
                if (near && !t.green && !t.onWater) return Verdict.no("canopy floor: land would lose green")
                p = p.copy(terrain = t, terrainTiles = p.terrainTiles.coerceIn(4, 40))
            }
            ProposalKind.CULTURE -> {
                if (p.cultureType == null) p = p.copy(cultureType = CultureEntityType.TRADITION)
                // Culture has no footprint: terrain shaping belongs to creations and terrain projects.
                p = p.copy(rules = p.rules.filter { it.type != RuleType.TERRAIN_SHAPING && it.type != RuleType.CUSTOM_TRANSIT_CRAFT }.ifEmpty {
                    listOf(Rule(RuleType.CULTURAL_TRADITION, name = p.title))
                })
            }
        }
        return Verdict(true, proposal = p)
    }

    /** Vertical renewal: a planted roof on whatever is the highest solid piece. */
    fun roofGarden(bp: VisualBlueprint, key: Long): VisualBlueprint {
        val solid = bp.primitives.filter { it.type != PrimitiveType.ANIMATED_ACCENT && it.type != PrimitiveType.WATER_CHANNEL }
        val top = solid.maxByOrNull { it.y + it.h } ?: return bp
        val g = Primitive(PrimitiveType.GREENERY, top.x, top.y + top.h, top.w.coerceAtMost(bp.canvasW), 2, 5)
        val list = if (bp.primitives.size >= BlueprintSanitizer.MAX_PRIMITIVES) bp.primitives.dropLast(1) + g else bp.primitives + g
        return BlueprintSanitizer.sanitize(bp.copy(primitives = list), key)
    }
}
