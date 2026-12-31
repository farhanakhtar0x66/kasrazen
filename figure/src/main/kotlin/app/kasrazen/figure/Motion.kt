package app.kasrazen.figure

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/** How a move eases between two poses. */
enum class Ease { LINEAR, IN_OUT, OUT, IN }

private fun ease(e: Ease, t: Float): Float = when (e) {
    Ease.LINEAR -> t
    Ease.IN_OUT -> (1 - cos(t * PI.toFloat())) / 2
    Ease.OUT -> 1 - (1 - t) * (1 - t)
    Ease.IN -> t * t
}

/**
 * A pose in a loop: stay [hold] seconds, then take [move] seconds to reach the next one.
 * [say] is the caption shown from this key until the next ("Lower, 2 s").
 */
data class Key(val pose: Pose, val hold: Float = 0f, val move: Float = 1f, val say: String = "", val ease: Ease = Ease.IN_OUT)

/** Small things that move with the body: held, worn or slid on. */
enum class Kit { WHEEL, TOWEL, BOARD, ROPE, PLATE, FEET_WEIGHT, BACK_PLATE, HAND_TOWELS, FOOT_TOWELS, FOOT_RINGS, FINGERTIPS, TWO_FINGERS, DIAMOND }

/** Things in the scene. */
sealed interface Prop {
    data object Floor : Prop
    /** A band held between the hands during a shoulder pass-through. */
    data object Band : Prop
    /** A wall facing the figure: the plane x = [x]. */
    data class Wall(val x: Float) : Prop
    /** A bar along z at height [y], [x] forward. */
    data class Bar(val y: Float, val x: Float = 0f, val posts: Boolean = true) : Prop
    /** Two bars along x at height [y], [halfGap] either side. */
    data class Dips(val y: Float, val halfGap: Float = 0.26f, val x0: Float = -0.45f, val x1: Float = 0.45f) : Prop
    /** Rings hanging from [top] down to [y] at x, ±[halfGap]. With [one], a single ring for the lower hand, the other hand being free. */
    data class Rings(val y: Float, val x: Float = 0f, val halfGap: Float = 0.24f, val top: Float = 2.6f, val one: Boolean = false) : Prop
    /** A block (box, bench, chair seat, table): from x0..x1, z0..z1, top at [y]. [legs] draws a table. */
    data class Block(val x0: Float, val x1: Float, val y: Float, val z0: Float = -0.3f, val z1: Float = 0.3f, val legs: Boolean = false) : Prop {
        /** How much farther out this stands for a body [hipWidth] wide, when it is one of a pair the body passes between. */
        fun aside(hipWidth: Float) = when {
            z0 > .05f -> maxOf(0f, hipWidth + .06f - z0)
            z1 < -.05f -> -maxOf(0f, hipWidth + .06f + z1)
            else -> 0f
        }
        fun fitted(hipWidth: Float) = aside(hipWidth).let { if (it == 0f) this else copy(z0 = z0 + it, z1 = z1 + it) }
    }
    /** Water surface at [y]. */
    data class Water(val y: Float) : Prop
    /** A hanging bag at [x]. */
    data class Bag(val x: Float) : Prop
    /** Low parallettes / two handles at [halfGap]. */
    data class Handles(val x: Float, val halfGap: Float = 0.25f, val y: Float = 0.12f) : Prop
    /** A door edge or post with a towel looped at [y]: the plane x = [x]. */
    data class Door(val x: Float, val y: Float) : Prop
    /** A towel, band or rope from a fixed point [from] to each hand, or to one [ring] both hands hold. */
    data class Strap(val from: V, val ring: Boolean = false) : Prop
    /** Whatever moves with the body. List what the hands hold before the floor: they take the first of two equals. */
    data class Gear(val kit: Kit, /** Turns of a rope in one loop of the demo. */ val turns: Int = 1) : Prop
    /** Towels hung over a bar at [y] for the hands to hold: both, or only the one on [side]. */
    data class Towels(val y: Float, val side: Int = 0) : Prop
    /** Ground rising ahead by [grade] for each metre, from the floor at x = [FOOT]. */
    data class Slope(val grade: Float) : Prop {
        fun at(x: Float) = maxOf(0f, (x - FOOT) * grade)
        companion object { const val FOOT = -1.1f }
    }
    /** A marker cone to step or jump over. */
    data class Cone(val x: Float, val z: Float = 0f, val h: Float = 0.18f) : Prop
    /** A band from [from] round the waist. */
    data class Tether(val from: V) : Prop
    /** A vertical pole at [x] (human flag), or a hanging [rope]. */
    data class Pole(val x: Float, val rope: Boolean = false, val z: Float = 0f) : Prop
}

/**
 * A looping demonstration. [steps] explain the move in full sentences (read aloud by the voice
 * coach); captions on the keys follow along as it plays.
 */
class Motion(
    val keys: List<Key>,
    val props: List<Prop> = listOf(Prop.Floor),
    val steps: List<String> = emptyList(),
    /** Best camera angle, degrees around the figure (0 = from its right side). */
    val view: Float = -28f,
    /** Camera height angle, degrees (+ looks down). */
    val tilt: Float = 10f,
    /** Mirror image on alternate loops (left side, then right side). */
    val alternate: Boolean = false,
) {
    /** One side, once through. */
    val duration: Float = keys.sumOf { (it.hold + it.move).toDouble() }.toFloat().coerceAtLeast(0.01f)

    /** Alternating moves get a short change-over (a quick fade) instead of jumping to the other side. */
    val switch: Float = if (alternate) SWITCH else 0f

    /** Time for the whole loop: both sides (with change-overs) for alternating moves. */
    val period: Float get() = if (alternate) 2 * (duration + switch) else duration

    /**
     * How each segment eases. A key the body flows through (no hold, and the next segment carries
     * on the same way, as in a running stride) isn't eased to a stop; a real turnaround still is.
     */
    private val eases: List<Ease> = run {
        val sig = keys.map { k -> Rig.solve(k.pose).let { s -> listOf(s.pelvis, s.head) + s.hand + s.ankle + s.knee + s.elbow } }
        fun seg(i: Int) = sig[(i + 1) % keys.size].zip(sig[i]) { x, y -> x - y }
        fun cos(a: List<V>, b: List<V>): Float {
            val d = a.zip(b) { x, y -> x dot y }.sum()
            val na = kotlin.math.sqrt(a.sumOf { (it dot it).toDouble() }).toFloat(); val nb = kotlin.math.sqrt(b.sumOf { (it dot it).toDouble() }).toFloat()
            return if (na < 1e-4f || nb < 1e-4f) -1f else d / (na * nb)
        }
        val n = keys.size
        val flows = BooleanArray(n) { i -> n > 2 && keys[i].hold <= 0.001f && cos(seg((i - 1 + n) % n), seg(i)) > 0.3f }
        keys.mapIndexed { i, k ->
            if (k.ease != Ease.IN_OUT || n < 2) k.ease
            else {
                val start = flows[i]; val end = flows[(i + 1) % n]
                when { start && end -> Ease.LINEAR; start -> Ease.OUT; end -> Ease.IN; else -> Ease.IN_OUT }
            }
        }
    }

    /** Times (within one side) where the move resets instantly, e.g. a broad jump going back to the start. */
    private val cuts: List<Float> = run {
        var t = 0f
        // Three or more short ones in a row are a movement drawn finely, not a reset.
        fun short(i: Int) = keys[(i + 2 * keys.size) % keys.size].let { it.move < 0.06f && it.hold < 0.06f }
        keys.mapIndexedNotNull { i, k -> t += k.hold + k.move; if (k.move < 0.06f && !(keys.size > 3 && (-2..0).any { from -> (0..2).all { short(i + from + it) } })) t - k.move / 2 else null }
    }

    /** Where [t] falls: which side (0 or 1), time into that side's run, and whether it's the change-over. */
    private fun place(t: Float): Triple<Int, Float, Boolean> {
        if (!alternate) return Triple(0, ((t % duration) + duration) % duration, false)
        val cycle = duration + switch
        val x = ((t % period) + period) % period
        val side = (x / cycle).toInt().coerceAtMost(1)
        val y = x - side * cycle
        return Triple(side, y.coerceAtMost(duration), y > duration)
    }

    private fun switchFraction(t: Float): Float {
        val x = ((t % period) + period) % period
        val side = (x / (duration + switch)).toInt().coerceAtMost(1)
        return ((x - side * (duration + switch) - duration) / switch).coerceIn(0f, 1f)
    }

    /** True during the change-over between sides. */
    fun switching(t: Float): Boolean = place(t).third

    /**
     * How visible the figure is: dips to nothing for an instant reset or a change of side, so the
     * figure never visibly teleports. 1 the rest of the time.
     */
    fun fadeAt(t: Float): Float {
        val (_, y, sw) = place(t)
        if (sw) return smooth(kotlin.math.abs(switchFraction(t) - 0.5f) * 2f)
        var a = 1f
        for (c in cuts) {
            val d = minOf(kotlin.math.abs(y - c), kotlin.math.abs(y - c + duration), kotlin.math.abs(y - c - duration))
            a = minOf(a, smooth((d / FADE).coerceIn(0f, 1f)))
        }
        return a
    }

    private fun smooth(x: Float) = x * x * (3 - 2 * x)

    /** The same move, [k] times slower. */
    fun slowed(k: Float) = Motion(keys.map { it.copy(hold = it.hold * k, move = it.move * k) }, props, steps, view, tilt, alternate)

    /** Index of the key whose caption applies at time [t]. */
    fun keyAt(t: Float): Int {
        val (_, y, sw) = place(t)
        if (sw) return 0
        var x = y
        for ((i, k) in keys.withIndex()) {
            if (x < k.hold + k.move) return i
            x -= k.hold + k.move
        }
        return keys.lastIndex
    }

    /** The caption at [t]. */
    fun sayAt(t: Float): String = if (switching(t)) "Switch sides" else keys[keyAt(t)].say

    fun poseAt(t: Float): Pose {
        val (side, y, sw) = place(t)
        if (sw) {
            // Fades out on this side, back in on the other.
            val p = keys.first().pose
            val other = switchFraction(t) >= 0.5f
            return if ((side == 1) != other) mirror(p) else p
        }
        var x = y
        // Past the last segment (float rounding at the very end of the loop) = back at the start.
        var pose = keys.first().pose
        for ((i, k) in keys.withIndex()) {
            val span = k.hold + k.move
            if (x < span) {
                pose = if (x <= k.hold || k.move <= 0f) k.pose
                else blend(k.pose, keys[(i + 1) % keys.size].pose, ease(eases[i], (x - k.hold) / k.move))
                break
            }
            x -= span
        }
        return if (side == 1) mirror(pose) else pose
    }

    companion object {
        const val SWITCH = 0.6f
        const val FADE = 0.16f

        /**
         * Between two poses. The torso blends directly. A limb whose end stays put (a hand on the
         * floor) blends in world space so it stays planted; one that moves swings around its root,
         * so straight limbs stay straight through the arc.
         */
        fun blend(a: Pose, b: Pose, t: Float): Pose {
            val base = Pose(
                pelvis = lerp(a.pelvis, b.pelvis, t),
                pitch = lerp(a.pitch, b.pitch, t), roll = lerp(a.roll, b.roll, t), yaw = lerp(a.yaw, b.yaw, t),
                arch = lerp(a.arch, b.arch, t), nod = lerp(a.nod, b.nod, t),
                elbowPole = lerp(a.elbowPole, b.elbowPole, t), kneePole = lerp(a.kneePole, b.kneePole, t),
                elbowPoleL = if (a.elbowPoleL != null || b.elbowPoleL != null) lerp(a.elbowPoleL ?: a.elbowPole, b.elbowPoleL ?: b.elbowPole, t) else null,
                kneePoleL = if (a.kneePoleL != null || b.kneePoleL != null) lerp(a.kneePoleL ?: a.kneePole, b.kneePoleL ?: b.kneePole, t) else null,
                fists = if (t < 0.5f) a.fists else b.fists, underhand = if (t < 0.5f) a.underhand else b.underhand, turnout = lerp(a.turnout, b.turnout, t), grasp = if (t < 0.5f) a.grasp else b.grasp,
                orient = Quat.slerp(Quat.of(a.frame), Quat.of(b.frame), t).frame(),
                flat = lerp(a.flat, b.flat, t), fingers = if (a.fingers != null && b.fingers != null) slerp(a.fingers, b.fingers, t) else a.fingers ?: b.fingers,
            )
            val fa = a.frame; val fb = b.frame; val f = base.frame
            fun poleW(p: Pose, pole: V, side: Int) = p.frame.toWorld(V(pole.x, pole.y, pole.z * side))
            /**
             * A limb from [ra]/[rb] (shoulder or hip) to its end. Planted ends stay put in the world.
             * Moving ones blend each bone's angle relative to the torso, so knees and elbows follow
             * a natural arc and never flip across when a foot passes close to the hip.
             * Returns the end point and the pole (torso space, this side) that reproduces the blended bend.
             */
            fun limb(ra: V, rb: V, ea: V, eb: V, root: V, l1: Float, l2: Float, pa: V, pb: V, side: Int, lerpedPole: V): Pair<V, V> {
                val (ma, xa) = Rig.twoBone(ra, ea, l1, l2, poleW(a, pa, side))
                val (mb, xb) = Rig.twoBone(rb, eb, l1, l2, poleW(b, pb, side))
                if ((ea - eb).len < 0.015f) {
                    // Planted: the end stays put; the bend direction turns smoothly from one pose's to the other's.
                    fun bend(p: Pose, r: V, m: V, x: V): V? {
                        val d = (x - r).norm(); val q = (m - r).let { it - d * (it dot d) }
                        return if (q.len < 0.01f) null else p.frame.toLocal(q.norm()).let { V(it.x, it.y, it.z * side) }
                    }
                    val ba = bend(a, ra, ma, xa); val bb = bend(b, rb, mb, xb)
                    val pole = if (ba != null && bb != null) slerp(ba, bb, t) else lerpedPole
                    return lerp(ea, eb, t) to pole
                }
                val up = f.toWorld(slerp(fa.toLocal(ma - ra).norm(), fb.toLocal(mb - rb).norm(), t))
                val lo = f.toWorld(slerp(fa.toLocal(xa - ma).norm(), fb.toLocal(xb - mb).norm(), t))
                val mid = root + up * l1
                val end = mid + lo * l2
                val dir = (end - root).norm()
                val perp = (mid - root).let { it - dir * (it dot dir) }
                val pole = if (perp.len < 0.01f) lerpedPole else f.toLocal(perp.norm()).let { V(it.x, it.y, it.z * side) }
                return end to pole
            }
            val (handL, elbowL) = limb(a.shoulder(-1), b.shoulder(-1), a.handL, b.handL, base.shoulder(-1), Dims.UPPER_ARM, Dims.FOREARM,
                a.elbowPoleL ?: a.elbowPole, b.elbowPoleL ?: b.elbowPole, -1, base.elbowPoleL ?: base.elbowPole)
            val (handR, elbowR) = limb(a.shoulder(1), b.shoulder(1), a.handR, b.handR, base.shoulder(1), Dims.UPPER_ARM, Dims.FOREARM,
                a.elbowPole, b.elbowPole, 1, base.elbowPole)
            val (footL, kneeL) = limb(a.hip(-1), b.hip(-1), a.footL, b.footL, base.hip(-1), Dims.THIGH, Dims.SHIN,
                a.kneePoleL ?: a.kneePole, b.kneePoleL ?: b.kneePole, -1, base.kneePoleL ?: base.kneePole)
            val (footR, kneeR) = limb(a.hip(1), b.hip(1), a.footR, b.footR, base.hip(1), Dims.THIGH, Dims.SHIN,
                a.kneePole, b.kneePole, 1, base.kneePole)
            // Toes: where each pose actually puts them (worked out by the rig when not set), relative to the foot.
            val sa by lazy { Rig.solve(a) }; val sb by lazy { Rig.solve(b) }
            /** Along the shin, ahead, and across the body: the foot turns within these, as on an ankle. */
            fun shin(knee: V, ankle: V, right: V): Array<V> {
                val down = (ankle - knee).norm()
                val across = (right - down * (right dot down)).norm()
                return arrayOf(down, down cross across, across)
            }
            fun toe(ta: V?, tb: V?, fa: V, fb: V, foot: V, i: Int, pole: V): V? {
                // From where the ankle really is: a foot asked for out of reach stops short.
                val va = sa.toe[i] - sa.ankle[i]; val vb = sb.toe[i] - sb.ankle[i]
                val side = i * 2 - 1
                val (knee, ankle) = Rig.twoBone(base.hip(side), foot, Dims.THIGH, Dims.SHIN, base.frame.toWorld(V(pole.x, pole.y, pole.z * side)))
                val low = minOf(fa.y, fb.y) < .25f; val planted = (fa - fb).len < .08f && low
                if ((va.norm() dot vb.norm()) > (if (planted) -.6f else .7f)) return if (ta == null && tb == null && low) null else ankle + lerp(va, vb, t)
                // The two point far apart: carried by the shin, never straight through the heel.
                val a3 = shin(sa.knee[i], sa.ankle[i], a.frame.r); val b3 = shin(sb.knee[i], sb.ankle[i], b.frame.r)
                val la = va.norm().let { V(it dot a3[0], it dot a3[1], it dot a3[2]) }; val lb = vb.norm().let { V(it dot b3[0], it dot b3[1], it dot b3[2]) }
                val l = slerp(la, lb, t)
                val now = shin(knee, ankle, base.frame.r)
                return ankle + (now[0] * l.x + now[1] * l.y + now[2] * l.z) * lerp(va.len, vb.len, t)
            }
            return base.copy(
                handL = handL, handR = handR, footL = footL.floor(), footR = footR.floor(),
                elbowPole = elbowR, elbowPoleL = elbowL, kneePole = kneeR, kneePoleL = kneeL,
                toeL = toe(a.toeL, b.toeL, a.footL, b.footL, footL.floor(), 0, kneeL), toeR = toe(a.toeR, b.toeR, a.footR, b.footR, footR.floor(), 1, kneeR),
            )
        }

        private fun V.floor() = if (y < 0.03f) copy(y = 0.03f) else this

        private fun slerp(a: V, b: V, t: Float): V = Rig.turn(a, b, t)

        /** Left and right swapped (for one-sided moves done on both sides). */
        fun mirror(p: Pose) = p.copy(
            orient = p.orient?.let { Frame(it.f.mirrorZ(), it.u.mirrorZ(), -it.r.mirrorZ()) },
            pelvis = p.pelvis.mirrorZ(), fingers = p.fingers?.mirrorZ(), roll = -p.roll, yaw = -p.yaw, grasp = -p.grasp,
            handL = p.handR.mirrorZ(), handR = p.handL.mirrorZ(), footL = p.footR.mirrorZ(), footR = p.footL.mirrorZ(),
            toeL = p.toeR?.mirrorZ(), toeR = p.toeL?.mirrorZ(),
            elbowPoleL = if (p.elbowPoleL != null) p.elbowPole else null, elbowPole = p.elbowPoleL ?: p.elbowPole,
            kneePoleL = if (p.kneePoleL != null) p.kneePole else null, kneePole = p.kneePoleL ?: p.kneePole,
        )
    }
}
