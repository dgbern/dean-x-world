package com.deanxworld.ui.world.island

import com.deanxworld.domain.model.Motif

/**
 * Phase 5.2: pixel-art sprites for remodeled buildings, drawn in code from the motif and tier.
 * Each tier is grander (wider, taller, more trim). 'g' pixels are the lit windows and arches that
 * glow at night. Anchor: bottom-centre, like every sprite.
 */
object Motifs {
    private val cache = HashMap<String, Sprite>()

    fun sprite(motif: Motif, tier: Int, variant: Int = 0): Sprite =
        cache.getOrPut("$motif|$tier|${variant and 3}") { draw(motif, tier.coerceIn(1, 4), variant and 3) }

    private class Canvas(val w: Int, val h: Int) {
        val px = IntArray(w * h)
        fun rect(x0: Int, y0: Int, x1: Int, y1: Int, ch: Char) {
            val c = Palette.of(ch)
            for (y in maxOf(0, y0)..minOf(h - 1, y1)) for (x in maxOf(0, x0)..minOf(w - 1, x1)) px[y * w + x] = c
        }
        fun dot(x: Int, y: Int, ch: Char) = rect(x, y, x, y, ch)
        /** A filled half-disc dome of radius r sitting on row [base], centred on [cx]. */
        fun dome(cx: Int, base: Int, r: Int, light: Char, dark: Char) {
            for (dy in 0..r) {
                val half = Math.round(Math.sqrt((r * r - dy * dy).toDouble()).toFloat())
                rect(cx - half, base - dy, cx + half - 1, base - dy, light)
                if (half > 0) dot(cx + half - 1, base - dy, dark)
            }
        }
        /** A triangle roof from row [base] up, [half] wide at the base, rising 1 row per [step] px. */
        fun gable(cx: Int, base: Int, half: Int, light: Char, dark: Char, step: Int = 1) {
            var hw = half
            var y = base
            while (hw > 0) {
                rect(cx - hw, y, cx + hw - 1, y, light)
                dot(cx - hw, y, dark); dot(cx + hw - 1, y, dark)
                hw -= step; y--
            }
        }
        fun pennant(x: Int, top: Int, ch: Char) { rect(x, top, x, top + 4, 'W'); rect(x + 1, top, x + 2, top + 1, ch) }
        fun sprite() = Sprite(w, h, px)
    }

    private fun draw(m: Motif, tier: Int, v: Int): Sprite = when (m) {
        Motif.PALACE -> palace(tier)
        Motif.GRAND_HALL -> hall(tier)
        Motif.SPIRE -> spire(tier)
        Motif.ZEN_PAVILION -> pavilion(tier)
        Motif.CITADEL -> citadel(tier)
        Motif.MODERN_GLASS -> glass(tier, v)
        Motif.CORAL_STONE -> coral(tier)
        Motif.SKY_TERRACE -> terrace(tier)
        Motif.TIDE_DOME -> tideDome(tier)
    }

    /** Marble body with arched, lit windows, gold trim, wings with small domes, a great central dome and pennants. */
    private fun palace(t: Int): Sprite {
        val w = 26 + 4 * t
        val h = 30 + 2 * t
        val c = Canvas(w, h)
        val cx = w / 2
        val gold = 'o'
        // Steps and plinth.
        c.rect(0, h - 2, w - 1, h - 1, 'S')
        c.rect(2, h - 3, w - 3, h - 3, 's')
        // Wings.
        val wingTop = h - 12
        c.rect(1, wingTop, w - 2, h - 4, 'p')
        for (x in 3 until w - 3 step 3) {
            c.rect(x, wingTop + 3, x, h - 5, 's') // columns
            if (x + 1 < w - 3) { c.rect(x + 1, wingTop + 4, x + 1, h - 6, 'g'); c.dot(x + 1, wingTop + 3, 'O') } // arches
        }
        c.rect(1, wingTop, w - 2, wingTop, gold)
        c.rect(1, wingTop + 1, w - 2, wingTop + 1, 'S')
        // Corner towers with small domes.
        for (tx in listOf(1, w - 6)) {
            c.rect(tx, wingTop - 6, tx + 4, wingTop, 'p')
            c.rect(tx + 2, wingTop - 4, tx + 2, wingTop - 2, 'g')
            c.rect(tx, wingTop - 6, tx + 4, wingTop - 6, gold)
            c.dome(tx + 3, wingTop - 7, 2, if (t >= 2) 'o' else 'b', if (t >= 2) 'O' else 'B')
            c.pennant(tx + 2, wingTop - 14, 'r')
        }
        // Central block, taller.
        val bodyTop = wingTop - 6
        val bw = 7 + t
        c.rect(cx - bw, bodyTop, cx + bw - 1, h - 4, 'p')
        for (x in cx - bw + 1 until cx + bw - 1 step 2) c.rect(x, bodyTop + 2, x, h - 5, if ((x - cx) % 4 == 0) 's' else 'p')
        c.rect(cx - 2, h - 9, cx + 1, h - 4, 'g') // the great lit arch
        c.rect(cx - 1, h - 10, cx, h - 10, 'g')
        c.rect(cx - 3, h - 10, cx - 3, h - 4, gold); c.rect(cx + 2, h - 10, cx + 2, h - 4, gold)
        c.rect(cx - bw, bodyTop, cx + bw - 1, bodyTop, gold)
        c.rect(cx - bw, bodyTop + 1, cx + bw - 1, bodyTop + 1, 'S')
        // Drum and dome.
        c.rect(cx - 5, bodyTop - 2, cx + 4, bodyTop - 1, 'p')
        for (x in cx - 4 until cx + 4 step 2) c.dot(x, bodyTop - 2, 'g')
        c.dome(cx, bodyTop - 3, 5 + t / 2, if (t >= 3) 'o' else 'b', if (t >= 3) 'O' else 'B')
        if (t < 3) c.rect(cx - 5, bodyTop - 3, cx + 4, bodyTop - 3, gold)
        val domeTop = bodyTop - 3 - (5 + t / 2)
        c.rect(cx - 1, domeTop - 2, cx, domeTop, gold)
        c.pennant(cx, maxOf(0, domeTop - 7), 'r')
        return c.sprite()
    }

    /** A long colonnaded hall: lit gaps between marble columns, a frieze and a pediment. */
    private fun hall(t: Int): Sprite {
        val w = 28 + 4 * t
        val h = 22 + 2 * t
        val c = Canvas(w, h)
        val cx = w / 2
        c.rect(0, h - 2, w - 1, h - 1, 'S')
        c.rect(1, h - 3, w - 2, h - 3, 's')
        val top = h - 13 - t
        c.rect(2, top, w - 3, h - 4, 'k')
        for (x in 2 until w - 2 step 3) c.rect(x, top, x + 1, h - 4, 'p')
        for (x in 4 until w - 3 step 3) c.rect(x, top + 2, x, h - 5, 'g')
        c.rect(1, top - 2, w - 2, top - 1, if (t >= 2) 'o' else 's')
        c.rect(1, top - 3, w - 2, top - 3, 'S')
        c.gable(cx, top - 4, w / 2 - 1, 'r', 'R', step = 2)
        c.dot(cx, top - 6, 'o'); c.dot(cx - 1, top - 6, 'o')
        if (t >= 2) { c.pennant(2, maxOf(0, top - 9), 'b'); c.pennant(w - 4, maxOf(0, top - 9), 'b') }
        return c.sprite()
    }

    /** A slender stone tower with stacked lit windows and a tall pointed spire. */
    private fun spire(t: Int): Sprite {
        val w = 14 + 2 * t
        val h = 40 + 4 * t
        val c = Canvas(w, h)
        val cx = w / 2
        c.rect(0, h - 2, w - 1, h - 1, 'S')
        val bodyTop = h - 20 - 2 * t
        c.rect(2, bodyTop, w - 3, h - 3, 's')
        c.rect(w - 4, bodyTop, w - 3, h - 3, 'S')
        var y = h - 6
        while (y > bodyTop + 2) { c.rect(cx - 1, y - 2, cx, y, 'g'); y -= 5 }
        c.rect(cx - 1, h - 5, cx, h - 3, 'k')
        c.rect(1, bodyTop, w - 2, bodyTop, if (t >= 2) 'o' else 'S')
        // Corner pinnacles.
        c.rect(1, bodyTop - 3, 2, bodyTop - 1, 's'); c.rect(w - 3, bodyTop - 3, w - 2, bodyTop - 1, 's')
        // The spire.
        var hw = w / 2 - 2
        var yy = bodyTop - 1
        while (hw > 0) {
            c.rect(cx - hw, yy - 2, cx + hw - 1, yy, 'B')
            c.rect(cx - hw, yy - 2, cx - 1, yy, 'b')
            if (hw % 2 == 0) c.dot(cx - 1, yy - 1, 'g')
            hw--; yy -= 3
        }
        c.rect(cx - 1, maxOf(0, yy - 1), cx, yy + 1, 'o')
        return c.sprite()
    }

    /** Tiered green roofs with upturned eaves over dark wood and lit paper screens, on a stone platform. */
    private fun pavilion(t: Int): Sprite {
        val tiers = 2 + t / 2
        val w = 24 + 2 * t
        val h = 12 + tiers * 8
        val c = Canvas(w, h)
        val cx = w / 2
        c.rect(0, h - 2, w - 1, h - 1, 'S')
        c.rect(2, h - 3, w - 3, h - 3, 's')
        var base = h - 4
        var half = w / 2 - 3
        for (i in 0 until tiers) {
            // Walls with paper screens.
            c.rect(cx - half + 2, base - 4, cx + half - 3, base, 'W')
            for (x in cx - half + 3 until cx + half - 3 step 2) c.rect(x, base - 3, x, base - 1, 'g')
            // Roof: wide eave line with upturned ends, then a slope.
            val roofY = base - 5
            c.rect(cx - half - 1, roofY, cx + half, roofY, 'L')
            c.dot(cx - half - 2, roofY - 1, 'L'); c.dot(cx + half + 1, roofY - 1, 'L')
            c.rect(cx - half + 1, roofY - 1, cx + half - 2, roofY - 1, 'l')
            c.rect(cx - half + 3, roofY - 2, cx + half - 4, roofY - 2, 'l')
            if (t >= 2) { c.dot(cx - half - 2, roofY, 'o'); c.dot(cx + half + 1, roofY, 'o') }
            base = roofY - 3
            half -= 3
        }
        c.rect(cx - 1, maxOf(0, base - 1), cx, base + 1, 'o')
        return c.sprite()
    }

    /** Crenellated walls, two corner towers, a central keep, a lit gate and banners. */
    private fun citadel(t: Int): Sprite {
        val w = 30 + 4 * t
        val h = 30 + 2 * t
        val c = Canvas(w, h)
        val cx = w / 2
        c.rect(0, h - 2, w - 1, h - 1, 'S')
        val wallTop = h - 11
        c.rect(1, wallTop, w - 2, h - 3, 's')
        for (x in 1 until w - 1 step 2) c.dot(x, wallTop - 1, 's')
        for (x in 4 until w - 4 step 4) c.dot(x, wallTop + 4, 'g')
        // Gate.
        c.rect(cx - 2, h - 8, cx + 1, h - 3, 'k')
        c.rect(cx - 1, h - 9, cx, h - 9, 'k')
        c.dot(cx - 3, h - 7, 'g'); c.dot(cx + 2, h - 7, 'g')
        // Towers.
        for (tx in listOf(0, w - 6)) {
            c.rect(tx, wallTop - 9, tx + 5, h - 3, 'S')
            c.rect(tx + 1, wallTop - 9, tx + 4, h - 3, 's')
            for (x in tx until tx + 6 step 2) c.dot(x, wallTop - 10, 's')
            c.rect(tx + 2, wallTop - 6, tx + 3, wallTop - 4, 'g')
            c.pennant(tx + 2, maxOf(0, wallTop - 16), 'r')
        }
        // Keep.
        val kw = 5 + t
        val keepTop = wallTop - 10 - t
        c.rect(cx - kw, keepTop, cx + kw - 1, wallTop, 'S')
        c.rect(cx - kw + 1, keepTop, cx + kw - 2, wallTop, 's')
        for (x in cx - kw until cx + kw step 2) c.dot(x, keepTop - 1, 's')
        c.rect(cx - 1, keepTop + 3, cx, keepTop + 5, 'g')
        if (t >= 2) c.rect(cx - kw, keepTop + 1, cx + kw - 1, keepTop + 1, 'o')
        c.pennant(cx, maxOf(0, keepTop - 7), 'b')
        return c.sprite()
    }

    /** Stepped glass towers in steel frames; some panes lit, a cyan crown. */
    private fun glass(t: Int, v: Int): Sprite {
        val w = 24 + 4 * t
        val h = 30 + 6 * t
        val c = Canvas(w, h)
        c.rect(0, h - 2, w - 1, h - 1, 'M')
        fun tower(x0: Int, x1: Int, top: Int, seed: Int) {
            c.rect(x0, top, x1, h - 3, 'V')
            for (y in top + 1 until h - 3 step 3) for (x in x0 + 1 until x1 step 2) {
                c.dot(x, y, if (Hash.unit(seed.toLong(), x, y) < 0.35f) 'g' else 'v')
            }
            c.rect(x0, top, x0, h - 3, 'm'); c.rect(x1, top, x1, h - 3, 'M')
            c.rect(x0, top, x1, top, 'm')
            c.rect(x0 + 1, top - 1, x1 - 1, top - 1, 'c')
        }
        val cx = w / 2
        tower(1, cx - 3, h - 16 - 2 * t, v + 1)
        tower(cx + 2, w - 2, h - 20 - 3 * t, v + 2)
        tower(cx - 5, cx + 4, 2, v + 3)
        c.rect(cx - 1, 0, cx, 1, 'c')
        c.rect(cx - 2, h - 6, cx + 1, h - 3, 'c') // lobby
        return c.sprite()
    }

    // ---- Phase 7: styles brought home by expeditions ----

    /** Pale coral-stone walls with rounded pink crenels, shell-arched lit doors and a sea-blue band. */
    private fun coral(t: Int): Sprite {
        val w = 26 + 4 * t
        val h = 24 + 3 * t
        val c = Canvas(w, h)
        val cx = w / 2
        c.rect(0, h - 2, w - 1, h - 1, 'n')
        val top = h - 14 - t
        c.rect(1, top, w - 2, h - 3, 'p')
        for (x in 1 until w - 1 step 4) { c.rect(x, top - 2, x + 1, top - 1, 'i'); c.dot(x, top - 3, 'i') }
        c.rect(1, top + 2, w - 2, top + 2, 'C')
        for (x in 3 until w - 3 step 5) { c.rect(x, h - 8, x + 1, h - 4, 'g'); c.dot(x, h - 9, 'i'); c.dot(x + 1, h - 9, 'i') }
        // Central rounded tower.
        val tw = 4 + t
        c.rect(cx - tw, top - 6 - t, cx + tw - 1, top, 'n')
        c.rect(cx - 1, top - 4 - t, cx, top - 2, 'g')
        c.dome(cx, top - 7 - t, tw, 'i', 'e')
        if (t >= 2) c.pennant(cx, maxOf(0, top - 13 - 2 * t), 'C')
        return c.sprite()
    }

    /** Stepped terraces, each edged with gardens, lit glass on every level, and a sky deck on top. */
    private fun terrace(t: Int): Sprite {
        val levels = 3 + t
        val w = 26 + 3 * t
        val h = 10 + levels * 6
        val c = Canvas(w, h)
        c.rect(0, h - 2, w - 1, h - 1, 'M')
        var base = h - 3
        var x0 = 1
        var x1 = w - 2
        for (i in 0 until levels) {
            c.rect(x0, base - 4, x1, base, 'm')
            for (x in x0 + 1 until x1 step 2) c.dot(x, base - 2, if ((x + i) % 3 == 0) 'g' else 'v')
            c.rect(x0, base - 5, x1, base - 5, 'l')
            for (x in x0 until x1 step 3) c.dot(x, base - 6, 'L')
            base -= 6
            x0 += 2
            x1 -= if (i % 2 == 0) 3 else 1
        }
        c.rect(x0, base - 1, x1, base, 'c')
        c.rect((x0 + x1) / 2, maxOf(0, base - 4), (x0 + x1) / 2, base - 1, 'm')
        return c.sprite()
    }

    /** A low, wide teal dome on white arches that open to the sea, with a lit oculus. */
    private fun tideDome(t: Int): Sprite {
        val r = 9 + 2 * t
        val w = 2 * r + 6
        val h = r + 12
        val c = Canvas(w, h)
        val cx = w / 2
        c.rect(0, h - 2, w - 1, h - 1, 'X')
        c.rect(2, h - 8, w - 3, h - 3, 'p')
        for (x in 4 until w - 4 step 4) { c.rect(x, h - 6, x + 1, h - 3, 'g'); c.dot(x, h - 7, 'G') }
        c.rect(1, h - 9, w - 2, h - 9, 'C')
        c.dome(cx, h - 10, r, 'C', 'x')
        for (dy in 2 until r step 3) c.dot(cx - 1, h - 10 - dy, 'c')
        c.rect(cx - 1, h - 11 - r, cx, h - 10 - r, 'g')
        if (t >= 3) c.rect(cx - r, h - 10, cx + r - 1, h - 10, 'o')
        return c.sprite()
    }
}
