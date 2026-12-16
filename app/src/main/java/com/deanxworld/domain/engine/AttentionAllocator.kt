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
        s.citizens.forEach { it.onArchive = false }

        val free = s.citizens.filter { it.freeBandwidth() > 0 }
        // Citizens are kept in id order, so a stable sort by level gives (level desc, id asc) cheaply.
        var byId = true
        for (i in 1 until free.size) if (free[i - 1].id > free[i].id) { byId = false; break }
        val pool = (if (byId) free.sortedByDescending { it.level } else free.sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id }))
            .toMutableList()

        val projects = s.activeResearch()
            .sortedWith(compareByDescending<MProject> { it.priority }.thenBy { it.id })
        // Phase 6B: the matching pass looks only at the citizens of the matching roles (same pool
        // order, same result), instead of scanning the whole pool for every project.
        val order = HashMap<Long, Int>(pool.size * 2)
        pool.forEachIndexed { i, c -> order[c.id] = i }
        val byRole = HashMap<String, MutableList<MCitizen>>()
        for (c in pool) byRole.getOrPut(c.roleId) { ArrayList() }.add(c)
        val gone = HashSet<Long>()
        for (p in projects) {
            var slots = p.base.maxAssignees - p.assignees.size
            if (slots <= 0 || pool.size == gone.size) continue
            val chosen = ArrayList<MCitizen>(slots)
            // Matching discipline (or the tech's specialist) first, then helpers, both in pool order.
            val a = p.base.requiredRoleId?.let { byRole[it] }.orEmpty()
            val b = p.specialist?.takeIf { it != p.base.requiredRoleId }?.let { byRole[it] }.orEmpty()
            val matching = if (b.isEmpty()) a else if (a.isEmpty()) b else (a + b).sortedBy { order.getValue(it.id) }
            for (c in matching) {
                if (slots == 0) break
                if (c.id in gone || p.assignees.containsKey(c.id)) continue
                chosen.add(c); slots--
            }
            if (slots > 0) for (c in pool) {
                if (slots == 0) break
                if (c.id in gone || isSpecialistFor(c, p) || p.assignees.containsKey(c.id)) continue
                chosen.add(c); slots--
            }
            for (c in chosen) {
                p.assignees[c.id] = s.worldTimeMs
                c.research.add(p.id)
                if (c.freeBandwidth() <= 0) gone += c.id
            }
        }

        if (gone.isNotEmpty()) pool.removeAll { it.id in gone }
        draftForDecrees(s, projects)

        // Whoever still has spare bandwidth studies in the Archive; those already there keep their start time.
        val keep = HashSet<Long>(pool.size * 2)
        for (c in pool) keep += c.id
        archive.assignees.keys.retainAll(keep)
        for (c in pool) {
            if (!archive.assignees.containsKey(c.id)) archive.assignees[c.id] = s.worldTimeMs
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
