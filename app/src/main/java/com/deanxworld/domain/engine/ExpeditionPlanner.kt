package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.Expedition
import com.deanxworld.domain.model.ExpeditionKind
import com.deanxworld.domain.model.ExpeditionPayoff
import com.deanxworld.domain.model.ExpeditionStatus
import com.deanxworld.domain.model.Motif
import com.deanxworld.domain.model.SimEventType

/**
 * Phase 7 (DESIGN.md §12.F): peaceful expeditions beyond the map's edge. With a working harbor and
 * navigation (or an airport), the government sends one voyage at a time, at most every two years.
 * It comes home with one bounded payoff: a flora palette for the parks, a remodel motif the people
 * have never seen, or rare minerals that speed research for two years (inside the 3x cap).
 *
 * Choices use a hash of the world's seed and the day, never the engine's random stream, so worlds
 * that never sail keep exactly the research they had.
 */
internal class ExpeditionPlanner {

    fun review(s: SimState) {
        homecomings(s)
        dispatch(s)
    }

    private fun homecomings(s: SimState) {
        for ((i, e) in s.expeditions.withIndex()) {
            if (e.status != ExpeditionStatus.UNDERWAY || e.returnsAtWorldMs > s.worldTimeMs) continue
            val back = payoff(s, e)
            s.expeditions[i] = back
            s.log(SimEventType.EXPEDITION_RETURNED, e.id.toString(), "${e.name} returns from ${e.destination}: ${back.finding}")
        }
    }

    private fun payoff(s: SimState, e: Expedition): Expedition {
        val motifs = Motif.entries.filter { it.fromExpedition && it.name !in s.unlockedMotifs }
        val flora = (0 until FLORA_PALETTES.size).filter { it !in s.floraPalettes }
        val options = buildList {
            if (flora.isNotEmpty()) add(ExpeditionPayoff.FLORA)
            if (motifs.isNotEmpty()) add(ExpeditionPayoff.MOTIF)
            add(ExpeditionPayoff.MINERALS)
        }
        val pick = options[roll(s, e.id.toInt(), 7) % options.size]
        return when (pick) {
            ExpeditionPayoff.FLORA -> {
                val f = flora[roll(s, e.id.toInt(), 8) % flora.size]
                s.floraPalettes += f
                e.copy(status = ExpeditionStatus.RETURNED, payoff = pick, payoffKey = f.toString(),
                    finding = "seeds of ${FLORA_PALETTES[f]}; the Civic Planners plant them in every park")
            }
            ExpeditionPayoff.MOTIF -> {
                val m = motifs[roll(s, e.id.toInt(), 9) % motifs.size]
                s.unlockedMotifs += m.name
                e.copy(status = ExpeditionStatus.RETURNED, payoff = pick, payoffKey = m.name,
                    finding = "sketches of ${MOTIF_STORY.getValue(m)}; Architects can now remodel in the ${m.label} style")
            }
            ExpeditionPayoff.MINERALS -> {
                s.mineralBoostUntilWorldMs = maxOf(s.mineralBoostUntilWorldMs, s.worldTimeMs) + BOOST_DAYS * TimeScale.DAY_MS
                e.copy(status = ExpeditionStatus.RETURNED, payoff = pick, payoffKey = BOOST_DAYS.toString(),
                    finding = "holds of rare minerals; the workshops research faster for two years")
            }
        }
    }

    private fun dispatch(s: SimState) {
        val gov = s.government ?: return
        if (s.expeditions.any { it.status == ExpeditionStatus.UNDERWAY }) return
        if (s.lastExpeditionWorldMs > 0 && s.worldTimeMs - s.lastExpeditionWorldMs < COOLDOWN_DAYS * TimeScale.DAY_MS) return
        val sea = (s.established(CivicKey.WOODEN_DOCK) || s.established(CivicKey.SEAPORT)) && s.unlocked("NAVIGATION")
        val air = s.established(CivicKey.AIRPORT) && s.unlocked("AVIATION")
        if (!sea && !air) return
        val day = TimeScale.worldDay(s.worldTimeMs).toInt()
        // Not the moment the harbor opens: on about one review in three.
        if (roll(s, day, 1) % 3 != 0) return
        val kind = if (sea && air) (if (roll(s, day, 2) % 2 == 0) ExpeditionKind.SEA else ExpeditionKind.AIR) else if (air) ExpeditionKind.AIR else ExpeditionKind.SEA
        val leader = s.citizens.filter { it.roleId in LEADER_ROLES && it.id != gov.leaderId }
            .maxWithOrNull(compareBy<MCitizen> { it.level }.thenByDescending { it.id })
        val leaderName = leader?.let { "${it.base.name} ${it.base.surname}".trim() } ?: "a crew of volunteers"
        val names = if (kind == ExpeditionKind.SEA) SHIPS else PLANES
        val places = if (kind == ExpeditionKind.SEA) SEA_PLACES else AIR_PLACES
        val (minDays, spanDays) = if (kind == ExpeditionKind.SEA) 150 to 150 else 40 to 60
        val days = minDays + roll(s, day, 3) % spanDays
        val id = s.nextExpeditionId++
        val e = Expedition(
            id = id, kind = kind,
            name = if (kind == ExpeditionKind.SEA) "The ${names[roll(s, day, 4) % names.size]} Expedition" else "The ${names[roll(s, day, 4) % names.size]} Flight",
            leader = leaderName, departedAtWorldMs = s.worldTimeMs, returnsAtWorldMs = s.worldTimeMs + days * TimeScale.DAY_MS,
            destination = places[roll(s, day, 5) % places.size],
        )
        s.expeditions += e
        s.lastExpeditionWorldMs = s.worldTimeMs
        val by = "the ${gov.form.leaderTitle} ${gov.leaderName}"
        s.log(SimEventType.EXPEDITION_DEPARTED, id.toString(),
            "${e.name} ${if (kind == ExpeditionKind.SEA) "sails" else "takes off"} for ${e.destination}, sent by $by and led by $leaderName ($days days)")
    }

    /** 0..9_999, from the seed, the day (or expedition) and a salt: no shared random state. */
    private fun roll(s: SimState, a: Int, salt: Int): Int {
        var z = s.seed xor (a.toLong() * -0x61c8864680b583ebL) xor (salt.toLong() * 0x2545F4914F6CDD1DL)
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return ((z ushr 33) % 10_000).toInt()
    }

    companion object {
        const val COOLDOWN_DAYS = 730L
        /** A multiple of the 30-day review, so the boost ends on a review day (split advances stay identical). */
        const val BOOST_DAYS = 720L
        val LEADER_ROLES = setOf(
            SynthesisCatalog.NATURAL_PHILOSOPHER, com.deanxworld.domain.catalog.RoleCatalog.OBSERVER,
            SynthesisCatalog.AEROSPACE_ENGINEER, SynthesisCatalog.ENGINEER,
        )
        /** Park flower and leaf palettes the island can learn, by index (the island draws them). */
        val FLORA_PALETTES = listOf(
            "violet reef orchids", "golden sun-lilies", "crimson fire-ferns", "blue mist hydrangeas", "silver moon-palms",
        )
        val MOTIF_STORY = mapOf(
            Motif.CORAL_STONE to "towns built of pale coral stone",
            Motif.SKY_TERRACE to "terraced towers hung with gardens",
            Motif.TIDE_DOME to "domed halls that open to the tide",
        )
        val SHIPS = listOf("Wayfinder", "Morning Star", "Tidecaller", "Pearl Gull", "Far Horizon", "Driftwood Crown")
        val PLANES = listOf("Skylark", "Silver Kite", "Cloud Runner", "Albatross", "Dawn Swift")
        val SEA_PLACES = listOf("the Coral Reaches", "the Mist Isles", "the Glass Atolls", "the Ember Coast", "the Far Shelf", "the Lantern Archipelago")
        val AIR_PLACES = listOf("beyond the Cloud Wall", "the High Plateaus", "the Salt Flats", "the Northern Floes", "the Thunder Peaks")
    }
}
