package com.deanxworld.domain.seed

import com.deanxworld.domain.engine.DeterministicRandom

/** Phase 6A: family names. Existing citizens get theirs from their id (the v6 -> v7 migration uses the same formula). */
object Families {
    val SURNAMES = listOf(
        "Arandel", "Belmara", "Caldren", "Dunmore", "Elvaro", "Fenwyck", "Galavan", "Halloran",
        "Ilsandre", "Javerin", "Kestrel", "Lorrimer", "Marovan", "Nolasco", "Orlanda", "Pellwyn",
        "Quillon", "Rosaldo", "Saverin", "Talmadge", "Ulvaren", "Valcourt", "Wyndell", "Yarrowby",
        "Zandoval", "Ashcombe", "Brightwater", "Corvalis", "Delacroix", "Evensong", "Fairhallow", "Greythorn",
        "Hartwell", "Ironwood", "Juniper", "Kingsley", "Larkspur", "Merriweather", "Northcote", "Oakhaven",
        "Penhallow", "Ravensworth", "Silverlake", "Thornbury", "Underhill", "Vantablue", "Whitlock", "Amberly",
    )

    /** Deterministic from the id; mirrored in SQL by the migration. */
    fun forExisting(id: Long): String = SURNAMES[(((id * 31 + 7) % SURNAMES.size) + SURNAMES.size).toInt() % SURNAMES.size]

    fun draw(rng: DeterministicRandom): String = SURNAMES[rng.nextInt(SURNAMES.size)]

    /** Existing citizens' staggered age in years, 18..55, from the id; mirrored in SQL. */
    fun staggeredAge(id: Long): Int = 18 + (((id * 7919 + 13) % 38).toInt() + 38) % 38
}
