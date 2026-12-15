package com.deanxworld.domain.catalog

import com.deanxworld.domain.model.Role

/** The six primordial "generalist" disciplines the 200 seeds start in. */
object RoleCatalog {
    const val THINKER = "THINKER"
    const val MAKER = "MAKER"
    const val BUILDER = "BUILDER"
    const val OBSERVER = "OBSERVER"
    const val STORYTELLER = "STORYTELLER"
    const val ORGANIZER = "ORGANIZER"

    val seedRoles: List<Role> = listOf(
        Role(THINKER, "Thinker", tier = 0),
        Role(MAKER, "Maker", tier = 0),
        Role(BUILDER, "Builder", tier = 0),
        Role(OBSERVER, "Observer", tier = 0),
        Role(STORYTELLER, "Storyteller", tier = 0),
        Role(ORGANIZER, "Organizer", tier = 0),
    )
}
