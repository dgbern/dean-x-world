package com.deanxworld.domain.engine

/**
 * Attention Bandwidth: each citizen spends at most `focusBandwidth` slots on research.
 * Research assignments are sticky until the project completes. Anyone with spare
 * bandwidth goes to the Knowledge Archive (upskilling), so nobody idles.
 * Running it twice in a row without other changes yields the same assignments.
 */
internal class AttentionAllocator {
    fun allocate(s: SimState) {
        val archive = s.archive()
        val previousArchive = HashMap(archive.assignees)
        archive.assignees.clear()
        s.citizens.forEach { it.onArchive = false }

        val pool = s.citizens
            .filter { it.freeBandwidth() > 0 }
            .sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id })
            .toMutableList()

        val projects = s.activeResearch()
            .sortedWith(compareByDescending<MProject> { it.base.priority }.thenBy { it.id })
        for (p in projects) {
            var slots = p.base.maxAssignees - p.assignees.size
            if (slots <= 0 || pool.isEmpty()) continue
            val chosen = ArrayList<MCitizen>(slots)
            // Matching discipline (or the tech's specialist) first, then helpers, both in pool order.
            for (pass in 0..1) {
                for (c in pool) {
                    if (slots == 0) break
                    val matches = isSpecialistFor(c, p)
                    if ((pass == 0) != matches) continue
                    if (p.assignees.containsKey(c.id)) continue
                    chosen.add(c); slots--
                }
            }
            for (c in chosen) {
                p.assignees[c.id] = s.worldTimeMs
                c.research.add(p.id)
                if (c.freeBandwidth() <= 0) pool.remove(c)
            }
        }

        for (c in pool) {
            archive.assignees[c.id] = previousArchive[c.id] ?: s.worldTimeMs
            c.onArchive = true
        }
    }
}
