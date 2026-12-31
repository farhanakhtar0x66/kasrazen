package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.pole
import app.kasrazen.figure.B.shift
import app.kasrazen.figure.B.sideZ
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal object Fixes02 {
    fun of(e: Exercise): Motion? = when (e.id) {
        "full_planche", "ring_planche", "straddle_planche_pushup", "ring_straddle_planche", "ring_straddle_planche_pushup",
        "planche_pushup", "ring_planche_pushup" -> planche(e, tuckedLegs = false)
        "one_leg_planche", "ring_one_leg_planche", "one_leg_planche_pushup", "ring_one_leg_planche_pushup" -> planche(e, tuckedLegs = true, one = true)
        "adv_tuck_planche_pushup", "ring_adv_tuck_planche", "ring_adv_tuck_planche_pushup" -> planche(e, tuckedLegs = true)
        "tuck_planche_pushup", "ring_tuck_planche_pushup" -> tuckPush(e)
        "sa_planche_to_hs" -> plancheToHandstand(e)
        "straddle_elbow_lever", "oa_straddle_elbow_lever" -> Fixes.was(e).tweak { wide(0.62f) }
        "one_leg_elbow_lever" -> Fixes.was(e).tweak {
            copy(footL = hip(-1) - frame.u * 0.30f + frame.f * 0.05f, kneePoleL = v(0.35, 0, 1))
        }
        "oa_elbow_lever_press" -> leverPress(e)
        "straight_oa_handstand", "straddle_oa_handstand" -> Fixes.was(e).tweak { oneArm(straddle = e.id == "straddle_oa_handstand") }
        "oa_handstand_progression" -> shift(e)
        "tuck_handstand" -> Fixes.was(e).tweak {
            legs { s -> hip(s) + frame.f * 0.14f - frame.u * 0.14f }.copy(kneePole = v(0.9, 0.45, 0.1))
        }
        "floor_shoulder_press" -> kneelingPike(e)
        "pike_pushup", "downward_dog_pushup", "decline_pike_pushup" -> pike(e, v(0.14, 0.30))
        "partial_pike_pushup" -> pike(e, v(0.05, 0.43))
        "wall_plank" -> wallPlank(e)
        "wall_headstand" -> Fixes.was(e).tweak { legsDir(v(0.23, 1)) }
        "headstand_pushup" -> headstandPush(e)
        "hspu" -> tripod(Fixes.was(e), -0.03f)
        "wall_headstand_pushup" -> tripod(Fixes.was(e), 0.14f)
        "wall_headstand_pushup_negative" -> Fixes.was(e).let { m ->
            val t = tripod(m, 0.14f)
            Motion(listOf(m.keys[0].copy(pose = t.keys[0].pose), m.keys[1].copy(pose = t.keys[1].pose)), m.props, m.steps, m.view, m.tilt)
        }
        "ring_shoulder_stand" -> Fixes.was(e).tweak { copy(elbowPole = v(1, 0, -0.35)) }
        else -> null
    }

    private val POINTED = v(-0.168, -0.02)

    /** Upside down the feet stay flexed, so they do not flick round as the legs pass upright. */
    private fun Pose.flexed() = copy(toeL = footL + v(-0.17, 0.01), toeR = footR + v(-0.17, 0.01))

    /** Legs a hair short of locked, so the knees do not snap as the hips travel. */
    private fun Pose.softLegs(lean: Float) = legs { s -> legAlong(s, v(lean, 1), 0.858f) }

    private fun Motion.poses(f: (Int, Pose) -> Pose) = Motion(keys.mapIndexed { i, k -> k.copy(pose = f(i, k.pose)) }, props, steps, view, tilt, alternate)

    /** Moves the whole body but leaves the hands where they are. */
    private fun Pose.carry(d: V) = copy(pelvis = pelvis + d, footL = footL + d, footR = footR + d)

    /** Planche: the arms locked at the top, and a tucked leg's knee hanging under the hip instead of pointing at the sky. */
    private fun planche(e: Exercise, tuckedLegs: Boolean, one: Boolean = false): Motion {
        val push = e.id.endsWith("pushup")
        return Fixes.was(e).poses { i, p0 ->
            val low = push && i == 1
            val p = p0.carry(v(0, if (!low) 0.036 else if (tuckedLegs) 0.12 else 0.0))
            if (!tuckedLegs) p else run {
                val knee = if (low) v(0.36, -0.25) else v(0.14, -0.415)
                val shin = if (low) v(-0.42, 0.09) else v(-0.41, 0.13)
                fun foot(s: Int) = p.hip(s) + knee + shin
                val pole = p.pole(1f, -0.25f, 0.1f)
                if (one) p.copy(footL = foot(-1), kneePoleL = pole, toeL = foot(-1) + POINTED) else p.copy(footL = foot(-1), footR = foot(1), kneePole = pole, toeL = foot(-1) + POINTED, toeR = foot(1) + POINTED)
            }
        }
    }

    /** Tuck planche push-up: at the bottom the knees come up to the chest, so the feet stay off the floor. */
    private fun tuckPush(e: Exercise) = Fixes.was(e).poses { i, p0 ->
        val p = if (i != 1) p0 else p0.carry(v(0, 0.085)).let { q -> q.legs { s -> hip(s) + v(-0.04, -0.14) }.copy(kneePole = q.pole(1f, 0f, 0.05f)) }
        p.copy(toeL = p.footL + POINTED, toeR = p.footR + POINTED)
    }

    /** Straight arms all the way: the shoulders travel on a circle about the hands. */
    private fun plancheToHandstand(e: Exercise): Motion {
        val m = Fixes.was(e)
        val low = m.keys[0].pose.carry(v(0, 0.036))
        val high = m.keys[1].pose
        val hands = low.handR.y
        fun at(t: Float): Pose {
            val x = 0.22f * (1 - t)
            val sh = v(x, hands + sqrt(0.545f * 0.545f - x * x - 0.07f * 0.07f))
            val a = rad(90f * t)
            val u = v(cos(a), -sin(a))
            val p = B.torso(sh - u * B.TO_SH, sh).copy(elbowPole = low.elbowPole, handL = low.handL, handR = low.handR)
            return p.legs { s -> legAlong(s, -frame.u + frame.r * (0.75f * s)) }
        }
        val up = "Press up on straight arms, 3 s"; val down = "Lower back, 3 s"
        return Motion(listOf(
            Key(low, 0.5f, 1f, up, Ease.IN), Key(at(0.34f), 0f, 1f, up, Ease.LINEAR), Key(at(0.67f), 0f, 1f, up, Ease.OUT),
            Key(high, 0.7f, 1f, down, Ease.IN), Key(at(0.67f), 0f, 1f, down, Ease.LINEAR), Key(at(0.34f), 0f, 1f, down, Ease.OUT),
        ), m.props, m.steps, m.view, m.tilt)
    }

    private fun Pose.wide(k: Float) = legs { s -> legAlong(s, v(-1, 0.04, sideZ(s) * k)) }

    /** One-arm handstand: the hand under the body, the free arm straight out. */
    private fun Pose.oneArm(straddle: Boolean): Pose {
        val p = copy(pelvis = pelvis + v(0, -0.035), handL = v(handL.x, handL.y, -0.11))
        return p.copy(handR = p.armAlong(1, -p.frame.u * 0.45f + p.frame.r))
            .legs { s -> legAlong(s, v(0, 1, sideZ(s) * if (straddle) 0.45f else 0.02f)) }
    }

    private fun shift(e: Exercise): Motion {
        val m = Fixes.was(e)
        fun Pose.straddle() = legs { s -> legAlong(s, v(0, 1, sideZ(s) * 0.45f)) }
        val w = 0.19f
        val b0 = m.keys[0].pose
        val both = b0.copy(handL = v(b0.handL.x, b0.handL.y, -w), handR = v(b0.handL.x, b0.handL.y, w)).straddle()
        val over = both.shift(v(0, -0.018, -0.125)).copy(roll = 2f).straddle()
        val lifted = over.copy(handR = over.armAlong(1, v(0, -1, 0.7)))
        val p = listOf(both, over, lifted, over)
        return m.poses { i, _ -> p[i] }
    }

    private fun leverPress(e: Exercise): Motion {
        val m = Fixes.was(e)
        val pole = v(-1, 0, 0)
        return m.poses { i, p ->
            if (i == 0) p.copy(elbowPole = v(-1, -0.6, 0.1), elbowPoleL = pole) else {
                val q = p.copy(pelvis = p.pelvis + v(0, -0.035), elbowPole = v(1, -0.2, 0.15), elbowPoleL = pole)
                q.copy(handL = q.armAlong(-1, -q.frame.u * 0.45f - q.frame.r)).legs { s -> legAlong(s, v(0, 1, sideZ(s) * 0.45f)) }
            }
        }
    }

    /** Where the pelvis is when the shoulders are at [sh] and it is [reach] from [anchor] (knee or ankle), hips upward. */
    private fun hips(sh: V, anchor: V, reach: Float): V {
        val d = V(sh.x - anchor.x, sh.y - anchor.y, 0f)
        val len = d.len.coerceAtMost(reach + B.TO_SH - 0.002f)
        val dir = d.norm()
        val a = (reach * reach - B.TO_SH * B.TO_SH + len * len) / (2 * len)
        val h = sqrt((reach * reach - a * a).coerceAtLeast(0f))
        return V(anchor.x, anchor.y, 0f) + dir * a + V(-dir.y, dir.x, 0f) * h
    }

    /** Pike push-ups: legs stay straight, and the head comes down in front of the hands, not on them. */
    private fun pike(e: Exercise, low: V): Motion {
        val m = Fixes.was(e)
        return m.poses { i, p ->
            val sh = if (i == 0) v(-0.11, 0.615) else low
            val ankle = p.footR
            val spread = ankle.z - 0.09f
            val pelvis = hips(sh, ankle, sqrt(0.866f * 0.866f - spread * spread))
            val q = B.torso(pelvis, sh, base = p)
            // Toes on the floor or the bench.
            if (ankle.y < 0.2f) q.copy(toeL = p.footL + v(0.155, -0.07), toeR = p.footR + v(0.155, -0.07)) else q.copy(toeL = p.footL + v(-0.05, -0.16), toeR = p.footR + v(-0.05, -0.16))
        }
    }

    /** Knees down: shins flat behind, hips over the knees, head lowering in front of the hands. */
    private fun kneelingPike(e: Exercise): Motion {
        val m = Fixes.was(e)
        val knee = v(-0.62, 0.065)
        return m.poses { i, p ->
            val sh = if (i == 0) v(-0.20, 0.60) else v(-0.05, 0.26)
            B.torso(hips(sh, knee, 0.47f), sh, base = p)
                .let { q -> q.copy(kneePoleL = null, footL = v(-1.04, 0.085, -0.11), footR = v(-1.04, 0.085, 0.11), kneePole = q.pole(0f, -1f, 0f)) }.copy(toeL = v(-1.20, 0.03, -0.11), toeR = v(-1.20, 0.03, 0.11))
        }
    }

    /** Straight from shoulders to heels, the balls of the feet on the wall. */
    private fun wallPlank(e: Exercise): Motion {
        val m = Fixes.was(e)
        return m.poses { i, p ->
            val sh = v(-0.04, 0.63 + if (i == 1) 0.01 else 0.0)
            val ax = -1.21f
            val len = B.TO_SH + 0.897f
            val dx = sh.x - ax
            val ankle = v(ax, sh.y + sqrt(len * len - dx * dx))
            val u = (sh - ankle).norm()
            B.torso(sh - u * B.TO_SH, sh, base = p).legs { s -> v(ankle.x, ankle.y, sideZ(s) * 0.1f) }
                .copy(toeL = v(ax - 0.08, ankle.y - 0.15, -0.1), toeR = v(ax - 0.08, ankle.y - 0.15, 0.1))
        }
    }

    /** Headstand push-up: off the head, the shoulders come back over the hands. */
    private fun headstandPush(e: Exercise): Motion {
        val m = Fixes.was(e)
        return m.poses { i, p ->
            if (i != 1) p.softLegs(0.05f).flexed() else {
                val sh = v(-0.16, 0.63)
                B.torso(sh + v(0.02, B.TO_SH), sh, base = p).softLegs(0f).flexed()
            }
        }
    }

    /** Handstand push-up: at the bottom the head goes past the hands, so head and hands make a tripod. */
    private fun tripod(m: Motion, lean: Float) = m.poses { i, p ->
        if (i != 1) p.softLegs(if (lean > 0.1f) 0.26f else 0f).flexed() else {
            val sh = v(0.13, B.FW + 0.30f)
            B.torso(sh + v(-0.035, B.TO_SH), sh, base = p).softLegs(lean).flexed()
        }
    }
}
