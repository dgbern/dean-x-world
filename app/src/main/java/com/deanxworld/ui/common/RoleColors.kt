package com.deanxworld.ui.common

import androidx.compose.ui.graphics.Color
import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog

/** One color per discipline, used by the map, the Civic tab and the legend. */
object RoleColors {
    private val seed = mapOf(
        RoleCatalog.THINKER to Color(0xFF5B8DEF),
        RoleCatalog.MAKER to Color(0xFFF08A3C),
        RoleCatalog.BUILDER to Color(0xFFB07A4E),
        RoleCatalog.OBSERVER to Color(0xFF3FB6A8),
        RoleCatalog.STORYTELLER to Color(0xFFC86DD7),
        RoleCatalog.ORGANIZER to Color(0xFF8BBF4A),
    )
    private val specialists = listOf(
        0xFFE5484D, 0xFFFFC53D, 0xFF0090FF, 0xFF30A46C, 0xFFD6409F, 0xFF12A594, 0xFFF76B15,
        0xFF6E56CF, 0xFF8E4EC6, 0xFF3E63DD, 0xFFAD7F58, 0xFFE54666, 0xFF00A2C7, 0xFF978365,
    ).map { Color(it) }
    private val bySpecialist = SynthesisCatalog.recipes.mapIndexed { i, r -> r.id to specialists[i % specialists.size] }.toMap()

    fun of(roleId: String): Color = seed[roleId] ?: bySpecialist[roleId] ?: Color.Gray

    val seedLegend: List<Pair<String, Color>> = RoleCatalog.seedRoles.map { it.name to of(it.id) }
}
