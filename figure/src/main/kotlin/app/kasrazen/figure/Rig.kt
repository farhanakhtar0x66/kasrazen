package app.kasrazen.figure

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * World space for the figure: metres, x forward (the way the figure faces when standing), y up,
 * z to the figure's right. The floor is y = 0.
 */
data class V(val x: Float, val y: Float, val z: Float = 0f) {
    operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V(x * k, y * k, z * k)
    operator fun unaryMinus() = V(-x, -y, -z)
    infix fun dot(o: V) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V) = V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val len: Float get() = sqrt(this dot this)
    fun norm(): V = len.let { if (it < 1e-6f) V(0f, 0f, 0f) else this * (1f / it) }
    fun withY(y: Float) = copy(y = y)
    fun mirrorZ() = copy(z = -z)

    companion object {
        val ZERO = V(0f, 0f, 0f)
        val X = V(1f, 0f, 0f)
        val Y = V(0f, 1f, 0f)
        val Z = V(0f, 0f, 1f)
    }
}

fun v(x: Number, y: Number, z: Number = 0) = V(x.toFloat(), y.toFloat(), z.toFloat())
fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
fun lerp(a: V, b: V, t: Float) = a + (b - a) * t
fun rad(deg: Float) = deg * PI.toFloat() / 180f

/** Body proportions (a 1.75 m adult). */
object Dims {
    const val TORSO = 0.50f       // pelvis centre to the base of the neck
    const val SHOULDER_W = 0.19f  // half shoulder width
    const val SHOULDER_DROP = 0.04f
    const val HIP_W = 0.09f       // half hip width
    const val HIP_DROP = 0.03f
    const val NECK = 0.20f        // base of the neck to the centre of the head
    const val HEAD_R = 0.105f
    const val UPPER_ARM = 0.29f
    const val FOREARM = 0.26f
    const val THIGH = 0.44f
    const val SHIN = 0.43f
    const val FOOT = 0.17f
    const val ANKLE_H = 0.075f    // ankle height when standing flat
    val ARM get() = UPPER_ARM + FOREARM
    val LEG get() = THIGH + SHIN
    /** Pelvis height standing tall. */
    val STAND get() = ANKLE_H + LEG + HIP_DROP
}

/** A rotation, for blending torso orientation the short way round. */
data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    fun rotate(p: V): V {
        val q = V(x, y, z)
        val t = (q cross p) * 2f
        return p + t * w + (q cross t)
    }

    companion object {
        val IDENTITY = Quat(1f, 0f, 0f, 0f)
        fun of(fr: Frame): Quat {
            val m00 = fr.f.x; val m01 = fr.u.x; val m02 = fr.r.x
            val m10 = fr.f.y; val m11 = fr.u.y; val m12 = fr.r.y
            val m20 = fr.f.z; val m21 = fr.u.z; val m22 = fr.r.z
            val tr = m00 + m11 + m22
            val q = when {
                tr > 0 -> { val s = sqrt(tr + 1f) * 2; Quat(0.25f * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s) }
                m00 > m11 && m00 > m22 -> { val s = sqrt(1f + m00 - m11 - m22) * 2; Quat((m21 - m12) / s, 0.25f * s, (m01 + m10) / s, (m02 + m20) / s) }
                m11 > m22 -> { val s = sqrt(1f + m11 - m00 - m22) * 2; Quat((m02 - m20) / s, (m01 + m10) / s, 0.25f * s, (m12 + m21) / s) }
                else -> { val s = sqrt(1f + m22 - m00 - m11) * 2; Quat((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25f * s) }
            }
            return q.normalized()
        }

        fun slerp(a: Quat, b0: Quat, t: Float): Quat {
            var b = b0
            var d = a.w * b.w + a.x * b.x + a.y * b.y + a.z * b.z
            if (d < 0) { b = Quat(-b.w, -b.x, -b.y, -b.z); d = -d }
            if (d > 0.9995f) return Quat(lerp(a.w, b.w, t), lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t)).normalized()
            val th = acos(d.coerceIn(-1f, 1f)); val s = sin(th)
            val ka = sin((1 - t) * th) / s; val kb = sin(t * th) / s
            return Quat(a.w * ka + b.w * kb, a.x * ka + b.x * kb, a.y * ka + b.y * kb, a.z * ka + b.z * kb)
        }
    }

    fun normalized(): Quat { val n = sqrt(w * w + x * x + y * y + z * z); return Quat(w / n, x / n, y / n, z / n) }
    fun frame() = Frame(rotate(V.X), rotate(V.Y), rotate(V.Z))
}

/** The torso's local axes in world space. */
class Frame(val f: V, val u: V, val r: V) {
    fun toWorld(l: V) = f * l.x + u * l.y + r * l.z
    fun toLocal(w: V) = V(w dot f, w dot u, w dot r)

    companion object {
        /** pitch: lean forward (+) about the right axis; roll: lean toward the right (+); yaw: turn left (+). Degrees. */
        fun of(pitch: Float, roll: Float, yaw: Float): Frame {
            fun rot(p: V): V {
                // roll about local x
                val cr = cos(rad(roll)); val sr = sin(rad(roll))
                val a = V(p.x, p.y * cr - p.z * sr, p.y * sr + p.z * cr)
                // pitch: rotate about z by -pitch (up tips toward +x)
                val cp = cos(rad(-pitch)); val sp = sin(rad(-pitch))
                val b = V(a.x * cp - a.y * sp, a.x * sp + a.y * cp, a.z)
                // yaw about y: +yaw turns +x toward -z (the figure turns to its left)
                val cy = cos(rad(yaw)); val sy = sin(rad(yaw))
                return V(b.x * cy + b.z * sy, b.y, -b.x * sy + b.z * cy)
            }
            return Frame(rot(V.X), rot(V.Y), rot(V.Z))
        }
    }
}

/**
 * One moment of a movement. The torso is placed directly; hands (wrists) and feet (ankles) are
 * targets the limbs reach for with two-bone IK, so contact points stay planted. Poles are in torso
 * space (forward, up, out) for the right side and mirrored for the left.
 */
data class Pose(
    val pelvis: V = v(0, Dims.STAND),
    val pitch: Float = 0f,
    val roll: Float = 0f,
    val yaw: Float = 0f,
    /** + arches the back (belly forward), − rounds it. Roughly −1..1. */
    val arch: Float = 0f,
    /** Head tilt relative to the torso, degrees; + chin down. */
    val nod: Float = 0f,
    val handL: V = v(0.02, Dims.STAND + Dims.TORSO - Dims.SHOULDER_DROP - Dims.ARM + 0.01, -0.21),
    val handR: V = handL.mirrorZ(),
    val footL: V = v(0, Dims.ANKLE_H, -0.11),
    val footR: V = footL.mirrorZ(),
    /** Toe points; null = worked out from the shin (flat on the floor, or square to the shin). */
    val toeL: V? = null,
    val toeR: V? = null,
    val elbowPole: V = v(-1, -0.2, 0.35),
    val kneePole: V = v(1, 0, 0.12),
    /** Separate poles for the left side, when the two sides do different things. */
    val elbowPoleL: V? = null,
    val kneePoleL: V? = null,
    /** Fists (punching) instead of open hands; purely visual. */
    val fists: Boolean = false,
    /** On a bar, palms toward the figure (chin-ups, curls). */
    val underhand: Boolean = false,
    /** Rings held [underhand] in a support: how far they are turned out, degrees; 90 is palms straight ahead. */
    val turnout: Float = 53f,
    /** Which way the fingers of hands flat on the floor point. Null: worked out from the way the body faces. */
    val fingers: V? = null,
    /** How much hands near the floor rest on it: 1 flat, 0 just passing over. */
    val flat: Float = 1f,
    /** Holding a raised foot behind the back: 1 the right one, -1 the left, with the hand on that side. 2 and -2 use both hands. */
    val grasp: Int = 0,
    /** Set on in-between poses: the torso's orientation blended directly (overrides pitch/roll/yaw). */
    val orient: Frame? = null,
) {
    val frame: Frame by lazy { orient ?: Frame.of(pitch, roll, yaw) }
    val chest: V get() = pelvis + frame.u * Dims.TORSO
    fun shoulder(side: Int): V = chest - frame.u * Dims.SHOULDER_DROP + frame.r * (Dims.SHOULDER_W * side)
    fun hip(side: Int): V = pelvis - frame.u * Dims.HIP_DROP + frame.r * (Dims.HIP_W * side)
    fun hand(side: Int) = if (side < 0) handL else handR
    fun foot(side: Int) = if (side < 0) footL else footR

    /** Straight arm from the shoulder along [dir] (world). */
    fun armAlong(side: Int, dir: V, reach: Float = Dims.ARM - 0.003f) = shoulder(side) + dir.norm() * reach
    /** Straight leg from the hip along [dir] (world). */
    fun legAlong(side: Int, dir: V, reach: Float = Dims.LEG - 0.003f) = hip(side) + dir.norm() * reach
    /** A point in torso space (forward, up, right) from the pelvis. */
    fun local(l: V) = pelvis + frame.toWorld(l)

    fun hands(l: V, r: V = l.mirrorZ()) = copy(handL = l, handR = r)
    fun feet(l: V, r: V = l.mirrorZ()) = copy(footL = l, footR = r)
}

/** Where every joint ends up for a pose. */
class Skeleton(
    val pelvis: V, val mid: V, val chest: V, val head: V, val face: V,
    val shoulder: List<V>, val elbow: List<V>, val wrist: List<V>, val hand: List<V>,
    val hip: List<V>, val knee: List<V>, val ankle: List<V>, val toe: List<V>,
    val fists: Boolean,
) {
    fun moved(d: V): Skeleton {
        fun List<V>.up() = map { it + d }
        return Skeleton(pelvis + d, mid + d, chest + d, head + d, face + d, shoulder.up(), elbow.up(), wrist.up(), hand.up(),
            hip.up(), knee.up(), ankle.up(), toe.up(), fists)
    }
}

object Rig {
    private val SIDES = intArrayOf(-1, 1)

    fun solve(p: Pose): Skeleton {
        val fr = p.frame
        val mid = p.pelvis + fr.u * (Dims.TORSO * 0.5f) + fr.f * (p.arch * 0.07f)
        val chest = p.chest
        val nod = rad(p.nod)
        val headDir = (fr.u * cos(nod) + fr.f * sin(nod)).norm()
        val head = chest + headDir * Dims.NECK
        val faceDir = (fr.f * cos(nod) - fr.u * sin(nod)).norm()
        val face = head + faceDir * (Dims.HEAD_R * 0.78f)

        val shoulder = SIDES.map { p.shoulder(it) }
        val hip = SIDES.map { p.hip(it) }
        val elbow = ArrayList<V>(2); val wrist = ArrayList<V>(2); val hand = ArrayList<V>(2)
        val knee = ArrayList<V>(2); val ankle = ArrayList<V>(2); val toe = ArrayList<V>(2)
        for ((i, s) in SIDES.withIndex()) {
            val ep = (if (s < 0) p.elbowPoleL ?: p.elbowPole else p.elbowPole).let { fr.toWorld(V(it.x, it.y, it.z * s)) }
            val (e, w) = twoBone(shoulder[i], p.hand(s), Dims.UPPER_ARM, Dims.FOREARM, ep)
            elbow += e; wrist += w
            hand += w + (w - e).norm() * 0.05f
            val kp = (if (s < 0) p.kneePoleL ?: p.kneePole else p.kneePole).let { fr.toWorld(V(it.x, it.y, it.z * s)) }
            val (k, a) = twoBone(hip[i], p.foot(s), Dims.THIGH, Dims.SHIN, kp)
            knee += k; ankle += a
            toe += onFloor(a, (if (s < 0) p.toeL else p.toeR) ?: defaultToe(k, a, fr))
        }
        return Skeleton(p.pelvis, mid, chest, head, face, shoulder, elbow, wrist, hand, hip, knee, ankle, toe, p.fists)
    }

    /**
     * Flat on the floor when standing on it; otherwise square to the shin, pointing the way the
     * body faces. Every switch between those cases is a smooth blend, so feet never snap round.
     */
    fun defaultToe(knee: V, ankle: V, fr: Frame): V {
        val shin = (ankle - knee).norm()
        fun horiz(x: V) = V(x.x, 0f, x.z)
        fun nz(x: V, fallback: V) = if (x.len < 1e-3f) fallback else x.norm()
        // Which way is "ahead" on the floor. Upright or leaning back: where the chest faces. Bent
        // over, in a pike or down dog: where the head points. Lying face up: away from the head.
        val hf = horiz(fr.f); val hu = horiz(fr.u)
        val faceDown = smooth(-fr.f.y / 0.25f)
        val ahead = turn(nz(hf, nz(hu, V.X)), nz(hu, nz(hf, V.X)), faceDown)
        val faceUp = smooth((fr.f.y - 0.25f) / 0.3f)
        val heading = nz(turn(ahead, nz(horiz(-fr.u), ahead), faceUp).let { V(it.x, 0f, it.z) }, ahead)
        val flat = (heading * Dims.FOOT + v(0, -0.05)).norm()
        // Square to the shin, toward the chest's facing; toward the feet when the shin lines up with that.
        val pf = fr.f - shin * (fr.f dot shin); val pu = -fr.u - shin * (-fr.u dot shin)
        val square = turn(nz(pu, heading), nz(pf, nz(pu, heading)), smooth((pf.len - 0.1f) / 0.3f))
        // How much the foot is standing on the floor.
        val onFloor = smooth((0.2f - ankle.y) / 0.08f) * smooth((-shin.y - 0.45f) / 0.25f)
        val dir = turn(square, flat, onFloor)
        return ankle + dir * Dims.FOOT
    }

    /**
     * Turns direction [a] toward [b] by [t], the short way round. Nearly opposite directions turn
     * about the left-right (z) axis rather than shrinking through zero and flipping.
     */
    fun turn(a: V, b: V, t: Float): V {
        if (t <= 0f) return a
        if (t >= 1f) return b
        val d = (a dot b).coerceIn(-1f, 1f)
        val th = acos(d)
        if (th < 1e-3f) return lerp(a, b, t).norm()
        var axis = a cross b
        if (axis.len < 0.08f) {
            axis = (a cross V.Z).let { if (it.len < 0.3f) a cross V.X else it }
            if ((a cross b) dot axis < 0) axis = -axis
        }
        val k = axis.norm(); val ang = th * t
        return (a * cos(ang) + (k cross a) * sin(ang) + k * ((k dot a) * (1 - cos(ang)))).norm()
    }

    /** Tips the foot up about the ankle so the toes rest on the floor instead of sinking into it. */
    private fun onFloor(ankle: V, toe: V): V {
        if (toe.y >= 0.01f) return toe
        val len = (toe - ankle).len
        val dy = (0.01f - ankle.y).coerceIn(-len, len)
        val h = V(toe.x - ankle.x, 0f, toe.z - ankle.z).let { if (it.len < 1e-4f) V.X else it.norm() }
        return ankle + h * sqrt((len * len - dy * dy).coerceAtLeast(0f)) + V.Y * dy
    }

    private fun smooth(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }

    /** Two-bone IK from [root] toward [target] with the middle joint bending toward [pole]. Returns (middle, end). */
    fun twoBone(root: V, target: V, l1: Float, l2: Float, pole: V): Pair<V, V> {
        val d = target - root
        val dist = d.len.coerceIn(abs(l1 - l2) + 0.01f, l1 + l2 - 0.0005f)
        val dir = if (d.len < 1e-5f) V.Y * -1f else d.norm()
        val a = (l1 * l1 - l2 * l2 + dist * dist) / (2 * dist)
        val h = sqrt((l1 * l1 - a * a).coerceAtLeast(0f))
        var perp = pole - dir * (pole dot dir)
        if (perp.len < 1e-4f) perp = (dir cross V.Z).let { if (it.len < 1e-4f) V.X else it }
        val mid = root + dir * a + perp.norm() * h
        return mid to (root + dir * dist)
    }

    private fun abs(x: Float) = kotlin.math.abs(x)

    /** Angle between two directions, degrees (for tests). */
    fun angle(a: V, b: V): Float = (acos((a.norm() dot b.norm()).coerceIn(-1f, 1f)) * 180f / PI.toFloat())
}
