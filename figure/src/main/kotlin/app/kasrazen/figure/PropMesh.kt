package app.kasrazen.figure

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The scene's equipment as lit triangles, rebuilt each frame because bands, straps and rings follow the hands. */
class PropMesh {
    /** Position, normal, tint: 0 frame, 1 dark side surfaces, 2 band and straps. */
    var buffer: FloatBuffer = room(2048); private set
    var count = 0; private set

    private fun room(vertices: Int) = ByteBuffer.allocateDirect(vertices * FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private fun vertex(p: V, n: V, tint: Float) {
        if (buffer.remaining() < FLOATS) buffer = room(buffer.capacity() / FLOATS * 2).also { buffer.flip(); it.put(buffer) }
        buffer.put(p.x).put(p.y).put(p.z).put(n.x).put(n.y).put(n.z).put(tint)
        count++
    }

    private fun quad(a: V, b: V, c: V, d: V, n: V, tint: Float) {
        vertex(a, n, tint); vertex(b, n, tint); vertex(c, n, tint)
        vertex(a, n, tint); vertex(c, n, tint); vertex(d, n, tint)
    }

    private fun box(lo: V, hi: V, tint: Float) {
        fun p(x: Int, y: Int, z: Int) = V(if (x > 0) hi.x else lo.x, if (y > 0) hi.y else lo.y, if (z > 0) hi.z else lo.z)
        for (s in 0..1) {
            val k = s * 2f - 1f
            quad(p(s, 0, 0), p(s, 1, 0), p(s, 1, 1), p(s, 0, 1), V.X * k, tint)
            quad(p(0, s, 0), p(1, s, 0), p(1, s, 1), p(0, s, 1), V.Y * k, tint)
            quad(p(0, 0, s), p(1, 0, s), p(1, 1, s), p(0, 1, s), V.Z * k, tint)
        }
    }

    private fun tube(a: V, b: V, r: Float, tint: Float, caps: Boolean = true) {
        val d = (b - a).norm()
        if (d.len < .5f) return
        val x = (d cross (if (abs(d.y) < .9f) V.Y else V.X)).norm()
        val y = d cross x
        var from = x
        for (i in 1..SIDES) {
            val t = i * 2f * Math.PI.toFloat() / SIDES
            val to = x * cos(t) + y * sin(t)
            vertex(a + from * r, from, tint); vertex(b + from * r, from, tint); vertex(b + to * r, to, tint)
            vertex(a + from * r, from, tint); vertex(b + to * r, to, tint); vertex(a + to * r, to, tint)
            if (caps) {
                vertex(a, -d, tint); vertex(a + from * r, -d, tint); vertex(a + to * r, -d, tint)
                vertex(b, d, tint); vertex(b + from * r, d, tint); vertex(b + to * r, d, tint)
            }
            from = to
        }
    }

    private fun ring(centre: V, radius: Float, tint: Float, across: V = V.X, up: V = V.Y) {
        fun at(i: Int) = (i * 2f * Math.PI.toFloat() / 20).let { centre + across * (sin(it) * radius) - up * (cos(it) * radius) }
        for (i in 0 until 20) tube(at(i), at(i + 1), .014f, tint, caps = false)
    }

    /** [cam] decides whether a wall or door would stand between the viewer and the figure. If so it is left out.
     * [tall] is the figure's height against the rig's: doors and walls are not made to measure. [phase] is how far
     * through its loop the demo is, for a turning rope. */
    fun update(props: List<Prop>, skin: Skin, figureX: Float, cam: Camera, tall: Float = 1f, phase: Float = 0f) {
        val grips = skin.grips; val hipWidth = skin.hipWidth
        fun inFront(x: Float) = cam.view(V.X).z * (if (x > figureX) 1f else -1f) > .12f
        buffer.clear(); count = 0
        for (p in props) when (p) {
            Prop.Floor, is Prop.Water -> Unit // Water is see-through and drawn last: [surface].
            Prop.Band -> {
                val along = (grips[1] - grips[0]).norm()
                tube(grips[0] - along * .09f, grips[1] + along * .09f, .008f, 2f)
            }
            is Prop.Wall -> if (!inFront(p.x)) {
                val back = if (figureX < p.x) .07f else -.07f
                box(V(minOf(p.x, p.x + back), 0f, -.55f), V(maxOf(p.x, p.x + back), 2.3f / tall, .55f), 1f)
            }
            is Prop.Door -> {
                if (!inFront(p.x)) box(V(p.x, 0f, -.42f), V(p.x + .05f, 2.05f / tall, .42f), 1f)
                val knob = V(p.x - .05f, p.y, 0f)
                tube(knob, V(p.x, p.y, 0f), .018f, 0f)
                for (g in grips) tube(knob, g + (g - knob).norm() * .05f, .009f, 2f)
            }
            is Prop.Bar -> {
                tube(v(p.x, p.y, -.62), v(p.x, p.y, .62), Skin.BAR, 0f)
                if (p.posts) for (z in floatArrayOf(-.6f, .6f)) tube(v(p.x, 0, z), v(p.x, p.y + .03, z), .022f, 0f)
            }
            is Prop.Dips -> for (z in Hands.gap(p.halfGap, hipWidth).let { floatArrayOf(-it, it) }) {
                tube(v(p.x0, p.y, z), v(p.x1, p.y, z), Skin.BAR, 0f)
                for (x in floatArrayOf(p.x0 + .05f, p.x1 - .05f)) tube(v(x, 0, z), v(x, p.y, z), .016f, 0f)
            }
            is Prop.Handles -> for (z in Hands.gap(p.halfGap, hipWidth).let { floatArrayOf(-it, it) }) {
                tube(v(p.x - .13, p.y, z), v(p.x + .13, p.y, z), Skin.BAR, 0f)
                for (x in floatArrayOf(p.x - .11f, p.x + .11f)) tube(v(x, 0, z), v(x, p.y, z), .013f, 0f)
            }
            is Prop.Rings -> for (g in if (p.one) listOf(grips.minBy { it.y }) else grips.toList()) {
                val centre = g + V.Y * .10f
                ring(centre, .10f, 0f)
                tube(centre + V.Y * .10f, V(p.x, p.top, g.z), .007f, 2f)
            }
            is Prop.Block -> p.fitted(hipWidth).let { p -> if (p.legs) {
                box(V(p.x0, p.y - .045f, p.z0), V(p.x1, p.y, p.z1), 1f)
                for (x in floatArrayOf(p.x0 + .05f, p.x1 - .05f)) for (z in floatArrayOf(p.z0 + .05f, p.z1 - .05f)) tube(v(x, 0, z), v(x, p.y - .045f, z), .02f, 0f)
            } else box(V(p.x0, 0f, p.z0), V(p.x1, p.y, p.z1), 1f) }
            is Prop.Bag -> { tube(v(p.x, .75, 0), v(p.x, 1.6, 0), .17f, 1f); tube(v(p.x, 1.6, 0), v(p.x, 2.5, 0), .008f, 2f) }
            is Prop.Strap -> if (p.ring) {
                val held = (grips[0] + grips[1]) * .5f; val up = (p.from - held).norm()
                val centre = held + up * .10f
                ring(centre, .10f, 0f, (V.X - up * (V.X dot up)).norm(), up)
                tube(centre + up * .10f, p.from, .009f, 2f)
            } else for (g in grips) tube(p.from, g + (g - p.from).norm() * .05f, .009f, 2f)
            is Prop.Slope -> {
                val top = 1.3f; val y = p.at(top); val w = .5f; val lo = Prop.Slope.FOOT
                val n = V(-p.grade, 1f, 0f).norm()
                quad(v(lo, 0, -w), v(lo, 0, w), v(top, y, w), v(top, y, -w), n, 1f)
                quad(v(top, 0, -w), v(top, y, -w), v(top, y, w), v(top, 0, w), V.X, 1f)
                for (z in floatArrayOf(-w, w)) { val out = V(0f, 0f, if (z < 0) -1f else 1f); vertex(v(lo, 0, z), out, 1f); vertex(v(top, y, z), out, 1f); vertex(v(top, 0, z), out, 1f) }
            }
            is Prop.Cone -> {
                box(v(p.x - .075, 0, p.z - .075), v(p.x + .075, .012, p.z + .075), 2f)
                for (i in 0 until SIDES) {
                    fun at(k: Int) = (k * 2f * Math.PI.toFloat() / SIDES).let { V(cos(it), 0f, sin(it)) }
                    val a = at(i); val b = at(i + 1); val tip = v(p.x, p.h, p.z); val foot = v(p.x, .01, p.z)
                    vertex(foot + a * .055f, a, 2f); vertex(tip + a * .012f, a, 2f); vertex(tip + b * .012f, b, 2f)
                    vertex(foot + a * .055f, a, 2f); vertex(tip + b * .012f, b, 2f); vertex(foot + b * .055f, b, 2f)
                }
            }
            is Prop.Tether -> tube(p.from, skin.back - V.Y * .10f, .012f, 2f)
            is Prop.Towels -> for ((i, g) in grips.withIndex()) if (p.side == 0 || p.side == i * 2 - 1) {
                for (x in floatArrayOf(-.018f, .018f)) tube(V(x, p.y + .015f, g.z), g + V(x * .3f, -.02f, 0f), .013f, 2f)
                tube(g + V.Y * .03f, g - V.Y * .13f, .020f, 2f)
            }
            is Prop.Gear -> gear(p.kit, skin, (phase * p.turns) % 1f)
            is Prop.Pole -> if (p.rope) tube(v(p.x, .12, 0), v(p.x, 3.2, 0), .016f, 2f) else tube(v(p.x, 0, p.z), v(p.x, 2.4, p.z), .022f, 0f)
        }
        buffer.flip()
    }

    private fun plate(c: V, way: V, r: Float, thick: Float = .03f) {
        tube(c - way * (thick * .5f), c + way * (thick * .5f), r, 1f)
        tube(c - way * (thick * .5f + .004f), c + way * (thick * .5f + .004f), r * .28f, 0f)
    }

    private fun gear(kit: Kit, skin: Skin, phase: Float) {
        val (l, r) = skin.grips; val mid = (l + r) * .5f
        when (kit) {
            Kit.WHEEL -> {
                // One hand on the axle, or both.
                val one = abs(l.x - r.x) > .15f
                val c = if (one) (if (l.x > r.x) l else r).let { it - V.Z * (.075f * if (it.z < 0) -1f else 1f) } else mid
                val reach = if (one) .11f else abs(l.z - r.z) * .5f + .06f
                tube(c - V.Z * reach, c + V.Z * reach, .013f, 0f)
                tube(c - V.Z * .022f, c + V.Z * .022f, Hands.WHEEL, 1f)
                tube(c - V.Z * .026f, c + V.Z * .026f, Hands.WHEEL * .62f, 2f)
            }
            Kit.TOWEL -> { val along = (r - l).norm(); tube(l - along * .15f, r + along * .15f, .023f, 2f) }
            Kit.BOARD -> box(mid + v(-.20, -.034, -.15), mid + v(.19, -.008, .15), 2f)
            Kit.ROPE -> {
                // Under the feet when they are in the air, half way through the loop.
                val turn = (phase - .5f) * 2f * Math.PI.toFloat()
                val way = V(sin(turn), -cos(turn), 0f)
                fun at(k: Int): V { val u = k / ROPE.toFloat(); val bow = sin(u * Math.PI.toFloat()); return lerp(l, r, u) + way * ((mid.y - .035f) * bow.toDouble().pow(.55).toFloat()) + (r - l) * ((u - .5f) * .5f * bow) }
                for (k in 0 until ROPE) tube(at(k), at(k + 1), .008f, 2f, caps = false)
                for (g in arrayOf(l, r)) tube(g - V.Z * .05f, g + V.Z * .05f, .016f, 0f)
            }
            Kit.PLATE -> plate(mid, V.X, .115f)
            Kit.FEET_WEIGHT -> {
                // Ankle weights: a thick cuff round each lower shin.
                for (i in 0..1) skin.soles[i].let { a -> tube(a + skin.shins[i] * .04f, a + skin.shins[i] * .13f, skin.ankle + .016f, 2f); tube(a + skin.shins[i] * .06f, a + skin.shins[i] * .11f, skin.ankle + .021f, 1f) }
            }
            Kit.FINGERTIPS, Kit.TWO_FINGERS, Kit.DIAMOND -> Unit // Ways to stand on the hands, not things.
            Kit.BACK_PLATE -> plate(skin.back + skin.backWay * .018f, skin.backWay, .13f)
            Kit.HAND_TOWELS -> for (g in skin.grips) if (g.y < .2f) box(V(g.x - .11f, .001f, g.z - .09f), V(g.x + .15f, .010f, g.z + .09f), 2f)
            Kit.FOOT_TOWELS -> for (a in skin.soles) if (a.y < .25f) box(V(a.x - .12f, .001f, a.z - .08f), V(a.x + .12f, .010f, a.z + .08f), 2f)
            Kit.FOOT_RINGS -> for (a in skin.soles) { ring(a + V.Y * .03f, .10f, 0f); tube(a + V.Y * .13f, V(a.x, 1.9f, a.z), .007f, 2f) }
        }
    }

    /** The water's surface, wide enough to run past the picture's edges. */
    fun surface(y: Float) {
        buffer.clear(); count = 0
        quad(V(-4f, y, -1.6f), V(4f, y, -1.6f), V(4f, y, 1.6f), V(-4f, y, 1.6f), V.Y, 2f)
        buffer.flip()
    }

    companion object {
        const val FLOATS = 7
        private const val SIDES = 12
        private const val ROPE = 22
    }
}
