package com.deanxworld.domain.creation

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.model.CreationKind
import com.deanxworld.domain.model.CultureEntityType
import com.deanxworld.domain.model.FrontierEffect

/**
 * Phase 8A (DESIGN.md §13.D): the people's own imagination, fully offline and deterministic. An
 * aspiration grows out of who the citizens are (their disciplines), the friction between their
 * styles, the latest Frontier breakthrough, and how much room and green the island has left. Every
 * choice is a hash of the world's seed, the day and a salt: no shared random stream is touched.
 */
object LocalImagination {

    data class Designer(
        val id: Long, val fullName: String, val roleId: String, val level: Int,
        val mentorName: String?, val monumental: Boolean, val theoretical: Boolean,
    )

    data class Discovery(val id: String, val name: String, val effect: FrontierEffect, val disciplines: String)

    data class Inputs(
        val seed: Long,
        val day: Long,
        val era: Int,
        /** A bounded handful of capable citizens, best first. */
        val designers: List<Designer>,
        /** A Frontier breakthrough no creation honours yet. */
        val discovery: Discovery? = null,
        val canopyPermille: Int = -1,
        val standing: Int = 0,
        val terrain: Int = 0,
        val culture: Int = 0,
        val existingTitles: Set<String> = emptySet(),
        val hasHarbor: Boolean = false,
        val hasAir: Boolean = false,
        val electric: Boolean = false,
        val monumental: Boolean = false,
        /** Free lots are scarce: renew an ordinary one in place instead of building anew. */
        val renew: Boolean = false,
        /** The renewal lot to use (the planner keeps one row per lot). */
        val renewLot: Int = 0,
    )

    private enum class Shape { HALL, DOME_HALL, TOWER, PAVILION, GARDEN, MOORING, TERRACE }

    private class Archetype(
        val key: String,
        val nouns: List<String>,
        val roles: Set<String>,
        val kind: ProposalKind,
        val green: Boolean,
        val shape: Shape?,
        val accent: AccentKind?,
        val needs: (Inputs) -> Boolean,
        val rules: (Inputs, Roll) -> List<Rule>,
        val terrain: TerrainKind? = null,
        val culture: CultureEntityType? = null,
        val blurb: String,
    )

    /** A seeded stream for one proposal: deterministic and private to it. */
    class Roll(private val seed: Long, private val day: Long) {
        private var n = 0
        fun next(bound: Int): Int {
            n++
            val z = BlueprintSanitizer.mix(seed xor (day * -0x61c8864680b583ebL) xor (n * 0x2545F4914F6CDD1DL))
            return ((z ushr 33) % bound.coerceAtLeast(1)).toInt()
        }
        fun <T> pick(l: List<T>) = l[next(l.size)]
    }

    private val ADJ = listOf("Lantern", "Tide", "Willow", "Ember", "Harmony", "Starlit", "Coral", "Morning", "Cloud", "Amber", "Moss", "Silver", "Sunrise", "Kindred", "Driftwood", "Meadow")
    private val TRADITION = listOf("Night of Lanterns", "Day of Kites", "Tide Blessing", "Harvest of Songs", "Festival of Small Lights", "Founders' Supper", "Seed-Sharing Morning", "Starwatch Night")
    private val THINKERS = setOf(RoleCatalog.THINKER, SynthesisCatalog.EDUCATOR, SynthesisCatalog.LINGUIST, SynthesisCatalog.MATHEMATICIAN, SynthesisCatalog.NATURAL_PHILOSOPHER)
    private val BUILDERS = setOf(RoleCatalog.BUILDER, SynthesisCatalog.ARCHITECT, SynthesisCatalog.CIVIC_PLANNER, SynthesisCatalog.MEGASTRUCTURE_BUILDER)
    private val MAKERS = setOf(RoleCatalog.MAKER, SynthesisCatalog.ENGINEER, SynthesisCatalog.MECHANICAL_ENGINEER, SynthesisCatalog.MATERIALS_SCIENTIST)
    private val CARERS = setOf(SynthesisCatalog.PHYSICIAN, SynthesisCatalog.LIFE_SCIENTIST, RoleCatalog.OBSERVER, SynthesisCatalog.CHEMIST)
    private val GATHERERS = setOf(RoleCatalog.ORGANIZER, RoleCatalog.STORYTELLER, SynthesisCatalog.CIVIC_PLANNER)
    private val SPARKS = setOf(SynthesisCatalog.ELECTRICAL_ENGINEER, SynthesisCatalog.ENGINEER, SynthesisCatalog.SYSTEMS_ENGINEER, SynthesisCatalog.PHYSICIST)
    private val FLYERS = setOf(SynthesisCatalog.AEROSPACE_ENGINEER, SynthesisCatalog.ROCKET_SCIENTIST, SynthesisCatalog.ENGINEER)

    private fun mod(t: ModTarget, lo: Int, hi: Int, r: Roll) = Rule(RuleType.BOUNDED_SYSTEM_MOD, amount = lo + r.next(hi - lo + 1), target = t)

    private val ARCHETYPES = listOf(
        Archetype("COMMONS", listOf("Commons", "Pavilion", "Gathering Green"), GATHERERS, ProposalKind.CREATION, true, Shape.PAVILION, AccentKind.LANTERN, { true },
            { _, r -> listOf(Rule(RuleType.GATHERING_HUB, amount = 30 + r.next(40)), Rule(RuleType.CULTURAL_TRADITION, name = r.pick(TRADITION))) },
            blurb = "a shaded place where neighbours meet after work"),
        Archetype("GUILDHALL", listOf("Guildhall", "Craft Hall", "Workshop Commons"), MAKERS + BUILDERS, ProposalKind.CREATION, false, Shape.HALL, AccentKind.WIND_VANE, { it.era >= 2 },
            { i, r -> listOf(Rule(RuleType.EMERGENT_PROFESSION, name = professionTitle(lead(i, MAKERS + BUILDERS)?.roleId, r), roleId = lead(i, MAKERS + BUILDERS)?.roleId), Rule(RuleType.GATHERING_HUB, amount = 15 + r.next(15))) },
            blurb = "a hall where masters teach apprentices their craft"),
        Archetype("WIND_TERRACE", listOf("Wind Terrace", "Sun Terrace", "Breeze Gardens"), SPARKS, ProposalKind.CREATION, false, Shape.TERRACE, AccentKind.WIND_VANE, { it.electric },
            { _, r -> listOf(mod(ModTarget.POWER, 2_000, 6_000, r)) },
            blurb = "terraced turbines and solar glass that feed the grid"),
        Archetype("READING_ARBOR", listOf("Reading Arbor", "Thinking Garden", "Question Garden"), THINKERS, ProposalKind.CREATION, true, Shape.GARDEN, AccentKind.LANTERN, { true },
            { _, r -> listOf(mod(ModTarget.RESEARCH, 250, 700, r), Rule(RuleType.GATHERING_HUB, amount = 12 + r.next(20))) },
            blurb = "a garden of benches and open shelves where ideas are argued kindly"),
        Archetype("HEALING_SPRING", listOf("Healing Spring", "Wellness Baths", "Quiet Infirmary Garden"), CARERS, ProposalKind.CREATION, true, Shape.DOME_HALL, AccentKind.RIPPLE, { it.era >= 2 },
            { _, r -> listOf(mod(ModTarget.MEDICAL, 1, 2, r), mod(ModTarget.WATER, 100, 300, r)) },
            blurb = "warm pools and herb beds where the island rests and heals"),
        Archetype("SKY_MOORING", listOf("Airship Mooring", "Balloon Terrace", "Sky Pier"), FLYERS, ProposalKind.CREATION, false, Shape.MOORING, AccentKind.RING, { it.era >= 4 },
            { i, r -> listOf(Rule(RuleType.CUSTOM_TRANSIT_CRAFT, amount = 1 + r.next(2), craft = if (i.hasAir) CraftKind.AIRSHIP else CraftKind.BALLOON), Rule(RuleType.GATHERING_HUB, amount = 20)) },
            blurb = "a mast where gentle craft drift in over the rooftops"),
        Archetype("STAR_SPIRE", listOf("Star Spire", "Observatory Spire", "Night-Sky Tower"), setOf(RoleCatalog.OBSERVER, SynthesisCatalog.PHYSICIST, SynthesisCatalog.MATHEMATICIAN), ProposalKind.CREATION, false, Shape.TOWER, AccentKind.RING, { it.era >= 3 },
            { _, r -> listOf(mod(ModTarget.RESEARCH, 300, 600, r), Rule(RuleType.CULTURAL_TRADITION, name = "Starwatch Night")) },
            blurb = "a slender tower from which the whole island watches the stars"),
        Archetype("WATER_GARDEN", listOf("Water Garden", "Rain Garden", "Lily Terraces"), setOf(SynthesisCatalog.CHEMIST, SynthesisCatalog.CIVIC_PLANNER, SynthesisCatalog.LIFE_SCIENTIST), ProposalKind.CREATION, true, Shape.GARDEN, AccentKind.RIPPLE, { true },
            { _, r -> listOf(mod(ModTarget.WATER, 200, 600, r), Rule(RuleType.TERRAIN_SHAPING, amount = 6 + r.next(6), terrain = TerrainKind.ECO_PARK)) },
            blurb = "channels and ponds that clean rainwater and cool the streets"),
        // Terraforming (additive; the island shapes it inside the safety masks).
        Archetype("CANAL_WALK", listOf("Canal Walk", "Little Canals", "Gondola Lane"), BUILDERS, ProposalKind.TERRAFORM, false, null, null, { it.era >= 3 },
            { _, r -> listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 8 + r.next(8), terrain = TerrainKind.CANAL), Rule(RuleType.CUSTOM_TRANSIT_CRAFT, amount = 1, craft = CraftKind.GONDOLA)) },
            terrain = TerrainKind.CANAL, blurb = "a narrow canal with footpaths and little boats"),
        Archetype("FLOATING_MARKET", listOf("Floating Market", "Raft Bazaar", "Lantern Rafts"), GATHERERS + BUILDERS, ProposalKind.TERRAFORM, false, null, null, { it.hasHarbor },
            { _, r -> listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 6 + r.next(6), terrain = TerrainKind.FLOATING_PLATFORM), Rule(RuleType.CUSTOM_TRANSIT_CRAFT, amount = 1, craft = CraftKind.FERRY), Rule(RuleType.GATHERING_HUB, amount = 30)) },
            terrain = TerrainKind.FLOATING_PLATFORM, blurb = "rafts moored together into a market on the water"),
        Archetype("RECLAIMED_SHORE", listOf("Reclaimed Shore Park", "New Strand", "Dune Meadow"), BUILDERS + SPARKS, ProposalKind.TERRAFORM, true, null, null, { it.era >= 3 },
            { _, r -> listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 10 + r.next(14), terrain = TerrainKind.RECLAMATION), Rule(RuleType.GATHERING_HUB, amount = 25)) },
            terrain = TerrainKind.RECLAMATION, blurb = "new land raised gently from the shallows and planted as a meadow"),
        Archetype("SEA_WALL", listOf("Sea Wall Promenade", "Breakwater Walk", "Tide Steps"), BUILDERS + MAKERS, ProposalKind.TERRAFORM, false, null, null, { it.era >= 3 },
            { _, r -> listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 8 + r.next(8), terrain = TerrainKind.SEA_WALL), Rule(RuleType.GATHERING_HUB, amount = 20)) },
            terrain = TerrainKind.SEA_WALL, blurb = "a curved stone walk that calms the waves along the shore"),
        Archetype("ISLET", listOf("Garden Islet", "Little Isle", "Heron Island"), setOf(SynthesisCatalog.ARCHITECT, SynthesisCatalog.CIVIC_PLANNER, SynthesisCatalog.LIFE_SCIENTIST), ProposalKind.TERRAFORM, true, null, null, { it.era >= 4 },
            { _, r -> listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 6 + r.next(8), terrain = TerrainKind.ISLET), Rule(RuleType.CULTURAL_TRADITION, name = r.pick(TRADITION))) },
            terrain = TerrainKind.ISLET, blurb = "a small planted island just off the coast"),
        Archetype("BIOME_GARDEN", listOf("Biome Garden", "Cloud Forest Garden", "Seed Vault Garden"), CARERS, ProposalKind.TERRAFORM, true, null, null, { it.era >= 3 },
            { _, r -> listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 8 + r.next(8), terrain = TerrainKind.BIOME_GARDEN), mod(ModTarget.MEDICAL, 1, 1, r)) },
            terrain = TerrainKind.BIOME_GARDEN, blurb = "a garden of rare plants kept for study and for joy"),
        // Culture.
        Archetype("GUILD", listOf("Guild"), MAKERS + BUILDERS + SPARKS, ProposalKind.CULTURE, true, null, null, { it.era >= 2 },
            { i, r -> listOf(Rule(RuleType.EMERGENT_PROFESSION, name = professionTitle(lead(i, MAKERS + BUILDERS + SPARKS)?.roleId, r), roleId = lead(i, MAKERS + BUILDERS + SPARKS)?.roleId)) },
            culture = CultureEntityType.GUILD, blurb = "a guild that keeps its members' best methods and teaches them on"),
        Archetype("TRADITION", listOf("Tradition"), GATHERERS + THINKERS, ProposalKind.CULTURE, true, null, null, { true },
            { _, r -> listOf(Rule(RuleType.CULTURAL_TRADITION, name = r.pick(TRADITION))) },
            culture = CultureEntityType.TRADITION, blurb = "a yearly custom the whole island looks forward to"),
        Archetype("CHARTER", listOf("Rooftop Garden Charter", "Open Workshop Charter", "Shared Tools Charter", "Quiet Streets Charter"), setOf(SynthesisCatalog.CIVIC_PLANNER, RoleCatalog.ORGANIZER), ProposalKind.CULTURE, true, null, null, { it.era >= 3 },
            { _, r -> listOf(mod(ModTarget.RESEARCH, 100, 250, r)) },
            culture = CultureEntityType.POLICY, blurb = "a civic charter the people agree on together"),
    )

    private fun lead(i: Inputs, roles: Set<String>) = i.designers.firstOrNull { it.roleId in roles } ?: i.designers.firstOrNull()

    private fun professionTitle(roleId: String?, r: Roll): String {
        val base = when (roleId) {
            SynthesisCatalog.ARCHITECT -> listOf("Master of Garden Roofs", "Lightwell Architect", "Arch-Weaver")
            SynthesisCatalog.CIVIC_PLANNER -> listOf("Keeper of Green Streets", "Plaza Steward", "Shade Planner")
            SynthesisCatalog.ELECTRICAL_ENGINEER -> listOf("Lamplighter of the Grid", "Sunglass Tender")
            SynthesisCatalog.MATERIALS_SCIENTIST -> listOf("Glasswright", "Coral-Stone Mason")
            SynthesisCatalog.MECHANICAL_ENGINEER, SynthesisCatalog.ENGINEER -> listOf("Clockwork Gardener", "Windwright", "Lift Mechanic")
            RoleCatalog.BUILDER -> listOf("Terrace Mason", "Bridge-Wright", "Roof Gardener")
            RoleCatalog.MAKER -> listOf("Lantern Smith", "Kite Maker", "Toolwright")
            else -> listOf("Master Craftsperson", "Pattern Keeper", "Lantern Smith")
        }
        return r.pick(base)
    }

    /** One aspiration, or null if the people have nothing new in mind this time. */
    fun propose(i: Inputs): CreationProposal? {
        if (i.designers.isEmpty()) return null
        val r = Roll(i.seed, i.day)
        i.discovery?.let { d -> signature(i, d, r)?.let { return it } }
        if (i.renew) return renewal(i, r)
        val near = i.canopyPermille in 0 until WorldSafetyValidator.CANOPY_STEER_PERMILLE
        val candidates = ARCHETYPES.filter { a ->
            a.needs(i) &&
                (!near || a.green || a.terrain?.onWater == true || a.kind == ProposalKind.CULTURE) &&
                (a.kind != ProposalKind.TERRAFORM || i.terrain < MAX_TERRAIN) &&
                (a.kind != ProposalKind.CULTURE || i.culture < MAX_CULTURE)
        }
        if (candidates.isEmpty()) return null
        // Weight by how many capable citizens care about it, plus a little chance.
        val counts = i.designers.groupingBy { it.roleId }.eachCount()
        val weighted = candidates.map { a -> a to (1 + a.roles.sumOf { counts[it] ?: 0 } * 3 + r.next(4)) }
        val total = weighted.sumOf { it.second }
        var pick = r.next(total)
        val a = weighted.first { (_, w) -> (pick < w).also { pick -= w } }.first
        return build(a, i, r)
    }

    const val MAX_TERRAIN = 32
    const val MAX_CULTURE = 48

    private fun pair(i: Inputs, roles: Set<String>, r: Roll): Pair<Designer, Designer?> {
        val pool = i.designers.filter { it.roleId in roles }.ifEmpty { i.designers }
        val lead = pool[r.next(minOf(3, pool.size))]
        // Creative friction: a partner of the opposite method style, if there is one.
        val partner = i.designers.firstOrNull { it.id != lead.id && it.theoretical != lead.theoretical }
        return lead to partner
    }

    private fun title(a: Archetype, lead: Designer, i: Inputs, r: Roll): String {
        val noun = r.pick(a.nouns)
        val surname = lead.fullName.substringAfterLast(' ')
        for (k in 0 until 6) {
            val t = when (r.next(3)) {
                0 -> "The ${r.pick(ADJ)} $noun"
                1 -> "$surname $noun"
                else -> "${r.pick(ADJ)} $noun"
            }
            if (t !in i.existingTitles) return t
        }
        return "The ${r.pick(ADJ)} $noun ${i.day % 997}"
    }

    private fun inspiration(lead: Designer, partner: Designer?, blurb: String): String {
        val who = SynthesisCatalog.name(lead.roleId)
        val friction = partner?.let {
            val a = if (lead.theoretical) "theory" else "experiment"
            val b = if (it.theoretical) "theory" else "experiment"
            " after a long, friendly argument with ${it.fullName} ($b against $a)"
        } ?: ""
        return "${lead.fullName}, a $who, imagined $blurb$friction."
    }

    private fun build(a: Archetype, i: Inputs, r: Roll): CreationProposal {
        val (lead, partner) = pair(i, a.roles, r)
        val rules = a.rules(i, r)
        val ids = listOfNotNull(lead.id, partner?.id)
        return when (a.kind) {
            ProposalKind.CREATION -> {
                val title = title(a, lead, i, r)
                CreationProposal(
                    ProposalKind.CREATION, title, "${title.removePrefix("The ")}: ${a.blurb}.",
                    blueprint = compose(a.shape ?: Shape.HALL, i, r, a.accent, a.green), rules = rules,
                    designerIds = ids, inspiration = inspiration(lead, partner, a.blurb), siteKey = siteFor(a, r),
                )
            }
            ProposalKind.TERRAFORM -> {
                val title = title(a, lead, i, r)
                CreationProposal(
                    ProposalKind.TERRAFORM, title, "${title.removePrefix("The ")}: ${a.blurb}.", rules = rules, terrain = a.terrain,
                    terrainTiles = rules.firstOrNull { it.type == RuleType.TERRAIN_SHAPING }?.amount ?: 10,
                    designerIds = ids, inspiration = inspiration(lead, partner, a.blurb), siteKey = if (a.terrain?.onWater == true) "COAST" else null,
                )
            }
            ProposalKind.CULTURE -> {
                val name = when (a.culture) {
                    CultureEntityType.GUILD -> "Guild of ${SynthesisCatalog.name(lead.roleId)}s"
                    CultureEntityType.TRADITION -> rules.firstOrNull()?.name ?: r.pick(TRADITION)
                    CultureEntityType.POLICY -> r.pick(a.nouns)
                    else -> rules.firstOrNull()?.name ?: "A new custom"
                }.let { n -> if (n in i.existingTitles) "${r.pick(ADJ)} $n" else n }
                CreationProposal(
                    ProposalKind.CULTURE, name, "$name: ${a.blurb}.", rules = rules, cultureType = a.culture,
                    designerIds = ids, inspiration = inspiration(lead, partner, a.blurb),
                )
            }
        }
    }

    private fun siteFor(a: Archetype, r: Roll): String = when (a.key) {
        "READING_ARBOR", "STAR_SPIRE" -> "D:RESEARCH_HUB"
        "GUILDHALL", "WIND_TERRACE" -> "D:MAKER_YARDS"
        "HEALING_SPRING", "WATER_GARDEN" -> "D:ARCHIVE"
        "SKY_MOORING" -> "D:PROTOTYPE_AREA"
        else -> listOf("D:RESEARCH_HUB", "D:MAKER_YARDS", "D:ARCHIVE", "D:PROTOTYPE_AREA")[r.next(4)]
    }

    /** A Frontier breakthrough inspires a signature work that carries its effect, bounded. */
    private fun signature(i: Inputs, d: Discovery, r: Roll): CreationProposal? {
        val lead = i.designers.first()
        val noun = r.pick(listOf("Pavilion", "Hall", "Atrium", "Gallery"))
        val title = "The ${d.name} $noun".take(CreationProposal.MAX_TITLE)
        if (title in i.existingTitles) return null
        val rule = when (d.effect) {
            FrontierEffect.GENERATION, FrontierEffect.DEMAND -> mod(ModTarget.POWER, 2_000, 5_000, r)
            FrontierEffect.WATER -> mod(ModTarget.WATER, 200, 500, r)
            FrontierEffect.MEDICAL -> mod(ModTarget.MEDICAL, 1, 2, r)
            else -> mod(ModTarget.RESEARCH, 300, 700, r)
        }
        val shape = if (i.monumental) Shape.DOME_HALL else Shape.TOWER
        return CreationProposal(
            ProposalKind.CREATION, title, "A public hall that shows everyone what ${d.name} (${d.disciplines}) makes possible.",
            blueprint = compose(shape, i, r, AccentKind.RING, false), rules = listOf(rule, Rule(RuleType.GATHERING_HUB, amount = 30)),
            creationKind = CreationKind.SIGNATURE, designerIds = listOf(lead.id),
            inspiration = "Inspired by the breakthrough ${d.name}.", linkedDiscoveryId = d.id, siteKey = "D:RESEARCH_HUB",
        )
    }

    /** Urban renewal: an ordinary lot grows up instead of out, with a garden on its roof. */
    private fun renewal(i: Inputs, r: Roll): CreationProposal {
        val (lead, partner) = pair(i, BUILDERS, r)
        val noun = r.pick(listOf("Terrace Homes", "Garden Flats", "Courtyard Houses", "Green Stack"))
        val title = "${lead.fullName.substringAfterLast(' ')} $noun".let { t -> if (t in i.existingTitles) "The ${r.pick(ADJ)} $noun" else t }
        val bp = WorldSafetyValidator.roofGarden(compose(Shape.TERRACE, i, r, null, true), i.day)
        return CreationProposal(
            ProposalKind.CREATION, title, "$title: an ordinary lot renewed in place, taller and greener.",
            blueprint = bp, rules = listOf(mod(ModTarget.POWER, 500, 1_500, r)), creationKind = CreationKind.RENEWAL,
            designerIds = listOfNotNull(lead.id, partner?.id), inspiration = inspiration(lead, partner, "homes that grow up instead of out"),
            siteKey = "LOT:${i.renewLot}",
        )
    }

    private fun compose(shape: Shape, i: Inputs, r: Roll, accent: AccentKind?, green: Boolean): VisualBlueprint {
        val palette = if (green) listOf(BlueprintPalette.JADE, BlueprintPalette.SOLAR, BlueprintPalette.TERRACOTTA)[r.next(3)]
        else BlueprintPalette.entries[r.next(BlueprintPalette.entries.size)]
        val fw = if (i.monumental) 2 + r.next(2) else 1 + r.next(2)
        val fh = fw
        val cw = BlueprintSanitizer.canvasW(fw)
        val ch = BlueprintSanitizer.canvasH(fh)
        val p = ArrayList<Primitive>()
        val body = (6 + r.next(4) + fh * 2).coerceAtMost(ch - 6)
        when (shape) {
            Shape.HALL -> {
                p += Primitive(PrimitiveType.RECT, 1, 0, cw - 2, body, 0)
                p += Primitive(PrimitiveType.ARCH, cw / 2 - 2, 0, 4, (body * 2 / 3).coerceAtLeast(3), 1)
                p += Primitive(PrimitiveType.LIGHT_GRID, 2, body / 2, cw - 4, body / 3, 4)
                p += Primitive(PrimitiveType.CANOPY, 0, body, cw, 2, 2)
            }
            Shape.DOME_HALL -> {
                p += Primitive(PrimitiveType.RECT, 1, 0, cw - 2, body - 2, 0)
                p += Primitive(PrimitiveType.ARCH, 2, 0, cw - 4, body - 4, 3)
                p += Primitive(PrimitiveType.DOME, 1, body - 2, cw - 2, 4, 2)
                p += Primitive(PrimitiveType.WATER_CHANNEL, 0, 0, cw, 1, 4)
            }
            Shape.TOWER -> {
                p += Primitive(PrimitiveType.RECT, cw / 2 - 2, 0, 5, body + 4, 0)
                p += Primitive(PrimitiveType.LIGHT_GRID, cw / 2 - 1, 2, 3, body, 4)
                p += Primitive(PrimitiveType.SPIRE, cw / 2 - 1, body + 4, 3, 6 + r.next(5), 2)
                p += Primitive(PrimitiveType.RECT, 0, 0, cw, 2, 1)
            }
            Shape.PAVILION -> {
                p += Primitive(PrimitiveType.RECT, 1, 0, 1, body - 2, 1)
                p += Primitive(PrimitiveType.RECT, cw - 2, 0, 1, body - 2, 1)
                p += Primitive(PrimitiveType.RECT, cw / 2, 0, 1, body - 2, 1)
                p += Primitive(PrimitiveType.CANOPY, 0, body - 2, cw, 2, 2)
                p += Primitive(PrimitiveType.GREENERY, 0, body, cw, 2, 5)
            }
            Shape.GARDEN -> {
                p += Primitive(PrimitiveType.GREENERY, 0, 0, cw / 2, 4, 5)
                p += Primitive(PrimitiveType.GREENERY, cw / 2 + 1, 0, cw / 2 - 1, 5, 5)
                p += Primitive(PrimitiveType.WATER_CHANNEL, 0, 0, cw, 1, 4)
                p += Primitive(PrimitiveType.ARCH, cw / 2 - 2, 0, 4, 6, 3)
            }
            Shape.MOORING -> {
                p += Primitive(PrimitiveType.RECT, 0, 0, cw, 3, 1)
                p += Primitive(PrimitiveType.RECT, cw / 2 - 1, 3, 2, body + 4, 0)
                p += Primitive(PrimitiveType.CANOPY, cw / 2 - 3, body + 7, 6, 1, 2)
            }
            Shape.TERRACE -> {
                p += Primitive(PrimitiveType.RECT, 0, 0, cw, body / 2, 0)
                p += Primitive(PrimitiveType.GREENERY, 0, body / 2, cw, 1, 5)
                p += Primitive(PrimitiveType.RECT, 2, body / 2 + 1, cw - 4, body / 2, 1)
                p += Primitive(PrimitiveType.LIGHT_GRID, 3, body / 2 + 2, cw - 6, body / 2 - 2, 4)
                p += Primitive(PrimitiveType.CANOPY, 1, body + 1, cw - 2, 1, 2)
            }
        }
        if (green && p.none { it.type == PrimitiveType.GREENERY }) p += Primitive(PrimitiveType.GREENERY, 0, 0, 2, 3, 5)
        if (accent != null) {
            val top = p.filter { it.type != PrimitiveType.WATER_CHANNEL }.maxBy { it.y + it.h }
            p += Primitive(PrimitiveType.ANIMATED_ACCENT, (top.x + top.w / 2).coerceAtMost(cw - 1), top.y + top.h, 1, 1, 5, accent)
        }
        return BlueprintSanitizer.sanitize(VisualBlueprint(fw, fh, palette, p), i.seed xor i.day)
    }
}
