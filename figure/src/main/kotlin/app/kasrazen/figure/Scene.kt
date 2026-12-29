package app.kasrazen.figure

import kotlin.math.cos
import kotlin.math.sin

/** What a shape is, so the app can pick colours from its theme. */
enum class Tone {
    BODY, BODY_FAR, WORK, WORK_FAR, ASSIST, ASSIST_FAR, HEAD,
    PROP, PROP_SIDE, FLOOR, FLOOR_LINE, SHADOW, WATER, STRAP,
}

/** Flat drawing primitives in screen pixels, already sorted back to front. */
sealed interface Prim { val depth: Float }
class Seg(val ax: Float, val ay: Float, val bx: Float, val by: Float, val r: Float, val tone: Tone, override val depth: Float, val wet: Boolean = false) : Prim
class Ball(val x: Float, val y: Float, val r: Float, val tone: Tone, override val depth: Float, val wet: Boolean = false) : Prim
class Poly(val xs: FloatArray, val ys: FloatArray, val tone: Tone, override val depth: Float) : Prim
class Line(val ax: Float, val ay: Float, val bx: Float, val by: Float, val w: Float, val tone: Tone, override val depth: Float) : Prim

/** Which body parts a set of muscles lights up. */
enum class Part { CHEST, ABS, SHOULDER, UPPER_ARM, FOREARM, HIPS, THIGH, SHIN }

object Muscles {
    private val map = mapOf(
        "pectoralis" to listOf(Part.CHEST), "traps_lats" to listOf(Part.CHEST),
        "deltoids" to listOf(Part.SHOULDER), "triceps" to listOf(Part.UPPER_ARM), "biceps" to listOf(Part.UPPER_ARM),
        "forearms" to listOf(Part.FOREARM), "erector_spinae" to listOf(Part.ABS),
        "obliques" to listOf(Part.ABS), "upper_abs" to listOf(Part.ABS), "lower_abs" to listOf(Part.ABS), "transversus" to listOf(Part.ABS),
        "glutes" to listOf(Part.HIPS), "hamstrings" to listOf(Part.THIGH), "quadriceps" to listOf(Part.THIGH), "calves" to listOf(Part.SHIN),
    )

    /** Part -> 1 (main worker) or 0.5 (helper). */
    fun parts(muscles: Map<String, Float>): Map<Part, Float> {
        val out = HashMap<Part, Float>()
        for ((m, w) in muscles) for (p in map[m].orEmpty()) out[p] = maxOf(out[p] ?: 0f, w)
        return out
    }
}

/** An orbiting camera with an orthographic lens (no perspective squash: the shapes stay true). */
class Camera(val yaw: Float, val tilt: Float) {
    private val cy = cos(rad(yaw)); private val sy = sin(rad(yaw))
    private val ct = cos(rad(tilt)); private val st = sin(rad(tilt))

    /** Camera space: x right, y up, z toward the viewer. */
    fun view(p: V): V {
        val x1 = p.x * cy + p.z * sy
        val z1 = -p.x * sy + p.z * cy
        return V(x1, p.y * ct - z1 * st, z1 * ct + p.y * st)
    }
}

/** Screen fitting: a box in camera space mapped into a w×h viewport. */
class Fit(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float) {
    fun scale(w: Float, h: Float) = minOf(w / (maxX - minX), h / (maxY - minY))

    companion object {
        /** The box that holds the whole loop from this camera, padded a little. */
        fun of(m: Motion, cam: Camera, samples: Int = 36): Fit {
            var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            val loops = if (m.alternate) 2 else 1
            for (i in 0 until samples * loops) {
                val s = Rig.solve(m.poseAt(m.period * i / (samples * loops)))
                val pts = listOf(s.head + V.Y * Dims.HEAD_R, s.chest, s.pelvis) + s.hand + s.toe + s.ankle + s.knee + s.elbow + s.hip
                for (p in pts) {
                    val c = cam.view(p)
                    x0 = minOf(x0, c.x); x1 = maxOf(x1, c.x); y0 = minOf(y0, c.y); y1 = maxOf(y1, c.y)
                }
            }
            // Always show some floor under the feet, and enough room around thin moves.
            y0 = minOf(y0, cam.view(V.ZERO).y) - 0.08f
            val padX = maxOf(0.25f, (x1 - x0) * 0.12f); val padY = maxOf(0.14f, (y1 - y0) * 0.1f)
            val cx = (x0 + x1) / 2; val cyy = (y0 + y1) / 2
            val hw = maxOf((x1 - x0) / 2 + padX, 0.55f); val hh = maxOf((y1 - y0) / 2 + padY, 0.5f)
            return Fit(cx - hw, cx + hw, cyy - hh, cyy + hh)
        }
    }
}

object Scene {
    /**
     * Draws one pose: props, floor and shadow first, then the body's parts back to front.
     * [work] marks the parts doing the work (see [Muscles.parts]).
     */
    fun draw(pose: Pose, props: List<Prop>, cam: Camera, fit: Fit, w: Float, h: Float, work: Map<Part, Float>): List<Prim> {
        val s = Rig.solve(pose)
        val k = fit.scale(w, h)
        val ox = w / 2 - (fit.minX + fit.maxX) / 2 * k
        val oy = h / 2 + (fit.minY + fit.maxY) / 2 * k
        val out = ArrayList<Prim>(64)
        val water = props.filterIsInstance<Prop.Water>().firstOrNull()?.y

        fun sx(c: V) = ox + c.x * k
        fun sy(c: V) = oy - c.y * k
        fun seg(a: V, b: V, r: Float, tone: Tone, bias: Float = 0f) {
            val ca = cam.view(a); val cb = cam.view(b)
            val wet = water != null && (a.y + b.y) / 2 < water
            out += Seg(sx(ca), sy(ca), sx(cb), sy(cb), r * k, tone, (ca.z + cb.z) / 2 + bias, wet)
        }
        fun ball(c: V, r: Float, tone: Tone, bias: Float = 0f) {
            val p = cam.view(c)
            out += Ball(sx(p), sy(p), r * k, tone, p.z + bias, water != null && c.y < water)
        }
        fun line(a: V, b: V, width: Float, tone: Tone, depth: Float? = null) {
            val ca = cam.view(a); val cb = cam.view(b)
            out += Line(sx(ca), sy(ca), sx(cb), sy(cb), width * k, tone, depth ?: ((ca.z + cb.z) / 2))
        }
        fun quad(pts: List<V>, tone: Tone, depth: Float? = null) {
            val c = pts.map { cam.view(it) }
            out += Poly(FloatArray(c.size) { sx(c[it]) }, FloatArray(c.size) { sy(c[it]) }, tone, depth ?: c.map { it.z }.average().toFloat())
        }

        // ---- floor and shadow (always behind everything)
        val joints = listOf(s.pelvis, s.chest, s.head) + s.hand + s.ankle + s.toe + s.knee
        val minX = joints.minOf { it.x }; val maxX = joints.maxOf { it.x }
        if (Prop.Floor in props && water == null) {
            val x0 = minX - 0.9f; val x1 = maxX + 0.9f
            quad(listOf(v(x0, 0, -0.9), v(x1, 0, -0.9), v(x1, 0, 0.9), v(x0, 0, 0.9)), Tone.FLOOR, -1000f)
            var gx = kotlin.math.floor(x0 / 0.3f) * 0.3f
            while (gx <= x1) { line(v(gx, 0, -0.9), v(gx, 0, 0.9), 0.004f, Tone.FLOOR_LINE, -999f); gx += 0.3f }
            // Shadow: the body squashed onto the floor, fading as it rises.
            val lowest = joints.minOf { it.y }
            if (lowest < 1.2f) {
                val sMinZ = joints.minOf { it.z } - 0.08f; val sMaxZ = joints.maxOf { it.z } + 0.08f
                val cx = (minX + maxX) / 2; val cz = (sMinZ + sMaxZ) / 2
                val rx = (maxX - minX) / 2 + 0.1f; val rz = (sMaxZ - sMinZ) / 2
                quad((0 until 20).map { val a = it / 20f * 2 * Math.PI.toFloat(); v(cx + cos(a) * rx, 0.001, cz + sin(a) * rz) }, Tone.SHADOW, -998f)
            }
        }

        // ---- props
        for (p in props) when (p) {
            Prop.Floor -> Unit
            Prop.Band -> line(s.hand[0], s.hand[1], 0.018f, Tone.STRAP)
            is Prop.Wall -> quad(listOf(v(p.x, 0, -0.9), v(p.x, 2.3, -0.9), v(p.x, 2.3, 0.9), v(p.x, 0, 0.9)), Tone.PROP_SIDE, -900f)
            is Prop.Door -> {
                quad(listOf(v(p.x, 0, -0.45), v(p.x, 2.1, -0.45), v(p.x, 2.1, 0.45), v(p.x, 0, 0.45)), Tone.PROP_SIDE, -900f)
                for (side in listOf(-1, 1)) line(v(p.x, p.y, 0.0), s.hand[if (side < 0) 0 else 1], 0.02f, Tone.STRAP)
            }
            is Prop.Bar -> {
                seg(v(p.x, p.y, -0.6), v(p.x, p.y, 0.6), 0.017f, Tone.PROP, -0.05f)
                if (p.posts) for (z in listOf(-0.6f, 0.6f)) seg(v(p.x, 0, z), v(p.x, p.y + 0.05, z), 0.025f, Tone.PROP_SIDE)
            }
            is Prop.Dips -> for (z in listOf(-p.halfGap, p.halfGap)) {
                seg(v(p.x0, p.y, z), v(p.x1, p.y, z), 0.02f, Tone.PROP)
                for (x in listOf(p.x0 + 0.05f, p.x1 - 0.05f)) seg(v(x, 0, z), v(x, p.y, z), 0.02f, Tone.PROP_SIDE)
            }
            is Prop.Rings -> for ((i, z) in listOf(-p.halfGap, p.halfGap).withIndex()) {
                val c = s.hand[i] + v(0, 0.01)
                val pts = (0..12).map { val a = it / 12f * 2 * Math.PI.toFloat(); c + v(cos(a) * 0.085, sin(a) * 0.085) }
                for (j in 0 until 12) line(pts[j], pts[j + 1], 0.016f, Tone.PROP)
                line(c + v(0, 0.085), v(p.x, p.top, z), 0.012f, Tone.STRAP)
            }
            is Prop.Block -> {
                // Blocks sit under or behind the body: keep them behind it, sides back to front, top last.
                val bottom = if (p.legs) p.y - 0.05f else 0f
                val c = listOf(
                    v(p.x0, bottom, p.z0), v(p.x1, bottom, p.z0), v(p.x1, bottom, p.z1), v(p.x0, bottom, p.z1),
                    v(p.x0, p.y, p.z0), v(p.x1, p.y, p.z0), v(p.x1, p.y, p.z1), v(p.x0, p.y, p.z1),
                )
                val faces = listOf(listOf(c[0], c[1], c[5], c[4]), listOf(c[3], c[2], c[6], c[7]), listOf(c[0], c[3], c[7], c[4]), listOf(c[1], c[2], c[6], c[5]))
                for (f in faces) quad(f, Tone.PROP_SIDE, -600f + f.map { cam.view(it).z }.average().toFloat())
                quad(listOf(c[4], c[5], c[6], c[7]), Tone.PROP, -550f)
                if (p.legs) for (x in listOf(p.x0 + 0.04f, p.x1 - 0.04f)) for (z in listOf(p.z0 + 0.04f, p.z1 - 0.04f)) seg(v(x, 0, z), v(x, bottom, z), 0.02f, Tone.PROP_SIDE, 0f)
            }
            is Prop.Water -> quad(listOf(v(minX - 1.2, p.y, -1.0), v(maxX + 1.2, p.y, -1.0), v(maxX + 1.2, p.y, 1.0), v(minX - 1.2, p.y, 1.0)), Tone.WATER, -900f)
            is Prop.Bag -> { seg(v(p.x, 0.75, 0), v(p.x, 1.6, 0), 0.17f, Tone.PROP_SIDE); line(v(p.x, 1.6, 0), v(p.x, 2.4, 0), 0.01f, Tone.STRAP) }
            is Prop.Handles -> for (z in listOf(-p.halfGap, p.halfGap)) {
                seg(v(p.x - 0.12, p.y, z), v(p.x + 0.12, p.y, z), 0.016f, Tone.PROP)
                for (x in listOf(p.x - 0.11f, p.x + 0.11f)) seg(v(x, 0, z), v(x, p.y, z), 0.012f, Tone.PROP_SIDE)
            }
            is Prop.Strap -> for (hnd in s.hand) line(p.from, hnd, 0.018f, Tone.STRAP)
            is Prop.Pole -> if (p.rope) line(v(p.x, 0.12, 0), v(p.x, 3.0, 0), 0.02f, Tone.STRAP) else seg(v(p.x, 0, p.z), v(p.x, 2.4, p.z), 0.025f, Tone.PROP, -0.3f)
            is Prop.Slope -> quad(listOf(v(Prop.Slope.FOOT, 0, -0.5), v(1.3, p.at(1.3f), -0.5), v(1.3, p.at(1.3f), 0.5), v(Prop.Slope.FOOT, 0, 0.5)), Tone.PROP_SIDE, -900f)
            is Prop.Cone -> seg(v(p.x, 0, p.z), v(p.x, p.h, p.z), 0.04f, Tone.PROP)
            is Prop.Tether -> line(p.from, s.pelvis, 0.018f, Tone.STRAP)
            is Prop.Towels -> for ((i, hnd) in s.hand.withIndex()) if (p.side == 0 || p.side == i * 2 - 1) line(v(0, p.y, hnd.z), hnd, 0.02f, Tone.STRAP)
            // The outline shows what is held as a line between the hands.
            is Prop.Gear -> if (p.kit in setOf(Kit.WHEEL, Kit.TOWEL, Kit.BOARD, Kit.PLATE)) line(s.hand[0], s.hand[1], 0.03f, Tone.PROP)
        }

        // ---- body
        val farArm = if (cam.view(s.shoulder[0]).z < cam.view(s.shoulder[1]).z) 0 else 1
        val farLeg = if (cam.view(s.hip[0]).z < cam.view(s.hip[1]).z) 0 else 1
        fun tone(part: Part, far: Boolean): Tone {
            val w = work[part] ?: 0f
            return when {
                w >= 1f -> if (far) Tone.WORK_FAR else Tone.WORK
                w >= 0.5f -> if (far) Tone.ASSIST_FAR else Tone.ASSIST
                else -> if (far) Tone.BODY_FAR else Tone.BODY
            }
        }
        // Torso: pelvis block, belly, ribcage, shoulders.
        seg(s.hip[0], s.hip[1], 0.085f, tone(Part.HIPS, false), -0.02f)
        seg(s.pelvis, s.mid, 0.105f, tone(Part.ABS, false))
        seg(s.mid, s.chest - (s.chest - s.mid).norm() * 0.02f, 0.125f, tone(Part.CHEST, false), 0.01f)
        seg(s.shoulder[0], s.shoulder[1], 0.05f, tone(Part.CHEST, false), 0.005f)
        seg(s.chest, s.head, 0.04f, Tone.BODY)
        ball(s.head, Dims.HEAD_R, Tone.HEAD)
        ball(s.face, 0.032f, Tone.HEAD, 0.02f)
        for (i in 0..1) {
            val fa = i == farArm; val fl = i == farLeg
            ball(s.shoulder[i], 0.056f, tone(Part.SHOULDER, fa), 0.01f)
            seg(s.shoulder[i], s.elbow[i], 0.043f, tone(Part.UPPER_ARM, fa))
            ball(s.elbow[i], 0.04f, tone(Part.UPPER_ARM, fa), 0.005f)
            seg(s.elbow[i], s.wrist[i], 0.036f, tone(Part.FOREARM, fa))
            ball(s.hand[i], if (s.fists) 0.05f else 0.042f, tone(Part.FOREARM, fa), 0.005f)
            seg(s.hip[i], s.knee[i], 0.066f, tone(Part.THIGH, fl))
            ball(s.knee[i], 0.054f, tone(Part.THIGH, fl), 0.005f)
            seg(s.knee[i], s.ankle[i], 0.05f, tone(Part.SHIN, fl))
            seg(s.ankle[i], s.toe[i], 0.036f, tone(Part.SHIN, fl), 0.004f)
        }
        out.sortBy { it.depth }
        return out
    }

}
