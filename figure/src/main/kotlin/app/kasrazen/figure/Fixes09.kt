package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.feetAt
import app.kasrazen.figure.B.guard
import app.kasrazen.figure.B.key
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.shoulderMid
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.torso
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

internal object Fixes09 {
    fun of(e: Exercise): Motion? = when (e.id) {
        "b_march" -> drill(e, Stride.of(Sport.Gait.B_MARCH), 1.4f, "Knee up, reach, paw it down")
        "b_skip" -> drill(e, Stride.of(Sport.Gait.B_SKIP), 1.24f, "Skip, reach, paw it down")
        "straight_leg_bound" -> drill(e, Stride.of(Sport.Gait.STRAIGHT), 0.82f, "Legs straight, pull the ground back")
        "ankle_dribbles" -> drill(e, Stride.of(Sport.Gait.DRIBBLES), 0.70f, "Small quick steps over the ankle")
        "flying_20" -> drill(e, Stride.of(Sport.Gait.SPRINT), 0.70f, "Top speed, stay relaxed")
        "alternate_bounds" -> drill(e, Stride.of(Sport.Gait.BOUNDS), 1.10f, "Long springy strides")
        "speed_bounds" -> drill(e, Stride.of(Sport.Gait.BOUNDS), 0.82f, "Bound fast, quick off the ground")
        "fast_leg" -> fastLeg(e)
        "sprint" -> accelerate(e)
        "resisted_sprint" -> drill(e, lean(22f, 4.6f, 0.12f), 0.74f, "Lean in and push")
        "uphill_sprint" -> hill(e)
        "build_up_runs" -> buildUp(e)
        "wicket_runs" -> wickets(e)
        "accel_30" -> start(e, threePoint = true)
        "crouch_start_30" -> start(e, threePoint = false)
        "falling_start_20" -> fallingStart(e)
        "skips_for_height" -> skips(e)
        "broad_jump" -> broad(e)
        "hurdle_hops" -> hurdles(e)
        "single_leg_hops" -> hops(e)
        "walking_lunge_reach" -> lungeReach(e)
        "hip_openers" -> hipOpeners(e)
        "leg_swings" -> legSwings(e)
        "arm_circles_dry" -> armCircles(e)
        "streamline_stretch" -> streamline(e)
        "down_up_dog" -> dog(e)
        "dead_hang" -> Fixes.was(e).tweak { copy(pelvis = pelvis + v(0, -0.035f), footL = footL + v(0, -0.035f), footR = footR + v(0, -0.035f), toeL = null, toeR = null) }
        "fingertip_hang" -> Fixes.was(e).tweak { copy(pelvis = pelvis + v(0, -0.035f)) }
        "monkey_bars" -> monkey(e)
        "rope_pullup" -> ropePull(e)
        "rope_climbing" -> ropeClimb(e)
        "gym_climbing" -> climb(e)
        "front_stance" -> stance(e, Pose(pelvis = v(0.07, 0.72), kneePole = v(1, 0, 0.1)).legs { s -> if (s > 0) v(0.46, Dims.ANKLE_H, sideZ(s) * 0.15f) else v(-0.52, Dims.ANKLE_H, sideZ(s) * 0.12f) }.guard())
        "kata" -> kata(e)
        "jab" -> jab(e)
        else -> null
    }

    // ------------------------------------------------------------------ helpers

    private fun motion(e: Exercise, keys: List<Key>, props: List<Prop>? = null, view: Float? = null, tilt: Float = 6f, sides: Boolean? = null, steps: List<String>? = null): Motion {
        val m = Fixes.was(e)
        return Motion(keys, props ?: m.props, steps ?: m.steps, view ?: m.view, tilt, sides ?: m.alternate)
    }

    /** Poses sampled evenly over [seconds]. Never closer than the 0.06 s under which a key counts as a cut and fades. */
    private fun sampled(seconds: Float, say: String, pose: (Float) -> Pose): List<Key> {
        val n = floor(seconds / 0.063f).toInt().coerceAtLeast(4)
        return (0 until n).map { key(pose(it / n.toFloat()), say, 0f, seconds / n, Ease.LINEAR) }
    }

    private fun List<Key>.thenCut(hold: Float = 0f) = dropLast(1) + last().copy(hold = hold, move = 0.02f)

    private fun Pose.moved(d: V) = copy(pelvis = pelvis + d, handL = handL + d, handR = handR + d, footL = footL + d, footR = footR + d, toeL = toeL?.let { it + d }, toeR = toeR?.let { it + d })

    // ------------------------------------------------------------------ running

    private fun drill(e: Exercise, st: Stride, seconds: Float, say: String) =
        motion(e, sampled(seconds, say) { st.pose(it).copy(nod = minOf(st.pose(it).nod, 3f)) }, view = -12f)

    /** A driving sprint stride: leaning, landing close under the hips and pushing long behind. */
    private fun lean(deg: Float, speed: Float, reach: Float) = Stride(
        0.52f, speed, 0.28f, reach,
        listOf(Stride.Knot(.14f, -12f, 76f, -18f), Stride.Knot(.32f, 16f, 112f, -8f), Stride.Knot(.50f, 52f, 112f, 2f), Stride.Knot(.66f, 70f, 88f, 4f), Stride.Knot(.84f, 50f, 46f, 2f)),
        0.875f, 0.045f, deg, -8f, 50f, 96f, land = -8f, push = 56f,
    )

    private fun accelerate(e: Exercise): Motion {
        val parts = listOf(lean(30f, 4.4f, 0.06f) to "Push low and long", lean(22f, 5.2f, 0.12f) to "Rise a little", lean(13f, 6.2f, 0.20f) to "Run tall")
        val keys = parts.flatMap { (st, say) -> sampled(0.74f, say) { st.pose(it).copy(nod = 2f) } }
        return motion(e, keys.thenCut(), view = -12f)
    }

    private fun hill(e: Exercise): Motion {
        val slope = Prop.Slope(0.15f); val st = lean(18f, 3.6f, 0.16f)
        fun V.up() = this + v(0, slope.at(x))
        val keys = sampled(0.76f, "Drive the knees up the hill") { a ->
            val p = st.pose(a); val h = v(0, slope.at(0f))
            p.copy(nod = 2f, pelvis = p.pelvis + h, handL = p.handL + h, handR = p.handR + h, footL = p.footL.up(), footR = p.footR.up(), toeL = p.toeL?.up(), toeR = p.toeR?.up())
        }
        return motion(e, keys, listOf(Prop.Floor, slope), view = -12f)
    }

    private fun buildUp(e: Exercise): Motion {
        val jog = Stride.of(Sport.Gait.JOG); val run = Stride.of(Sport.Gait.RUN); val fast = lean(8f, 5.6f, 0.24f)
        fun part(st: Stride, seconds: Float, say: String) = sampled(seconds, say) { st.pose(it).copy(nod = 2f) }
        return motion(e, (part(jog, 0.78f, "Start at a jog") + part(jog, 0.76f, "Start at a jog") + part(run, 0.72f, "Build up") + part(run, 0.68f, "Build up") + part(fast, 0.66f, "About 80 percent") + part(fast, 0.64f, "About 80 percent")).thenCut(), view = -12f)
    }

    private fun fastLeg(e: Exercise): Motion {
        val jog = Stride.of(Sport.Gait.JOG)
        val whip = Stride(0.74f, 2.4f, 0.38f, 0.20f, listOf(Stride.Knot(.16f, -8f, 105f, -12f), Stride.Knot(.38f, 28f, 138f, -6f), Stride.Knot(.62f, 80f, 100f, 2f), Stride.Knot(.82f, 56f, 34f, 2f)), 0.885f, 0.065f, 5f, -14f, 25f)
        // Six steps: the third is a fast cycle of the right leg, the sixth of the left.
        val keys = sampled(2.34f, "Jog, then one fast cycle") { f ->
            val u = f * 3f; val a = u - floor(u)
            val p = when {
                u < 1f -> Motion.mirror(jog.pose((a + 0.5f) % 1f, whip))
                u >= 1.5f && u < 2.5f -> jog.pose(a, whip)
                else -> jog.pose(a)
            }
            p.copy(nod = 2f)
        }
        return motion(e, keys, view = -12f)
    }

    private fun wickets(e: Exercise): Motion {
        val st = Stride(0.58f, 2.3f, 0.30f, 0.12f, listOf(Stride.Knot(.20f, 4f, 100f, -6f), Stride.Knot(.42f, 50f, 115f, 0f), Stride.Knot(.64f, 74f, 96f, 4f), Stride.Knot(.86f, 40f, 40f, 0f)), 0.895f, 0.05f, 5f, -10f, 42f)
        val cycles = 2; val x0 = -st.length * cycles / 2
        val keys = (0 until cycles).flatMap { c -> sampled(0.80f, "Step over each one") { a -> st.pose(a).copy(nod = 2f).moved(v(x0 + st.length * (c + a), 0)) } }
        val cones = (0 until cycles * 2).map { Prop.Cone(x0 + 0.12f + 0.40f + it * st.length / 2, 0f, 0.13f) }
        return motion(e, keys.thenCut(), listOf<Prop>(Prop.Floor) + cones, view = -14f)
    }

    // ------------------------------------------------------------------ starts

    /** A foot flat on the ground at [x], pushing off its toes there, or swinging through the air. */
    private class Foot(val ankle: V, val toe: V)
    private fun flat(x: Float, s: Int) = Foot(v(x, Dims.ANKLE_H, s * 0.10f), v(x + 0.165f, 0.025f, s * 0.11f))
    private fun toes(x: Float, s: Int) = Foot(v(x + 0.06f, 0.17f, s * 0.10f), v(x + 0.17f, 0.025f, s * 0.11f))
    private fun air(x: Float, y: Float, s: Int) = Foot(v(x, y, s * 0.12f), v(x + 0.14f, y - 0.09f, s * 0.13f))

    /** One moment of a drive: [fwd] is the side whose arm is forward. */
    private fun driving(x: Float, y: Float, pitch: Float, l: Foot, r: Foot, fwd: Int): Pose =
        Pose(pelvis = v(x, y), pitch = pitch, nod = -4f, elbowPole = v(-1, -0.4, 0.2), kneePole = v(1, 0.15, 0.18))
            .copy(footL = l.ankle, toeL = l.toe, footR = r.ankle, toeR = r.toe)
            .arms { s -> local(if (s == fwd) v(0.30, 0.32, 0.22f * s) else v(-0.22, 0.14, 0.28f * s)) }

    private fun start(e: Exercise, threePoint: Boolean): Motion {
        val set = Pose(pelvis = v(-0.22, 0.80), pitch = 112f, nod = -14f, elbowPole = v(-0.3, 0, 1), kneePole = v(0.4, 1, 0.05))
            .copy(footL = v(-0.12, 0.11, -0.08), footR = v(-0.60, 0.14, 0.10), toeL = v(0.02, 0.025, -0.11), toeR = v(-0.47, 0.025, 0.11))
            .copy(handL = v(0.26, B.FW, -0.31), handR = v(0.26, B.FW, 0.31))
            .let { if (threePoint) it.copy(handL = it.local(v(-0.20, 0.16, -0.26)), elbowPoleL = v(-1, 0.3, 0.3)) else it }
        val drive = listOf(
            driving(0.12f, 0.80f, 56f, toes(-0.12f, -1), air(0.12f, 0.34f, 1), -1),
            driving(0.34f, 0.80f, 48f, air(-0.12f, 0.24f, -1), flat(0.36f, 1), -1),
            driving(0.66f, 0.84f, 42f, air(0.60f, 0.34f, -1), flat(0.36f, 1), 1),
            driving(0.96f, 0.84f, 36f, flat(1.02f, -1), toes(0.36f, 1), 1),
            driving(1.34f, 0.88f, 30f, flat(1.02f, -1), air(1.32f, 0.38f, 1), -1),
            driving(1.72f, 0.87f, 24f, toes(1.02f, -1), flat(1.76f, 1), -1),
            driving(2.10f, 0.91f, 18f, air(2.02f, 0.40f, -1), flat(1.76f, 1), 1),
            driving(2.44f, 0.90f, 14f, flat(2.50f, -1), toes(1.76f, 1), 1),
        )
        // Hands just off the ground, hips already going forward.
        val leave = set.copy(pelvis = v(-0.06, 0.82), pitch = 82f, nod = -8f, elbowPole = v(-0.5, -0.1, 0.9), elbowPoleL = null)
            .arms { s -> armAlong(s, v(if (s < 0) 0.5 else -0.35, -1, s * 0.42f)) }
        val says = listOf("Drive out low", "Drive out low", "Push the ground back", "Push the ground back", "Rise gradually", "Rise gradually", "Run tall", "Run tall")
        val keys = listOf(key(set, "Set", 1.1f, 0.30f, Ease.IN), key(leave, "Drive out low", 0f, 0.20f, Ease.LINEAR)) + drive.mapIndexed { i, p -> key(p, says[i], 0f, 0.19f, Ease.LINEAR) }
        return motion(e, keys.thenCut(0.25f), listOf(Prop.Floor), view = -10f)
    }

    private fun fallingStart(e: Exercise): Motion {
        val w = Fixes.was(e).keys
        val drive = listOf(
            driving(0.60f, 0.83f, 38f, toes(0f, -1), air(0.66f, 0.30f, 1), -1),
            driving(0.80f, 0.82f, 34f, air(0.24f, 0.26f, -1), flat(0.84f, 1), -1),
            driving(1.12f, 0.86f, 30f, air(1.08f, 0.36f, -1), flat(0.84f, 1), 1),
            driving(1.44f, 0.86f, 26f, flat(1.50f, -1), toes(0.84f, 1), 1),
            driving(1.82f, 0.90f, 20f, flat(1.50f, -1), air(1.80f, 0.40f, 1), -1),
            driving(2.20f, 0.89f, 16f, toes(1.50f, -1), flat(2.24f, 1), -1),
        )
        val keys = listOf(w[0].copy(move = 0.9f), w[1].copy(move = 0.26f)) + drive.map { key(it, "Push out hard", 0f, 0.20f, Ease.LINEAR) }
        return motion(e, keys.thenCut(0.25f), view = -12f)
    }

    // ------------------------------------------------------------------ plyometrics

    private fun skips(e: Exercise): Motion {
        fun p(y: Float, pitch: Float) = Pose(pelvis = v(0, y), pitch = pitch, elbowPole = v(-1, -0.6, 0.3), kneePole = v(1, 0.1, 0.05))
        fun Pose.swing(l: V, r: V) = arms { s -> local(if (s < 0) l else r.mirrorZ()) }
        val high = v(0.30, 0.76, -0.22); val low = v(-0.20, 0.10, -0.28)
        // Right knee drives, off the left foot.
        val apex = p(1.13f, 3f).legs { s -> if (s > 0) hip(s) + v(0.38, -0.40) else hip(s) + v(-0.10, -0.83) }.swing(high, low)
        val land = p(0.90f, 8f).legs { s -> if (s < 0) v(0.0, Dims.ANKLE_H, -0.09f) else hip(s) + v(0.26, -0.56) }.swing(v(0.24, 0.40, -0.24), v(0.02, 0.10, -0.28))
        val step = p(0.89f, 10f).legs { s -> if (s > 0) v(0.06, Dims.ANKLE_H, 0.09f) else hip(s) + v(-0.20, -0.62) }.swing(v(0.02, 0.10, -0.28), v(0.10, 0.20, -0.28))
        val off = p(0.99f, 6f).copy(footR = v(0.05, 0.17, 0.09), toeR = v(0.17, 0.025, 0.10)).let { b -> b.copy(footL = b.hip(-1) + v(0.24, -0.55), toeL = b.hip(-1) + v(0.38, -0.64)) }.swing(low, v(0.30, 0.50, -0.24))
        val one = listOf(key(apex, "Drive the knee and arm up", 0.05f, 0.24f, Ease.IN), key(land, "Land lightly", 0f, 0.17f, Ease.LINEAR), key(step, "Step", 0f, 0.14f, Ease.LINEAR), key(off, "Push up", 0f, 0.22f, Ease.OUT))
        return motion(e, one + one.map { it.copy(pose = Motion.mirror(it.pose)) }, view = -14f)
    }

    private fun broad(e: Exercise): Motion {
        val w = Fixes.was(e).keys
        val off = Pose(pelvis = v(0.16, 0.99), pitch = 30f, kneePole = v(1, 0, 0.2))
            .copy(footL = v(0.06, 0.17, -0.14), footR = v(0.06, 0.17, 0.14), toeL = v(0.17, 0.025, -0.15), toeR = v(0.17, 0.025, 0.15)).arms { s -> armAlong(s, v(0.9, 0.3, s * 0.15f)) }
        val touch = Pose(pelvis = v(0.80, 0.86), pitch = 22f, kneePole = v(1, 0, 0.2)).feetAt(0.95f, Dims.ANKLE_H, 0.14f).arms { s -> armAlong(s, v(1, 0.15, s * 0.1f)) }
        val keys = listOf(w[0], w[1].copy(hold = 0.06f, move = 0.18f, ease = Ease.IN), key(off, "Jump forward", 0f, 0.17f, Ease.OUT), w[2].copy(move = 0.30f, ease = Ease.IN),
            key(touch, "Land with soft knees", 0f, 0.22f, Ease.OUT), w[3])
        return motion(e, keys)
    }

    private fun hurdles(e: Exercise): Motion {
        fun arms(p: Pose, d: V) = p.arms { s -> armAlong(s, v(d.x, d.y, s * 0.14f)) }
        val hop = 0.62f; val x0 = -0.95f
        val keys = (0 until 3).flatMap { i ->
            val x = x0 + i * hop
            val dip = arms(Pose(pelvis = v(x - 0.08f, 0.79f), pitch = 28f, kneePole = v(1, 0, 0.15)).feetAt(x, Dims.ANKLE_H, 0.11f), v(-0.5, -1))
            val off = arms(Pose(pelvis = v(x + 0.08f, 0.99f), pitch = 14f, kneePole = v(1, 0, 0.15))
                .copy(footL = v(x + 0.06f, 0.17f, -0.11f), footR = v(x + 0.06f, 0.17f, 0.11f), toeL = v(x + 0.17f, 0.025f, -0.12f), toeR = v(x + 0.17f, 0.025f, 0.12f)), v(0.8, -0.2))
            val top = arms(Pose(pelvis = v(x + 0.28f, 1.20f), pitch = 14f, kneePole = v(1, 0.2, 0.15)).feetAt(x + 0.36f, 0.56f, 0.11f), v(1, 0.15))
            val land = arms(Pose(pelvis = v(x + hop - 0.04f, 0.90f), pitch = 16f, kneePole = v(1, 0, 0.15)).feetAt(x + hop, Dims.ANKLE_H, 0.11f), v(0.5, -0.8))
            listOf(key(dip, "Quick dip", 0f, 0.14f, Ease.IN), key(off, "Hop over", 0f, 0.20f, Ease.OUT), key(top, "Knees up", 0f, 0.22f, Ease.IN), key(land, "Straight into the next", 0f, 0.16f, Ease.OUT))
        }
        val cones = (0 until 3).map { Prop.Cone(x0 + it * hop + 0.40f, 0f, 0.20f) }
        return motion(e, keys.thenCut(0.5f), listOf<Prop>(Prop.Floor) + cones, view = -20f)
    }

    private fun hops(e: Exercise): Motion {
        val hop = 0.62f; val x0 = -0.95f
        fun Pose.run(right: Float) = arms { s -> local(if (s * right > 0) v(0.28, 0.34, 0.24f * s) else v(-0.20, 0.14, 0.28f * s)) }.copy(elbowPole = v(-1, -0.4, 0.2))
        /** The free left leg, from the hip. */
        fun Pose.free(x: Float, y: Float) = copy(footL = hip(-1) + v(x, y), toeL = hip(-1) + v(x + 0.13f, y - 0.11f))
        val keys = (0 until 3).flatMap { i ->
            val x = x0 + i * hop
            val on = Pose(pelvis = v(x - 0.03f, 0.86f), pitch = 12f, kneePole = v(1, 0, 0.1)).copy(footR = v(x, Dims.ANKLE_H, 0.07f), toeR = v(x + 0.165f, 0.025f, 0.08f)).free(-0.18f, -0.56f).run(-1f)
            val off = Pose(pelvis = v(x + 0.14f, 0.99f), pitch = 9f, kneePole = v(1, 0, 0.1)).copy(footR = v(x + 0.06f, 0.17f, 0.07f), toeR = v(x + 0.17f, 0.025f, 0.08f)).free(0.24f, -0.50f).run(1f)
            val up = Pose(pelvis = v(x + 0.34f, 1.09f), pitch = 8f, kneePole = v(1, 0, 0.1)).let { p -> p.copy(footR = p.hip(1) + v(-0.20, -0.62), toeR = p.hip(1) + v(-0.12, -0.76)) }.free(0.22f, -0.58f).run(1f)
            val land = Pose(pelvis = v(x + hop - 0.06f, 0.93f), pitch = 10f, kneePole = v(1, 0, 0.1)).copy(footR = v(x + hop, Dims.ANKLE_H, 0.07f), toeR = v(x + hop + 0.165f, 0.025f, 0.08f)).free(-0.10f, -0.60f).run(-1f)
            listOf(key(on, "Hop forward", if (i == 0) 0.1f else 0f, 0.16f, Ease.IN), key(off, "Cycle the leg", 0f, 0.18f, Ease.OUT), key(up, "Land on the same foot", 0f, 0.20f, Ease.IN), key(land, "Soft knee", 0f, 0.18f, Ease.OUT))
        }
        return motion(e, keys.thenCut(0.1f), view = -20f, sides = true)
    }

    // ------------------------------------------------------------------ warm-ups

    private fun lungeReach(e: Exercise): Motion {
        val w = Fixes.was(e).keys
        fun up(p: Pose) = p.pelvis.y < 0.75f
        val posed = w.map { k -> if (!up(k.pose)) k else k.copy(pose = k.pose.copy(elbowPole = v(-1, -0.2, 0.3), elbowPoleL = null).arms { s -> armAlong(s, v(0.22, 1, s * 0.12f)) }) }
        // Between arms down and arms up they pass straight out in front, not through a bent scramble by the head.
        val keys = posed.indices.flatMap { i ->
            val a = posed[i]; val b = posed[(i + 1) % posed.size]
            if (up(a.pose) == up(b.pose)) listOf(a)
            else {
                val mid = Motion.blend(a.pose, b.pose, 0.5f).copy(elbowPole = v(-0.3, -1, 0.3), elbowPoleL = null).arms { s -> armAlong(s, v(1, 0.15, s * 0.12f)) }
                listOf(a.copy(move = a.move / 2), Key(mid, 0f, a.move / 2, a.say, Ease.LINEAR))
            }
        }
        return motion(e, keys, tilt = Fixes.was(e).tilt)
    }

    private fun hipOpeners(e: Exercise): Motion {
        fun p(leg: Pose.() -> V, pole: V) = Pose(pelvis = v(0, Dims.STAND - 0.01f, -0.05f), kneePole = pole, kneePoleL = v(1, 0, -0.1), elbowPole = v(-0.3, 0, 1))
            .let { b -> b.copy(footL = v(0, Dims.ANKLE_H, -0.09f), footR = b.leg()) }.arms { s -> local(v(-0.02, 0.18, 0.265f * s)) }
        val down = p({ v(0.04, 0.12, 0.11) }, v(1, 0, 0.15))
        val front = p({ hip(1) + v(0.32, -0.38, 0.02) }, v(1, 0.6, 0.1))
        val side = p({ hip(1) + v(0.04, -0.38, 0.38) }, v(0.3, 0.3, 1))
        val keys = listOf(key(down, "Lift the knee in front", 0.2f, 0.7f), key(front, "Circle it out", 0.1f, 0.8f), key(side, "Lower", 0.1f, 0.8f),
            key(down, "Now up to the side", 0.3f, 0.7f), key(side, "Circle it in", 0.1f, 0.8f), key(front, "Lower", 0.1f, 0.8f))
        return motion(e, keys, view = -55f, sides = true)
    }

    private fun legSwings(e: Exercise): Motion {
        val w = Fixes.was(e).keys
        val front = listOf(w[0], w[1], w[0], w[1].copy(move = 0.02f))
        val yaw = if (Pose(yaw = 90f).frame.f.z < 0f) 90f else -90f
        fun side(out: Float): Pose {
            val b = Pose(pelvis = v(0.0, Dims.STAND - 0.01f, -0.08f), yaw = yaw, pitch = 6f, elbowPole = v(0, -1, 0.5))
            val stand = v(0, Dims.ANKLE_H, -0.08f) - b.frame.r * 0.11f
            return b.copy(footL = stand, footR = b.legAlong(1, v(0, -1, 0) + b.frame.r * out + b.frame.f * 0.30f, Dims.LEG - 0.02f))
                .arms { s -> v(0.03 - b.frame.r.x * -0.0f, if (s < 0) 1.24f else 1.12f, -0.50f) }
        }
        val across = listOf(key(side(0.75f), "Swing out to the side", 0f, 0.65f), key(side(-0.25f), "And across in front", 0f, 0.65f),
            key(side(0.75f), "Swing out to the side", 0f, 0.65f), key(side(-0.25f), "And across", 0f, 0.02f))
        return motion(e, front + across, view = -34f)
    }

    private fun armCircles(e: Exercise): Motion {
        fun stand() = Pose().feetAt(0f, Dims.ANKLE_H, 0.11f)
        fun big(a: Float) = stand().copy(elbowPole = v(-cos(a), -sin(a), 0.2)).arms { s -> armAlong(s, v(sin(a) * 0.94f, -cos(a), s * 0.34f)) }
        fun small(a: Float) = stand().copy(elbowPole = v(-1, -0.3, 0)).arms { s -> armAlong(s, v(sin(a) * 0.22f, 0.02f + cos(a) * 0.22f, s * 1f)) }
        val two = 2 * PI.toFloat()
        val keys = sampled(2.2f, "Big circles forward") { big(-two * it) } + sampled(2.2f, "Big circles forward") { big(-two * it) } +
            sampled(2.2f, "Now backward") { big(two * it) } + sampled(2.2f, "Now backward") { big(two * it) } +
            listOf(key(big(0f), "Arms out", 0f, 0.6f)) +
            (0 until 4).flatMap { sampled(0.56f, "Small fast circles") { small(two * it) } }.let { it.dropLast(1) + it.last().copy(move = 0.6f) }
        return motion(e, keys)
    }

    private fun streamline(e: Exercise): Motion {
        fun p(roll: Float, up: Float) = Pose(roll = roll, nod = 8f, elbowPole = v(-0.3, 0, 1)).feetAt(0f, Dims.ANKLE_H, 0.085f)
            .copy(pelvis = v(0, Dims.STAND + up, roll * 0.002f))
            .arms { s -> local(v(if (s > 0) -0.045 else -0.075, Dims.TORSO - Dims.SHOULDER_DROP + 0.525f, s * 0.012f)) }
        val keys = listOf(key(p(0f, -0.006f), "Squeeze your ears and reach", 1.4f, 1.2f), key(p(0f, 0.004f), "Reach tall", 0.3f, 1.4f),
            key(p(11f, -0.004f), "Lean gently to one side", 0.8f, 1.4f), key(p(0f, 0.004f), "Back to the middle", 0.3f, 1.4f),
            key(p(-11f, -0.004f), "And the other", 0.8f, 1.4f))
        return motion(e, keys, view = -55f)
    }

    private fun dog(e: Exercise): Motion {
        val w = Fixes.was(e).keys
        val down = w[0].pose.copy(toeL = v(-0.80, 0.025, -0.12), toeR = v(-0.80, 0.025, 0.12), nod = 6f)
        val up = torso(v(-0.14, 0.23), v(0.12, 0.60)).copy(arch = 0.8f, nod = -18f, elbowPole = v(-1, 0, 0.2), kneePole = v(1, 0, 0.05))
            .copy(handL = v(0.17, B.FW, -0.36), handR = v(0.17, B.FW, 0.36), footL = v(-0.98, 0.11, -0.12), footR = v(-0.98, 0.11, 0.12),
                toeL = v(-0.92, 0.02, -0.12), toeR = v(-0.92, 0.02, 0.12))
        fun wide(p: Pose) = p.copy(handL = v(0.17, B.FW, -0.36), handR = v(0.17, B.FW, 0.36))
        val mid = wide(B.line(-0.96f, 0.14f, 0.50f).copy(elbowPole = v(-1, -0.3, 0.3), nod = -8f)).copy(footL = v(-0.98, 0.11, -0.12), footR = v(-0.98, 0.11, 0.12), toeL = v(-0.92, 0.02, -0.12), toeR = v(-0.92, 0.02, 0.12))
        val keys = listOf(key(wide(down), "Lower and glide forward", 1f, 0.8f), key(mid, "Chest through", 0f, 0.8f), key(up, "Open the chest", 1f, 0.8f), key(mid, "Push the hips back up", 0f, 0.8f))
        return motion(e, keys)
    }

    // ------------------------------------------------------------------ grip

    private fun monkey(e: Exercise): Motion {
        val hang = Fixes.was(e).keys[0].pose.copy(toeL = null, toeR = null)
        val gap = 0.32f; val wy = 2.25f; val x0 = -gap
        val base = Upper.pullUp(Upper.PullKind.DEAD_HANG).keys[0].pose
        /** [l] and [r] are the rung each hand holds; -1 is on its way. */
        fun at(body: Float, up: Float, l: Float, r: Float, pitch: Float): Pose {
            val d = v(body - base.pelvis.x, up - 0.035f)
            fun hand(rung: Float, s: Int) = if (rung < -0.5f) v(body + 0.20f, wy - 0.70f, s * 0.26f) else v(x0 + rung * gap, wy, s * 0.17f)
            val p = base.copy(pitch = pitch, pelvis = base.pelvis + d)
            return p.copy(handL = hand(l, -1), handR = hand(r, 1)).legs { s -> p.legAlong(s, v(0.08f - pitch * 0.012f, -1)) }
        }
        check(hang.fists == base.fists)
        val keys = (0..1).flatMap { i ->
            val a = x0 + i * gap; val n = i.toFloat()
            listOf(key(at(a, 0f, n, n, 0f), "Swing and reach", 0.15f, 0.3f),
                key(at(a + 0.04f, 0f, n, -1f, -5f), "Reach to the next rung", 0f, 0.3f),
                key(at(a + gap / 2, 0.028f, n, n + 1, 0f), "Shift your weight across", 0.05f, 0.3f),
                key(at(a + gap - 0.04f, 0f, -1f, n + 1, 5f), "Bring the other hand", 0f, 0.3f))
        } + key(at(x0 + 2 * gap, 0f, 2f, 2f, 0f), "Hang on the rung", 0.6f, 0.02f)
        val rungs = (0..2).map { Prop.Bar(2.3f, x0 + it * gap, posts = false) }
        return motion(e, keys, listOf<Prop>(Prop.Floor) + rungs, view = -62f, tilt = 4f)
    }

    private const val TOP = 2.15f

    /** The body on a rope with its shoulders at [sy], the hands at heights [l] and [r]. */
    private fun onRope(base: Pose, sy: Float, l: Float, r: Float): Pose {
        val p = base.copy(pelvis = base.pelvis + v(0, sy - base.shoulderMid().y))
        return p.copy(handL = v(0, l, -0.04f), handR = v(0, r, 0.04f), toeL = null, toeR = null)
    }

    private fun ropePull(e: Exercise): Motion {
        val base = Fixes.was(e).keys[0].pose
        fun at(sy: Float, l: Float, r: Float): Pose { val p = onRope(base, TOP + sy, TOP + l, TOP + r); return p.legs { s -> p.legAlong(s, v(0.08, -1)) } }
        val k0 = at(-0.47f, 0f, -0.22f); val k1 = at(-0.25f, 0f, -0.22f); val k2 = at(-0.25f, 0f, 0.22f); val k3 = at(-0.03f, 0f, 0.22f); val k4 = at(-0.03f, 0.44f, 0.22f)
        val keys = listOf(key(k0, "Pull", 0.3f, 0.8f), key(k1, "Reach the lower hand higher", 0.1f, 0.6f), key(k2, "Pull", 0.1f, 0.8f), key(k3, "Reach higher", 0.1f, 0.6f),
            key(k4, "Climb down, hand under hand", 0.4f, 0.6f), key(k3, "Lower slowly", 0.1f, 1f), key(k2, "Move the top hand down", 0.1f, 0.6f), key(k1, "Lower slowly", 0.1f, 1f))
        return motion(e, keys, view = -50f, tilt = 4f)
    }

    private fun ropeClimb(e: Exercise): Motion {
        val base = Upper.pullUp(Upper.PullKind.ROPE).keys[0].pose
        fun at(sy: Float, l: Float, r: Float, foot: Float): Pose {
            val p = onRope(base, sy, l, r)
            return p.legs { s -> v(0.03, foot, sideZ(s) * 0.055f) }.copy(kneePole = v(1, 0.3, 0.7))
        }
        val h = TOP - 0.25f
        // How far the ankles sit below the pelvis, legs long and knees drawn up.
        fun pelvis(sy: Float) = base.pelvis.y + sy - base.shoulderMid().y
        val low = h - 0.47f; val high = h - 0.20f; val step = 0.34f
        val keys = ArrayList<Key>()
        var f = pelvis(low) - 0.74f
        keys += key(at(low, h, h - 0.22f, f), "Knees up", 0.2f, 0.8f)
        for (i in 0..1) {
            val d = i * step
            f = pelvis(low + d) - 0.40f
            keys += key(at(low + d, h + d, h - 0.22f + d, f), "Pinch the rope and stand up", 0.2f, 0.9f)
            keys += key(at(high + d, h + d, h - 0.22f + d, f), "Reach higher", 0.1f, 0.45f)
            keys += key(at(high + d, h + d, h + step - 0.10f + d, f), "Other hand above", 0f, 0.45f)
            keys += key(at(low + step + d, h + step + d, h + step - 0.22f + d, f), "Knees up again", 0.2f, 0.7f)
        }
        keys += key(at(low + 2 * step, h + 2 * step, h + 2 * step - 0.22f, pelvis(low + 2 * step) - 0.40f), "Climb down hand under hand", 0.6f, 0.02f)
        return motion(e, keys, view = -45f, tilt = 4f)
    }

    private fun climb(e: Exercise): Motion {
        val wall = 0.50f
        /** Heights of the right hand, left hand, right foot, left foot and pelvis. */
        class C(val rh: Float, val lh: Float, val rf: Float, val lf: Float, val y: Float)
        fun pose(c: C, away: Int = 0, x: Float = 0.17f) = Pose(pelvis = v(x, c.y), pitch = -3f, nod = -12f, elbowPole = v(-0.5, -1, 0.7), kneePole = v(0.7, 0.2, 1)).copy(
            handR = v(wall - 0.03f - if (away == 1) 0.09f else 0f, c.rh, 0.24f), handL = v(wall - 0.03f - if (away == 2) 0.09f else 0f, c.lh, -0.24f),
            footR = v(wall - 0.18f - if (away == 3) 0.08f else 0f, c.rf, 0.20f), footL = v(wall - 0.18f - if (away == 4) 0.08f else 0f, c.lf, -0.18f),
        )
        val step = 0.28f
        val keys = ArrayList<Key>()
        var c = C(1.66f, 1.50f, 0.30f, 0.16f, 0.78f)
        fun go(next: C, limb: Int, say: String) {
            val mid = C((c.rh + next.rh) / 2, (c.lh + next.lh) / 2, (c.rf + next.rf) / 2 + if (limb == 3) 0.04f else 0f, (c.lf + next.lf) / 2 + if (limb == 4) 0.04f else 0f, c.y)
            keys += key(pose(c), say, 0.15f, 0.25f, Ease.IN); keys += key(pose(mid, limb), say, 0f, 0.25f, Ease.OUT); c = next
        }
        fun push(y: Float) { keys += key(pose(c), "Push with your legs", 0.1f, 0.7f); c = C(c.rh, c.lh, c.rf, c.lf, y) }
        for (i in 0..1) {
            go(C(c.rh, c.lh, c.rf, c.lf + step, c.y), 4, "Step up with one foot")
            push(c.y + step / 2)
            go(C(c.rh + step, c.lh, c.rf, c.lf, c.y), 1, "Reach with one hand")
            go(C(c.rh, c.lh, c.rf + step, c.lf, c.y), 3, "Step up with the other foot")
            push(c.y + step / 2)
            go(C(c.rh, c.lh + step, c.rf, c.lf, c.y), 2, "Reach with the other hand")
        }
        keys += key(pose(c), "Straight arms, rest", 0.8f, 0.02f)
        return motion(e, keys, view = 42f, tilt = 4f)
    }

    // ------------------------------------------------------------------ martial arts

    private fun stance(e: Exercise, p: Pose) = motion(e, B.hold(p, "Hold the stance. Breathe."), tilt = Fixes.was(e).tilt)

    private fun kata(e: Exercise): Motion {
        val w = Fixes.was(e).keys
        val keys = ArrayList<Key>()
        for ((i, k) in w.withIndex()) {
            val a = k.pose; val b = w[(i + 1) % w.size].pose
            val left = (a.footL - b.footL).len > 0.08f && a.footL.y < 0.15f && b.footL.y < 0.15f
            val right = (a.footR - b.footR).len > 0.08f && a.footR.y < 0.15f && b.footR.y < 0.15f
            if (!left && !right) { keys += k; continue }
            // Step: one foot at a time, lifted clear of the floor, never slid.
            val parts = (if (left) 1 else 0) + (if (right) 1 else 0)
            val t = k.move / (parts * 2)
            keys += k.copy(move = t, ease = Ease.IN)
            var n = 0
            var la = a.footL; var ra = a.footR
            for (side in listOf(-1, 1)) {
                if (side < 0 && !left || side > 0 && !right) continue
                val up = Motion.blend(a, b, (n * 2 + 1f) / (parts * 2)).let {
                    if (side < 0) it.copy(footL = lerp(a.footL, b.footL, 0.5f) + v(0, 0.08f), footR = ra, toeL = null, toeR = null)
                    else it.copy(footR = lerp(a.footR, b.footR, 0.5f) + v(0, 0.08f), footL = la, toeL = null, toeR = null)
                }
                keys += Key(up, 0f, t, k.say, Ease.LINEAR)
                if (side < 0) la = b.footL else ra = b.footR
                n++
                if (n < parts) keys += Key(Motion.blend(a, b, n.toFloat() / parts).copy(footL = la, footR = ra, toeL = null, toeR = null), 0f, t, k.say, Ease.LINEAR)
            }
        }
        return motion(e, keys, tilt = Fixes.was(e).tilt)
    }

    private fun jab(e: Exercise): Motion {
        val w = Fixes.was(e).keys
        val base = w[0].pose
        val out = base.copy(yaw = -40f, pelvis = base.pelvis + v(0.06, -0.01f), footR = v(-0.23, 0.13, 0.16), toeR = v(-0.09, 0.025, 0.15)).guard()
            .let { it.copy(handL = it.armAlong(-1, v(1, 0.06, 0.04)), elbowPoleL = v(0, -1, -0.3), footL = base.footL) }
        val guard = base.copy(toeR = v(-0.09, 0.025, 0.17))
        return motion(e, listOf(key(guard, "Snap the lead hand out", 0.5f, 0.14f, Ease.OUT), key(out, "And straight back to guard", 0.07f, 0.28f)), tilt = Fixes.was(e).tilt)
    }
}
