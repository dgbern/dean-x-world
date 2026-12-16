package com.deanxworld.domain.creation

/**
 * Phase 8A (DESIGN.md §13.A): the declarative Visual Blueprint DSL. A citizen-conceived structure
 * is described, not hand-drawn: a footprint of 1x1 to 3x3 tiles, a curated palette, and at most
 * [BlueprintSanitizer.MAX_PRIMITIVES] primitives in a small pixel canvas whose origin is the
 * bottom-left of the footprint (y grows upward). The island rasterizes it once, when the map's
 * visual revision changes; only [PrimitiveType.ANIMATED_ACCENT] is drawn live.
 *
 * JSON form: {"w":2,"h":2,"palette":"CORAL","primitives":[{"t":"RECT","x":0,"y":0,"w":12,"h":8,"c":0}, ...]}
 */
enum class PrimitiveType { RECT, ARCH, DOME, SPIRE, CANOPY, WATER_CHANNEL, GREENERY, LIGHT_GRID, ANIMATED_ACCENT }

enum class AccentKind { RING, LANTERN, WIND_VANE, RIPPLE }

/** Curated palettes: six ARGB colours each (body, shade, roof, trim, glass/light, accent). */
enum class BlueprintPalette(val label: String, val colors: IntArray) {
    CORAL("Coral stone", intArrayOf(0xFFF2D3C2.toInt(), 0xFFC99A86.toInt(), 0xFFE27D60.toInt(), 0xFFFFF4E6.toInt(), 0xFF8FD3E8.toInt(), 0xFF41B3A3.toInt())),
    JADE("Jade garden", intArrayOf(0xFFD8E8D0.toInt(), 0xFF9DBF94.toInt(), 0xFF3E8E5E.toInt(), 0xFFF4F1E8.toInt(), 0xFFFFE28A.toInt(), 0xFF2E7537.toInt())),
    DAWN("Dawn glass", intArrayOf(0xFFEDE6F6.toInt(), 0xFFB8A9D9.toInt(), 0xFF7A5FB0.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFC97A.toInt(), 0xFFE86A8A.toInt())),
    SLATE("Slate and copper", intArrayOf(0xFFB3BCC6.toInt(), 0xFF5E6773.toInt(), 0xFF3B3F46.toInt(), 0xFFD9A066.toInt(), 0xFF6BC0F0.toInt(), 0xFFB5674A.toInt())),
    MARBLE("White marble", intArrayOf(0xFFF4F1E8.toInt(), 0xFFD2CEC2.toInt(), 0xFF8F8B82.toInt(), 0xFFE6B341.toInt(), 0xFF9FD8F5.toInt(), 0xFF6283B6.toInt())),
    TERRACOTTA("Terracotta", intArrayOf(0xFFE8C9A0.toInt(), 0xFFC09A68.toInt(), 0xFFC8613F.toInt(), 0xFFF4F1E8.toInt(), 0xFFFFE066.toInt(), 0xFF4DAA52.toInt())),
    SOLAR("Solarpunk", intArrayOf(0xFFF4F1E8.toInt(), 0xFFB9D7A8.toInt(), 0xFF2F4F86.toInt(), 0xFFE6B341.toInt(), 0xFF4DF2FF.toInt(), 0xFF4DAA52.toInt())),
    MOONLIT("Moonlit blue", intArrayOf(0xFFCBD8EE.toInt(), 0xFF8FA3C8.toInt(), 0xFF3E5683.toInt(), 0xFFE0E6F2.toInt(), 0xFFFFE28A.toInt(), 0xFF9B7BD0.toInt()));

    companion object {
        fun of(name: String?): BlueprintPalette? = entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) }
    }
}

data class Primitive(
    val type: PrimitiveType,
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    /** Palette colour index, 0..5. */
    val c: Int = 0,
    val accent: AccentKind? = null,
)

data class VisualBlueprint(
    val footprintW: Int,
    val footprintH: Int,
    val palette: BlueprintPalette,
    val primitives: List<Primitive>,
    /** True when the sanitizer had to replace the whole spec with the deterministic fallback. */
    val fallback: Boolean = false,
) {
    val canvasW get() = BlueprintSanitizer.canvasW(footprintW)
    val canvasH get() = BlueprintSanitizer.canvasH(footprintH)
    val accents get() = primitives.filter { it.type == PrimitiveType.ANIMATED_ACCENT }
    val greenery get() = primitives.count { it.type == PrimitiveType.GREENERY || it.type == PrimitiveType.CANOPY && it.c == 5 }

    fun toJson(): String = MiniJson.write(
        mapOf(
            "w" to footprintW, "h" to footprintH, "palette" to palette.name, "fallback" to fallback,
            "primitives" to primitives.map { p ->
                buildMap {
                    put("t", p.type.name); put("x", p.x); put("y", p.y); put("w", p.w); put("h", p.h); put("c", p.c)
                    p.accent?.let { put("k", it.name) }
                }
            },
        ),
    )
}

/**
 * Makes any blueprint safe to store and draw: clamps the footprint to 1..3 tiles, keeps at most
 * [MAX_PRIMITIVES] known primitives inside the canvas, grounds every piece (it must stand on the
 * ground or on an earlier piece; floating ones drop onto what is under them), keeps at most
 * [MAX_ACCENTS] animated accents, and replaces anything unusable with a deterministic fallback
 * built from the [key]. It never throws.
 */
object BlueprintSanitizer {
    const val MAX_PRIMITIVES = 24
    const val MAX_ACCENTS = 2
    const val MIN_FOOT = 1
    const val MAX_FOOT = 3

    /** Canvas size in island pixels for a footprint (4 px per tile plus eaves; tall enough for a spire). */
    fun canvasW(fw: Int) = fw.coerceIn(MIN_FOOT, MAX_FOOT) * 4 + 4
    fun canvasH(fh: Int) = 8 + fh.coerceIn(MIN_FOOT, MAX_FOOT) * 10

    fun sanitize(json: String?, key: Long, defaultPalette: BlueprintPalette = BlueprintPalette.MARBLE): VisualBlueprint {
        val root = MiniJson.parseOrNull(json) as? Map<*, *> ?: return fallback(key, 2, 2, defaultPalette)
        return sanitize(root, key, defaultPalette)
    }

    fun sanitize(root: Map<*, *>, key: Long, defaultPalette: BlueprintPalette = BlueprintPalette.MARBLE): VisualBlueprint {
        val fw = (root.int("w") ?: root.int("footprintW") ?: 2).coerceIn(MIN_FOOT, MAX_FOOT)
        val fh = (root.int("h") ?: root.int("footprintH") ?: 2).coerceIn(MIN_FOOT, MAX_FOOT)
        val palette = BlueprintPalette.of(root.str("palette")) ?: defaultPalette
        val raw = root.list("primitives") ?: return fallback(key, fw, fh, palette)
        val parsed = raw.asSequence().take(MAX_PRIMITIVES * 2).mapNotNull { (it as? Map<*, *>)?.let(::primitive) }.toList()
        val clean = clean(parsed, fw, fh)
        if (clean.none { it.type != PrimitiveType.ANIMATED_ACCENT && it.y == 0 }) return fallback(key, fw, fh, palette)
        return VisualBlueprint(fw, fh, palette, clean, fallback = root["fallback"] == true)
    }

    /** Re-sanitizes an already-built blueprint (used for locally composed ones). */
    fun sanitize(bp: VisualBlueprint, key: Long): VisualBlueprint {
        val fw = bp.footprintW.coerceIn(MIN_FOOT, MAX_FOOT)
        val fh = bp.footprintH.coerceIn(MIN_FOOT, MAX_FOOT)
        val clean = clean(bp.primitives, fw, fh)
        if (clean.none { it.type != PrimitiveType.ANIMATED_ACCENT && it.y == 0 }) return fallback(key, fw, fh, bp.palette)
        return bp.copy(footprintW = fw, footprintH = fh, primitives = clean)
    }

    private fun primitive(m: Map<*, *>): Primitive? {
        val type = PrimitiveType.entries.firstOrNull { it.name.equals(m.str("t") ?: m.str("type"), ignoreCase = true) } ?: return null
        val accent = if (type == PrimitiveType.ANIMATED_ACCENT) {
            AccentKind.entries.firstOrNull { it.name.equals(m.str("k") ?: m.str("kind") ?: m.str("accent"), ignoreCase = true) } ?: AccentKind.LANTERN
        } else null
        return Primitive(
            type, m.int("x") ?: 0, m.int("y") ?: 0, m.int("w") ?: 1, m.int("h") ?: 1, (m.int("c") ?: m.int("color") ?: 0), accent,
        )
    }

    private fun clean(input: List<Primitive>, fw: Int, fh: Int): List<Primitive> {
        val cw = canvasW(fw)
        val ch = canvasH(fh)
        val out = ArrayList<Primitive>(MAX_PRIMITIVES)
        var accents = 0
        for (p0 in input) {
            if (out.size >= MAX_PRIMITIVES) break
            var w = p0.w.coerceIn(1, cw)
            var h = p0.h.coerceIn(1, ch)
            var x = p0.x.coerceIn(0, cw - 1)
            if (x + w > cw) w = cw - x
            var y = p0.y.coerceIn(0, ch - 1)
            val c = p0.c.coerceIn(0, 5)
            when (p0.type) {
                PrimitiveType.ANIMATED_ACCENT -> {
                    if (accents >= MAX_ACCENTS) continue
                    // An accent hangs on what it is attached to: it must sit on or over a solid piece.
                    if (y > 0 && out.none { it.type != PrimitiveType.ANIMATED_ACCENT && overlaps(it, x, 1) && y <= it.y + it.h + 1 }) {
                        y = support(out, x, 1, y)
                    }
                    accents++
                    out += Primitive(PrimitiveType.ANIMATED_ACCENT, x, y, 1, 1, c, p0.accent ?: AccentKind.LANTERN)
                    continue
                }
                PrimitiveType.WATER_CHANNEL -> { y = 0; h = h.coerceAtMost(2) }
                PrimitiveType.DOME -> { w = w.coerceAtLeast(3); if (x + w > cw) x = (cw - w).coerceAtLeast(0); h = (w + 1) / 2 }
                PrimitiveType.SPIRE -> w = w.coerceAtMost(3)
                PrimitiveType.CANOPY -> h = h.coerceAtMost(3)
                else -> {}
            }
            if (x + w > cw) w = cw - x
            if (w <= 0) continue
            // Grounded foundations: anything not on the ground rests on the highest piece below it.
            if (y > 0) y = support(out, x, w, y)
            if (y + h > ch) h = ch - y
            if (h <= 0) continue
            out += Primitive(p0.type, x, y, w, h, c, null)
        }
        return out
    }

    private fun overlaps(p: Primitive, x: Int, w: Int) = x < p.x + p.w && p.x < x + w

    /** The highest top at or below [y] among solid pieces under [x, x+w); 0 is the ground. */
    private fun support(out: List<Primitive>, x: Int, w: Int, y: Int): Int {
        var best = 0
        for (p in out) {
            if (p.type == PrimitiveType.ANIMATED_ACCENT || p.type == PrimitiveType.WATER_CHANNEL) continue
            if (!overlaps(p, x, w)) continue
            val top = p.y + p.h
            if (top <= y && top > best) best = top
        }
        return best
    }

    /** A plain, pleasant building from the key alone: a body, windows, a roof, a garden. */
    fun fallback(key: Long, fw: Int, fh: Int, palette: BlueprintPalette): VisualBlueprint {
        val w = fw.coerceIn(MIN_FOOT, MAX_FOOT)
        val h = fh.coerceIn(MIN_FOOT, MAX_FOOT)
        val cw = canvasW(w)
        val z = mix(key)
        val bodyH = 6 + (z and 3).toInt() + h * 2
        val prims = buildList {
            add(Primitive(PrimitiveType.RECT, 1, 0, cw - 2, bodyH, 0))
            add(Primitive(PrimitiveType.LIGHT_GRID, 2, 2, cw - 4, bodyH - 4, 4))
            add(Primitive(PrimitiveType.RECT, cw / 2 - 1, 0, 2, 3, 1))
            if ((z ushr 3) and 1L == 0L) add(Primitive(PrimitiveType.CANOPY, 0, bodyH, cw, 2, 2))
            else add(Primitive(PrimitiveType.DOME, cw / 2 - 2, bodyH, 5, 3, 2))
            add(Primitive(PrimitiveType.GREENERY, 0, 0, 2, 2, 5))
        }
        return VisualBlueprint(w, h, palette, clean(prims, w, h), fallback = true)
    }

    internal fun mix(v: Long): Long {
        var z = v + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
