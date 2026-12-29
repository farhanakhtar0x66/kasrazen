package app.kasrazen.figure

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Building blocks for writing poses by where the body is, not by joint angles. */
internal object B {
    /** Wrist height with the hand flat on a surface and the forearm upright. */
    const val FW = 0.09f
    /** Pelvis centre to the shoulder line. */
    val TO_SH get() = Dims.TORSO - Dims.SHOULDER_DROP
    val SH_Y get() = Dims.STAND + TO_SH
    fun deg(r: Float) = r * 180f / PI.toFloat()

    /**
     * Torso from the pelvis to the middle of the shoulders, in the side plane. [faceUp] turns the
     * chest to the sky when the body is not upright (rows, bridges, levers).
     */
    fun torso(pelvis: V, shoulders: V, faceUp: Boolean = false, base: Pose = Pose()): Pose {
        val d = shoulders - pelvis
        val u = V(d.x, d.y, 0f).norm()
        val p = if (!faceUp) base.copy(pitch = deg(atan2(u.x, u.y)), yaw = 0f)
        else base.copy(pitch = deg(atan2(-u.x, u.y)), yaw = 180f)
        return p.copy(pelvis = V(shoulders.x, shoulders.y, pelvis.z) - u * TO_SH)
    }

    /** Straight body from the ankles (or knees) rising at whatever angle puts the shoulders at [sy]. */
    fun line(ax: Float, ay: Float, sy: Float, faceUp: Boolean = false, pivot: Float = Dims.LEG + Dims.HIP_DROP): Pose {
        val len = pivot + TO_SH
        val th = asin(((sy - ay) / len).coerceIn(-1f, 1f))
        val u = v(cos(th), sin(th))
        val pelvis = v(ax, ay) + u * pivot
        return torso(pelvis, pelvis + u * TO_SH, faceUp)
    }

    fun Pose.legs(f: Pose.(Int) -> V) = copy(footL = f(-1), footR = f(1))
    fun Pose.arms(f: Pose.(Int) -> V) = copy(handL = f(-1), handR = f(1))
    /** Legs straight along the body (planks, levers, hangs). */
    fun Pose.straightLegs(spread: Float = 0f) = legs { s -> legAlong(s, -frame.u + frame.r * (spread * s)) }
    fun Pose.legsDir(d: V) = legs { s -> legAlong(s, d) }
    fun Pose.armsDir(d: V) = arms { s -> armAlong(s, d) }
    /** Arms straight out in torso space (forward, up, out). */
    fun Pose.armsLocal(l: V) = arms { s -> armAlong(s, frame.toWorld(V(l.x, l.y, l.z * s))) }
    fun Pose.legsLocal(l: V) = legs { s -> legAlong(s, frame.toWorld(V(l.x, l.y, l.z * s))) }
    /** Hands to fixed points, mirrored across the body's mid-plane. */
    fun Pose.handsAt(x: Float, y: Float, w: Float) = arms { s -> v(x, y, sideZ(s) * w) }
    fun Pose.feetAt(x: Float, y: Float, w: Float) = legs { s -> v(x, y, sideZ(s) * w) }
    /** +1 when the body's right side is toward +z (it is flipped when the figure lies face up). */
    fun Pose.sideZ(s: Int): Float = if (frame.r.z >= 0) s.toFloat() else -s.toFloat()
    fun Pose.shoulderMid() = (shoulder(-1) + shoulder(1)) * 0.5f
    /** An elbow or knee pole given in the world's side plane, [out] to the limb's own side. */
    fun Pose.pole(x: Float, y: Float, out: Float) = frame.toLocal(V(x, y, 0f)).let { V(it.x, it.y, out) }
    /** Knees drawn up to the chest, shins level with the trunk: [out] sets the feet apart. */
    fun Pose.tucked(out: Float = 0f) = legs { s -> hip(s) + frame.f * .42f - frame.u * .08f + frame.r * (out * s) }.copy(kneePole = v(0, 1, out * 2))
    /** Knees bent: feet [back] metres behind the knees, the shins at [lift] above the floor. */
    fun Pose.kneel(lift: Float = 0.12f) = legs { s ->
        val knee = hip(s) - frame.u * Dims.THIGH
        knee + v(-sqrt(Dims.SHIN * Dims.SHIN - lift * lift), lift)
    }
    fun Pose.shift(d: V) = copy(pelvis = pelvis + d)
    fun Pose.up(d: Float) = shift(v(0, d))

    fun key(p: Pose, say: String, hold: Float = 0f, move: Float = 1f, ease: Ease = Ease.IN_OUT) = Key(p, hold, move, say, ease)

    /** One rep: top → bottom → top, with the usual tempo (2 s down, 1 s up). */
    fun rep(top: Pose, bottom: Pose, down: String, up: String, dn: Float = 2f, upT: Float = 1f, holdTop: Float = 0.5f, holdBottom: Float = 0.3f) =
        listOf(key(top, down, holdTop, dn), key(bottom, up, holdBottom, upT))

    /** A static hold, breathing gently so it reads as alive. */
    fun hold(p: Pose, say: String = "Hold. Keep breathing.", rise: Float = 0.012f) =
        listOf(key(p, say, 1.2f, 1.6f), key(p.up(rise), say, 0.3f, 1.6f))

    /** Hands up in a guard by the chin. */
    fun Pose.guard() = copy(fists = true, elbowPole = v(-0.2, -1, 0.3)).arms { s -> local(v(0.27, Dims.TORSO + 0.07, 0.11f * s)) }
}
