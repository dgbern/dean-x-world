package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.ExpeditionPlanner
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.engine.Weather
import com.deanxworld.domain.engine.WeatherKind
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.ExpeditionStatus
import com.deanxworld.domain.model.Motif
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.CultureFacts

/**
 * Phase 7: read-only views of transport, weather, festivals, expeditions and bulletins, for the
 * island, the Civic tab, the Chronicle and the Prophet. Pure functions of the snapshot (and, for
 * bulletins, of events already in the Chronicle): nothing here runs inside the simulation.
 */
object CultureView {

    /** What the island's renderer needs to know, in one small value. */
    data class Scene(
        /** 0 none, 1 cart tracks, 2 stone roads, 3 paved highways. */
        val roadTier: Int,
        val tram: Boolean,
        /** 0 none, 1 wooden dock, 2 concrete pier & seaport. */
        val harbor: Int,
        val airport: Boolean,
        val airportBuilding: Boolean,
        val harborBuilding: Boolean,
        val roadsBuilding: Boolean,
        val motorcars: Boolean,
        val boats: Boolean,
        val festival: String?,
        val fireworks: Boolean,
        val flora: Set<Int>,
        val seed: Long,
    )

    fun scene(s: WorldSnapshot): Scene {
        fun est(k: CivicKey) = s.civic.established(k)
        fun building(k: CivicKey) = s.civic.work(k)?.status == CivicStatus.BUILDING
        val unlocked = s.techStates.filter { it.status == TechStatus.UNLOCKED }.mapTo(HashSet()) { it.techId }
        return Scene(
            roadTier = when { est(CivicKey.HIGHWAYS) -> 3; est(CivicKey.STONE_ROADS) -> 2; est(CivicKey.CART_TRACKS) -> 1; else -> 0 },
            tram = est(CivicKey.TRAMWAY),
            harbor = when { est(CivicKey.SEAPORT) -> 2; est(CivicKey.WOODEN_DOCK) -> 1; else -> 0 },
            airport = est(CivicKey.AIRPORT),
            airportBuilding = building(CivicKey.AIRPORT),
            harborBuilding = building(CivicKey.WOODEN_DOCK) || building(CivicKey.SEAPORT),
            roadsBuilding = building(CivicKey.CART_TRACKS) || building(CivicKey.STONE_ROADS) || building(CivicKey.HIGHWAYS) || building(CivicKey.TRAMWAY),
            motorcars = "MOTOR_VEHICLES" in unlocked,
            boats = "BOATBUILDING" in unlocked,
            festival = festival(s),
            fireworks = "CHEMISTRY" in unlocked,
            flora = s.world.floraPalettes,
            seed = s.world.rngSeed,
        )
    }

    fun festival(s: WorldSnapshot): String? = s.world.festivalName.takeIf { it.isNotEmpty() && s.world.festivalUntilWorldMs > s.world.worldTimeMs }

    fun weather(s: WorldSnapshot): WeatherKind = Weather.kind(s.world.rngSeed, TimeScale.worldDay(s.world.worldTimeMs))

    fun transportLines(s: WorldSnapshot): List<String> = TRANSPORT.mapNotNull { k ->
        val w = s.civic.work(k) ?: return@mapNotNull null
        if (w.status == CivicStatus.ESTABLISHED) k.label else "${k.label} (building ${CivicView.pct(s, w.projectId)}%)"
    }

    fun motifs(s: WorldSnapshot): List<Motif> = Motif.available(s.world.unlockedMotifs)

    fun facts(s: WorldSnapshot): CultureFacts? {
        val transport = transportLines(s)
        val known = s.techStates.filter { it.status == TechStatus.UNLOCKED && it.techId in TechCatalog.transportIds }
            .mapNotNull { TechCatalog.byId[it.techId]?.name }
        val exp = s.expeditions
        val fest = festival(s)
        val weatherKnown = s.techStates.any { it.techId == "METEOROLOGY" && it.status == TechStatus.UNLOCKED }
        if (transport.isEmpty() && known.isEmpty() && exp.isEmpty() && fest == null && !weatherKnown && s.world.unlockedMotifs.isEmpty()) return null
        return CultureFacts(
            transport = transport,
            transportTechs = known.take(10),
            weather = weather(s).label + if (weatherKnown) " (forecast by the Meteorologists)" else "",
            festival = fest,
            expeditionUnderway = exp.lastOrNull { it.status == ExpeditionStatus.UNDERWAY }?.let {
                "${it.name} to ${it.destination}, led by ${it.leader}; back in ${((it.returnsAtWorldMs - s.world.worldTimeMs) / TimeScale.DAY_MS).coerceAtLeast(0)} days"
            },
            expeditionsReturned = exp.filter { it.status == ExpeditionStatus.RETURNED }.takeLast(3).map { "${it.name}: ${it.finding}" },
            newMotifs = Motif.entries.filter { it.fromExpedition && it.name in s.world.unlockedMotifs }.map { it.label },
            parkFlora = s.world.floraPalettes.sorted().mapNotNull { ExpeditionPlanner.FLORA_PALETTES.getOrNull(it) },
            mineralBoost = s.world.mineralBoostUntilWorldMs > s.world.worldTimeMs,
        )
    }

    // ---- In-world newspaper and radio (deterministic, local) ----

    /** One issue of the paper (or one radio bulletin): a 30-day period's headlines, from the Chronicle. */
    data class Bulletin(val periodKey: String, val masthead: String, val dateLine: String, val headline: String, val items: List<String>, val radio: Boolean)

    const val PERIOD_DAYS = 30L

    fun pressKnown(s: WorldSnapshot) = s.techStates.any { it.techId == "NEWSPAPERS" && it.status == TechStatus.UNLOCKED }
    fun radioKnown(s: WorldSnapshot) = s.techStates.any { it.techId == "RADIO" && it.status == TechStatus.UNLOCKED }

    /** When printing presses (or radio) first ran, or null if the people have neither. */
    fun pressSince(s: WorldSnapshot): Long? = s.techStates.filter { (it.techId == "NEWSPAPERS" || it.techId == "RADIO") && it.status == TechStatus.UNLOCKED }
        .mapNotNull { it.unlockedAtWorldMs }.minOrNull()

    /**
     * The latest [limit] issues, newest first, built only from [events] (already loaded for the
     * Chronicle). Same events in, same words out: no randomness beyond a hash of the period.
     */
    fun bulletins(s: WorldSnapshot, events: List<SimEvent>, limit: Int = 6): List<Bulletin> {
        val since = pressSince(s) ?: return emptyList()
        val radio = radioKnown(s)
        val periodMs = PERIOD_DAYS * TimeScale.DAY_MS
        val groups = events.filter { it.worldTimeMs >= since && it.type in NEWSWORTHY }
            .groupBy { it.worldTimeMs / periodMs }
        return groups.keys.sortedDescending().take(limit).map { p ->
            val evs = groups.getValue(p).sortedWith(compareByDescending<SimEvent> { rank(it.type) }.thenBy { it.worldTimeMs })
            val start = p * periodMs
            val (year, day) = TimeScale.calendar(start)
            val season = SEASONS[((day - 1) * 4 / TimeScale.DAYS_PER_YEAR).toInt().coerceIn(0, 3)]
            val masthead = if (radio && p % 2L == 1L) "Island Radio Bulletin" else MASTHEADS[(Math.floorMod(s.world.rngSeed + p, MASTHEADS.size.toLong())).toInt()]
            val lead = evs.first()
            Bulletin(
                periodKey = "$p", masthead = masthead, dateLine = "Year $year, $season",
                headline = headline(lead), items = evs.drop(1).take(5).map { it.message.take(160) },
                radio = masthead == "Island Radio Bulletin",
            )
        }
    }

    private fun headline(e: SimEvent): String = when (e.type) {
        SimEventType.FESTIVAL -> e.message.substringBefore(":").replace("The people hold the ", "").uppercase() + " DRAWS CROWDS"
        SimEventType.EXPEDITION_RETURNED -> "EXPEDITION HOME: " + e.message.substringBefore(" returns").uppercase()
        SimEventType.EXPEDITION_DEPARTED -> e.message.substringBefore(" for ").uppercase() + " FOR " + e.message.substringAfter(" for ").substringBefore(",").uppercase()
        SimEventType.TECH_UNLOCKED -> "BREAKTHROUGH: " + e.message.removePrefix("Unlocked ").uppercase()
        SimEventType.GOVERNMENT_FORMED, SimEventType.GOVERNMENT_REFORMED -> "NEW GOVERNMENT: " + e.message.substringAfter(": ").uppercase().take(70)
        SimEventType.LEADER_CHOSEN -> "THE PEOPLE CHOOSE " + e.message.substringBefore(" (").uppercase()
        SimEventType.CIVIC_ESTABLISHED -> e.message.substringBefore(":").uppercase()
        SimEventType.ERA_ADVANCED -> e.message.uppercase()
        else -> e.message.substringBefore(":").take(70).uppercase()
    }

    private fun rank(t: SimEventType) = when (t) {
        SimEventType.GOVERNMENT_FORMED, SimEventType.GOVERNMENT_REFORMED -> 9
        SimEventType.EXPEDITION_RETURNED -> 8
        SimEventType.ERA_ADVANCED -> 7
        SimEventType.FESTIVAL -> 6
        SimEventType.CIVIC_ESTABLISHED -> 5
        SimEventType.LEADER_CHOSEN -> 5
        SimEventType.EXPEDITION_DEPARTED -> 4
        SimEventType.TECH_UNLOCKED, SimEventType.FRONTIER_BREAKTHROUGH -> 3
        else -> 1
    }

    /** The honest, offline full article: the bulletin's own facts, set as a newspaper story. */
    fun offlineArticle(b: Bulletin): String = buildString {
        append("# ").append(b.headline.lowercase().replaceFirstChar { it.uppercase() }).append("\n\n")
        append("*").append(b.masthead).append(" · ").append(b.dateLine).append("*\n\n")
        append(if (b.radio) "Good evening, island. Here is the news this month.\n\n" else "From our correspondents across the island.\n\n")
        if (b.items.isEmpty()) append("A quiet month: the people went about their work.\n")
        for (i in b.items) append("- ").append(i).append("\n")
        append("\n*Written from the Chronicle's own records (offline edition).*\n")
    }

    private val NEWSWORTHY = setOf(
        SimEventType.TECH_UNLOCKED, SimEventType.ERA_ADVANCED, SimEventType.GOVERNMENT_FORMED, SimEventType.GOVERNMENT_REFORMED,
        SimEventType.LEADER_CHOSEN, SimEventType.CIVIC_ESTABLISHED, SimEventType.FESTIVAL, SimEventType.EXPEDITION_DEPARTED,
        SimEventType.EXPEDITION_RETURNED, SimEventType.FRONTIER_BREAKTHROUGH, SimEventType.POLICY_PASSED,
    )
    private val SEASONS = listOf("early year", "spring", "summer", "late year")
    private val MASTHEADS = listOf("The Island Herald", "The Harbor Gazette", "The Daily Lantern", "The Morning Tide")
    val TRANSPORT = listOf(
        CivicKey.CART_TRACKS, CivicKey.STONE_ROADS, CivicKey.HIGHWAYS, CivicKey.TRAMWAY,
        CivicKey.WOODEN_DOCK, CivicKey.SEAPORT, CivicKey.AIRPORT,
    )
}
