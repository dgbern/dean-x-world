package com.deanxworld.ui.world.island

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.WorldSnapshot

/** A finished decree's work, as the inspector shows it. */
data class LandmarkWork(val commandId: Long, val title: String, val decree: String, val content: String)

/** The compact card for anything placed on the island. */
data class ThingCard(
    val title: String,
    val subtitle: String,
    val rows: List<Pair<String, String>>,
    /** Set for decreed landmarks: opens the Gemini-written work. */
    val workCommandId: Long? = null,
    /** Phase 6A: the Library (and the Museum) open the unified Knowledge Archive. */
    val opensArchive: Boolean = false,
    /** Phase 8A: "C:<id>" or "T:<id>": the creation or terrain project whose Story & Design Note can be read (8B). */
    val noteRef: String? = null,
)

object Inspect {
    private val HOMES = listOf(Kind.HUT, Kind.COTTAGE, Kind.STONE_HOUSE, Kind.TOWNHOUSE, Kind.SOLAR_HOUSE, Kind.ECO_TOWER)
    private val HOME_NAMES = listOf("Hut", "Cottage", "Stone house", "Townhouse", "Solar house", "Eco tower")

    /** The technology that put this kind of thing on the island. */
    fun techOf(s: Structure, town: Town): String? = when (s.kind) {
        Kind.HUT, Kind.COTTAGE -> "SHELTER"
        Kind.STONE_HOUSE -> "ARCHITECTURE"
        Kind.TOWNHOUSE -> if (town.inputs.has("STEEL_CONSTRUCTION")) "STEEL_CONSTRUCTION" else "ELECTRICITY"
        Kind.SOLAR_HOUSE -> "ELECTRONICS"
        Kind.ECO_TOWER -> if (town.inputs.has("FUSION_POWER")) "FUSION_POWER" else "SPACE_HABITATS"
        Kind.STANDING_STONES -> "GATHERINGS"
        Kind.TEMPLE, Kind.FOUNTAIN, Kind.OBELISK -> "MASONRY"
        Kind.THINKERS_TENT -> "SPOKEN_LANGUAGE"
        Kind.SCROLL_HALL -> "WRITING"
        Kind.UNIVERSITY -> "UNIVERSITIES"
        Kind.LAB -> "MODERN_PHYSICS"
        Kind.CAIRN -> "ORAL_TRADITION"
        Kind.LIBRARY -> if (s.variant == 1) "PRINTING" else "ARCHIVES"
        Kind.WORKBENCH -> "STONE_TOOLS"
        Kind.KILN -> "POTTERY_KILNS"
        Kind.FORGE -> "METALLURGY"
        Kind.STEAM_WORKS -> "STEAM_POWER"
        Kind.WORKSHOP -> "ELECTRIC_MOTORS"
        Kind.TEST_FRAME -> "WHEEL"
        Kind.TEST_STAND -> "STEEL_CONSTRUCTION"
        Kind.CAMPFIRE -> "FIRE_MASTERY"
        Kind.WINDMILL, Kind.WATERWHEEL -> "MECHANICS"
        Kind.OBSERVATORY -> "ASTRONOMY"
        Kind.STREETLIGHT -> "ELECTRICITY"
        Kind.POWER_POLE -> if (town.inputs.has("ELECTRIC_GRID")) "ELECTRIC_GRID" else "ELECTRICITY"
        Kind.SERVER_TOWER -> "COMPUTING"
        Kind.FUSION_PLANT -> "FUSION_POWER"
        Kind.LAUNCHPAD -> "ROCKETRY"
        Kind.MEGASTRUCTURE -> if (s.variant == 1) "SPACE_ELEVATOR" else "MEGASTRUCTURES"
        Kind.PARK, Kind.FLOWERS, Kind.BENCH -> if (town.inputs.has("CIVIC_PLANNING")) "CIVIC_PLANNING" else "GATHERINGS"
        Kind.STATUE, Kind.ARCH, Kind.ZEN_STONE -> "ARCHITECTURE"
        Kind.BRIDGE -> if (town.woodenBridges) "SHELTER" else "MASONRY"
        Kind.HARBOR -> "LOGISTICS"
        Kind.MUSEUM -> "ARCHIVES"
        Kind.SEAT -> "CIVIC_PLANNING"
        Kind.DAM -> "HYDROELECTRIC_DAM"
        Kind.NUCLEAR_PLANT -> "NUCLEAR_POWER"
        Kind.WATER_PLANT -> if (town.inputs.has("WATER_RECYCLING")) "WATER_RECYCLING" else "WATER_TREATMENT"
        Kind.HOSPITAL -> "TEACHING_HOSPITALS"
        Kind.COOLING_UNIT -> "DATA_CENTERS"
        Kind.PIER -> if (s.title.startsWith("Concrete")) "MARITIME_ENGINEERING" else "BOATBUILDING"
        Kind.RUNWAY, Kind.CONTROL_TOWER, Kind.HANGAR -> "AVIATION"
        Kind.TRAM_STOP -> "ELECTRIC_TRAMS"
        Kind.TREE, Kind.LANDMARK, Kind.SITE, Kind.CREATION, Kind.TERRAIN -> null
    }

    /** Which roles look after this kind of place. */
    private fun keeperBeat(k: Kind): Beat? = when (k) {
        Kind.PARK, Kind.FOUNTAIN, Kind.FLOWERS, Kind.BENCH, Kind.BRIDGE, Kind.TREE -> Beat.CIVIC
        Kind.STATUE, Kind.OBELISK, Kind.ARCH, Kind.ZEN_STONE, Kind.TEMPLE, Kind.STANDING_STONES, Kind.CAMPFIRE -> Beat.CULTURE
        Kind.WORKBENCH, Kind.KILN, Kind.FORGE, Kind.STEAM_WORKS -> Beat.BUILD
        Kind.WORKSHOP, Kind.TEST_FRAME, Kind.TEST_STAND, Kind.SERVER_TOWER, Kind.LAUNCHPAD, Kind.FUSION_PLANT,
        Kind.WINDMILL, Kind.WATERWHEEL, Kind.POWER_POLE, Kind.STREETLIGHT, Kind.MEGASTRUCTURE -> Beat.TECH
        Kind.SCROLL_HALL, Kind.UNIVERSITY, Kind.LAB, Kind.LIBRARY, Kind.CAIRN, Kind.THINKERS_TENT, Kind.OBSERVATORY -> Beat.STUDY
        Kind.MUSEUM -> Beat.CULTURE
        Kind.SEAT -> Beat.CIVIC
        Kind.HARBOR -> Beat.NATURE
        Kind.DAM, Kind.NUCLEAR_PLANT, Kind.WATER_PLANT, Kind.COOLING_UNIT -> Beat.TECH
        Kind.HOSPITAL -> Beat.STUDY
        Kind.PIER, Kind.RUNWAY, Kind.CONTROL_TOWER, Kind.HANGAR, Kind.TRAM_STOP -> Beat.TECH
        else -> null
    }

    private fun names(cs: List<Citizen>, max: Int = 3): String {
        if (cs.isEmpty()) return ""
        val shown = cs.take(max).joinToString(", ") { it.name }
        return if (cs.size > max) "$shown and ${cs.size - max} more" else shown
    }

    private fun styleWord(s: ScaleStyle) = s.name.lowercase().replaceFirstChar { it.uppercase() }

    fun card(
        s: Structure,
        town: Town,
        snap: WorldSnapshot,
        plans: Collection<CitizenPlan>,
        works: Map<Long, LandmarkWork>,
        progress: (Long) -> Float,
    ): ThingCard {
        if (s.kind == Kind.CREATION || s.kind == Kind.TERRAIN) return freeWillCard(s, snap, progress)
        val rows = ArrayList<Pair<String, String>>()
        val tech = techOf(s, town)?.let { TechCatalog.byId[it] }
        val citizens = snap.citizens.associateBy { it.id }
        val taste = styleWord(town.inputs.scale)
        var work: Long? = null
        var subtitle = s.detail

        when {
            s.kind == Kind.LANDMARK || s.kind == Kind.SITE -> {
                val w = s.projectId?.let { works[it] }
                val p = snap.projects.firstOrNull { it.id == s.projectId }
                subtitle = if (s.kind == Kind.LANDMARK) "Monument raised by your decree" else "Your decree, under construction"
                w?.let { rows += "Decree" to "\"${it.decree}\"" }
                p?.completedAtWorldMs?.let { rows += "Completed" to com.deanxworld.domain.engine.TimeScale.formatWorld(it) }
                if (s.kind == Kind.SITE) s.projectId?.let { rows += "Progress" to "${(progress(it) * 100).toInt()}% built" }
                val builders = if (w != null) {
                    // The people the work itself names.
                    snap.citizens.filter { c -> c.name.length > 2 && Regex("\\b${Regex.escape(c.name)}\\b").containsMatchIn(w.content) }
                } else {
                    val ids = snap.assignments.filter { it.projectId == s.projectId }.map { it.citizenId }.toSet()
                    snap.citizens.filter { it.id in ids }.sortedByDescending { it.skillLevel }
                }
                if (builders.isNotEmpty()) rows += (if (w != null) "Named builders" else "Builders") to names(builders, 4)
                rows += "Style" to (p?.styleFlavor ?: "$taste, the people's taste")
                rows += "Shape" to Landmarks.shapeOf(s.title, s.variant).name.lowercase().replaceFirstChar { it.uppercase() }
                work = w?.commandId
            }
            s.kind in HOMES -> {
                val tier = HOMES.indexOf(s.kind)
                rows += "Tier" to "${HOME_NAMES[tier]} · ${tier + 1} of ${HOMES.size}"
                val res = plans.filter { abs(it.homeX - s.x) < 0.5f && abs(it.homeY - (s.y + 1f)) < 0.5f }.mapNotNull { citizens[it.citizenId] }
                rows += "Residents" to (names(res, 4).ifEmpty { "Empty for now" })
                rows += "Style" to "$taste, like most of the town"
                val nextTier = HOMES.getOrNull(tier + 1)
                if (nextTier != null) rows += "Next upgrade" to HOME_NAMES[tier + 1] + (techOf(Structure(nextTier, 0, 0, ""), town)?.let { " with ${TechCatalog.byId[it]?.name}" } ?: "")
            }
            else -> {
                if (s.scaffold && s.projectId != null) {
                    rows += "Progress" to "${(progress(s.projectId) * 100).toInt()}% built"
                    val ids = snap.assignments.filter { it.projectId == s.projectId }.map { it.citizenId }.toSet()
                    val team = snap.citizens.filter { it.id in ids }.sortedByDescending { it.skillLevel }
                    if (team.isNotEmpty()) rows += "Builders" to names(team)
                } else {
                    val beat = keeperBeat(s.kind)
                    val here = s.district?.let { d ->
                        plans.filter { p -> town.districtAt[d]?.let { (tx, ty) -> abs(p.workX - tx * TILE_PX) < 40 && abs(p.workY - ty * TILE_PX) < 40 } == true && p.projectId != null }
                    }.orEmpty()
                    if (here.isNotEmpty()) rows += "Working here" to names(here.mapNotNull { citizens[it.citizenId] }.sortedByDescending { it.skillLevel }) + " (${here.size} in all)"
                    if (beat != null) {
                        val keepers = snap.citizens.filter { Crowd.beatsFor(it.roleId).first() == beat }.sortedByDescending { it.skillLevel }
                        if (keepers.isNotEmpty()) rows += "Kept by" to names(keepers) + " · ${SynthesisCatalog.name(keepers.first().roleId)}s and others"
                    }
                }
                val tierLabel = when (s.kind) {
                    Kind.LIBRARY -> if (s.variant == 1) "Great Library · printed books" else "Library"
                    Kind.STANDING_STONES -> "Sanctuary · tier 1 of 2 (stone temple with Masonry)"
                    Kind.TEMPLE -> "Sanctuary · tier 2 of 2"
                    Kind.THINKERS_TENT, Kind.SCROLL_HALL, Kind.UNIVERSITY, Kind.LAB ->
                        "Research Hub · tier ${listOf(Kind.THINKERS_TENT, Kind.SCROLL_HALL, Kind.UNIVERSITY, Kind.LAB).indexOf(s.kind) + 1} of 4"
                    Kind.TEST_FRAME -> "Test area · tier 1 of 2 (steel stand with Steel Construction)"
                    Kind.TEST_STAND -> "Test area · tier 2 of 2"
                    Kind.BRIDGE -> if (town.woodenBridges) "Wooden · becomes stone with Masonry" else "Stone"
                    else -> null
                }
                tierLabel?.let { rows += "Tier" to it }
                val styleLine = when (s.kind) {
                    Kind.ZEN_STONE -> "Minimalist: your people favour quiet, simple forms"
                    Kind.OBELISK, Kind.ARCH, Kind.STATUE -> "Monumental: your people favour grand gestures"
                    Kind.PARK, Kind.FOUNTAIN, Kind.FLOWERS, Kind.BENCH, Kind.TREE -> "Solarpunk green space, zero pollution"
                    else -> "$taste, the people's taste"
                }
                rows += "Style" to styleLine
            }
        }
        val techLine = when {
            tech != null -> "${tech.name} · Era ${tech.era} (${TechCatalog.eraName(tech.era)})"
            s.kind == Kind.LANDMARK || s.kind == Kind.SITE -> "Your decree"
            else -> null
        }
        if (techLine != null) rows.add(0, "Unlocked by" to techLine)
        val tier = town.inputs.beautyTier
        if (tier > 0 && s.kind in BEAUTY_KINDS) rows += "Island beauty" to "Tier $tier of ${TownInputs.MAX_BEAUTY}, from your Beautify decrees"
        if (tier > 0 && s.kind == Kind.LANDMARK) rows += "Dedicated" to "By the Storytellers, with gardens on either side" 
        // Phase 5.2: remodels.
        if (s.remodelKey != null) {
            s.motif?.let { rows += "Remodeled" to "${it.label} · upgrade tier ${s.tier}" }
            val pid = s.remodelProjectId
            if (pid != null && s.remodelMotif != null) {
                rows += "Remodeling" to "Into a ${s.remodelMotif.label} · ${(progress(pid) * 100).toInt()}%"
                val crew = plans.filter { it.projectId == pid }.mapNotNull { citizens[it.citizenId] }.sortedByDescending { it.skillLevel }
                if (crew.isNotEmpty()) rows += "Remodel crew" to crew.take(4).joinToString(", ") { it.name } + if (crew.size > 4) " and ${crew.size - 4} more" else ""
            } else if (s.motif == null) {
                rows += "Remodel" to "Ask the Prophet, e.g. \"make the ${s.title.removePrefix("The ").lowercase()} a palace\""
            }
        }
        civicRows(s, town, snap, rows)
        val archive = s.civicKey == "LIBRARY" || s.kind == Kind.MUSEUM && !s.scaffold
        return ThingCard(s.title.removeSuffix(" (rising)") + if (s.scaffold) " (rising)" else "", subtitle, rows, work, archive)
    }

    /** Phase 6A: government, towns, the library, heritage and bridges. */
    private fun civicRows(s: Structure, town: Town, snap: WorldSnapshot, rows: ArrayList<Pair<String, String>>) {
        val civic = snap.civic
        val y = { ms: Long -> com.deanxworld.domain.engine.TimeScale.formatWorld(ms) }
        if (s.civicKey == "LIBRARY") {
            val access = com.deanxworld.domain.usecase.CivicView.libraryAccess(snap)
            rows += "Knowledge" to access.label
            val lessons = civic.lessons
            if (lessons.isNotEmpty()) rows += "Lessons kept" to "${lessons.sumOf { it.failures }.let { if (it == 1) "1 failed prototype" else "$it failed prototypes" }}, ${lessons.size.let { if (it == 1) "1 root cause" else "$it root causes" }}" +
                if (access == com.deanxworld.domain.model.LibraryAccess.GRAND_LIBRARY) " · now guiding new prototypes" else " · a Grand Library would put them to use"
            civic.work(com.deanxworld.domain.model.CivicKey.GRAND_LIBRARY)?.let { w ->
                rows += "Grand Library" to if (w.status == com.deanxworld.domain.model.CivicStatus.ESTABLISHED) "Opened ${y(w.establishedAtWorldMs ?: 0)}"
                else "Being expanded · ${com.deanxworld.domain.usecase.CivicView.pct(snap, w.projectId)}%"
            }
        }
        s.civicKey?.let { k -> runCatching { com.deanxworld.domain.model.CivicKey.valueOf(k) }.getOrNull() }?.let { key ->
            if (key == com.deanxworld.domain.model.CivicKey.HERITAGE_ZONE && s.kind != Kind.MUSEUM) return@let
            val w = civic.work(key) ?: return@let
            rows += "Civic work" to w.name
            rows += if (w.status == com.deanxworld.domain.model.CivicStatus.ESTABLISHED) "Founded" to y(w.establishedAtWorldMs ?: 0)
            else "Progress" to "${com.deanxworld.domain.usecase.CivicView.pct(snap, w.projectId)}% · proposed by the people ${y(w.proposedAtWorldMs)}"
        }
        if (s.kind == Kind.SEAT) civic.government?.let { g ->
            rows += "Government" to g.form.label
            com.deanxworld.domain.usecase.CivicView.leader(snap)?.let { rows += "Leader" to it }
            g.nextElectionWorldMs?.let { rows += "Next election" to y(it) }
            if (civic.policies.isNotEmpty()) rows += "Policies" to civic.policies.takeLast(3).joinToString(", ") { it.name }
            rows += "Decrees" to "The Prophet relays your decrees here"
        }
        if (s.heritage) rows += "Heritage" to "Protected by the Heritage Zone and the National Museum"
        if (s.kind == Kind.BRIDGE) {
            town.roads.getOrNull(s.road)?.let { r ->
                rows += "Connects" to "The Sanctuary and ${r.to}"
                if (civic.works.any { it.name == r.to }) rows += "Built for" to "${r.to}, a town across the river"
            }
        }
    }

    /** Phase 8A: a citizen-conceived creation or terrain project. */
    fun freeWillCard(s: Structure, snap: WorldSnapshot, progress: (Long) -> Float): ThingCard {
        val y = { ms: Long -> com.deanxworld.domain.engine.TimeScale.formatWorld(ms) }
        val rows = ArrayList<Pair<String, String>>()
        val cs = snap.creations
        s.creationId?.let { id -> cs.creations.firstOrNull { it.id == id } }?.let { c ->
            rows += "Origin" to c.originSource.label
            rows += "Kind" to c.kind.label
            rows += "Designers" to c.designers
            c.lineage?.let { rows += "Lineage" to it }
            c.linkedDiscoveryId?.let { d -> rows += "Discovery" to (com.deanxworld.domain.catalog.FrontierCatalog.node(d)?.name ?: d) }
            (c.inspiration ?: c.inspirationSummary)?.let { rows += "Inspiration" to it }
            if (c.rules.isNotEmpty()) rows += "Rules" to c.rules.joinToString("; ") { it.describe() }
            rows += "Palette" to "${c.blueprint.palette.label} · ${c.blueprint.footprintW}×${c.blueprint.footprintH} tiles · ${c.blueprint.primitives.size} shapes"
            if (c.status == com.deanxworld.domain.model.CreationStatus.BUILDING) {
                rows += "Progress" to "${((c.projectId?.let(progress) ?: 0f) * 100).toInt()}% built" + if (c.attempt > 1) " · attempt ${c.attempt}" else ""
                rows += "Proposed" to y(c.proposedAtWorldMs)
            } else {
                c.completedAtWorldMs?.let { rows += "Completed" to y(it) }
                if (c.attempt > 1) rows += "Built on" to "attempt ${c.attempt}: the people learned from the first try"
            }
            if (c.version > 1) rows += "Renewed" to "version ${c.version} of this lot"
            cs.terrain.firstOrNull { it.creationId == c.id }?.let { rows += "Grounds" to "${it.kind.label}, about ${it.tiles} tiles" }
            return ThingCard(c.title + if (s.scaffold) " (rising)" else "", c.summary.substringAfter(": "), rows, noteRef = "C:${c.id}")
        }
        s.terrainId?.let { id -> cs.terrain.firstOrNull { it.id == id } }?.let { t ->
            rows += "Origin" to t.originSource.label
            rows += "Kind" to "${t.kind.label} (additive: the island beneath is unchanged)"
            rows += "Size" to "about ${t.tiles} tiles"
            rows += "Designers" to t.designers
            t.inspirationSummary?.let { rows += "Inspiration" to it }
            if (t.rules.isNotEmpty()) rows += "Rules" to t.rules.joinToString("; ") { it.describe() }
            if (t.status == com.deanxworld.domain.model.CreationStatus.BUILDING) {
                rows += "Progress" to "${((t.projectId?.let(progress) ?: 0f) * 100).toInt()}% shaped" + if (t.attempt > 1) " · season ${t.attempt}" else ""
            } else t.completedAtWorldMs?.let { rows += "Completed" to y(it) }
            t.creationId?.let { cid -> cs.creations.firstOrNull { it.id == cid } }?.let { rows += "Part of" to it.title }
            rows += "Safety" to "Kept clear of the Sacred Mask and the shipping lanes"
            return ThingCard(t.name, t.kind.label, rows, noteRef = "T:${t.id}")
        }
        return ThingCard(s.title, s.detail, listOf("Origin" to "Citizen-Conceived"))
    }

    private val BEAUTY_KINDS = setOf(
        Kind.PARK, Kind.FOUNTAIN, Kind.FLOWERS, Kind.BENCH, Kind.TREE, Kind.BRIDGE, Kind.STREETLIGHT, Kind.TEMPLE, Kind.STANDING_STONES,
    )

    private fun abs(f: Float) = if (f < 0) -f else f
}
