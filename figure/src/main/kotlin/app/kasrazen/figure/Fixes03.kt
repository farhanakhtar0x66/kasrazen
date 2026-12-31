package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.TO_SH
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.up
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Pushing and pulling: dips and hangs. */
internal object Fixes03 {
    fun of(e: Exercise): Motion? = when (e.id) {
        // Elbows a touch wider than straight back: any closer and the drawn arm snaps across the ribs mid-rep.
        "dip", "dip_negative", "tuck_l_sit_dip", "l_sit_dip", "russian_dip", "impossible_dip",
        "ring_dip", "ring_dip_negative", "rto_dip", "ring_l_sit_dip", "rto_45_dip", "rto_75_dip", "rto_90_dip" ->
            Fixes.was(e).tweak { if (elbowPole.x == -1f && elbowPole.y == 0f && abs(elbowPole.z - .12f) < .001f) copy(elbowPole = v(-1, 0, 0.3))
                else if (elbowPole.y == -1f && elbowPole.x == -0.4f) copy(elbowPole = v(-0.4, -1, if (e.id == "russian_dip") 0.3f else -0.1f)) else this }
        "floor_dip", "single_leg_floor_dip" -> Fixes.was(e).tweak { copy(nod = 24f) }
        "bench_dip" -> benchDip(e)
        "korean_dip" -> Fixes.was(e).tweak { copy(elbowPole = v(-1, 0, 0.15)).legs { s -> hip(s) + v(0.24, -0.80) } }
        "ring_strap_hspu" -> Fixes.was(e).tweak { legs { s -> v(foot(s).x, foot(s).y - 0.04f, sideZ(s) * 0.27f) } }

        // The hand closes round the bar below the wrist, so a hang has to sit lower for the arms to be straight.
        "pullup", "wide_pullup", "l_sit_pullup", "pullup_negative", "oa_pullup_negative" -> hang(Fixes.was(e), if (e.id == "wide_pullup") .08f else if (e.id == "oa_pullup_negative") .07f else .10f)
        "one_arm_pullup", "high_one_arm_pullup" -> hang(Fixes.was(e), .07f)
        "chin_up" -> hang(Fixes.was(e), .085f)
        "narrow_pullup" -> hang(Fixes.was(e), .09f)
        "archer_pullup" -> hang(Fixes.was(e), .11f)
        "typewriter_pullup" -> hang(Fixes.was(e), .14f)
        "towel_pullup" -> hang(Fixes.was(e), .04f)
        "uneven_pullup" -> hang(Fixes.was(e), .16f)
        "c2b_pullup" -> hang(toChest(Fixes.was(e), 0f), .10f)
        "explosive_pullup" -> hang(toChest(Fixes.was(e), .02f), .10f).let { m -> Motion(m.keys.map { it.copy(ease = Ease.IN_OUT) }, m.props, m.steps, m.view, m.tilt) }
        "arch_hang" -> Fixes.was(e).tweak { lower(.15f) }
        "scapular_pull" -> Fixes.was(e).let { m -> m.keyed(listOf(m.keys[0].pose.lower(.13f), m.keys[1].pose.lower(.155f))) }
        "chin_up_knee_raise" -> kneeRaise(e)
        else -> null
    }

    private fun Pose.lower(d: Float) = up(-d).legs { s -> foot(s) - v(0, d) }

    private fun Motion.keyed(poses: List<Pose>) = Motion(keys.mapIndexed { i, k -> k.copy(pose = poses[i]) }, props, steps, view, tilt, alternate)

    /** Drops the hanging end of the move by [d], easing to nothing at the top. */
    private fun hang(m: Motion, d: Float): Motion {
        val ys = m.keys.map { it.pose.shoulder(1).y }; val low = ys.min(); val high = ys.max()
        return m.keyed(m.keys.mapIndexed { i, k -> k.pose.lower(d * ((high - ys[i]) / (high - low).coerceAtLeast(.01f))) })
    }

    /** The top of the pull with the bar at the upper chest: higher, leaning back, elbows down behind. */
    private fun toChest(m: Motion, extra: Float): Motion {
        val top = m.keys[1].pose
        val sh = v(-0.205, 2.23f + extra); val lean = rad(20f)
        val pelvis = sh + v(sin(lean), -cos(lean)) * TO_SH
        val p = B.torso(pelvis, sh, base = top).copy(arch = 0.35f, nod = -12f, elbowPole = v(-0.1, -1, 1.1)).legs { s -> legAlong(s, v(0.12, -1)) }
        return m.keyed(listOf(m.keys[0].pose, p))
    }

    private fun benchDip(e: Exercise) = Fixes.was(e).let { m ->
        fun Pose.toes(x: Float, y: Float) = v(x, y).norm().let { d -> copy(toeL = footL + d * Dims.FOOT, toeR = footR + d * Dims.FOOT) }
        // Heels stay put; the toes come down smoothly as the knees bend.
        m.keyed(listOf(m.keys[0].pose.toes(0.55f, 0.83f), m.keys[1].pose.toes(1f, -0.25f)))
    }

    /** Held at the top of a chin-up while the knees come to the chest. */
    private fun kneeRaise(e: Exercise): Motion {
        val m = Fixes.was(e)
        val chin = Upper.pullUp(Upper.PullKind.REPS, Upper.PullGrip.UNDER).keys[1].pose
        val down = chin.legs { s -> legAlong(s, v(0.08, -1)) }
        val knees = chin.copy(arch = -0.6f, kneePole = v(1, 1, 0.08)).legs { s -> hip(s) + v(0.27, -0.10) }
        return Motion(listOf(B.key(down, "Hold your chin over the bar", 0.6f, 1f), B.key(knees, "Lower the knees, chin stays up", 0.4f, 2f)), m.props,
            listOf("Pull up with your palms facing you until your chin is over the bar, and hold there.", "Bring your knees up to your chest without swinging.", "Lower them slowly, keeping your chin up."), m.view, m.tilt)
    }
}
