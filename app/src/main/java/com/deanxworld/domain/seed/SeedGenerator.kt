package com.deanxworld.domain.seed

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.DeterministicRandom
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.model.WorldState

/** Builds a fresh world: 200 seed citizens spread over the six primordial disciplines. */
object SeedGenerator {
    const val SEED_POPULATION = 200
    const val DEFAULT_POPULATION_CAP = 2000
    const val ARCHIVE_PROJECT_ID = 1L

    private val onsets = listOf("", "b", "d", "f", "k", "l", "m", "n", "r", "s", "t", "v", "z", "th", "sh", "kr", "el")
    private val vowels = listOf("a", "e", "i", "o", "u", "ae", "io", "ia")
    private val codas = listOf("", "", "n", "r", "s", "l", "th", "m")

    data class Genesis(val snapshot: WorldSnapshot, val events: List<SimEvent>)

    fun genesis(seed: Long, nowRealMs: Long, population: Int = SEED_POPULATION): Genesis {
        val nameRng = DeterministicRandom(seed xor 0x5EED_5EEDL)
        val roles = RoleCatalog.seedRoles
        val citizens = (0 until population).map { i ->
            Citizen(
                id = i + 1L,
                name = name(nameRng),
                roleId = roles[i % roles.size].id,
                skillLevel = 1,
                skillXp = 0,
                focusBandwidth = 1,
                bornAtWorldMs = 0,
                isSeed = true,
            )
        }
        val techStates = TechCatalog.nodes.map {
            TechState(it.id, if (it.prerequisites.isEmpty()) TechStatus.AVAILABLE else TechStatus.LOCKED)
        }
        val archive = Project(
            id = ARCHIVE_PROJECT_ID, title = "Knowledge Archive", kind = ProjectKind.ARCHIVE,
            origin = ProjectOrigin.AUTONOMOUS, techId = null, requiredRoleId = null,
            status = ProjectStatus.ACTIVE, priority = Int.MIN_VALUE, workRequired = Long.MAX_VALUE,
            workDone = 0, maxAssignees = Int.MAX_VALUE, createdAtWorldMs = 0,
        )
        val world = WorldState(
            worldTimeMs = 0, lastRealTimeMs = nowRealMs, timeScale = TimeScale.DEFAULT_SCALE,
            rngSeed = seed, rngState = seed, currentEra = 0, populationCap = DEFAULT_POPULATION_CAP,
        )
        val snapshot = WorldSnapshot(world, roles, citizens, techStates, listOf(archive), emptyList())
        val event = SimEvent(
            worldTimeMs = 0, type = SimEventType.WORLD_CREATED, refId = null,
            message = "Genesis: $population seed citizens across ${roles.size} disciplines",
        )
        return Genesis(snapshot, listOf(event))
    }

    private fun name(rng: DeterministicRandom): String {
        val syllables = 2 + rng.nextInt(2)
        val sb = StringBuilder()
        repeat(syllables) {
            sb.append(onsets[rng.nextInt(onsets.size)]).append(vowels[rng.nextInt(vowels.size)])
            if (it == syllables - 1) sb.append(codas[rng.nextInt(codas.size)])
        }
        return sb.toString().replaceFirstChar { it.uppercase() }
    }
}
