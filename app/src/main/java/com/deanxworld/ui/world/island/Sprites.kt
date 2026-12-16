package com.deanxworld.ui.world.island

/** A small ARGB pixel image, drawn with nearest-neighbour scaling. Anchor: bottom-centre. */
class Sprite(val w: Int, val h: Int, val px: IntArray) {
    companion object {
        fun parse(vararg rows: String): Sprite {
            val w = rows.maxOf { it.length }
            val px = IntArray(w * rows.size)
            rows.forEachIndexed { y, r ->
                require(r.length == w) { "row $y is ${r.length} wide, expected $w: '$r'" }
                r.forEachIndexed { x, ch -> px[y * w + x] = Palette.of(ch) }
            }
            return Sprite(w, rows.size, px)
        }
    }
}

object Palette {
    private val colors = mapOf(
        'k' to 0xFF2A2630, 'w' to 0xFF9A6A3A, 'W' to 0xFF6B4524, 't' to 0xFFE0BC62, 'T' to 0xFFB48C3C,
        's' to 0xFFD2CEC2, 'S' to 0xFF8F8B82, 'r' to 0xFFC8613F, 'R' to 0xFF8C3B27, 'b' to 0xFF6283B6,
        'B' to 0xFF3E5683, 'g' to 0xFFFFE28A, 'G' to 0xFF6E8FA8, 'c' to 0xFF4DF2FF, 'C' to 0xFF1C8C9C,
        'm' to 0xFFB3BCC6, 'M' to 0xFF5E6773, 'f' to 0xFFFF9A2E, 'y' to 0xFFFFE066, 'l' to 0xFF4DAA52,
        'L' to 0xFF2E7537, 'p' to 0xFFF4F1E8, 'o' to 0xFFE6B341, 'O' to 0xFFB2852A, 'v' to 0xFF6BC0F0,
        'V' to 0xFF3A7FC0, 'n' to 0xFFE6D8B0, 'e' to 0xFFB5674A, 'E' to 0xFF8A4A33, 'x' to 0xFF2F4F86,
        'X' to 0xFF8FB6EE, 'u' to 0xFF9B7BD0, 'i' to 0xFFE86A8A, 'a' to 0xFF7A7F87, 'd' to 0xFF3B3F46,
    )
    fun of(ch: Char): Int = colors[ch]?.toInt() ?: 0
    fun color(ch: Char): Int = of(ch)
}

/** Every hand-drawn sprite on the island. */
object Sprites {
    val HUT = Sprite.parse(
        "...tt...",
        "..tTTt..",
        ".tTttTt.",
        "tTttttTt",
        ".wwWWww.",
        ".wwkkww.",
        ".WWkkWW.",
    )
    val COTTAGE = Sprite.parse(
        "......W.",
        "..rRrRW.",
        ".rRrRrRr",
        "rRrRrRrR",
        ".wpwwpw.",
        ".wgwwgw.",
        ".wwwkww.",
        ".WWWkWW.",
    )
    val STONE_HOUSE = Sprite.parse(
        "......S.",
        "..bbbbS.",
        ".bBbBbBb",
        "bBbBbBbB",
        "BBBBBBBB",
        ".sSssSs.",
        ".sgsSgs.",
        ".sSskSs.",
        ".SSSkSS.",
    )
    val TOWNHOUSE = Sprite.parse(
        ".RRRRRR.",
        "RrrrrrrR",
        ".eeeeee.",
        ".egeEge.",
        ".eeeeee.",
        ".egeEge.",
        ".eeeeee.",
        ".egeege.",
        ".eeeeee.",
        ".eekkee.",
        ".EEkkEE.",
    )
    val SOLAR_HOUSE = Sprite.parse(
        "..xXxX..",
        ".xXxXxX.",
        "xXxXxXxX",
        "pppppppp",
        ".pGGpGp.",
        ".pGGpGp.",
        ".lpppppl",
        ".lppkppl",
        "LLppkpLL",
    )
    val ECO_TOWER = Sprite.parse(
        "..lLll..",
        ".lLlpLl.",
        "..pGGp..",
        "..pGGp..",
        ".lLppLl.",
        "..pGGp..",
        "..pGGp..",
        ".LlppLl.",
        "..pGGp..",
        "..pGGp..",
        ".lLppLl.",
        "..pGGp..",
        "..pGGp..",
        ".LlpplL.",
        "..pkkp..",
        ".LlkklL.",
    )
    val STANDING_STONES = Sprite.parse(
        ".S..........S.",
        ".sS...SS...sS.",
        ".sS..sSsS..sS.",
        ".sS..sSsS..sS.",
        "SsS..sSsS..sSS",
        "SsS..sSsS..sSS",
        "aSS..SSSS..SSa",
    )
    val TEMPLE = Sprite.parse(
        ".......oo.......",
        "......RrrR......",
        ".....RrrrrR.....",
        "....RrrrrrrR....",
        "...RrrrrrrrrR...",
        "..RRRRRRRRRRRR..",
        "...pspspspsps...",
        "...p.p.gg.p.p...",
        "...p.p.gg.p.p...",
        "...p.p.gg.p.p...",
        "...p.p.kk.p.p...",
        "..ssssskkssssss.",
        ".sSSSSSSSSSSSSSs",
        "SSSSSSSSSSSSSSSS",
    )
    val THINKERS_TENT = Sprite.parse(
        ".....W......",
        "....tWt.....",
        "...tTWTt....",
        "..tTtWtTt...",
        ".tTttWttTt..",
        "tTtttkkttTt.",
        "..t.tkkt.t..",
        "..W..kk..W..",
    )
    val SCROLL_HALL = Sprite.parse(
        "......RR......",
        ".....RrrR.....",
        "....RrrrrR....",
        "...RrrrrrrR...",
        "..RrrrrrrrrR..",
        ".RRRRRRRRRRRR.",
        "..sSssssssSs..",
        "..sgsgsssgsg..",
        "..sSsssksssS..",
        "..sSsssksssS..",
        ".SSSSSSkSSSSS.",
    )
    val UNIVERSITY = Sprite.parse(
        ".......oo.......",
        "......bbbb......",
        ".....bBbbBb.....",
        "....bBbbbbBb....",
        "....pppppppp....",
        "..RRRRRRRRRRRR..",
        ".RrrrrrrrrrrrrR.",
        ".pppppppppppppp.",
        ".pgpgpgppgpgpgp.",
        ".pppppppppppppp.",
        ".pgpgpgkkgpgpgp.",
        ".ppppppkkpppppp.",
        "ssssssskksssssss",
        "SSSSSSSSSSSSSSSS",
    )
    val LAB = Sprite.parse(
        "..........m...",
        "..........m...",
        ".........mMm..",
        "..........m...",
        "mmmmmmmmmmmmmm",
        "mGGmGGmGGmGGmm",
        "mmmmmmmmmmmmmm",
        "mGGmGGmGGmGGmm",
        "mmmmmmmmmmmmmm",
        "mgGmGgmGGmgGmm",
        "mmmmmmkkmmmmmm",
        "mmmmmmkkmmmmmm",
        "MMMMMMMMMMMMMM",
    )
    val CAIRN = Sprite.parse(
        "...S...",
        "..sSs..",
        "..SsS..",
        ".sSsSs.",
        ".SsSsS.",
        "aSsSsSa",
    )
    val LIBRARY = Sprite.parse(
        ".......ss.......",
        ".....ssSSss.....",
        "...ssSSSSSSss...",
        ".ssSSSSSSSSSSss.",
        "SSSSSSSSSSSSSSSS",
        ".pp.pp.pp.pp.pp.",
        ".pp.pp.gg.pp.pp.",
        ".pp.pp.gg.pp.pp.",
        ".pp.pp.kk.pp.pp.",
        "sssssssssssssss.",
        "SSSSSSSSSSSSSSSS",
    )
    val LIBRARY_GRAND = Sprite.parse(
        "........oo........",
        "......sssSss......",
        "....sssSSSSsss....",
        "..sssSSSSSSSSsss..",
        "SSSSSSSSSSSSSSSSSS",
        "pspspspspspspspsps",
        ".pp.pp.pp.pp.pp.p.",
        ".pp.pp.pggp.pp.pp.",
        ".pp.pp.pggp.pp.pp.",
        ".pp.pp.pkkp.pp.pp.",
        ".pp.pp.pkkp.pp.pp.",
        "ssssssssssssssssss",
        "SSSSSSSSSSSSSSSSSS",
    )
    val WORKBENCH = Sprite.parse(
        ".a..S...",
        "wwwwwwww",
        "W.W..W.W",
        "W.W..W.W",
    )
    val KILN = Sprite.parse(
        "..EE...",
        "..eE...",
        ".eeeee.",
        "eeEeeEe",
        "eeeeeee",
        "eeEffEe",
        "eeeffee",
        "EEEEEEE",
    )
    val FORGE = Sprite.parse(
        "......aa",
        "......Ma",
        ".SSSSSSS",
        "SSssssSS",
        "SsSffSsS",
        "SsfyyfsS",
        "SSffffSS",
        "SSSSSSSa",
    )
    val STEAM_WORKS = Sprite.parse(
        "........MM..",
        "........Ma..",
        "........Ma..",
        "..MM....Ma..",
        "..Ma....Ma..",
        "eeeeeeeeeeee",
        "eEeEeEeEeEee",
        "eggeeggeegge",
        "eeeeeeeeeeee",
        "eggeeggeegge",
        "eeeeeeeeeeee",
        "eeeeekkeeeee",
        "EEEEEkkEEEEE",
    )
    val WORKSHOP = Sprite.parse(
        "..mMm.mMm.mMm...",
        ".mMMMmMMMmMMMm..",
        "mmmmmmmmmmmmmmmm",
        "mGGGGmGGGGmGGGGm",
        "mGGGGmGGGGmGGGGm",
        "mmmmmmmmmmmmmmmm",
        "mMMMMMMMMmGGmmmm",
        "mMaMaMaMMmGGmmmm",
        "mMMMMMMMMmkkmmmm",
        "MMMMMMMMMMkkMMMM",
    )
    val TEST_FRAME = Sprite.parse(
        "W..........W",
        "WW........WW",
        "W.W......W.W",
        "W..W....W..W",
        "W...WwwW...W",
        "W...W..W...W",
        "W..W....W..W",
        "W.W......W.W",
        "WWWWWWWWWWWW",
    )
    val TEST_STAND = Sprite.parse(
        "M..........M",
        "Mm........mM",
        "M.m......m.M",
        "M..m....m..M",
        "M...mMMm...M",
        "M...M..M...M",
        "M...MyyM...M",
        "M..m....m..M",
        "M.m......m.M",
        "Mm........mM",
        "MMMMMMMMMMMM",
        "aaaaaaaaaaaa",
    )
    val CAMPFIRE = listOf(
        Sprite.parse("..y..", ".yfy.", "WfffW", "WW.WW"),
        Sprite.parse(".y...", "..fy.", "WfyfW", "WW.WW"),
    )
    val WINDMILL_BODY = Sprite.parse(
        "...ww...",
        "..wWWw..",
        "..wwww..",
        "..pppp..",
        ".pppppp.",
        ".ppkppp.",
        ".pppppp.",
        ".ppppkp.",
        "pppppppp",
        "pppkkppp",
    )
    val WATERWHEEL = listOf(
        Sprite.parse("..W.W..", ".WwWwW.", "WwWkWwW", ".WkWkW.", "WwWkWwW", ".WwWwW.", "..W.W.."),
        Sprite.parse(".W...W.", "W.WwW.W", ".WkWkW.", "WwW.WwW", ".WkWkW.", "W.WwW.W", ".W...W."),
    )
    val OBSERVATORY = Sprite.parse(
        "....mMm.....",
        "...mmmmmM...",
        "..mmmmmmmm..",
        ".mmmmmmmmmm.",
        ".ssssssssss.",
        ".ssgssssgss.",
        ".sssskksss..",
        "sssssskkssss",
        "SSSSSSSSSSSS",
    )
    val STREETLIGHT = Sprite.parse(
        "MyM",
        ".M.",
        ".M.",
        ".M.",
        ".M.",
        ".M.",
        "MMM",
    )
    val POWER_POLE = Sprite.parse(
        "MWWWM",
        "..W..",
        "..W..",
        "..W..",
        "..W..",
        "..W..",
        "..W..",
        ".WWW.",
    )
    val SERVER_TOWER = Sprite.parse(
        "dddd",
        "dCCd",
        "dddd",
        "dCCd",
        "dddd",
        "dCCd",
        "dddd",
        "dCCd",
        "dddd",
        "dCCd",
        "dddd",
        "MMMM",
    )
    val FUSION_PLANT = Sprite.parse(
        "....pppppppp....",
        "..pppmmmmmmppp..",
        ".ppmmcccccmmmpp.",
        "ppmmcc....ccmmpp",
        "ppmc........cmpp",
        "ppmc........cmpp",
        "ppmmcc....ccmmpp",
        "pppmmcccccmmmppp",
        "pppppppppppppppp",
        "pGGpGGppppGGpGGp",
        "ppppppppkkpppppp",
        "MMMMMMMMkkMMMMMM",
    )
    val LAUNCHPAD = Sprite.parse(
        "M..............M",
        "M..............M",
        "aaaaaaaaaaaaaaaa",
        "ayayayayayayayay",
        "dddddddddddddddd",
    )
    val ROCKET = Sprite.parse(
        "..pp..",
        ".pppp.",
        ".pRRp.",
        ".pppp.",
        ".pGGp.",
        ".pppp.",
        ".pppp.",
        ".pRRp.",
        ".pppp.",
        ".pppp.",
        ".pppp.",
        ".pRRp.",
        "Rppppr",
        "RppppR",
        "R.mm.R",
        "..ff..",
    )
    val TREES = listOf(
        Sprite.parse("..lL..", ".lllL.", "lllllL", "LlllLL", ".LLLL.", "..WW..", "..WW.."),
        Sprite.parse("..L..", ".lLL.", ".lLL.", "llLLL", "lllLL", "lLLLL", "..W..", "..W.."),
        Sprite.parse(".llL.", "lllLL", "lyllL", "lLlLL", ".LLL.", "..W..", "..W.."),
    )
    val FOUNTAIN = listOf(
        Sprite.parse("...v....", "..vpv...", "...p....", ".sSpSs..", "svvvvvs.", "sVvvvVs.", ".sssss..").let { it },
        Sprite.parse("..v.v...", "...p....", "..vpv...", ".sSpSs..", "svVvvvs.", "svvvVvs.", ".sssss.."),
    )
    val FLOWERS = Sprite.parse("i.u.y", "lilul", ".LlL.")
    val BENCH = Sprite.parse("wwwww", "W...W")
    val STATUE = Sprite.parse(
        ".ss.",
        ".Ss.",
        "sSSs",
        ".Ss.",
        ".Ss.",
        ".SS.",
        "SSSS",
        "ssss",
        "SSSS",
    )
    val OBELISK = Sprite.parse(
        ".o.",
        ".s.",
        "sS.",
        "sS.",
        "sSs",
        "sSs",
        "sSs",
        "sSs",
        "sSs",
        "sSs",
        "SSS",
        "SSS",
    )
    // Phase 6A: Port Town's harbor and the National Museum.
    val HARBOR = Sprite.parse(
        "..........p......",
        ".........pp......",
        "........ppp......",
        ".......pppp......",
        "..........W......",
        "......eEEEEEEe...",
        ".......eEEEEe....",
        "wwwwwwwwwwwwwwwww",
        "WwWwWwWwWwWwWwWwW",
        "W...W...W...W...W",
    )
    // Phase 7: transport
    val CONTROL_TOWER = Sprite.parse(
        "..cccc..",
        ".cCvvCc.",
        ".mggggm.",
        "..mmmm..",
        "...mm...",
        "...ms...",
        "...mm...",
        "...ms...",
        "...mm...",
        "..mmmm..",
        ".MMMMMM.",
    )
    val HANGAR = Sprite.parse(
        "....mmmmmmmm....",
        "..mmssssssssmm..",
        ".msssssssssssm..",
        "msssssssssssssm.",
        "mSkkkkkkkkkkkSm.",
        "mSkkkkkkkkkkkSm.",
        "mSkgkkkkkkkgkSm.",
        "MMMMMMMMMMMMMMMM",
    )
    val TRAM_STOP = Sprite.parse(
        "ccccc",
        "m...m",
        "m.y.m",
        "MSSSM",
    )
    val MUSEUM = Sprite.parse(
        "........ii........",
        "........W.........",
        "......oooooo......",
        "....ooOOOOOOoo....",
        "..ooOOOOOOOOOOoo..",
        "OOOOOOOOOOOOOOOOOO",
        "nnnnnnnnnnnnnnnnnn",
        ".n.n.n.n..n.n.n.n.",
        ".n.n.n.nEEn.n.n.n.",
        ".n.n.n.nEEn.n.n.n.",
        ".n.n.n.nkkn.n.n.n.",
        "nnnnnnnnnnnnnnnnnn",
        "SSSSSSSSSSSSSSSSSS",
    )
    // Phase 6B: utilities and medicine.
    val DAM = Sprite.parse(
        "SsssssssS",
        "SsmmmmmsS",
        "SsMkMkMsS",
        "SsmmmmmsS",
        "SSSSSSSSS",
        "vXvXvXvXv",
        ".vXvXvXv.",
    )
    val NUCLEAR_PLANT = Sprite.parse(
        "..pp...............",
        "..pp.......mmmmm...",
        ".mmmm.....mpppppm..",
        ".mppm.....mpppppm..",
        "..mm.......mpppm...",
        "..mm.......mpppm...",
        ".mppm.....mpppppm..",
        "mppppm....mpppppm..",
        "mppppm.mmmmmmmmmmmm",
        "mppppm.mGGmGGmGGmGm",
        "mppppm.mmmmmmmmmmmm",
        "MMMMMMMMMMMMkkMMMMM",
    )
    val WATER_PLANT = Sprite.parse(
        "..............",
        ".bbbb...bbbb..",
        "bVVVVb.bVVVVb.",
        "bvvvvb.bvvvvb.",
        "bVVVVb.bVVVVb.",
        "bbbbbbaaaaaaaa",
        "ssssssaGGaGGaa",
        "SSSSSSaaaakaaa",
    )
    val HOSPITAL = Sprite.parse(
        "......pppp......",
        "......prrp......",
        "......rrrr......",
        "......prrp......",
        "pppppppppppppppp",
        "pGGpGGpGGpGGpGGp",
        "pppppppppppppppp",
        "pGGpGGpGGpGGpGGp",
        "pppppppppppppppp",
        "pGGpGGpkkpGGpGGp",
        "pppppppkkppppppp",
        "SSSSSSSSSSSSSSSS",
    )
    val COOLING_UNIT = Sprite.parse(
        ".mmmmmm.",
        "mMkMkMkm",
        "mmmmmmmm",
        "mCCmmCCm",
        "mmmmmmmm",
        "MMMMMMMM",
    )
    val ARCH = Sprite.parse(
        "...oooooooo...",
        "ssssssssssssss",
        "SSSSSSSSSSSSSS",
        "sss........sss",
        "sSs........sSs",
        "sSs........sSs",
        "sSs........sSs",
        "sSs........sSs",
        "sSs........sSs",
        "sSs........sSs",
        "SSS........SSS",
        "SSS........SSS",
    )
    val ZEN_STONES = listOf(Sprite.parse(".s.", "sSS"), Sprite.parse(".ss.", "sSSs", "SSSS"))

    /** Floating work icons, drawn above a citizen up close. */
    val ICON_BULB = Sprite.parse(".yy.", "yyyy", ".yy.", ".mm.")
    val ICON_SCROLL = Sprite.parse("nnnn", "nkkn", "nnnn", "nkkn")
    val ICON_GEAR = Sprite.parse(".m.m.", "mmmmm", ".mMm.", "mmmmm", ".m.m.")
    val ICON_CODE = Sprite.parse("c...c", ".c.c.", "c.c.c")
    val ICON_BOOK = Sprite.parse("WWWW", "WppW", "WppW", "WWWW")
    val ICON_DROP = Sprite.parse(".v.", "vvv", ".v.")
    val ICON_HEART = Sprite.parse("i.i", "iii", ".i.")
    val ICON_EYE = Sprite.parse(".ppp.", "pVkVp", ".ppp.")
    val CRATE = Sprite.parse("WwW", "wWw", "WwW")
}

/**
 * The Creator's decreed buildings get their own monument, shaped from the building's name
 * (a spire for "Slender Stone", a dome for an observatory...) and the builders' taste.
 */
object Landmarks {
    enum class Shape { SPIRE, PAGODA, DOME, PYRAMID, COLONNADE }

    fun shapeOf(title: String, variant: Int): Shape {
        val t = title.lowercase()
        return when {
            listOf("spire", "tower", "slender", "needle", "light", "lighthouse").any { it in t } -> Shape.SPIRE
            listOf("pagoda", "shrine", "temple", "sanctuary").any { it in t } -> Shape.PAGODA
            listOf("dome", "observatory", "planetarium", "hall of stars").any { it in t } -> Shape.DOME
            listOf("pyramid", "ziggurat", "step").any { it in t } -> Shape.PYRAMID
            listOf("hall", "library", "forum", "academy", "museum", "school").any { it in t } -> Shape.COLONNADE
            else -> Shape.entries[(variant and 0x7FFFFFFF) % Shape.entries.size]
        }
    }

    // "Slender" wins over "sanctuary": the first matching keyword list decides, in the order above.

    fun sprite(title: String, variant: Int, monumental: Boolean): Sprite {
        val w = if (monumental) 22 else 18
        val h = if (monumental) 30 else 24
        val px = IntArray(w * h)
        val s = Palette.of('s'); val sd = Palette.of('S'); val p = Palette.of('p')
        val roofs = listOf('r' to 'R', 'b' to 'B', 'l' to 'L', 'o' to 'O', 'u' to 'k')
        val (rc, rd) = roofs[((variant ushr 3) and 0x7FFFFFFF) % roofs.size].let { Palette.of(it.first) to Palette.of(it.second) }
        val trim = if (monumental) Palette.of('o') else p
        fun rect(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) { for (y in y0..y1) for (x in x0..x1) if (x in 0 until w && y in 0 until h) px[y * w + x] = c }
        fun dot(x: Int, y: Int, c: Int) = rect(x, y, x, y, c)
        val cx = w / 2
        // Plinth.
        rect(0, h - 2, w - 1, h - 1, sd)
        rect(1, h - 3, w - 2, h - 3, s)
        when (shapeOf(title, variant)) {
            Shape.SPIRE -> {
                val top = 1
                for (y in top until h - 3) {
                    val f = (y - top).toFloat() / (h - 3 - top)
                    val half = (1 + f * (w / 4f)).toInt()
                    rect(cx - half, y, cx + half - 1, y, s)
                    dot(cx + half - 1, y, sd)
                    if (y % 5 == 2 && half > 2) dot(cx - 1, y, Palette.of('g'))
                }
                dot(cx - 1, 0, trim); dot(cx, 0, trim)
                rect(cx - 2, h - 6, cx + 1, h - 4, Palette.of('k'))
            }
            Shape.PAGODA -> {
                var y = h - 4
                var half = w / 2 - 2
                var tier = 0
                while (y > 3 && half > 1) {
                    rect(cx - half + 2, y - 3, cx + half - 3, y, p)
                    dot(cx - half + 4, y - 2, Palette.of('g')); dot(cx + half - 5, y - 2, Palette.of('g'))
                    rect(cx - half, y - 5, cx + half - 1, y - 4, rc)
                    rect(cx - half + 1, y - 6, cx + half - 2, y - 6, rd)
                    y -= 7; half -= 2; tier++
                }
                rect(cx - 1, y - 1, cx, y + 1, trim)
            }
            Shape.DOME -> {
                rect(2, h - 12, w - 3, h - 4, p)
                for (x in 3 until w - 3 step 3) rect(x, h - 11, x, h - 4, s)
                rect(cx - 1, h - 7, cx, h - 4, Palette.of('k'))
                val r = w / 2 - 3
                for (yy in 0..r) for (xx in -r..r) if (xx * xx + yy * yy <= r * r) dot(cx + xx, h - 13 - yy, if (xx > r / 3) rd else rc)
                rect(cx - 1, h - 15 - r, cx, h - 14 - r, trim)
            }
            Shape.PYRAMID -> {
                var y = h - 4
                var half = w / 2 - 1
                while (half > 0) {
                    rect(cx - half, y - 2, cx + half - 1, y, s)
                    rect(cx + half - 2, y - 2, cx + half - 1, y, sd)
                    y -= 3; half -= 2
                }
                for (yy in y + 3 until h - 3) dot(cx - 1, yy, sd)
                rect(cx - 1, y + 1, cx, y + 2, trim)
            }
            Shape.COLONNADE -> {
                val base = h - 4
                for (yy in 0 until 6) rect(cx - yy * 2 - 1, base - 16 + yy, cx + yy * 2, base - 16 + yy, if (yy == 5) rd else rc)
                rect(1, base - 10, w - 2, base - 10, trim)
                for (x in 2 until w - 2 step 3) rect(x, base - 9, x + 1, base, p)
                rect(cx - 1, base - 5, cx, base, Palette.of('k'))
            }
        }
        if (monumental) { dot(0, h - 4, trim); dot(w - 1, h - 4, trim); rect(0, h - 8, 0, h - 4, s); rect(w - 1, h - 8, w - 1, h - 4, s) }
        return Sprite(w, h, px)
    }
}

/** Which sprite stands for a structure (null for those drawn procedurally: parks, megastructures). */
object SpriteFor {
    private val landmarkCache = HashMap<String, Sprite>()

    fun landmark(s: Structure, monumental: Boolean): Sprite =
        landmarkCache.getOrPut("${s.title}|${s.variant}|$monumental") { Landmarks.sprite(s.title, s.variant, monumental) }

    fun of(s: Structure, monumental: Boolean, frame: Int): Sprite? = if (s.motif != null) Motifs.sprite(s.motif, s.tier, s.variant) else when (s.kind) {
        Kind.HUT -> Sprites.HUT
        Kind.COTTAGE -> Sprites.COTTAGE
        Kind.STONE_HOUSE -> Sprites.STONE_HOUSE
        Kind.TOWNHOUSE -> Sprites.TOWNHOUSE
        Kind.SOLAR_HOUSE -> Sprites.SOLAR_HOUSE
        Kind.ECO_TOWER -> Sprites.ECO_TOWER
        Kind.STANDING_STONES -> Sprites.STANDING_STONES
        Kind.TEMPLE -> Sprites.TEMPLE
        Kind.THINKERS_TENT -> Sprites.THINKERS_TENT
        Kind.SCROLL_HALL -> Sprites.SCROLL_HALL
        Kind.UNIVERSITY -> Sprites.UNIVERSITY
        Kind.LAB -> Sprites.LAB
        Kind.CAIRN -> Sprites.CAIRN
        Kind.LIBRARY -> if (s.variant == 1) Sprites.LIBRARY_GRAND else Sprites.LIBRARY
        Kind.WORKBENCH -> Sprites.WORKBENCH
        Kind.KILN -> Sprites.KILN
        Kind.FORGE -> Sprites.FORGE
        Kind.STEAM_WORKS -> Sprites.STEAM_WORKS
        Kind.WORKSHOP -> Sprites.WORKSHOP
        Kind.TEST_FRAME -> Sprites.TEST_FRAME
        Kind.TEST_STAND -> Sprites.TEST_STAND
        Kind.CAMPFIRE -> Sprites.CAMPFIRE[frame and 1]
        Kind.WINDMILL -> Sprites.WINDMILL_BODY
        Kind.WATERWHEEL -> Sprites.WATERWHEEL[frame and 1]
        Kind.OBSERVATORY -> Sprites.OBSERVATORY
        Kind.STREETLIGHT -> Sprites.STREETLIGHT
        Kind.POWER_POLE -> Sprites.POWER_POLE
        Kind.SERVER_TOWER -> Sprites.SERVER_TOWER
        Kind.FUSION_PLANT -> Sprites.FUSION_PLANT
        Kind.LAUNCHPAD -> Sprites.LAUNCHPAD
        Kind.TREE -> Sprites.TREES[(s.variant and 0x7FFFFFFF) % Sprites.TREES.size]
        Kind.FOUNTAIN -> Sprites.FOUNTAIN[frame and 1]
        Kind.FLOWERS -> Sprites.FLOWERS
        Kind.BENCH -> Sprites.BENCH
        Kind.STATUE -> Sprites.STATUE
        Kind.OBELISK -> Sprites.OBELISK
        Kind.ARCH -> Sprites.ARCH
        Kind.ZEN_STONE -> Sprites.ZEN_STONES[s.variant and 1]
        Kind.LANDMARK, Kind.SITE -> landmark(s, monumental)
        Kind.HARBOR -> Sprites.HARBOR
        Kind.MUSEUM -> Sprites.MUSEUM
        Kind.SEAT -> Motifs.sprite(com.deanxworld.domain.model.Motif.GRAND_HALL, 2, s.variant)
        Kind.DAM -> Sprites.DAM
        Kind.NUCLEAR_PLANT -> Sprites.NUCLEAR_PLANT
        Kind.WATER_PLANT -> Sprites.WATER_PLANT
        Kind.HOSPITAL -> Sprites.HOSPITAL
        Kind.COOLING_UNIT -> Sprites.COOLING_UNIT
        Kind.CONTROL_TOWER -> Sprites.CONTROL_TOWER
        Kind.HANGAR -> Sprites.HANGAR
        Kind.TRAM_STOP -> Sprites.TRAM_STOP
        Kind.CREATION -> s.blueprint?.let { BlueprintRaster.sprite(it) }
        Kind.PARK, Kind.MEGASTRUCTURE, Kind.BRIDGE, Kind.PIER, Kind.RUNWAY, Kind.TERRAIN -> null
    }
}
