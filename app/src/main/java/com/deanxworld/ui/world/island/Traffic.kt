package com.deanxworld.ui.world.island

import com.deanxworld.domain.engine.WeatherKind
import com.deanxworld.domain.usecase.CultureView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Phase 7 (DESIGN.md §12.G): everything that moves on the island's roads, sea and sky. This is
 * purely the UI's business: the engine only knows which networks stand, and nothing here is ever
 * saved or read back. Every pool has a hard cap ([MAX_ROAD], [MAX_SHIPS], [MAX_PLANES]) and is
 * allocated once, when the town changes; a frame only moves numbers in place.
 */
class Traffic(town: Town, private val live: CultureView.Scene) {

    enum class Type(val label: String, val tech: String) {
        CART("Wooden cart", "CARTWRIGHTS"), CARRIAGE("Horse carriage", "STONE_ROADS"),
        CAR("Motorcar", "MOTOR_VEHICLES"), BUS("Bus", "MOTOR_VEHICLES"), TRAM("Electric tram", "ELECTRIC_TRAMS"),
        SAILBOAT("Sailboat", "BOATBUILDING"), FISHING("Fishing boat", "BOATBUILDING"),
        BARGE("Cargo barge", "MARITIME_ENGINEERING"), FERRY("Ferry", "MARITIME_ENGINEERING"),
        PLANE("Airliner", "AVIATION"), PROP("Propeller plane", "POWERED_FLIGHT"),
    }

    /** A path in world pixels, walked by distance. */
    class Poly(val pts: FloatArray, val closed: Boolean) {
        val n = pts.size / 2
        val cum = FloatArray(n + 1)
        init {
            for (i in 1 until n) cum[i] = cum[i - 1] + hypot(pts[2 * i] - pts[2 * i - 2], pts[2 * i + 1] - pts[2 * i - 1])
            cum[n] = if (closed && n > 1) cum[n - 1] + hypot(pts[0] - pts[2 * n - 2], pts[1] - pts[2 * n - 1]) else cum[n - 1]
        }
        val length get() = if (closed) cum[n] else cum[n - 1]

        /** Writes x, y and the unit heading at distance [d] into [out]. */
        fun at(d0: Float, out: FloatArray) {
            if (n == 1) { out[0] = pts[0]; out[1] = pts[1]; out[2] = 1f; out[3] = 0f; return }
            val len = length
            val d = if (closed) ((d0 % len) + len) % len else d0.coerceIn(0f, len)
            var lo = 0
            var hi = if (closed) n else n - 1
            while (hi - lo > 1) { val m = (lo + hi) ushr 1; if (cum[m] <= d) lo = m else hi = m }
            val a = lo
            val b = if (a + 1 >= n) 0 else a + 1
            val seg = (cum[a + 1] - cum[a]).coerceAtLeast(0.001f)
            val f = (d - cum[a]) / seg
            val ax = pts[2 * a]; val ay = pts[2 * a + 1]; val bx = pts[2 * b]; val by = pts[2 * b + 1]
            out[0] = ax + (bx - ax) * f
            out[1] = ay + (by - ay) * f
            val l = hypot(bx - ax, by - ay).coerceAtLeast(0.001f)
            out[2] = (bx - ax) / l; out[3] = (by - ay) / l
        }
    }

    class Mover(val type: Type, val path: Poly?, val route: String, var d: Float, var dir: Int, val speed: Float, val phase: Float) {
        var x = 0f; var y = 0f; var hx = 1f; var hy = 0f
        /** Height above the ground (aircraft), in world px. */
        var alt = 0f
        var wait = 0f
        var visible = true
        var state = 0
        var timer = 0f
    }

    val road = ArrayList<Mover>(MAX_ROAD)
    val ships = ArrayList<Mover>(MAX_SHIPS)
    val planes = ArrayList<Mover>(MAX_PLANES)
    private val tmp = FloatArray(4)
    private val pier = town.transport?.pier
    private val airport = town.transport?.airport

    init {
        val tr = town.transport
        if (tr != null) {
            val w = town.map.w
            val links = tr.links.filter { it.tiles.size >= 4 }.map { r ->
                val pts = FloatArray(r.tiles.size * 2)
                for ((i, t) in r.tiles.withIndex()) { pts[2 * i] = (t % w) * TILE_PX + 2f; pts[2 * i + 1] = (t / w) * TILE_PX + 2f }
                Poly(pts, false) to r.to
            }
            if (tr.tier > 0 && links.isNotEmpty()) {
                val trams = if (tr.tram) min(3, links.size) else 0
                val longest = links.sortedByDescending { it.first.length }
                for (i in 0 until trams) road += Mover(Type.TRAM, longest[i].first, longest[i].second, longest[i].first.length * 0.3f * i, 1, 9f, i * 1.7f)
                val total = min(MAX_ROAD, trams + links.size * (if (tr.tier >= 3) 3 else 2))
                var k = 0
                while (road.size < total) {
                    val (p, name) = links[k % links.size]
                    val type = when (tr.tier) {
                        1 -> Type.CART
                        2 -> if (k % 3 == 0) Type.CART else Type.CARRIAGE
                        else -> if (live.motorcars) (if (k % 4 == 3) Type.BUS else Type.CAR) else Type.CARRIAGE
                    }
                    val speed = when (type) { Type.CART -> 4f; Type.CARRIAGE -> 7f; Type.BUS -> 10f; else -> 13f }
                    road += Mover(type, p, name, p.length * frac(k, 1), if (k % 2 == 0) 1 else -1, speed * (0.85f + 0.3f * frac(k, 2)), k * 0.9f)
                    k++
                }
            }
            val pr = tr.pier
            if (pr != null && !pr.rising) {
                val ring = Poly(pr.ring, true)
                val lane = Poly(pr.lane, false)
                val sails = if (pr.concrete) 3 else 2
                for (i in 0 until sails) ships += Mover(Type.SAILBOAT, ring, "Sailing round the island", ring.length * i / sails, if (i % 2 == 0) 1 else -1, 3.2f + i * 0.4f, i * 2f)
                ships += Mover(Type.FISHING, lane, "Port Town ↔ the fishing grounds", 0f, 1, 4f, 0.5f).also { it.wait = 3f }
                if (pr.concrete) {
                    ships += Mover(Type.FERRY, lane, "Port Town ↔ the islands beyond", 0f, 1, 6f, 1f).also { it.wait = 9f }
                    ships += Mover(Type.BARGE, lane, "Cargo for Port Town", 0f, 1, 3f, 2f).also { it.wait = 16f }
                }
            }
            val ap = tr.airport
            if (ap != null && !ap.rising) {
                val n = MAX_PLANES
                for (i in 0 until n) planes += Mover(if (i == 2) Type.PROP else Type.PLANE, null, "Island Airport ↔ beyond the clouds", 0f, 1, 0f, i.toFloat())
                    .also { it.wait = 4f + i * 14f; it.state = PARKED }
            }
        }
        // Place everything once so the first frame is right.
        step(0f, 0f)
    }

    fun step(dt0: Float, t: Float) {
        val dt = dt0.coerceAtMost(0.1f)
        for (m in road) {
            val p = m.path ?: continue
            if (m.wait > 0f) { m.wait -= dt } else {
                m.d += m.dir * m.speed * dt
                if (m.d >= p.length || m.d <= 0f) {
                    m.d = m.d.coerceIn(0f, p.length)
                    m.dir = -m.dir
                    m.wait = if (m.type == Type.TRAM) 3f else 1f + frac(m.phase.toInt(), 3) * 2f
                }
            }
            p.at(m.d, tmp)
            // Keep to the right-hand side of the road.
            m.hx = tmp[2] * m.dir; m.hy = tmp[3] * m.dir
            m.x = tmp[0] - m.hy * 0.8f
            m.y = tmp[1] + m.hx * 0.8f
        }
        for (m in ships) stepShip(m, dt)
        for (m in planes) stepPlane(m, dt)
    }

    private fun stepShip(m: Mover, dt: Float) {
        val p = m.path ?: return
        if (m.type == Type.SAILBOAT) {
            m.d += m.dir * m.speed * dt
            p.at(m.d, tmp)
            m.x = tmp[0]; m.y = tmp[1]; m.hx = tmp[2] * m.dir; m.hy = tmp[3] * m.dir
            return
        }
        // Docked → out along the lane → away past the map edge → back → docked.
        when (m.state) {
            0 -> { m.visible = true; m.d = 0f; m.wait -= dt; if (m.wait <= 0f) m.state = 1 }
            1 -> { m.d += m.speed * dt; if (m.d >= p.length) { m.state = 2; m.wait = 10f + m.phase * 3f } }
            2 -> { m.visible = false; m.wait -= dt; if (m.wait <= 0f) { m.state = 3; m.visible = true } }
            3 -> { m.d -= m.speed * dt; if (m.d <= 0f) { m.state = 0; m.wait = 8f + m.phase * 2f } }
        }
        p.at(m.d, tmp)
        m.x = tmp[0]; m.y = tmp[1]
        val sgn = if (m.state == 3) -1f else 1f
        m.hx = tmp[2] * sgn; m.hy = tmp[3] * sgn
    }

    /** Parked → taxi → take-off roll → climb → a loop over the island → approach → landing roll → taxi back. */
    private fun stepPlane(m: Mover, dt: Float) {
        val a = airport ?: return
        val ry = (a.runwayY0 + a.runwayY1 + 1) / 2f * TILE_PX
        val rx0 = a.x0 * TILE_PX + 4f
        val rx1 = (a.x1 + 1) * TILE_PX - 4f
        val apX = a.apronX - m.phase * 7f
        val apY = a.apronY
        m.timer += dt
        when (m.state) {
            PARKED -> { m.x = apX; m.y = apY; m.alt = 0f; m.hx = -1f; m.hy = 0f; m.wait -= dt; if (m.wait <= 0f) { m.state = TAXI_OUT; m.timer = 0f } }
            TAXI_OUT -> {
                val f = (m.timer / 4f).coerceAtMost(1f)
                m.x = apX + (rx0 - apX) * f; m.y = apY + (ry - apY) * f; m.hx = -1f; m.hy = 0f
                if (f >= 1f) { m.state = ROLL; m.timer = 0f }
            }
            ROLL -> {
                val f = (m.timer / 3f).coerceAtMost(1f)
                m.x = rx0 + (rx1 - rx0) * f * f; m.y = ry; m.hx = 1f; m.hy = 0f
                m.alt = if (f > 0.75f) (f - 0.75f) * 16f else 0f
                if (f >= 1f) { m.state = CRUISE; m.timer = 0f; m.d = 0f }
            }
            CRUISE -> {
                // A wide loop, out over the sea and back, climbing then descending.
                val dur = 22f
                val f = (m.timer / dur).coerceAtMost(1f)
                val ang = f * 2f * PI.toFloat()
                val rx = 150f + m.phase * 20f
                val rz = 110f
                m.x = rx1 + sin(ang) * rx
                m.y = ry - (1f - cos(ang)) * rz * 0.5f * (if (m.phase.toInt() % 2 == 0) 1f else -1f)
                m.alt = 4f + 26f * sin(f * PI.toFloat())
                val dx = cos(ang) * rx
                val dy = sin(ang) * rz * 0.5f * (if (m.phase.toInt() % 2 == 0) -1f else 1f)
                val l = sqrt(dx * dx + dy * dy).coerceAtLeast(0.01f)
                m.hx = dx / l; m.hy = -dy / l
                if (f >= 1f) { m.state = LANDING; m.timer = 0f }
            }
            LANDING -> {
                val f = (m.timer / 3f).coerceAtMost(1f)
                m.x = rx1 + (rx0 - rx1) * (1f - (1f - f) * (1f - f)); m.y = ry; m.hx = -1f; m.hy = 0f
                m.alt = (1f - f).coerceAtLeast(0f) * 4f * (if (f < 0.3f) 1f else 0f)
                if (f >= 1f) { m.state = TAXI_IN; m.timer = 0f }
            }
            TAXI_IN -> {
                val f = (m.timer / 4f).coerceAtMost(1f)
                m.x = rx0 + (apX - rx0) * f; m.y = ry + (apY - ry) * f; m.alt = 0f; m.hx = 1f; m.hy = 0f
                if (f >= 1f) { m.state = PARKED; m.wait = 8f + m.phase * 5f }
            }
        }
    }

    /** The mover nearest a tap, within [r] world px. */
    fun nearest(wx: Float, wy: Float, r: Float): Mover? {
        var best: Mover? = null
        var bd = r * r
        fun check(m: Mover) {
            if (!m.visible) return
            val dx = m.x - wx
            val dy = (m.y - m.alt) - wy
            val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = m }
        }
        road.forEach(::check); ships.forEach(::check); planes.forEach(::check)
        return best
    }

    companion object {
        const val MAX_ROAD = 18
        const val MAX_SHIPS = 6
        const val MAX_PLANES = 3
        const val PARKED = 0
        const val TAXI_OUT = 1
        const val ROLL = 2
        const val CRUISE = 3
        const val LANDING = 4
        const val TAXI_IN = 5

        private fun frac(i: Int, salt: Int): Float = Hash.unit(91L + salt, i, salt)
    }
}

/**
 * Phase 7: rain, wind streaks and festival fireworks, as fixed pools of particles. The arrays are
 * allocated once and reused every frame (drawn with one native call per pool), so weather and
 * fireworks cost the same on frame 1 and frame 100,000.
 */
class SkyFx {
    val rain = FloatArray(RAIN * 4)
    private val rainSeed = FloatArray(RAIN * 2) { Hash.unit(7L, it) }
    val wind = FloatArray(WIND * 4)
    val sparks = FloatArray(BURSTS * SPARKS * 2)
    val burstColor = IntArray(BURSTS)
    val burstAlpha = FloatArray(BURSTS)
    private val burstAge = FloatArray(BURSTS) { -it * 0.7f }
    private val burstX = FloatArray(BURSTS)
    private val burstY = FloatArray(BURSTS)
    private var next = 0

    /** Fills [rain] (x0 y0 x1 y1 per drop) over the visible world rectangle. */
    fun stepRain(t: Float, vx0: Float, vy0: Float, vx1: Float, vy1: Float, windy: Boolean) {
        val w = vx1 - vx0
        val h = vy1 - vy0
        val slant = if (windy) 3f else 1f
        for (i in 0 until RAIN) {
            val sx = rainSeed[2 * i]
            val sy = rainSeed[2 * i + 1]
            val fall = ((sy + t * (0.9f + sx * 0.4f)) % 1f)
            val x = vx0 + ((sx * w + fall * slant * 30f) % w)
            val y = vy0 + fall * h
            rain[4 * i] = x; rain[4 * i + 1] = y
            rain[4 * i + 2] = x - slant; rain[4 * i + 3] = y + 4f
        }
    }

    fun stepWind(t: Float, vx0: Float, vy0: Float, vx1: Float, vy1: Float) {
        val w = vx1 - vx0
        val h = vy1 - vy0
        for (i in 0 until WIND) {
            val sx = rainSeed[2 * i]
            val sy = rainSeed[2 * i + 1]
            val x = vx0 + ((sx + t * (0.18f + sy * 0.1f)) % 1f) * w
            val y = vy0 + sy * h
            wind[4 * i] = x; wind[4 * i + 1] = y
            wind[4 * i + 2] = x + 6f + sx * 6f; wind[4 * i + 3] = y
        }
    }

    /** Bursts rise over the festival plazas, bloom, and fade; finished bursts are reused. */
    fun stepFireworks(dt: Float, sites: FloatArray) {
        if (sites.isEmpty()) return
        for (b in 0 until BURSTS) {
            burstAge[b] += dt
            if (burstAge[b] > LIFE) {
                val s = (next++ % (sites.size / 2))
                burstX[b] = sites[2 * s] + (Hash.unit(3L, next) - 0.5f) * 24f
                burstY[b] = sites[2 * s + 1] - 26f - Hash.unit(4L, next) * 16f
                burstColor[b] = COLORS[next % COLORS.size]
                burstAge[b] = 0f
            }
            val age = burstAge[b].coerceAtLeast(0f)
            burstAlpha[b] = if (burstAge[b] < 0f) 0f else (1f - age / LIFE).coerceIn(0f, 1f)
            for (k in 0 until SPARKS) {
                val a = k * (2f * PI.toFloat() / SPARKS)
                val r = 12f * (1f - (1f - min(1f, age / 0.6f)).let { it * it })
                val i = (b * SPARKS + k) * 2
                sparks[i] = burstX[b] + cos(a) * r
                sparks[i + 1] = burstY[b] + sin(a) * r + age * age * 4f
            }
        }
    }

    companion object {
        const val RAIN = 140
        const val WIND = 24
        const val BURSTS = 5
        const val SPARKS = 14
        const val LIFE = 1.8f
        val COLORS = intArrayOf(0xFFFFE066.toInt(), 0xFFFF6B8A.toInt(), 0xFF6BC0F0.toInt(), 0xFFB2F27A.toInt(), 0xFFFFA347.toInt())
    }
}

/** Phase 7: what the island shows of the weather and festivities right now (from the snapshot). */
data class LiveFx(
    val weather: WeatherKind,
    val rainedRecently: Boolean,
    val festival: String?,
    val fireworks: Boolean,
    val flora: Set<Int>,
)

/** Park flower colours an expedition brought home, by palette index (see ExpeditionPlanner.FLORA_PALETTES). */
object Flora {
    val COLORS = intArrayOf(0xFF9B6BE0.toInt(), 0xFFFFC93D.toInt(), 0xFFE0413A.toInt(), 0xFF6FA8FF.toInt(), 0xFFD8E4EC.toInt())
    fun abs0(i: Int) = abs(i)
}
