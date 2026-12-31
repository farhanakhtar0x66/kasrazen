package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.FW
import app.kasrazen.figure.B.TO_SH
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.feetAt
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.hold
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.line
import app.kasrazen.figure.B.rep
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.straightLegs
import app.kasrazen.figure.B.torso
import app.kasrazen.figure.B.tucked
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal object Fixes06 {
    fun of(e: Exercise): Motion? = when (e.id) {
        "knees_ab_wheel" -> Fixes.was(e).tweak { instepsDown() }
        "ring_ab_rollout" -> ringRollout(e)
        "one_arm_ab_wheel" -> Fixes.was(e).tweak { copy(handL = armAlong(-1, -frame.u - frame.r * 0.24f + frame.f * 0.12f), elbowPoleL = v(-1, 0, 0.4)) }
        "oa_dragon_flag" -> Fixes.was(e).tweak { copy(handL = armAlong(-1, -frame.u - frame.r * 0.14f + frame.f * 0.22f), elbowPoleL = v(-0.4, 0, 1)) }
        "dragon_press", "ol_dragon_press", "oa_dragon_press" -> dragonPress(Fixes.was(e), oneLeg = e.id == "ol_dragon_press", oneArm = e.id == "oa_dragon_press")
        "one_leg_l_sit" -> sit(e, Legs.ONE)
        "tuck_l_sit" -> sit(e, Legs.TUCK)
        "one_leg_bent_l_sit" -> sit(e, Legs.ONE_BENT)
        "l_sit" -> sit(e, Legs.L)
        "straddle_l_sit" -> sit(e, Legs.STRADDLE, half = 0.40f)
        "wide_grip_l_sit" -> sit(e, Legs.L, half = 0.42f, hy = 0.28f)
        "rto_l_sit" -> sit(e, Legs.L, hy = 0.65f, rings = true)
        "v_sit_45" -> vSit(e, 45f, 0.17f)
        "v_sit_75" -> vSit(e, 75f, 0.22f)
        "v_sit_90" -> vSit(e, 90f, 0.25f)
        "v_sit_120" -> vSit(e, 120f, 0.27f)
        "v_sit_135" -> vSit(e, 135f, 0.28f)
        "v_sit_140" -> vSit(e, 140f, 0.28f)
        "v_sit_155" -> vSit(e, 155f, 0.28f)
        "v_sit_170" -> vSit(e, 170f, 0.28f)
        "manna" -> vSit(e, 165f, 0.28f)
        "side_plank" -> sidePlank(e, Side.PLAIN)
        "side_plank_leg_raise" -> sidePlank(e, Side.RAISE)
        "side_plank_star" -> sidePlank(e, Side.STAR)
        "copenhagen_plank" -> sidePlank(e, Side.COPENHAGEN)
        "lying_windshield_wiper" -> wiper(Fixes.was(e))
        "support_press" -> Fixes.was(e).let { m -> Motion(rep(flag(32f), flag(2f), "Lift your legs up, 2 s", "Lower, 2 s", 2f, 2f), m.props, m.steps, m.view, m.tilt) }
        "vertical_flag" -> Fixes.was(e).let { m -> Motion(hold(flag(42f), m.keys[0].say, 0.006f), m.props, m.steps, m.view, m.tilt) }
        "human_flag" -> still(e, flag(2f))
        "tuck_flag" -> still(e, flag(2f) { tucked() })
        "straddle_flag" -> still(e, flag(2f) { legs { s -> legAlong(s, -frame.u + frame.f * (0.5f * s)) } })
        "adv_tuck_flag" -> still(e, flag(2f) { legs { s -> hip(s) - frame.u * 0.40f + frame.f * 0.30f }.copy(kneePole = v(1, 0, 0)) })
        else -> null
    }

    /** Pointed feet: the toes carry on along the shin. */
    private fun Pose.pointed(left: Boolean = true, right: Boolean = true): Pose {
        val sk = Rig.solve(this)
        fun toe(i: Int) = sk.ankle[i] + (sk.ankle[i] - sk.knee[i]).norm() * Dims.FOOT
        return copy(toeL = if (left) toe(0) else toeL, toeR = if (right) toe(1) else toeR)
    }

    /** Kneeling: the tops of the feet lie on the floor, so they don't flip over as the hips travel. */
    private fun Pose.instepsDown(): Pose {
        val sk = Rig.solve(this)
        val d = v(-0.95, -0.3).norm() * Dims.FOOT
        return copy(toeL = sk.ankle[0] + d, toeR = sk.ankle[1] + d)
    }

    private fun still(e: Exercise, p: Pose): Motion = Fixes.was(e).let { m -> Motion(hold(p, m.keys[0].say, 0.004f), m.props, m.steps, m.view, m.tilt) }

    /**
     * Flag [tilt] degrees above level, hands fixed wide on the pole. The shoulders are placed where
     * both arms are straight. The grip wraps the pole, so each wrist stops short of it.
     */
    private fun flag(tilt: Float, shape: Pose.() -> Pose = { straightLegs().pointed() }): Pose {
        val wrap = 0.09f; val half = 0.58f
        val s = 0.19f * sin(rad(tilt)); val k = half - 0.19f * cos(rad(tilt)); val len = 0.548f + wrap
        val a = sqrt((len * len - s * s - k * k) / (1f + (s / k) * (s / k)))
        val turned = Pose(yaw = -90f, roll = tilt - 90f)
        val p = turned.copy(pelvis = v(-a, 1.15f + a * s / k) - turned.frame.u * TO_SH, elbowPole = v(-0.6, -0.4, 1))
        val top = v(0, 1.15f + half) - v(0.8, 0.6).norm() * wrap
        val bottom = v(0, 1.15f - half) - v(0.68, -0.73).norm() * wrap
        return p.arms { side -> if (side > 0) top else bottom }.shape()
    }

    private fun ringRollout(e: Exercise): Motion {
        val m = Fixes.was(e); val hy = 0.22f
        val start = torso(v(-0.62, 0.84), v(-0.18, 0.74)).copy(elbowPole = v(-1, 0, 0.1), kneePole = v(1, 0, 0.1)).feetAt(-1.05f, Dims.ANKLE_H, 0.12f).handsAt(-0.03f, hy, 0.17f)
        val out = line(-1.05f, 0.1f, 0.39f).straightLegs().copy(arch = -0.2f, elbowPole = v(-1, 0, 0.1)).let { p -> p.handsAt((p.shoulder(-1).x + p.shoulder(1).x) * 0.5f + 0.5f, hy, 0.17f) }
        return Motion(listOf(m.keys[0].copy(pose = start), m.keys[1].copy(pose = out)), listOf(Prop.Floor, Prop.Rings(hy, 0.3f, 0.12f)),
            listOf("Hold low rings, standing in a pike with straight arms.") + m.steps.drop(1), m.view, m.tilt)
    }

    /** Lifted off the floor on the upper back, pointed toes, hands pressing down beside the hips. */
    private fun dragonPress(m: Motion, oneLeg: Boolean, oneArm: Boolean): Motion {
        val sh = v(0.42, 0.13)
        fun at(deg: Float): Pose = torso(sh + v(-cos(rad(deg)), sin(rad(deg))) * TO_SH, sh, faceUp = true).copy(nod = 14f + deg * 0.6f, elbowPole = v(-0.1, 0, 1))
            .arms { s -> v(-0.11, 0.04, sideZ(s) * 0.28f) }
            .legs { s -> if (oneLeg && s < 0) hip(s) - frame.u * 0.35f + frame.f * 0.24f else legAlong(s, -frame.u) }
            .copy(kneePoleL = if (oneLeg) v(1, 0, 0.1) else null)
            .let { if (oneArm) it.copy(handL = it.armAlong(-1, -it.frame.u - it.frame.r * 0.14f + it.frame.f * 0.2f), elbowPoleL = v(-0.4, 0, 1)) else it }
            .pointed()
        return Motion(listOf(m.keys[0].copy(pose = at(19f)), m.keys[1].copy(pose = at(3f))), m.props, m.steps, m.view, m.tilt, m.alternate)
    }

    private enum class Legs { ONE, TUCK, ONE_BENT, L, STRADDLE }

    /** How far the shoulders sit above the grip with straight arms. */
    private fun rise(hx: Float, half: Float) = sqrt(0.546f * 0.546f - hx * hx - (half - Dims.SHOULDER_W) * (half - Dims.SHOULDER_W))

    private fun support(hx: Float, hy: Float, half: Float, lean: Float): Pose =
        Pose(pelvis = v(0, hy + rise(hx, half - 0.055f)) - v(sin(rad(lean)), cos(rad(lean))) * TO_SH, pitch = lean, elbowPole = v(-1, 0, 0.1)).handsAt(hx, hy, half)

    private fun sit(e: Exercise, legs: Legs, half: Float = 0.35f, hy: Float = 0.3f, rings: Boolean = false): Motion {
        val m = Fixes.was(e); val hx = 0.09f
        val p = support(hx, hy, half, 6f).let { if (rings) it.copy(underhand = true) else it }
        val q = when (legs) {
            Legs.L -> p.legsDir(v(1, 0.02)).pointed()
            Legs.STRADDLE -> p.legs { s -> legAlong(s, v(1, 0.02, sideZ(s) * 0.7f)) }.pointed()
            Legs.TUCK -> p.legs { s -> hip(s) + v(0.22, 0.0) }.copy(kneePole = v(1, 1, 0.1)).pointed()
            Legs.ONE -> p.legs { s -> if (s > 0) legAlong(s, v(1, 0.02)) else v(0.42, Dims.ANKLE_H, sideZ(s) * 0.1f) }.pointed(left = false)
            Legs.ONE_BENT -> p.legs { s -> if (s > 0) legAlong(s, v(1, 0.02)) else hip(s) + v(0.23, 0.01) }.copy(kneePoleL = v(1, 1, 0.1)).pointed()
        }
        val grip = if (rings) Prop.Rings(hy, hx, half) else Prop.Handles(hx, half, hy - 0.08f)
        return Motion(hold(q, m.keys[0].say, 0.005f), listOf(Prop.Floor, grip), m.steps, m.view, m.tilt)
    }

    /** Legs at [angle] above level. The shoulders go back behind the hands, so the weight stays over them. */
    private fun vSit(e: Exercise, angle: Float, hx: Float): Motion {
        val m = Fixes.was(e); val hy = 0.2f
        val fold = 64f - (angle - 100f).coerceIn(0f, 70f) * 0.24f
        val lean = minOf(6f, 90f - fold - angle)
        val p = support(hx, hy, 0.35f, lean).copy(nod = 20f)
        val q = p.legsDir(v(cos(rad(angle)), sin(rad(angle)))).pointed()
        return Motion(hold(q, m.keys[0].say, 0.005f), listOf(Prop.Floor, Prop.Handles(hx, 0.35f, hy - 0.08f)), m.steps, m.view, m.tilt)
    }

    private enum class Side { PLAIN, RAISE, STAR, COPENHAGEN }

    /** Side plank on the left arm: elbow under the shoulder (or a straight arm), bottom foot on the floor. */
    private fun sidePlank(e: Exercise, kind: Side): Motion {
        val m = Fixes.was(e); val star = kind == Side.STAR
        val base = Pose(pelvis = v(-0.1, if (star) 0.585f else 0.38f), yaw = -90f, roll = if (star) -62f else -70f, elbowPole = v(-0.4, 0, 1))
        val sh = base.shoulder(-1)
        val hand = if (star) v(sh.x, FW, sh.z) else v(sh.x, 0.045, sh.z + 0.26f)
        val elbowDown = base.frame.toLocal(v(0, -1, -1).norm()).let { v(it.x, it.y, -it.z) }
        val top = if (star) base.armAlong(1, V.Y) else base.local(v(0.02, 0.10, 0.31))
        fun body(lift: Boolean): Pose {
            val p = base.copy(handL = hand, handR = top, elbowPoleL = elbowDown)
            val bottom = p.legAlong(-1, -p.frame.u + p.frame.r * (if (star) -0.06f else 0.07f))
            val q = if (kind == Side.COPENHAGEN) p.copy(footR = v(-0.95, 0.51, 0), footL = p.hip(-1) + v(-0.3, -0.18, 0.1), kneePoleL = v(1, 0, 0))
            else p.copy(footL = bottom, footR = p.legAlong(1, -p.frame.u + p.frame.r * (if (lift) 0.6f else if (star) -0.09f else 0.085f)))
            val sk = Rig.solve(q)
            val ahead = v(0, 0, Dims.FOOT)
            return q.copy(toeL = sk.ankle[0] + ahead, toeR = sk.ankle[1] + ahead)
        }
        val keys = if (kind == Side.RAISE || star) rep(body(false), body(true), "Lift the top leg, 1 s", "Lower, 1 s", 1f, 1f) else hold(body(false))
        return Motion(keys, m.props, m.steps, m.view, m.tilt, m.alternate)
    }

    /** The shoulders stay flat on the floor; only the hips and legs turn to the side. */
    private fun wiper(m: Motion): Motion {
        val up = Pose(pelvis = v(0, 0.12), pitch = -90f, yaw = 180f).legsDir(v(0, 1)).legs { s -> foot(s) + frame.r * (0.035f * s) }.arms { s -> v(0.33, 0.05, sideZ(s) * 0.72f) }.pointed()
        val side = up.copy(roll = 5f).legs { s -> legAlong(s, v(0, if (hip(s).z > 0) 0.13 else 0.43, 1)) }.pointed()
        return Motion(listOf(m.keys[0].copy(pose = up), m.keys[1].copy(pose = side), m.keys[2].copy(pose = up), m.keys[3].copy(pose = Motion.mirror(side))), m.props, m.steps, m.view, m.tilt)
    }
}
