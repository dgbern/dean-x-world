package com.deanxworld.ui.world.island

import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One citizen's little mind on the island: a state machine that walks between their real
 * workplace and the places their role cares about. UI only; it never touches the simulation.
 */
class Roamer(var plan: CitizenPlan) {
    enum class State { MOVE, STAY, CHAT }

    val citizenId get() = plan.citizenId
    val roleId get() = plan.roleId
    val projectId get() = plan.projectId

    private var rng = Hash.mix(plan.citizenId * 7919 + 17)
    fun rand(): Float {
        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 7); rng = rng xor (rng shl 17)
        return ((rng ushr 40) and 0xFFFFFF) / 16777215f
    }

    var x = plan.homeX
    var y = plan.homeY
    var state = State.STAY
    var activity = Activity.IDLE
    /** What the inspector says they are doing right now. */
    var doing = ""
    var moving = false
    var working = false
    var carrying = false
    var facingLeft = false
    var frame = 0
    /** The citizen they are exchanging ideas with (CHAT). */
    var partner: Long = -1

    private var path = FloatArray(0)
    private var seg = 1
    private var segPos = 0f
    private var remaining = 0f
    private var stayX = x
    private var stayY = y
    private var stayT = 0f
    private var errands = 0
    private var atWork = false
    private var arriveActivity = Activity.IDLE
    private var arriveDwell = 0f
    private var arriveLabel = ""
    private var walkLabel = ""
    var cooldown = 0f
    val speed = 9f + rand() * 5f
    private val lane = (rand() - 0.5f) * 2.4f
    private val phase = rand()

    /** Where the walker starts when first seen: most at work, some already out on their beat. */
    fun place(ctx: RoamContext) {
        val p = plan
        if (p.projectId != null && rand() < 0.65f) {
            stay(p.workX, p.workY, p.workActivity, 4f + rand() * 30f, p.workLabel); atWork = true
        } else {
            val spot = ctx.pick(p.beats[(rand() * p.beats.size).toInt().coerceIn(0, p.beats.lastIndex)], rand())
            if (spot != null) stay(spot.x + (rand() - 0.5f) * 8f, spot.y + rand() * 3f, Crowd.beatActivity(spot.beat, p.roleId), 2f + rand() * 8f, spot.label)
            else stay(p.workX, p.workY, p.workActivity, 10f, p.workLabel)
            errands = 1
        }
    }

    private fun stay(sx: Float, sy: Float, a: Activity, dwell: Float, label: String) {
        state = State.STAY
        x = sx; y = sy; stayX = sx; stayY = sy; stayT = 0f
        activity = a
        remaining = dwell
        doing = label
    }

    private fun go(ctx: RoamContext, tx: Float, ty: Float, a: Activity, dwell: Float, label: String, walking: String) {
        path = ctx.walk.route(x, y, tx, ty, lane)
        seg = 1
        segPos = 0f
        arriveActivity = a
        arriveDwell = dwell
        arriveLabel = label
        walkLabel = walking
        state = State.MOVE
        doing = walking
    }

    private fun decide(ctx: RoamContext) {
        val p = plan
        if (p.projectId != null && !atWork && errands <= 0) {
            atWork = true
            if (p.beautifyWork) {
                // Their shift is the Beautify decree itself: a job on their own beat.
                val j = ctx.job(p.beats.first(), rand())
                if (j != null) { go(ctx, j.x + (rand() - 0.5f) * 6f, j.y + rand() * 3f, j.activity ?: p.workActivity, 15f + rand() * 15f, j.label, "Off to help beautify the island"); return }
            }
            go(ctx, p.workX + (rand() - 0.5f) * 3f, p.workY, p.workActivity, 20f + rand() * 25f, p.workLabel, "Heading to work")
            return
        }
        if (atWork) { atWork = false; errands = 1 + (rand() * 3).toInt() }
        errands--
        // Now and then, those without a project go home or to the Sanctuary to rest.
        if (p.projectId == null && rand() < 0.15f) {
            go(ctx, p.homeX, p.homeY, Activity.IDLE, 6f + rand() * 8f, "Resting at home", "Walking home"); return
        }
        // Phase 7: festivals draw everyone to the plazas; after rain, Builders and Engineers inspect.
        ctx.festival?.let { f ->
            if (rand() < 0.45f) ctx.festivalSpot(rand())?.let { sp ->
                go(ctx, sp.x + (rand() - 0.5f) * 14f, sp.y + (rand() - 0.5f) * 6f, Activity.STORY, 6f + rand() * 10f, "Celebrating the $f", "Off to the $f")
                return
            }
        }
        if (ctx.afterRain && p.roleId in INSPECTORS && rand() < 0.5f) {
            ctx.inspectSpot(rand())?.let { sp ->
                go(ctx, sp.x + (rand() - 0.5f) * 4f, sp.y + rand() * 2f, Activity.LOOK, 5f + rand() * 6f,
                    "Inspecting ${sp.label.lowercase().removePrefix("the ")} after the rain", "Checking the drains after the rain")
                return
            }
        }
        val beat = p.beats[(rand() * p.beats.size).toInt().coerceIn(0, p.beats.lastIndex)]
        if (p.beautify && rand() < 0.75f) {
            ctx.job(beat, rand())?.let { j ->
                go(ctx, j.x + (rand() - 0.5f) * 6f, j.y + rand() * 3f, j.activity ?: Activity.TEND, 6f + rand() * 10f, j.label, "Off to help beautify the island")
                return
            }
        }
        val spot = ctx.pick(beat, rand()) ?: run { go(ctx, p.workX, p.workY, p.workActivity, 15f, p.workLabel, "Heading to work"); return }
        go(
            ctx, spot.x + (rand() - 0.5f) * 10f, spot.y + rand() * 4f, Crowd.beatActivity(beat, p.roleId),
            5f + rand() * 9f, spot.label, "On the way: ${spot.label.replaceFirstChar { it.lowercase() }}",
        )
    }

    fun chat(with: Roamer, seconds: Float) {
        state = State.CHAT
        partner = with.citizenId
        remaining = seconds
        cooldown = 18f + rand() * 14f
        facingLeft = with.x < x
        doing = "Exchanging ideas"
    }

    fun step(dt: Float, t: Float, ctx: RoamContext) {
        cooldown -= dt
        carrying = false
        when (state) {
            State.MOVE -> {
                moving = true; working = false
                var left = speed * dt
                while (left > 0f && seg * 2 + 1 < path.size) {
                    val x0 = path[seg * 2 - 2]; val y0 = path[seg * 2 - 1]
                    val x1 = path[seg * 2]; val y1 = path[seg * 2 + 1]
                    val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
                    if (segPos + left < len) {
                        segPos += left; left = 0f
                        val f = if (len > 0f) segPos / len else 1f
                        x = x0 + (x1 - x0) * f; y = y0 + (y1 - y0) * f
                        if (abs(x1 - x0) > 0.2f) facingLeft = x1 < x0
                    } else {
                        left -= len - segPos; segPos = 0f; seg++
                        x = x1; y = y1
                    }
                }
                if (seg * 2 + 1 >= path.size) stay(x, y, arriveActivity, arriveDwell, arriveLabel)
            }
            State.STAY -> {
                remaining -= dt
                stayT += dt
                working = true
                when (activity) {
                    Activity.CARRY -> {
                        // Shuttle materials between the pile and the work.
                        val s = (stayT / 4f) % 2f
                        val k = if (s < 1f) s else 2f - s
                        x = stayX + 14f * k; y = stayY + 3f * k
                        moving = true; facingLeft = s >= 1f; carrying = s < 1f
                    }
                    Activity.IDLE, Activity.LOOK -> {
                        // Amble about, pausing to look around.
                        val a = stayT * 0.3f + phase * 6.28f
                        val r = if (activity == Activity.LOOK) 4f else 7f
                        x = stayX + r * sin(a); y = stayY + r * 0.5f * sin(a * 0.7f)
                        moving = sin(a * 0.5f) > -0.3f
                        facingLeft = sin(a + 1.57f) < 0f
                    }
                    else -> {
                        val sway = sin(stayT * 0.25f + phase * 6.28f)
                        x = stayX + if (sway > 0.85f) 3f else 0f; y = stayY
                        moving = false
                        facingLeft = phase > 0.5f
                    }
                }
                if (remaining <= 0f) { x = stayX; y = stayY; decide(ctx) }
            }
            State.CHAT -> {
                remaining -= dt
                moving = false; working = false
                if (remaining <= 0f) {
                    partner = -1
                    if (seg * 2 + 1 < path.size) { state = State.MOVE; doing = walkLabel } else decide(ctx)
                }
            }
        }
        frame = if (moving) (floor(t * 5f + phase * 10f).toInt() and 1) else 0
    }

    private fun abs(f: Float) = if (f < 0f) -f else f
}

/** A tiny spark where two roles met and swapped an idea. */
class Spark(val x: Float, val y: Float, var age: Float, val life: Float)

/** All roamers on the island. Main thread only: stepped once per frame. */
class Roaming {
    val roamers = LinkedHashMap<Long, Roamer>()
    val sparks = ArrayList<Spark>()
    var ctx: RoamContext? = null
        private set

    /** Take in new plans (a world tick or a replanned town) without making anyone jump. */
    fun update(context: RoamContext, plans: List<CitizenPlan>) {
        val fresh = ctx == null
        ctx = context
        val seen = HashSet<Long>()
        for (p in plans) {
            seen += p.citizenId
            val r = roamers[p.citizenId]
            if (r == null) Roamer(p).also { roamers[p.citizenId] = it; it.place(context) }
            else r.plan = p
        }
        roamers.keys.retainAll(seen)
        if (fresh) sparks.clear()
    }

    private val grid = HashMap<Int, MutableList<Roamer>>()

    fun step(dt0: Float, t: Float) {
        val c = ctx ?: return
        val dt = dt0.coerceIn(0f, 0.1f)
        for (r in roamers.values) r.step(dt, t, c)

        // Different roles crossing paths stop for a quick exchange of ideas.
        grid.values.forEach { it.clear() }
        for (r in roamers.values) {
            if (r.state != Roamer.State.MOVE || r.cooldown > 0f) continue
            val key = (r.x / 6f).toInt() * 4096 + (r.y / 6f).toInt()
            val cell = grid.getOrPut(key) { ArrayList() }
            var met: Roamer? = null
            for (o in cell) if (o.roleId != r.roleId && o.state == Roamer.State.MOVE && o.cooldown <= 0f) {
                val dx = o.x - r.x
                val dy = o.y - r.y
                if (dx * dx + dy * dy < 16f) { met = o; break }
            }
            if (met != null) {
                if (r.rand() < 0.6f) {
                    val secs = 1f + r.rand()
                    r.chat(met, secs)
                    met.chat(r, secs)
                    sparks += Spark((r.x + met.x) / 2f, (r.y + met.y) / 2f - 5f, 0f, secs)
                } else {
                    r.cooldown = 6f; met.cooldown = 6f
                }
            } else cell += r
        }
        val it = sparks.iterator()
        while (it.hasNext()) { val s = it.next(); s.age += dt; if (s.age > s.life) it.remove() }
    }

    fun nearest(wx: Float, wy: Float, r: Float): Roamer? {
        var best: Roamer? = null
        var bestD = r * r
        for (o in roamers.values) {
            val dx = o.x - wx
            val dy = (o.y - 2.5f) - wy
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = o }
        }
        return best
    }
}

/** Phase 7: who walks out to check bridges and drains after rain. */
private val INSPECTORS = setOf(
    com.deanxworld.domain.catalog.RoleCatalog.BUILDER, com.deanxworld.domain.catalog.SynthesisCatalog.ENGINEER,
    com.deanxworld.domain.catalog.SynthesisCatalog.ARCHITECT, com.deanxworld.domain.catalog.SynthesisCatalog.CIVIC_PLANNER,
    com.deanxworld.domain.catalog.SynthesisCatalog.MECHANICAL_ENGINEER, com.deanxworld.domain.catalog.SynthesisCatalog.ELECTRICAL_ENGINEER,
)
