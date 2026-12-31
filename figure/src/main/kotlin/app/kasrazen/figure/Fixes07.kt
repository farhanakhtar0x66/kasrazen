package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.FW
import app.kasrazen.figure.B.TO_SH
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.armsDir
import app.kasrazen.figure.B.feetAt
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.key
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.torso
import app.kasrazen.figure.B.up
import kotlin.math.cos
import kotlin.math.sin

internal object Fixes07 {
    fun of(e: Exercise): Motion? = when (e.id) {
        "parallel_squat" -> squat(e, 0.55f, 28f)
        "full_squat" -> squat(e, 0.415f, 33f)
        "wall_sit" -> Fixes.was(e).tweak { arms { s -> hand(s) + v(0, 0.035, 0.01f * s) } }
        "paused_deep_squat" -> squat(e, 0.415f, 33f, dn = 2f, pause = 3f, upT = 1.1f)
        "tempo_squat" -> squat(e, 0.415f, 33f, dn = 4f, pause = 2f, upT = 0.8f)
        "hindu_squat" -> hindu(e)
        "assisted_squat" -> assistedSquat(e)
        "air_sit" -> Fixes.was(e).tweak { sitPose(this) }
        "assisted_cossack_squat" -> Fixes.was(e).tweak(props = listOf(Prop.Floor, Prop.Pole(0.46f))) { copy(handL = v(0.42, 1.02, -0.02)) }
        "partial_pistol_squat" -> pistol(Fixes.was(e), 30f)
        "pistol_squat" -> pistol(Fixes.was(e), 37f)
        "elevated_friction_pistol" -> pistol(Fixes.was(e), 37f, up = 0.05f)
        "weighted_pistol_squat" -> pistol(Fixes.was(e), 37f).tweak { arms { s -> local(v(0.36, 0.50, 0.13f * s)) }.copy(elbowPole = v(-0.1, -0.35, 1)) }
        "assisted_pistol_squat" -> assistedPistol(e)
        "beginner_shrimp_squat", "intermediate_shrimp_squat" -> freeShrimp(Fixes.was(e))
        "lateral_lunge" -> lateralLunge(e)
        "curtsy_lunge" -> curtsy(e)
        "split_squat", "deficit_split_squat" -> tallTop(Fixes.was(e), 0.075f)
        "bulgarian_split_squat" -> tallTop(Fixes.was(e), 0.14f)
        "jumping_lunge" -> jumpingLunge(e)
        "assisted_sissy_squat" -> sissy(e)
        "standing_leg_curl" -> Fixes.was(e).tweak(props = listOf(Prop.Floor, Prop.Block(0.47f, 0.72f, 1.07f, -0.34f, 0.34f, legs = true))) { handsAt(0.46f, 1.10f, 0.2f) }
        "hip_thrust" -> Fixes.was(e).tweak { copy(nod = 22f) }
        "hip_nordic_90" -> hipNordic(e, 90f, 22f)
        "hip_nordic_45" -> hipNordic(e, 45f, 40f)
        "harop_curl" -> harop(e, bent = false)
        "bent_hip_harop_curl" -> harop(e, bent = true)
        "tuck_one_leg_nordic" -> tuckNordic(e)
        else -> null
    }

    private fun Pose.bend(lean: Float, pelvis: V): Pose =
        torso(pelvis, pelvis + v(sin(rad(lean)), cos(rad(lean))) * TO_SH, base = this)

    // ---------------------------------------------------------------- squats

    /** Hips back first, then down; chest up, head level; arms come up to just under shoulder height. */
    private fun squat(e: Exercise, depth: Float, lean: Float, dn: Float = 2f, pause: Float = 0.35f, upT: Float = 1.1f): Motion {
        val m = Fixes.was(e)
        val top = Pose().feetAt(0f, Dims.ANKLE_H, 0.17f).copy(kneePole = v(1, 0, 0.42), arch = 0.15f).arms { s -> armAlong(s, v(0.20, -1, 0.24f * s)) }
        val mid = top.bend(lean * 0.72f, v(-0.17, (Dims.STAND + depth) * 0.5f + 0.04f)).copy(arch = 0.65f, nod = -9f).arms { s -> armAlong(s, v(1, -0.60, 0.16f * s)) }
        val low = top.bend(lean, v(-0.21, depth)).copy(arch = 0.9f, nod = -14f).armsDir(v(1, -0.24))
        val keys = listOf(
            key(top, "Sit your hips back and down", 0.4f, dn * 0.5f), key(mid, "Chest up, knees out", 0f, dn * 0.5f),
            key(low, if (pause > 1f) "Hold at the bottom" else "Drive the floor away", pause, upT * 0.5f), key(mid, "Stand tall", 0f, upT * 0.5f),
        )
        return Motion(keys, m.props, m.steps, m.view, m.tilt)
    }

    private fun sitPose(p: Pose): Pose = p.bend(28f, p.pelvis.copy(x = -0.24f, y = p.pelvis.y)).copy(arch = 0.8f, nod = -12f).armsDir(v(1, -0.2))

    private fun hindu(e: Exercise): Motion {
        val m = Fixes.was(e)
        fun Pose.toes(heel: Float) = copy(toeL = v(0.17, 0.015, -0.17), toeR = v(0.17, 0.015, 0.17))
            .legs { s -> v(heel * 0.3f, Dims.ANKLE_H + heel, sideZ(s) * 0.17f) }
        val base = Pose(kneePole = v(1, 0, 0.35), elbowPole = v(-1, -0.2, 0.4))
        fun Pose.reach(d: V) = copy(elbowPole = v(-0.4, -0.6, 0.6)).arms { s -> armAlong(s, d + v(0, 0, 0.30f * s), 0.52f) }
        val top = base.toes(0f).reach(v(1, -0.15))
        val pull = base.bend(20f, v(-0.14, 0.72)).toes(0.01f).copy(arch = 0.4f, nod = -6f).copy(elbowPole = v(-0.7, -0.2, 0.6)).arms { s -> local(v(-0.18, 0.14, 0.33f * s)) }
        val low = base.bend(24f, v(-0.04, 0.40)).toes(0.085f).copy(arch = 0.35f, nod = -8f).reach(v(-0.35, -1))
        val rise = base.bend(22f, v(-0.10, 0.70)).toes(0.02f).copy(arch = 0.4f, nod = -6f).reach(v(0.5, -0.85))
        val keys = listOf(
            key(top, "Pull your arms back as you sit", 0.1f, 0.6f), key(pull, "Sit down, rise onto your toes", 0f, 0.6f),
            key(low, "Swing your arms forward and stand", 0.1f, 0.55f), key(rise, "Stand up", 0f, 0.55f),
        )
        return Motion(keys, m.props, listOf("Feet about shoulder-width apart.", "Pull your arms back and sit all the way down, rising onto your toes.", "Swing your arms forward and stand up.", "Keep a smooth, steady rhythm."), m.view, m.tilt)
    }

    private fun assistedSquat(e: Exercise): Motion {
        val m = Fixes.was(e)
        fun Pose.grip() = copy(handL = v(0.40, 1.00, -0.04), handR = v(0.40, 1.20, 0.04), elbowPole = v(0, -1, 0.5))
        val top = Pose().feetAt(0f, Dims.ANKLE_H, 0.17f).copy(kneePole = v(1, 0, 0.35), arch = 0.15f).grip()
        val low = top.bend(22f, v(-0.20, 0.47)).copy(arch = 0.5f, nod = -8f).grip()
        val mid = top.bend(16f, v(-0.16, 0.73)).copy(arch = 0.35f, nod = -5f).grip()
        val keys = listOf(key(top, "Sit down, 2 s", 0.4f, 1f), key(mid, "Sit down, 2 s", 0f, 1f), key(low, "Stand up, 1 s", 0.35f, 0.55f), key(mid, "Stand up, 1 s", 0f, 0.55f))
        return Motion(keys, listOf(Prop.Floor, Prop.Pole(0.46f)), m.steps, m.view, m.tilt)
    }

    // ---------------------------------------------------------------- one leg

    /** Chest up in the deep part, arms reaching out level instead of up by the ears. */
    private fun pistol(m: Motion, lean: Float, up: Float = 0f): Motion {
        val a = m.keys[0]; val b = m.keys[1]
        val p = b.pose
        // Re-aim the torso about the same pelvis; hands move with the shoulders.
        val q = p.bend(lean, p.pelvis + v(0.035, 0)).copy(arch = 0.45f, nod = -10f)
        val low = q.copy(pelvis = q.pelvis + v(0, up)).arms { s -> armAlong(s, v(1, 0.22, 0.10f * s)) }
        return Motion(listOf(a, b.copy(pose = low)), m.props, m.steps, m.view, m.tilt, m.alternate)
    }

    private fun assistedPistol(e: Exercise): Motion {
        val m = Fixes.was(e)
        fun Pose.grip() = copy(handL = v(0.36, 0.94, -0.05), handR = v(0.36, 1.13, 0.05), elbowPole = v(0, -1, 0.6))
        val top = m.keys[0].pose.legs { s -> if (s < 0) legAlong(s, v(0.45, -1, sideZ(s) * 0.16f)) else foot(s) }.grip()
        val p = m.keys[1].pose
        val low = p.bend(30f, p.pelvis + v(0.05, 0.02)).copy(arch = 0.45f, nod = -8f)
            .legs { s -> if (s < 0) legAlong(s, v(1, 0.1, sideZ(s) * 0.3f)) else foot(s) }.grip()
        return Motion(listOf(m.keys[0].copy(pose = top), m.keys[1].copy(pose = low)), listOf(Prop.Floor, Prop.Pole(0.41f)), m.steps, m.view, m.tilt, true)
    }

    private fun freeShrimp(m: Motion): Motion {
        val p = m.keys[1].pose
        val low = p.bend(37f, p.pelvis).copy(arch = 0.45f, nod = -10f).armsDir(v(1, -0.05))
        // The raised back foot keeps one toe direction, or it flicks over on the way down.
        fun Pose.toe() = if (footL.y > 0.2f) copy(toeL = footL + v(-0.13, -0.11)) else this
        val top = m.keys[0].pose
        return Motion(listOf(m.keys[0].copy(pose = if (low.footL.y > 0.2f) top.toe() else top), m.keys[1].copy(pose = low.toe())), m.props, m.steps, m.view, m.tilt, true)
    }

    // ---------------------------------------------------------------- lunges

    private fun Pose.clasp() = arms { s -> local(v(0.30, 0.30, 0.035f * s)) }.copy(elbowPole = v(-0.1, -1, 0.7))

    private fun lateralLunge(e: Exercise): Motion {
        val base = Pose(kneePole = v(1, 0, 0.3))
        fun Pose.f(r: V, l: V = v(0, Dims.ANKLE_H, -0.11)) = copy(footL = l, footR = r).clasp()
        val start = base.f(v(0, Dims.ANKLE_H, 0.11))
        val lift = base.copy(pelvis = v(-0.03, Dims.STAND - 0.07, 0.10)).f(v(0, 0.19, 0.52))
        val plant = base.bend(14f, v(-0.08, 0.80, 0.34)).f(v(0, Dims.ANKLE_H, 0.91))
        val low = base.bend(34f, v(-0.22, 0.55, 0.62)).copy(arch = 0.45f, nod = -10f).f(v(0, Dims.ANKLE_H, 0.91))
        val keys = listOf(
            key(start, "Big step to the side", 0.3f, 0.35f), key(lift, "Big step to the side", 0f, 0.35f),
            key(plant, "Sit into that hip", 0f, 0.9f), key(low, "Push back to the middle", 0.3f, 0.7f),
            key(plant, "Push back to the middle", 0f, 0.35f), key(lift, "Feet together", 0f, 0.35f),
        )
        return Motion(keys, listOf(Prop.Floor), listOf("Stand tall with your feet together.", "Take a big step out to one side.", "Sit into that hip with the heel down; the other leg stays straight.", "Push back to the middle and switch sides."), view = -70f, alternate = true)
    }

    private fun curtsy(e: Exercise): Motion {
        val m = Fixes.was(e)
        val base = Pose(kneePole = v(1, 0, 0.08))
        val front = v(0, Dims.ANKLE_H, 0.10)
        fun Pose.f(l: V, toe: V? = null) = copy(footR = front, footL = l, toeL = toe).clasp()
        val start = base.f(v(0, Dims.ANKLE_H, -0.10))
        val lift = base.bend(6f, v(-0.06, Dims.STAND - 0.09)).f(v(-0.38, 0.22, 0.0))
        val tap = base.bend(8f, v(-0.14, 0.80)).f(v(-0.52, 0.12, 0.25), v(-0.40, 0.02, 0.23))
        val low = base.bend(12f, v(-0.22, 0.52)).copy(kneePoleL = v(0.7, -1, 0)).f(v(-0.52, 0.14, 0.25), v(-0.40, 0.02, 0.23))
        val keys = listOf(
            key(start, "Step back and across", 0.3f, 0.35f), key(lift, "Step back and across", 0f, 0.35f),
            key(tap, "Lower straight down, 2 s", 0f, 1.2f), key(low, "Drive up through the front heel", 0.3f, 0.9f),
            key(tap, "Step back to the start", 0f, 0.35f), key(lift, "Step back to the start", 0f, 0.35f),
        )
        return Motion(keys, m.props, m.steps, m.view, m.tilt, true)
    }

    private fun Pose.sink(d: Float) = copy(pelvis = pelvis + v(0, -d), handL = handL + v(0, -d), handR = handR + v(0, -d))

    /** The top of the split stance was higher than the legs reach, which pulled the front foot off the floor. */
    private fun tallTop(m: Motion, d: Float) = Motion(listOf(m.keys[0].copy(pose = m.keys[0].pose.sink(d)), m.keys[1]), m.props, m.steps, m.view, m.tilt, m.alternate)

    private fun jumpingLunge(e: Exercise): Motion {
        val m = Fixes.was(e)
        val top = m.keys[0].pose.sink(0.10f)
        val low = m.keys[1].pose
        fun air(p: Pose) = p.up(0.22f).let { q -> q.copy(footL = q.footL + v(0.04, 0.22), footR = q.footR + v(-0.04, 0.22), handL = q.handL + v(0, 0.22), handR = q.handR + v(0, 0.22), toeL = null, toeR = null) }
        val keys = listOf(
            key(low, "Jump and switch legs", 0.15f, 0.3f, Ease.OUT), key(air(Motion.mirror(top)), "Switch in the air", 0f, 0.26f, Ease.IN),
            key(Motion.mirror(top), "Land softly", 0f, 0.35f, Ease.OUT),
            key(Motion.mirror(low), "Jump and switch legs", 0.15f, 0.3f, Ease.OUT), key(air(top), "Switch in the air", 0f, 0.26f, Ease.IN),
            key(top, "Land softly", 0f, 0.35f, Ease.OUT),
        )
        return Motion(keys, m.props, m.steps, m.view, m.tilt)
    }

    // ---------------------------------------------------------------- sissy, curls

    private fun sissy(e: Exercise): Motion {
        val m = Fixes.was(e)
        fun Pose.toes() = copy(toeL = v(0.17, 0.015, -0.12), toeR = v(0.17, 0.015, 0.12)).feetAt(0.03f, 0.16f, 0.12f)
            .copy(handL = v(0.40, 1.10, -0.04), handR = v(0.40, 1.24, 0.04), elbowPole = v(0, -1, 0.6))
        val top = Pose(pelvis = v(0.05, Dims.STAND + 0.07), kneePole = v(1, 0, 0.1)).toes()
        val low = Pose(pelvis = v(0.17, 0.66), pitch = -33f, nod = 14f, kneePole = v(1, 0, 0.1)).toes()
        val mid = Pose(pelvis = v(0.14, 0.86), pitch = -20f, nod = 8f, kneePole = v(1, 0, 0.1)).toes()
        val keys = listOf(key(top, "Lean back, knees forward, 3 s", 0.4f, 1.5f), key(mid, "Lean back, knees forward, 3 s", 0f, 1.5f), key(low, "Come back up, 1.5 s", 0.3f, 0.75f), key(mid, "Come back up, 1.5 s", 0f, 0.75f))
        return Motion(keys, listOf(Prop.Floor, Prop.Pole(0.46f)), m.steps, m.view, m.tilt)
    }

    /** Kneeling: thighs tipped [thigh] degrees forward from the knees, the hips bent by [hip]. */
    private fun kneeling(thigh: Float, hip: Float): Pose {
        val pelvis = v(0, 0.06) + v(sin(rad(thigh)), cos(rad(thigh))) * (Dims.THIGH + Dims.HIP_DROP)
        val p = Pose(kneePole = v(1, -0.2, 0.1), elbowPole = v(-1, -0.5, 0.4)).bend(thigh + hip, pelvis)
        return p.legs { s -> v(-0.42, 0.1, sideZ(s) * 0.1f) }
    }

    private fun Pose.ready() = arms { s -> local(v(0.17, 0.36, 0.11f * s)) }
    private fun Pose.onFloor(x: Float) = handsAt(x, FW, 0.25f).copy(elbowPole = v(-0.3, -0.3, 1))
    private val anchor = listOf(Prop.Floor, Prop.Bar(0.20f, -0.40f))

    private fun hipNordic(e: Exercise, hip: Float, far: Float): Motion {
        val m = Fixes.was(e)
        val x = if (hip > 60f) 0.70f else 0.86f
        val top = kneeling(0f, hip).ready()
        val mid = kneeling(far * 0.6f, hip).ready()
        val low = kneeling(far, hip).onFloor(x)
        val keys = listOf(key(top, "Lean forward slowly, 3 s", 0.5f, 1.8f), key(mid, "Keep the hips bent", 0f, 1.2f), key(low, "Push off and pull back up", 0.3f, 0.7f), key(mid, "Pull with your hamstrings", 0f, 0.8f))
        val d = hip.toInt()
        return Motion(keys, anchor, listOf(m.steps[0], "Bend your hips to $d degrees and hold that angle.", "Lean forward from the knees as slowly as you can, fighting it with your hamstrings.", "Catch yourself with your hands, then push and pull back up."), m.view, m.tilt)
    }

    private fun harop(e: Exercise, bent: Boolean): Motion {
        val m = Fixes.was(e)
        val top = kneeling(0f, 0f).ready()
        val mid = if (bent) kneeling(24f, 40f).ready() else kneeling(36f, 3f).ready()
        val low = if (bent) kneeling(40f, 65f).onFloor(0.86f) else kneeling(52f, 45f).onFloor(0.92f)
        val push = if (bent) kneeling(24f, 70f).onFloor(0.86f) else kneeling(34f, 70f).onFloor(0.92f)
        val keys = listOf(
            key(top, if (bent) "Lower, bending at the hips" else "Lower with a straight body", 0.4f, 1.6f), key(mid, if (bent) "Keep hinging" else "Now bend at the hips", 0f, 1.4f),
            key(low, "Push back with your hips", 0.2f, 0.7f), key(push, "Curl up with your hamstrings", 0f, 0.9f), key(mid, "Come up to tall", 0f, 0.8f),
        )
        val steps = if (bent) listOf(m.steps[0], "Start tall on your knees.", "Lower forward while folding at the hips.", "Curl back up with your hamstrings.")
        else listOf(m.steps[0], "Start tall and lower with a straight line from knees to head.", "Near the bottom, bend at the hips and catch yourself.", "Push back with your hips, then curl up to tall.")
        return Motion(keys, anchor, steps, m.view, m.tilt)
    }

    /** The free knee is tucked forward and out to the side, shin folded back, never resting on the floor. */
    private fun tuckNordic(e: Exercise): Motion {
        val m = Lower.nordic(1f)
        /** The free leg folded, its knee [ahead] of the hip and [out] to the side, the heel near the seat. */
        fun Pose.tuck(ahead: Float, out: Float): Pose {
            // Sideways it cannot fold as far: the thigh comes down beside the other.
            val drop = if (out > 0.2f) 0.34f else 0f
            val knee = frame.f * ahead - frame.r * out - frame.u * drop
            val shin = (-frame.f * 0.8f - frame.u * (if (out > 0.2f) -0.2f else 1f)).norm()
            val k = hip(-1) + knee.norm() * Dims.THIGH; val foot = k + shin * Dims.SHIN; val line = (foot - hip(-1)).norm()
            val bend = (k - hip(-1)).let { it - line * (it dot line) }.norm()
            return copy(footL = foot, kneePoleL = frame.toLocal(bend).let { V(it.x, it.y, -it.z) }, toeL = null)
        }
        val at = listOf(0.40f to 0.10f, 0.0f to 0.24f, -0.03f to 0.24f)
        return Motion(m.keys.mapIndexed { i, k -> k.copy(pose = k.pose.tuck(at[i].first, at[i].second)) }, m.props,
            listOf(m.steps[0], "Hook one foot and tuck the other knee up. It opens to the side as you lower.") + m.steps.drop(2), m.view, m.tilt, true)
    }
}
