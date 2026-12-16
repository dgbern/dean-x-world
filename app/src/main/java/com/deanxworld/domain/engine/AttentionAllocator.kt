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
        val projects = s.activeResearch()
        if (projects.none { it.base.maxAssignees > it.assignees.size }) {
            // Fast path, same result: every project is full, so nobody is assigned or drafted and
            // the Archive is simply everyone with spare bandwidth.
            var free = 0
            var same = true
            for (c in s.citizens) {
                c.onArchive = c.freeBandwidth() > 0
                if (c.onArchive) { free++; if (same && !archive.assignees.containsKey(c.id)) same = false }
            }
            if (same && free == archive.assignees.size) return
            val it = archive.assignees.keys.iterator()
            while (it.hasNext()) if (s.citizenOrNull(it.next())?.onArchive != true) it.remove()
            for (c in s.citizens) if (c.onArchive && !archive.assignees.containsKey(c.id)) archive.assignees[c.id] = s.worldTimeMs
            return
        }
        s.citizens.forEach { it.onArchive = false }

        val free = s.citizens.filter { it.freeBandwidth() > 0 }
        // Citizens are kept in id order, so a stable sort by level gives (level desc, id asc) cheaply.
        var byId = true
        for (i in 1 until free.size) if (free[i - 1].id > free[i].id) { byId = false; break }
        val pool = (if (byId) free.sortedByDescending { it.level } else free.sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id }))
            .toMutableList()

        val ordered = projects.sortedWith(compareByDescending<MProject> { it.priority }.thenBy { it.id })
        // Phase 6B: the matching pass looks only at the citizens of the matching roles (same pool
        // order, same result), instead of scanning the whole pool for every project.
        val byRole = HashMap<String, MutableList<MCitizen>>()
        pool.forEachIndexed { i, c -> c.poolIdx = i; c.allocGone = false; byRole.getOrPut(c.roleId) { ArrayList() }.add(c) }
        var goneCount = 0
        for (p in ordered) {
            var slots = p.base.maxAssignees - p.assignees.size
            if (slots <= 0 || pool.size == goneCount) continue
            val chosen = ArrayList<MCitizen>(slots)
            // Matching discipline (or the tech's specialist) first, then helpers, both in pool order.
            val a = p.base.requiredRoleId?.let { byRole[it] }.orEmpty()
            val b = p.specialist?.takeIf { it != p.base.requiredRoleId }?.let { byRole[it] }.orEmpty()
            val matching = if (b.isEmpty()) a else if (a.isEmpty()) b else (a + b).sortedBy { it.poolIdx }
            for (c in matching) {
                if (slots == 0) break
                if (c.allocGone || p.assignees.containsKey(c.id)) continue
                chosen.add(c); slots--
            }
            if (slots > 0) for (c in pool) {
                if (slots == 0) break
                if (c.allocGone || isSpecialistFor(c, p) || p.assignees.containsKey(c.id)) continue
                chosen.add(c); slots--
            }
            for (c in chosen) {
                p.assignees[c.id] = s.worldTimeMs
                c.research.add(p.id)
                if (c.freeBandwidth() <= 0 && !c.allocGone) { c.allocGone = true; goneCount++ }
            }
        }

        if (goneCount > 0) pool.removeAll { it.allocGone }
        draftForDecrees(s, ordered)

        // Whoever still has spare bandwidth studies in the Archive; those already there keep their start time.
        val keep = LongArray(pool.size) { pool[it].id }.also { it.sort() }
        val it = archive.assignees.keys.iterator()
        while (it.hasNext()) if (keep.binarySearch(it.next()) < 0) it.remove()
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
