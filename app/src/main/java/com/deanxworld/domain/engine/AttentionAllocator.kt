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
            .sortedWith(compareByDescending<MProject> { it.priority }.thenBy { it.id })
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

        draftForDecrees(s, projects)

        for (c in pool) {
            archive.assignees[c.id] = previousArchive[c.id] ?: s.worldTimeMs
            c.onArchive = true
        }
    }

    /**
     * Phase 3: a decreed (priority > 0) project with open slots pulls matching specialists
     * off autonomous (priority 0) work. Highest level first, then id, so it stays deterministic.
     */
    private fun draftForDecrees(s: SimState, projects: List<MProject>) {
        val byId = projects.associateBy { it.id }
        for (p in projects) {
            if (p.priority < RndPlanner.DECREE_PRIORITY) break
            var slots = p.base.maxAssignees - p.assignees.size
            if (slots <= 0) continue
            val candidates = s.citizens
                .filter { c ->
                    isSpecialistFor(c, p) && !p.assignees.containsKey(c.id) && c.research.isNotEmpty() &&
                        c.research.all { (byId[it]?.priority ?: RndPlanner.DECREE_PRIORITY) == 0 }
                }
                .sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id })
            for (c in candidates) {
                if (slots == 0) break
                for (old in c.research.toList()) byId[old]?.assignees?.remove(c.id)
                c.research.clear()
                p.assignees[c.id] = s.worldTimeMs
                c.research.add(p.id)
                slots--
            }
        }
    }
}
