package app.kasrazen.figure

import app.kasrazen.figure.B.key
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Running, marching and skipping on the spot over moving ground, worked out the way a stride works: a foot on the
 * ground travels back with it, rolls from heel to toe and pushes off; the hips are lowest over a loaded leg and highest
 * in the air; the free leg folds, comes through and reaches by its joint angles. Position and speed both match where
 * the foot lands and leaves, so nothing jerks. Real pace, angles in degrees.
 */
internal class Stride(
    /** Seconds for a step with each leg. */
    val period: Float,
    /** How fast the ground passes, m/s. */
    val speed: Float,
    /** The part of the cycle each foot spends on the ground, and how far ahead of the hips it lands, m. */
    val ground: Float, val reach: Float,
    /** The free leg from push-off (0) to landing (1): time, thigh forward of straight down, knee bend, toes up from square to the shin. */
    val swing: List<Knot>,
    /** Height of the pelvis over a loaded leg, and how much higher it gets. */
    val low: Float, val rise: Float,
    val lean: Float,
    /** Upper arm: its middle angle and swing either way, and the elbow's bend. */
    val arm: Float, val armSwing: Float, val elbow: Float = 92f,
    /** Toes up when landing, heel up when leaving. */
    val land: Float = 8f, val push: Float = 52f,
    /** Skipping: a hop on the same foot half way through its time on the ground. */
    val hop: Boolean = false,
) {
    class Knot(val at: Float, val thigh: Float, val knee: Float, val toes: Float = 0f)
    /** A leg at one moment: thigh, knee and toe angles, the last from square to the shin. */
    private class Leg(val thigh: Float, val knee: Float, val toes: Float)

    private fun smooth(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun turn(x: Float, y: Float, deg: Float): V { val c = cos(rad(deg)); val s = sin(rad(deg)); return v(x * c - y * s, x * s + y * c) }
    private fun deg(r: Float) = r * 180f / PI.toFloat()

    /** Pelvis height: a dip for every contact, twice a cycle, or four times when skipping. */
    private fun height(a: Float): Float {
        val beats = if (hop) 4 else 2; val middle = if (hop) ground * HOP / 2 else ground / 2
        return low + rise * .5f * (1 - cos(2 * PI.toFloat() * beats * (a - middle)))
    }

    private fun hip(a: Float) = v(0, height(a)) - Frame.of(lean, 0f, 0f).u * Dims.HIP_DROP

    /** The ankle and the foot's tilt (toes up) at [s], 0 to 1 through the time on the ground. */
    private fun stance(s: Float): Pair<V, Float> {
        val way = speed * period * ground
        val x: Float; val tilt: Float; var up = 0f
        if (hop) {
            val d = way * HOP
            when {
                s < HOP -> { val k = s / HOP; x = reach - d * k; tilt = land * (1 - smooth(k / .4f)) - 30f * ((k - .5f) / .5f).coerceIn(0f, 1f).let { it * it } }
                s < 1 - HOP -> {
                    // In the air: back to where it left the ground, matching the ground's speed at both ends.
                    val w = 1 - 2 * HOP; val k = (s - HOP) / w; val m = -way * w
                    x = hermite(reach - d, reach, m, m, k); up = .035f * sin(PI.toFloat() * k).let { it * it }; tilt = -30f + 24f * smooth(k)
                }
                else -> { val k = (s - 1 + HOP) / HOP; x = reach - d * k; tilt = -6f * (1 - smooth(k / .3f)) - push * ((k - .45f) / .55f).coerceIn(0f, 1f).let { it * it } }
            }
        } else {
            x = reach - way * s
            tilt = land * (1 - smooth(s / .24f)) - push * ((s - .48f) / .52f).coerceIn(0f, 1f).let { it * it }
        }
        // A tilted foot stands on its heel or its toes, and turns about them.
        val pivot = if (tilt > 0) -.05f else .185f
        val ankle = v(x + pivot, 0) + turn(-pivot, Dims.ANKLE_H, tilt)
        return ankle + v(0, up) to tilt
    }

    /** Joint angles that put the ankle there. */
    private fun solve(hip: V, ankle: V, tilt: Float): Leg {
        val d = ankle - hip; val len = sqrt(d.x * d.x + d.y * d.y).coerceAtMost(Dims.LEG * .999f)
        val a = Dims.THIGH; val b = Dims.SHIN
        val knee = 180f - deg(acos(((a * a + b * b - len * len) / (2 * a * b)).coerceIn(-1f, 1f)))
        val thigh = deg(atan2(d.x, -d.y)) + deg(acos(((a * a + len * len - b * b) / (2 * a * len)).coerceIn(-1f, 1f)))
        return Leg(thigh, knee, tilt - (thigh - knee))
    }

    private fun grounded(s: Float) = stance(s).let { (ankle, tilt) -> solve(hip(s * ground), ankle, tilt) }

    private fun hermite(p0: Float, p1: Float, m0: Float, m1: Float, k: Float): Float {
        val k2 = k * k; val k3 = k2 * k
        return (2 * k3 - 3 * k2 + 1) * p0 + (k3 - 2 * k2 + k) * m0 + (3 * k2 - 2 * k3) * p1 + (k3 - k2) * m1
    }

    /** The free leg's curve: through the knots, leaving and landing at the angles and speeds of the foot on the ground. */
    private class Curve(val t: FloatArray, val y: FloatArray, start: Float, end: Float) {
        val m = FloatArray(t.size) { i ->
            when (i) {
                0 -> start; t.lastIndex -> end
                else -> { val a = (y[i] - y[i - 1]) / (t[i] - t[i - 1]); val b = (y[i + 1] - y[i]) / (t[i + 1] - t[i])
                    // Weighted, and flat at a turning point, so the curve never overshoots a knot.
                    if (a * b <= 0) 0f else { val h0 = t[i] - t[i - 1]; val h1 = t[i + 1] - t[i]; 3 * (h0 + h1) / ((2 * h1 + h0) / a + (h1 + 2 * h0) / b) } }
            }
        }
    }
    private fun Curve.at(x: Float): Float {
        var i = 0; while (i < t.size - 2 && x > t[i + 1]) i++
        val h = t[i + 1] - t[i]
        return hermite(y[i], y[i + 1], m[i] * h, m[i + 1] * h, (x - t[i]) / h)
    }

    private val free: List<Curve> = run {
        val e = .004f; val scale = (1 - ground) / ground
        val leave = grounded(1f); val before = grounded(1 - e); val touch = grounded(0f); val after = grounded(e)
        val t = floatArrayOf(0f) + swing.map { it.at } + 1f
        fun curve(knot: (Knot) -> Float, leg: (Leg) -> Float) =
            Curve(t, floatArrayOf(leg(leave)) + swing.map(knot) + leg(touch), (leg(leave) - leg(before)) / e * scale, (leg(after) - leg(touch)) / e * scale)
        listOf(curve({ it.thigh }, { it.thigh }), curve({ it.knee }, { it.knee }), curve({ it.toes }, { it.toes }))
    }

    private fun leg(a: Float): Leg =
        if (a < ground) grounded(a / ground) else ((a - ground) / (1 - ground)).let { k -> Leg(free[0].at(k), free[1].at(k).coerceAtLeast(2f), free[2].at(k)) }

    /** When the thigh is furthest forward: the opposite arm is too. */
    private val top = ground + (1 - ground) * swing.maxBy { it.thigh }.at

    /** [a] 0 is the right foot landing, 0.5 the left. [left] gives the left leg a stride of its own. */
    fun pose(a: Float, left: Stride = this): Pose {
        val twist = cos(2 * PI.toFloat() * (a - top))
        // The chest turns a little with the arms; the hips drift over the loaded foot.
        val base = Pose(pelvis = v(0, height(a), .012f * cos(2 * PI.toFloat() * (a - ground / 2))), pitch = lean, yaw = armSwing * .11f * twist, nod = lean * .5f)
        fun side(s: Int): Array<V> {
            val t = if (s > 0) a else (a + .5f) % 1f
            val leg = (if (s > 0) this else left).leg(t); val hip = base.hip(s)
            val shin = leg.thigh - leg.knee
            val z = hip.z * 1.08f
            val ankle = (hip + turn(0f, -Dims.THIGH, leg.thigh) + turn(0f, -Dims.SHIN, shin)).copy(z = z)
            val along = ankle - hip
            val foot = v(.17, -.05).norm() * Dims.FOOT
            val toe = ankle + turn(foot.x, foot.y, shin + leg.toes) + v(0, 0, s * .012f)
            // The arm goes with the other leg.
            val swing = cos(2 * PI.toFloat() * (t - top - .5f)); val upper = arm + armSwing * swing; val fore = upper + elbow + 14f * swing
            val elbowAt = V(0f, 0f, .045f) + turn(0f, -Dims.UPPER_ARM, upper)
            val across = V(0f, 0f, -.030f - .055f * (swing + 1) / 2)
            val reach = elbowAt + turn(0f, -Dims.FOREARM * .97f, fore) + across
            val hand = base.shoulder(s) + base.frame.toWorld(V(reach.x, reach.y, reach.z * s))
            val pole = elbowAt - reach * ((elbowAt dot reach) / (reach dot reach))
            return arrayOf(ankle, toe, hand, pole.norm(), base.frame.toLocal(V(-along.y, along.x, 0f).norm()).copy(z = .03f))
        }
        val r = side(1); val l = side(-1)
        return base.copy(footR = r[0], footL = l[0], toeR = r[1], toeL = l[1], handR = r[2], handL = l[2], elbowPole = r[3], elbowPoleL = l[3], kneePole = r[4], kneePoleL = l[4])
    }

    /** Ground covered in a cycle, m. */
    val length get() = period * speed

    fun keys(say: String = "", left: Stride = this): List<Key> {
        val n = ceil(period / FRAME).toInt()
        return (0 until n).map { key(pose(it / n.toFloat(), left), say, 0f, period / n, Ease.LINEAR) }
    }

    companion object {
        private const val FRAME = 1 / 50f
        /** When skipping, the share of a foot's time on the ground before its hop, and again after. */
        private const val HOP = .42f

        private fun k(at: Double, thigh: Int, knee: Int, toes: Int = 0) = Knot(at.toFloat(), thigh.toFloat(), knee.toFloat(), toes.toFloat())

        fun of(g: Sport.Gait): Stride = when (g) {
            Sport.Gait.JOG -> Stride(.74f, 2.4f, .38f, .20f, listOf(k(.18, -10, 62, -14), k(.40, 12, 84, -8), k(.62, 32, 66, 0), k(.80, 34, 34, 2)), .885f, .065f, 5f, -14f, 25f)
            Sport.Gait.SPRINT -> Stride(.50f, 7.2f, .24f, .28f, listOf(k(.14, -16, 74, -18), k(.32, 12, 116, -8), k(.50, 48, 118, 2), k(.66, 68, 88, 4), k(.84, 52, 34, 2)), .900f, .050f, 9f, -10f, 50f, 96f, land = -8f, push = 58f)
            Sport.Gait.BOUNDS -> Stride(.96f, 2.9f, .24f, .24f, listOf(k(.18, -26, 48, -20), k(.42, 14, 84, -8), k(.62, 62, 88, 2), k(.80, 62, 62, 4)), .850f, .130f, 8f, -8f, 48f, 96f, land = 2f, push = 58f)
            Sport.Gait.HIGH_KNEES -> Stride(.56f, .9f, .40f, .04f, listOf(k(.22, 34, 78, -4), k(.46, 84, 104, 4), k(.62, 84, 98, 4), k(.84, 38, 48, 0)), .905f, .055f, 2f, -10f, 42f, 96f, land = -12f, push = 34f)
            Sport.Gait.BUTT_KICKS -> Stride(.56f, 1.2f, .38f, .05f, listOf(k(.22, -4, 84, -16), k(.46, 6, 126, -14), k(.62, 14, 112, -8), k(.84, 16, 42, -2)), .905f, .050f, 4f, -12f, 26f, land = -12f, push = 40f)
            Sport.Gait.DRIBBLES -> Stride(.60f, .8f, .46f, .07f, listOf(k(.25, 10, 42, -4), k(.50, 27, 58, 2), k(.76, 22, 36, 2)), .915f, .025f, 3f, -12f, 20f, land = 4f, push = 34f)
            Sport.Gait.STRAIGHT -> Stride(.66f, 2.4f, .32f, .18f, listOf(k(.22, -14, 30, 2), k(.46, 20, 40, 10), k(.72, 44, 14, 6)), .905f, .060f, 2f, -10f, 38f, land = -6f, push = 44f)
            Sport.Gait.MARCH -> Stride(1.20f, .55f, .60f, .16f, listOf(k(.24, 30, 72, -4), k(.50, 86, 96, 4), k(.66, 82, 88, 4), k(.86, 36, 34, 2)), .915f, .020f, 2f, -8f, 38f, land = 0f, push = 40f)
            Sport.Gait.B_MARCH -> Stride(1.40f, .50f, .58f, .16f, listOf(k(.20, 34, 74, -4), k(.38, 84, 98, 4), k(.62, 66, 22, 6), k(.84, 36, 14, 4)), .915f, .020f, 1f, -8f, 38f, land = 0f, push = 40f)
            Sport.Gait.A_SKIP -> Stride(1.12f, .9f, .44f, .06f, listOf(k(.24, 34, 80, -4), k(.44, 84, 102, 4), k(.66, 84, 96, 4), k(.87, 34, 42, 0)), .910f, .060f, 2f, -10f, 42f, 96f, land = -8f, push = 38f, hop = true)
            Sport.Gait.B_SKIP -> Stride(1.24f, .9f, .44f, .08f, listOf(k(.20, 34, 80, -4), k(.38, 84, 100, 4), k(.64, 66, 24, 6), k(.86, 34, 16, 4)), .910f, .060f, 1f, -10f, 42f, 96f, land = -8f, push = 38f, hop = true)
            else -> Stride(.70f, 3.1f, .35f, .22f, listOf(k(.16, -14, 64, -16), k(.38, 12, 100, -8), k(.58, 38, 84, 0), k(.76, 44, 48, 2), k(.90, 34, 24, 2)), .885f, .072f, 6f, -12f, 32f)
        }
    }
}
