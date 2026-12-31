package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.shoulderMid
import app.kasrazen.figure.B.straightLegs
import kotlin.math.cos
import kotlin.math.sin

internal object Fixes04 {
    fun of(e: Exercise): Motion? = when (e.id) {
        "muscle_up", "wide_muscle_up", "l_sit_muscle_up", "oa_straight_muscle_up", "kipping_muscle_up" -> muscleUp(e)
        "incline_row" -> inclineRow(e)
        "wide_row" -> Fixes.was(e).tweak { copy(elbowPole = v(-0.7, -0.2, 1), handL = handL.copy(z = 0.43f * sideZ(-1)), handR = handR.copy(z = 0.43f * sideZ(1))) }
        "towel_door_row_one_arm" -> oneArmTowel(e)
        "adv_tuck_front_lever", "adv_tuck_fl_row" -> Fixes.was(e).tweak { legs { s -> hip(s) + frame.f * 0.40f - frame.u * 0.42f }.copy(kneePole = v(1, 1, 0.1), kneePoleL = null) }
        "one_leg_front_lever" -> Fixes.was(e).tweak { legs { s -> if (s < 0) hip(s) + frame.f * 0.36f - frame.u * 0.14f else legAlong(s, -frame.u) }.copy(kneePoleL = v(0.4, 1, 0.1)) }
        "back_widow" -> backWidow(e)
        "reverse_snow_angels" -> Fixes.was(e).let { m -> Motion(m.keys.mapIndexed { i, k -> if (i == 0) k.copy(pose = k.pose.let { p -> p.arms { s -> p.local(v(-0.07, -0.05, 0.35f * s)) } }) else k }, m.props, m.steps, m.view, m.tilt) }
        "floor_slide_pulldown" -> floorSlide(e)
        "clap_pullup" -> Fixes.was(e).let { m -> Motion(m.keys.mapIndexed { i, k -> if (i == 2) k.copy(pose = k.pose.let { p -> p.arms { s -> p.local(v(0.40, 0.45, 0.045f * s)) } }) else k }, m.props, m.steps, m.view, m.tilt) }
        "german_hang" -> germanHang(e)
        "tuck_skin_the_cat", "adv_tuck_skin_the_cat", "pike_skin_the_cat" -> skinTheCat(e)
        "ring_l_sit_pullup", "ring_wide_pullup", "ring_wide_l_pullup" -> Fixes.was(e).let { m -> m.tweak(steps = listOf(m.steps[0].replace("the bar", "the rings").replace(", palms away", "")) + m.steps.drop(1)) }
        else -> null
    }

    /** Up through the turn over the bar, and down the same way, never straight through it. */
    private fun muscleUp(e: Exercise): Motion {
        val m = Fixes.was(e)
        val n = m.keys.size
        val support = m.keys[n - 1]; val high = m.keys[n - 4]; val turn = m.keys[n - 3]; val over = m.keys[n - 2]
        val down = listOf(support.copy(move = 0.8f, say = "Lower back down, 3 s"), over.copy(hold = 0f, move = 0.7f, say = "Lower back down, 3 s", ease = Ease.IN_OUT),
            turn.copy(move = 0.5f, say = "Lower back down, 3 s"), high.copy(hold = 0f, move = 1f, say = "Lower back down, 3 s"))
        return Motion(m.keys.take(n - 4) + listOf(high, turn, over) + down, m.props, m.steps, m.view, m.tilt, m.alternate)
    }

    private fun inclineRow(e: Exercise): Motion {
        val m = Fixes.was(e)
        val bottom = m.keys[0].pose; val old = m.keys[1].pose
        val ax = bottom.footL.x
        val top = B.line(ax, bottom.footL.y, old.shoulderMid().y - 0.07f, faceUp = true).copy(elbowPole = old.elbowPole, footL = bottom.footL, footR = bottom.footR, handL = old.handL, handR = old.handR)
        return Motion(listOf(m.keys[0], m.keys[1].copy(pose = top)), m.props, m.steps, m.view, m.tilt)
    }

    /** Only the working hand holds the towel: it runs from the door to that hand. */
    private fun oneArmTowel(e: Exercise): Motion {
        val m = Fixes.was(e)
        val back = v(-0.62, 0)
        return m.tweak(props = listOf(Prop.Floor, Prop.Wall(0f), Prop.Towels(1.08f, 1)), steps = m.steps + "Do all your reps, then switch hands.", sides = false) {
            copy(pelvis = pelvis + back, handL = handL + back, handR = handR + back, footL = footL + back, footR = footR + back)
        }
    }

    /** The elbows stay on the floor and push; the upper back comes up over them. */
    private fun backWidow(e: Exercise): Motion {
        val m = Fixes.was(e)
        return Motion(m.keys.mapIndexed { i, k ->
            val p = if (i == 0) k.pose else k.pose.copy(pitch = -73f, arch = 0.35f, nod = 12f)
            val posed = p.arms { s ->
                val elbow = v(0.23, 0.05, sideZ(s) * 0.33f)
                elbow + v(-0.05, Dims.FOREARM)
            }
            fun pole(s: Int): V {
                val d = v(0.23, 0.05, posed.sideZ(s) * 0.33f) - (posed.shoulder(s) + posed.hand(s)) * 0.5f
                return posed.frame.toLocal(d.norm()).let { V(it.x, it.y, it.z * s) }
            }
            k.copy(pose = posed.copy(elbowPole = pole(1), elbowPoleL = pole(-1)))
        }, m.props, m.steps, m.view, m.tilt)
    }

    /** Arms long at the start, elbows close as the chest slides to the hands. */
    private fun floorSlide(e: Exercise): Motion {
        val m = Fixes.was(e)
        val a = m.keys[0].pose.handsAt(0.97f, 0.09f, 0.22f).copy(elbowPole = v(-0.4, -0.5, 0.6))
        val b = m.keys[1].pose.copy(pelvis = v(0.30, 0.13), pitch = 76f, arch = 0.4f).legsDir(v(-1, 0)).handsAt(0.97f, 0.09f, 0.22f).copy(elbowPole = v(-0.8, -0.3, 0.35))
        return Motion(listOf(m.keys[0].copy(pose = a), m.keys[1].copy(pose = b)), m.props, m.steps, m.view, 22f)
    }

    /** Hips lowered until the shoulders are well open: chest to the floor, head a little above the hips. */
    private fun germanPose(like: Pose): Pose {
        val wy = 2.3f - 0.05f
        val back = 298f
        val u = v(-sin(rad(back)), cos(rad(back)))
        return like.copy(pelvis = v(0.15, wy - 0.50f) - u * B.TO_SH, pitch = -back, elbowPole = v(0, -0.3, 1)).legsDir(v(-0.05, -1)).copy(kneePole = v(0.5, 1, 0))
    }

    private fun germanHang(e: Exercise): Motion = Fixes.was(e).let { m ->
        Motion(B.hold(germanPose(m.keys[0].pose), "Shoulders open. Hold."), m.props, m.steps, m.view, m.tilt)
    }

    private fun skinTheCat(e: Exercise): Motion = Fixes.was(e).let { m ->
        Motion(m.keys.mapIndexed { i, k ->
            when (i) {
                4 -> k.copy(pose = germanPose(k.pose))
                0 -> k
                else -> k.copy(pose = k.pose.copy(elbowPole = v(0, -0.3, 1)))
            }
        }, m.props, m.steps, m.view, m.tilt)
    }
}
