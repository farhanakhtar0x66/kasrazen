package app.kasrazen.figure

import app.kasrazen.figure.B.FW
import app.kasrazen.figure.B.SH_Y
import app.kasrazen.figure.B.TO_SH
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.armsDir
import app.kasrazen.figure.B.armsLocal
import app.kasrazen.figure.B.feetAt
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.hold
import app.kasrazen.figure.B.key
import app.kasrazen.figure.B.kneel
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.legsLocal
import app.kasrazen.figure.B.line
import app.kasrazen.figure.B.pole
import app.kasrazen.figure.B.rep
import app.kasrazen.figure.B.shift
import app.kasrazen.figure.B.shoulderMid
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.straightLegs
import app.kasrazen.figure.B.torso
import app.kasrazen.figure.B.up
import kotlin.math.cos
import kotlin.math.sin

/** Legs, hips, core and back. */
internal object Lower {
    private fun stand(w: Float = 0.11f) = Pose().feetAt(0f, Dims.ANKLE_H, w)

    /** Torso tipped forward [lean] degrees with the pelvis at [pelvis]. */
    private fun bent(pelvis: V, lean: Float, base: Pose = Pose()) =
        torso(pelvis, pelvis + v(sin(rad(lean)), cos(rad(lean))) * TO_SH, base = base)

    // ------------------------------------------------------------------ squats

    enum class Squat { ASSISTED, PARALLEL, FULL, HINDU, PAUSED, TEMPO, JUMP, TUCK_JUMP, WALL_SIT, ONE_LEG_WALL_SIT, AIR_SIT, SISSY }

    fun squat(kind: Squat): Motion {
        val onWall = kind == Squat.WALL_SIT || kind == Squat.ONE_LEG_WALL_SIT
        val w = 0.17f
        val top = stand(w).copy(kneePole = v(1, 0, 0.35)).let { if (kind == Squat.HINDU) it.armsLocal(v(0.3, -1, 0.15)) else it }
        val depth = when (kind) { Squat.PARALLEL, Squat.AIR_SIT, Squat.WALL_SIT, Squat.ONE_LEG_WALL_SIT -> 0.56f; Squat.ASSISTED -> 0.5f; else -> 0.4f }
        val lean = when (kind) { Squat.PARALLEL, Squat.AIR_SIT -> 35f; Squat.WALL_SIT, Squat.ONE_LEG_WALL_SIT -> 0f; Squat.ASSISTED -> 20f; else -> 42f }
        val back = if (onWall) -0.3f else -0.24f
        var bottom = bent(v(back, depth), lean).copy(kneePole = v(1, 0, 0.35)).feetAt(if (onWall) 0.22f else 0f, Dims.ANKLE_H, w)
        bottom = when (kind) {
            Squat.ASSISTED -> bottom.handsAt(0.55f, 0.95f, 0.18f).copy(elbowPole = v(0, -1, 0.3))
            Squat.WALL_SIT -> bottom.handsAt(0.1f, 0.62f, 0.2f)
            Squat.ONE_LEG_WALL_SIT -> bottom.legs { s -> if (s < 0) legAlong(s, v(1, -0.12, sideZ(s) * 0.08f)) else foot(s) }.arms { s -> hip(s) + v(0.12, 0.10, sideZ(s) * 0.16f) }
            else -> bottom.armsDir(v(1, 0.1))
        }
        val props = mutableListOf<Prop>(Prop.Floor)
        if (kind == Squat.ASSISTED) props += Prop.Pole(0.62f)
        if (onWall) props += Prop.Wall(-0.42f)
        val assisted = if (kind == Squat.ASSISTED) top.handsAt(0.55f, 0.95f, 0.18f).copy(elbowPole = v(0, -1, 0.3)) else top
        val keys = when (kind) {
            Squat.WALL_SIT, Squat.ONE_LEG_WALL_SIT -> hold(bottom, "Thighs level, back flat on the wall. Hold.")
            Squat.AIR_SIT -> hold(bottom, "Thighs level, arms forward. Hold.")
            Squat.PAUSED -> listOf(key(top, "Sit down, 2 s", 0.4f, 2f), key(bottom, "Pause 2 s, stay tight", 2f, 0.01f), key(bottom.up(0.005f), "Stand up, 1 s", 0f, 1f))
            Squat.TEMPO -> rep(top, bottom, "Sit down slowly, 4 s", "Stand up, 1 s", 4f, 1f)
            Squat.JUMP, Squat.TUCK_JUMP -> {
                val air = if (kind == Squat.TUCK_JUMP) top.up(0.38f).legs { s -> hip(s) + v(0.3, -0.25, 0) }.copy(kneePole = v(1, 0.3, 0.2)).armsDir(v(0.4, 0.2))
                    else top.up(0.3f).armsDir(v(0.15, 1)).legs { s -> foot(s) + v(0, 0.28) }
                listOf(key(top, "Dip down", 0.4f, 0.7f), key(bottom, "Jump up hard", 0.05f, 0.3f, Ease.OUT), key(air, "Land softly and sink", 0.05f, 0.35f, Ease.IN),
                    key(bottom.up(0.08f), "Stand tall", 0.1f, 0.6f))
            }
            Squat.SISSY -> {
                val low = Pose(pelvis = v(0.25, 0.45)).copy(pitch = -40f, kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0.2)).feetAt(0f, Dims.ANKLE_H, 0.12f)
                    .copy(toeL = v(0.17, 0.02, -0.12), toeR = v(0.17, 0.02, 0.12)).handsAt(0.4f, 1.0f, 0.2f)
                val hi = stand(0.12f).handsAt(0.4f, 1.0f, 0.2f).copy(elbowPole = v(0, -1, 0.2))
                rep(hi, low, "Lean back and let your knees go forward, 3 s", "Come back up, 1.5 s", 3f, 1.5f)
            }
            else -> rep(if (kind == Squat.ASSISTED) assisted else top, bottom, "Sit down, 2 s", "Stand up, 1 s")
        }
        val steps = buildList {
            add("Feet about shoulder-width apart, toes turned out a little.")
            when (kind) {
                Squat.ASSISTED -> add("Hold a door frame or post in front of you for balance.")
                Squat.WALL_SIT -> { add("Back flat against a wall. Slide down until your thighs are level with the floor."); add("Knees over your ankles. Hold.") }
                Squat.ONE_LEG_WALL_SIT -> { add("Back flat against a wall. Slide down until your thighs are level with the floor."); add("Lift one foot and straighten that leg in front of you. Hold, then switch.") }
                Squat.AIR_SIT -> { add("Sit back as if onto a chair until your thighs are level with the floor."); add("Reach your arms forward for balance and hold.") }
                Squat.SISSY -> { add("Hold something for balance and rise onto your toes."); add("Lean back and push your knees forward, keeping a straight line from knees to head."); add("Go as low as you can control, then come back up.") }
                else -> {
                    add(if (kind == Squat.PARALLEL) "Sit your hips back and down until your thighs are level with the floor." else "Sit your hips back and down as low as you can while your heels stay flat.")
                    add("Knees follow your toes. Chest stays up, arms forward for balance.")
                    if (kind == Squat.PAUSED) add("Hold the bottom for two seconds without relaxing.")
                    if (kind == Squat.JUMP || kind == Squat.TUCK_JUMP) add(if (kind == Squat.TUCK_JUMP) "Jump as high as you can and pull your knees to your chest." else "Drive up and jump as high as you can.")
                    if (kind == Squat.JUMP || kind == Squat.TUCK_JUMP) add("Land on the balls of your feet and sink back into the squat.") else add("Stand back up by pushing the floor away.")
                }
            }
        }
        return Motion(keys, props, steps, view = if (onWall) -55f else -32f, alternate = kind == Squat.ONE_LEG_WALL_SIT)
    }

    enum class OneLeg { PISTOL, PARTIAL_PISTOL, ASSISTED_PISTOL, SHRIMP, STEP_DOWN, COSSACK, ASSISTED_COSSACK, LATERAL_LUNGE, ONE_LEG_PRESS }

    fun oneLeg(kind: OneLeg): Motion {
        val props = mutableListOf<Prop>(Prop.Floor)
        val keys: List<Key>
        val steps: List<String>
        when (kind) {
            OneLeg.COSSACK, OneLeg.ASSISTED_COSSACK, OneLeg.LATERAL_LUNGE -> {
                val wide = 0.5f
                val top = stand(wide).copy(kneePole = v(1, 0, 0.2)).armsDir(v(1, -0.3))
                val bottom = bent(v(-0.1, 0.45, 0.3), 30f).copy(kneePole = v(1, 0, 0.3), roll = 8f).feetAt(0f, Dims.ANKLE_H, wide)
                    .let { if (kind == OneLeg.LATERAL_LUNGE) it.up(0.1f) else it }.armsDir(v(1, 0.05))
                    .let { if (kind != OneLeg.LATERAL_LUNGE) it.copy(toeL = v(0.02, 0.2, -wide)) else it }
                keys = rep(top, bottom, "Shift and sit to one side, 2 s", "Push back to the middle, 1 s")
                steps = listOf("Stand with your feet very wide.", "Shift your weight to one side and sit down over that foot, heel flat.",
                    "The other leg stays straight." + if (kind != OneLeg.LATERAL_LUNGE) " Its toes point up." else "", "Push back to the middle and switch sides.")
                return Motion(keys, props, steps, view = -75f, alternate = true)
            }
            OneLeg.SHRIMP -> {
                val top = stand().copy(kneePole = v(1, 0, 0.12)).legs { s -> if (s < 0) hip(s) + v(-0.4, -0.38) else foot(s) }.copy(kneePoleL = v(1, -0.2, 0.1)).armsDir(v(1, 0))
                val bottom = bent(v(-0.15, 0.42), 45f).copy(kneePole = v(1, 0, 0.12)).legs { s -> if (s < 0) v(-0.5, 0.18, sideZ(s) * 0.1f) else v(0, Dims.ANKLE_H, sideZ(s) * 0.1f) }
                    .copy(kneePoleL = v(1, -1, 0)).armsDir(v(1, 0.1))
                keys = rep(top, bottom, "Lower until the back knee touches, 2 s", "Stand up, 1 s")
                steps = listOf("Stand on one leg and bend the other one behind you, arms out in front for balance.", "Bend the standing leg and lower until the back knee touches the floor.", "Lean forward a little for balance, then drive back up.")
            }
            OneLeg.STEP_DOWN -> {
                props += Prop.Block(-0.42f, 0.1f, 0.3f)
                val top = stand().shift(v(-0.06, 0.3)).copy(kneePole = v(1, 0, 0.1)).legs { s -> if (s < 0) v(0.28, 0.42, -0.1) else v(-0.06, 0.375, 0.1) }.armsDir(v(1, 0))
                val bottom = bent(v(-0.16, 0.74), 30f).copy(kneePole = v(1, 0, 0.1)).legs { s -> if (s < 0) v(0.42, 0.1, -0.1) else v(-0.06, 0.375, 0.1) }.let { it.copy(toeL = it.footL + v(0.15, 0.07)) }.armsDir(v(1, 0.1))
                keys = rep(top, bottom, "Lower slowly until the free heel taps, 2 s", "Stand back up, 1 s")
                steps = listOf("Stand on a step on one leg, the other foot hanging off the front.", "Bend the standing knee and lower slowly until the free heel taps the floor.", "Keep the knee in line with your toes, then stand back up.")
            }
            else -> {
                val assisted = kind == OneLeg.ASSISTED_PISTOL
                val top = stand().copy(kneePole = v(1, 0, 0.1)).legs { s -> if (s < 0) legAlong(s, v(0.55, -1)) else v(0, Dims.ANKLE_H, sideZ(s) * 0.08f) }
                    .let { if (assisted) it.handsAt(0.6f, 0.95f, 0.15f) else it.armsDir(v(1, -0.2)) }
                val depth = if (kind == OneLeg.PARTIAL_PISTOL) 0.62f else 0.36f
                val bottom = bent(v(-0.22, depth), if (kind == OneLeg.PARTIAL_PISTOL) 30f else 45f).copy(kneePole = v(1, 0, 0.1))
                    .legs { s -> if (s < 0) legAlong(s, v(1, 0.12)) else v(0, Dims.ANKLE_H, sideZ(s) * 0.08f) }
                    .let { if (assisted) it.handsAt(0.6f, 0.75f, 0.15f) else it.armsDir(v(1, 0.15)) }
                if (assisted) props += Prop.Pole(0.66f)
                if (kind == OneLeg.PARTIAL_PISTOL) props += Prop.Block(-0.55f, -0.1f, 0.45f)
                keys = rep(top, bottom, "Sit down on one leg, 3 s", "Stand up, 1.5 s", 3f, 1.5f)
                steps = listOf(
                    if (assisted) "Stand on one leg holding a post or door frame." else if (kind == OneLeg.PARTIAL_PISTOL) "Stand on one leg in front of a bench." else "Stand on one leg with the other straight out in front.",
                    if (kind == OneLeg.PARTIAL_PISTOL) "Sit back slowly until you touch the bench." else "Sit down slowly as low as you can, keeping the heel flat and the free leg off the floor.",
                    "Reach your arms forward to balance.", "Stand back up without letting the knee cave in.")
            }
        }
        return Motion(keys, props, steps, view = -30f, alternate = true)
    }

    enum class Split { SPLIT, BULGARIAN, DEFICIT, LUNGE, CURTSY, JUMPING, KICKING, STEP_UP, WALKING }

    /** [step]: how high the box of a step-up is. */
    fun split(kind: Split, step: Float = 0.32f): Motion {
        val props = mutableListOf<Prop>(Prop.Floor)
        val front = 0.42f
        val rearY = when (kind) { Split.BULGARIAN -> 0.48f; else -> 0.1f }
        val rearX = if (kind == Split.BULGARIAN) -0.62f else -0.48f
        if (kind == Split.BULGARIAN) props += Prop.Block(-0.98f, -0.585f, 0.45f)
        if (kind == Split.DEFICIT) props += Prop.Block(0.22f, 0.65f, 0.12f)
        val fy = if (kind == Split.DEFICIT) 0.195f else Dims.ANKLE_H
        val keys: List<Key>
        if (kind == Split.STEP_UP) {
            val top = step; val on = top + Dims.ANKLE_H
            // A higher box stands a little farther off, so the foot clears its edge.
            val x = 0.48f + maxOf(0f, step - 0.32f) * 0.7f
            props += Prop.Block(x - 0.21f, x + 0.29f, top)
            fun Pose.step(lead: V, trail: V) = copy(kneePole = v(1, 0, 0.1)).legs { s -> (if (s > 0) lead else trail) + v(0, 0, sideZ(s) * 0.1f) }.arms { s -> armAlong(s, v(0.12, -1, sideZ(s) * 0.22f)) }
            val a = stand().step(v(x, on), v(0, Dims.ANKLE_H))
            val b = Pose(pelvis = v(x - 0.04f, top + Dims.STAND), pitch = 4f).step(v(x, on), v(x - 0.06f, on + 0.2f))
            // The feet go up and over the edge, not through it.
            val lift = stand().shift(v(-0.04, 0)).step(v(0.12, top + 0.17f), v(0, Dims.ANKLE_H))
            val over = b.shift(v(-0.08, -0.06)).step(v(x, on), v(-0.02, top + 0.22f))
            val start = stand().arms { s -> armAlong(s, v(0.12, -1, sideZ(s) * 0.22f)) }
            keys = listOf(key(start, "Step one foot up", 0.3f, 0.45f), key(lift, "Step one foot up", 0f, 0.35f), key(a, "Drive up through that heel, 1 s", 0.2f, 0.7f),
                key(over, "Drive up through that heel, 1 s", 0f, 0.4f), key(b, "Step back down, 1.5 s", 0.4f, 0.5f), key(over, "Step back down, 1.5 s", 0f, 0.8f),
                key(a, "Step back down, 1.5 s", 0f, 0.45f), key(lift, "Step back down, 1.5 s", 0f, 0.45f))
            return Motion(keys, props, listOf("Stand facing a sturdy step or box.", "Put one whole foot on it and drive up through that heel until you stand tall.", "Don't push off the back foot. Step down slowly and switch legs."), view = -30f, alternate = true)
        }
        fun at(py: Float, lean: Float = 6f) = bent(v(-0.02, py), lean).copy(kneePole = v(1, 0, 0.08))
            .legs { s -> if (s > 0) v(if (kind == Split.CURTSY) 0.26f else front, fy, sideZ(s) * 0.1f) else v(rearX, rearY, sideZ(s) * (if (kind == Split.CURTSY) -0.20f else 0.1f)) }
            .let { it.copy(toeL = it.footL + v(0.12, -0.08)) }.let { if (kind == Split.BULGARIAN) it.copy(toeL = it.footL + v(-0.15, 0.0)) else it }
            .arms { s -> hip(s) + v(0.02, -0.02, sideZ(s) * 0.12f) }.copy(elbowPole = v(-1, 0, 0.1))
        val top = at(if (kind == Split.BULGARIAN) 0.98f else 0.9f)
        val bottom = at(if (kind == Split.BULGARIAN) 0.6f else 0.52f, if (kind == Split.BULGARIAN) 14f else 6f)
        keys = when (kind) {
            Split.JUMPING -> listOf(key(top, "Drop down", 0.2f, 0.5f), key(bottom, "Jump and switch legs", 0.05f, 0.4f, Ease.OUT), key(Motion.mirror(top).up(0.25f), "Land softly", 0.05f, 0.4f, Ease.IN), key(Motion.mirror(bottom), "Again", 0.1f, 0.6f))
            Split.KICKING -> {
                val kick = Pose(pelvis = v(0.30, Dims.STAND - 0.02f), pitch = -6f).copy(kneePole = v(1, 0, 0.08)).legs { s -> if (s > 0) v(front - 0.06f, fy, sideZ(s) * 0.1f) else legAlong(s, v(1, -0.25)) }
                    .arms { s -> hip(s) + v(0.02, -0.02, sideZ(s) * 0.10f) }.copy(elbowPole = v(-1, 0, 0.1))
                listOf(key(bottom, "Drive up and kick", 0.3f, 0.9f), key(kick, "Back into the lunge", 0.2f, 1f))
            }
            Split.LUNGE, Split.WALKING, Split.CURTSY -> listOf(key(stand(), "Step forward", 0.3f, 0.8f), key(bottom, "Push back up, 1 s", 0.3f, 1f), key(top, "Step back", 0.1f, 0.6f))
            else -> rep(top, bottom, "Lower, 2 s", "Drive up, 1 s")
        }
        val steps = buildList {
            add(when (kind) {
                Split.BULGARIAN -> "Stand a big step in front of a bench and rest the top of your back foot on it."
                Split.DEFICIT -> "Front foot on a low step, back foot on the floor, a long stride apart."
                Split.LUNGE, Split.WALKING -> "Stand tall, then take a long step forward."
                Split.CURTSY -> "Step one foot behind and across the other, like a curtsy."
                else -> "Stand in a long stride, one foot in front of the other, hip-width apart."
            })
            add("Lower straight down until the back knee nearly touches the floor.")
            add("Front knee stays over the front foot, chest up.")
            add(if (kind == Split.JUMPING) "Jump up, switch legs in the air and land softly in the opposite stride." else "Drive up through the front heel.")
        }
        return Motion(keys, props, steps, view = -30f, alternate = kind != Split.JUMPING)
    }

    // ------------------------------------------------------------------ calves and jumps

    fun calfRaise(oneLeg: Boolean = false, jump: Boolean = false, duck: Boolean = false): Motion {
        val down = stand(0.11f).copy(elbowPole = v(-1, 0, 0.1)).let { if (oneLeg) it.legs { s -> if (s < 0) hip(s) + v(-0.25, -0.75) else foot(s) }.copy(kneePoleL = v(1, -0.5, 0)) else it }
        fun toes(p: Pose) = p.copy(toeR = p.footR.copy(y = 0.02f) + v(0.15, 0), toeL = if (oneLeg) null else p.footL.copy(y = 0.02f) + v(0.15, 0))
        val upP = down.up(0.09f).legs { s -> if (oneLeg && s < 0) foot(s) + v(0, 0.09) else foot(s) + v(-0.04, 0.09) }.let { toes(it) }
        val keys = if (jump) listOf(key(toes(down.up(0.02f)), "Bounce off the balls of your feet", 0f, 0.25f, Ease.OUT), key(toes(upP.up(0.14f).legs { s -> foot(s) + v(0, 0.14) }), "Stiff ankles, quick contacts", 0f, 0.25f, Ease.IN))
        else listOf(key(down, "Rise up, 1 s", 0.4f, 1f), key(upP, "Pause at the top", 0.8f, 0.01f), key(upP.up(0.002f), "Lower slowly, 2 s", 0f, 2f))
        return Motion(keys, listOf(Prop.Floor),
            if (jump) listOf("Stand tall and bounce on the balls of your feet.", "Keep your knees almost straight and your ankles stiff, like a spring.", "Spend as little time on the floor as you can.")
            else listOf(if (oneLeg) "Stand on one foot, holding a wall for balance." else "Stand tall, feet hip-width apart, near a wall for balance.", "Rise as high as you can onto the balls of your feet.", "Pause, then lower slowly all the way down."),
            view = -30f, alternate = oneLeg)
    }

    // ------------------------------------------------------------------ hinge

    enum class Hinge { ONE_LEG_DEADLIFT, GOOD_MORNING, STANDING_CURL }

    fun hinge(kind: Hinge): Motion {
        val keys: List<Key>
        val steps: List<String>
        when (kind) {
            Hinge.ONE_LEG_DEADLIFT -> {
                val top = stand().copy(kneePole = v(1, 0, 0.1)).legs { s -> if (s < 0) hip(s) + v(-0.1, -0.82) else foot(s) }.copy(kneePoleL = v(1, 0, 0))
                val low = bent(v(-0.08, 0.92), 80f).copy(kneePole = v(1, 0, 0.1)).legs { s -> if (s < 0) legAlong(s, v(-1, -0.15)) else v(0, Dims.ANKLE_H, sideZ(s) * 0.09f) }.armsDir(v(0.05, -1))
                keys = rep(top, low, "Hinge forward, 2 s", "Stand up, 1 s")
                steps = listOf("Stand on one leg with a soft knee.", "Push your hips back and tip forward while the other leg goes straight back.", "Keep your back flat and your hips level, like a see-saw.", "Squeeze your bum to stand up.")
                return Motion(keys, listOf(Prop.Floor), steps, view = -25f, alternate = true)
            }
            Hinge.GOOD_MORNING -> {
                val top = stand(0.15f).copy(elbowPole = v(0, 0.3, 1)).arms { s -> local(v(-0.05, Dims.TORSO + 0.2f, 0.12f * s)) }
                val low = bent(v(-0.2, 0.92), 75f).copy(elbowPole = v(0, 0.3, 1), kneePole = v(1, 0, 0.1)).feetAt(0f, Dims.ANKLE_H, 0.15f).arms { s -> local(v(-0.05, Dims.TORSO + 0.2f, 0.12f * s)) }
                keys = rep(top, low, "Hips back, 2 s", "Stand up, 1 s")
                steps = listOf("Stand with hands lightly behind your head.", "Push your hips back with a slight knee bend and tip forward until you feel your hamstrings stretch.", "Keep your back flat, then squeeze your bum to stand up.")
            }
            Hinge.STANDING_CURL -> {
                val top = stand().handsAt(0.45f, 1.1f, 0.2f).copy(elbowPole = v(0, -1, 0.2))
                val curl = top.legs { s -> if (s < 0) hip(s) + v(-0.35, -0.45) else foot(s) }.copy(kneePoleL = v(1, -1, 0))
                keys = rep(top, curl, "Curl your heel to your bum, 1 s", "Lower, 2 s", 1f, 2f)
                steps = listOf("Stand holding a wall or chair.", "Bend one knee and bring your heel up toward your bum. Keep your knees side by side.", "Lower slowly and switch legs.")
                return Motion(keys, listOf(Prop.Floor), steps, alternate = true)
            }
        }
        return Motion(keys, listOf(Prop.Floor), steps, view = -25f)
    }

    enum class Bridge { GLUTE, ONE_LEG, HIP_THRUST, REVERSE_TABLETOP, SLIDING_CURL, ONE_LEG_CURL, RING_CURL }

    fun bridge(kind: Bridge): Motion {
        val bench = kind == Bridge.HIP_THRUST
        val props = mutableListOf<Prop>(Prop.Floor)
        if (bench) props += Prop.Block(0.2f, 0.6f, 0.42f)
        val shY = if (bench) 0.5f else 0.1f
        val sh = v(0.32, shY)
        fun pose(hipY: Float, feetX: Float = -0.52f): Pose {
            val p = torso(v(-0.12, hipY), sh, faceUp = true).copy(kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0.3))
            val arms = if (bench) p.copy(elbowPole = v(-0.2, 0, 1)).arms { s -> hip(s) + frame.f * 0.14f + frame.u * 0.03f + v(0, 0, sideZ(s) * 0.05f) } else p.arms { s -> v(-0.05, 0.04, sideZ(s) * 0.32f) }
            // Heels in low rings hang above the floor.
            val lift = if (kind == Bridge.RING_CURL) 0.16f else 0f
            return arms.legs { s ->
                if ((kind == Bridge.ONE_LEG || kind == Bridge.ONE_LEG_CURL) && s < 0) legAlong(s, -frame.u + v(0, 0.35)) else v(feetX, Dims.ANKLE_H + lift, sideZ(s) * 0.12f)
            }
        }
        val keys = when (kind) {
            Bridge.REVERSE_TABLETOP -> {
                val low = torso(v(-0.05, 0.12), v(0.2, 0.55), faceUp = true).copy(kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0)).handsAt(0.22f, FW, 0.22f).feetAt(-0.5f, Dims.ANKLE_H, 0.12f)
                val tab = torso(v(-0.1, 0.5), v(0.35, 0.58), faceUp = true).copy(kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0)).handsAt(0.22f, FW, 0.22f).feetAt(-0.5f, Dims.ANKLE_H, 0.12f)
                rep(low, tab, "Lift your hips, 1 s", "Lower, 2 s", 1f, 2f)
            }
            Bridge.SLIDING_CURL, Bridge.ONE_LEG_CURL, Bridge.RING_CURL -> props.add(Prop.Gear(if (kind == Bridge.RING_CURL) Kit.FOOT_RINGS else Kit.FOOT_TOWELS)).let { rep(pose(0.4f, -0.5f), pose(0.3f, -0.92f).copy(kneePole = v(1, 0, 0.1)), "Slide your heels out, 2 s", "Pull them back in, 1 s") }
            else -> rep(pose(if (bench) 0.29f else 0.13f), pose(if (bench) 0.55f else 0.36f), "Push your hips up, 1 s", "Lower, 2 s", 1f, 2f, 0.3f, 1f)
        }
        val steps = when (kind) {
            Bridge.REVERSE_TABLETOP -> listOf("Sit with hands behind you, fingers forward, feet flat.", "Push your hips up until your body is flat like a table from knees to shoulders.", "Hold for a second, then lower.")
            Bridge.SLIDING_CURL, Bridge.ONE_LEG_CURL, Bridge.RING_CURL -> listOf("Lie on your back with your heels on towels on a smooth floor" + if (kind == Bridge.RING_CURL) ", or in low rings." else ".", "Lift your hips into a bridge and keep them up.", "Slide your heels out until your legs are nearly straight, then pull them back in using your hamstrings.")
            else -> listOf(
                if (bench) "Rest your upper back on the edge of a bench, feet flat, knees bent." else "Lie on your back, knees bent, feet flat near your bum.",
                if (kind == Bridge.ONE_LEG) "Lift one leg off the floor." else "Arms on the floor beside you.",
                "Push through your heels and lift your hips until your body is straight from knees to shoulders.",
                "Squeeze your bum hard at the top, then lower slowly.")
        }
        return Motion(keys, props, steps, view = -30f, alternate = kind == Bridge.ONE_LEG || kind == Bridge.ONE_LEG_CURL)
    }

    fun nordic(depth: Float = 1f, armsOverhead: Boolean = false, bent: Boolean = false): Motion {
        val knee = v(0.0, 0.06)
        fun at(deg: Float): Pose {
            val th = rad(90f - deg)
            val u = v(cos(th), sin(th))
            val pelvis = knee + u * (Dims.THIGH + Dims.HIP_DROP)
            val p = torso(pelvis, pelvis + u * TO_SH).copy(kneePole = v(1, -0.2, 0.1), elbowPole = v(-1, -0.5, 0.4), arch = if (bent) -0.5f else 0f)
            val legs = p.legs { s -> v(-0.42, 0.1, sideZ(s) * 0.1f) }
            return if (armsOverhead) legs.armsLocal(v(0.0, 1, 0.1)) else legs.arms { s -> local(v(0.25, 0.42, 0.18f * s)) }
        }
        val top = at(if (bent) 30f else 0f)
        val low = at(15f + 55f * depth)
        val catch = at(75f).handsAt(0.95f, FW, 0.25f).copy(elbowPole = v(-0.3, -1, 0.6))
        val keys = if (depth >= 0.9f) listOf(key(top, "Lean forward as slowly as you can, 4 s", 0.5f, 4f), key(low, "Catch yourself with your hands", 0f, 0.6f), key(catch, "Push back up", 0.3f, 1.2f))
        else rep(top, low, "Lean forward slowly, 3 s", "Pull back up with your hamstrings, 1.5 s", 3f, 1.5f)
        // The feet are held down by a bar across the ankles.
        return Motion(keys, listOf(Prop.Floor, Prop.Bar(0.20f, -0.40f)),
            listOf("Kneel on something soft and hook your heels under a sofa or have someone hold them.", "Keep a straight line from your knees to your head, hips pushed forward.",
                "Lean forward as slowly as you can, fighting it with your hamstrings.", "Catch yourself with your hands when you can't hold it, and push back up."), view = -25f)
    }

    // ------------------------------------------------------------------ core

    enum class Plank { ELBOW, HAND, HARDSTYLE, MOUNTAIN, BACK_KICK, CRAWL, SUPERMAN, BODY_SAW, ONE_ARM, ONE_ARM_LEG, REVERSE_ELBOW, BIRD_DOG, DONKEY, HYDRANT, STRAIGHT_HYDRANT, CRAB }

    fun plank(kind: Plank): Motion {
        val elbow = kind in setOf(Plank.ELBOW, Plank.HARDSTYLE, Plank.BODY_SAW, Plank.CRAWL)
        val sy = if (elbow) 0.36f else FW + 0.54f
        fun body(shift: Float = 0f): Pose {
            val p = line(-0.05f + shift, 0.1f, sy).straightLegs(0.03f).copy(elbowPole = v(1, -0.2, 0.05))
            val sx = p.shoulderMid().x
            return if (elbow) p.handsAt(sx + 0.27f, 0.045f, 0.12f) else p.handsAt(sx, FW, 0.22f).copy(elbowPole = v(-0.3, -1, 0.5))
        }
        val base = body()
        val props = listOf(Prop.Floor)
        val keys: List<Key>
        val steps: MutableList<String> = mutableListOf()
        when (kind) {
            Plank.MOUNTAIN -> {
                // One leg is back before the other comes in, so fuller legs never meet on the way.
                val back = base.handsAt(base.handR.x, FW, 0.31f).straightLegs(0.06f).copy(kneePole = v(1, 0, 0.1))
                // The knee drives to the chest. The foot stays under the hips.
                val a = back.legs { s -> if (s > 0) hip(s) + v(0.0, -0.30, sideZ(s) * 0.03f) else foot(s) }.copy(kneePole = v(0.5, 1, 0.06), kneePoleL = v(1, 0, 0.1))
                keys = listOf(key(a, "Drive one knee in", 0.05f, 0.25f), key(back, "Switch", 0f, 0.25f), key(Motion.mirror(a), "Drive the other knee in", 0.05f, 0.25f), key(back, "Switch", 0f, 0.25f))
                steps += "Start at the top of a push-up."; steps += "Drive one knee toward your chest, then switch legs quickly, like running."; steps += "Keep your hips level and your shoulders over your hands."
            }
            Plank.BACK_KICK, Plank.SUPERMAN, Plank.ONE_ARM_LEG -> {
                val a = base.legs { s -> if (s > 0) legAlong(s, -frame.u + v(0, 0.28)) else foot(s) }
                    .let { if (kind == Plank.SUPERMAN) it.copy(handL = it.armAlong(-1, it.frame.u + v(0, 0.1))) else it }
                keys = if (kind == Plank.BACK_KICK) rep(base, a, "Lift one leg, 1 s", "Lower, 1 s", 1f, 1f) else hold(a)
                steps += "Start in a plank."; steps += if (kind == Plank.BACK_KICK) "Lift one straight leg up behind you without twisting your hips." else "Reach one arm forward and lift the opposite leg. Keep your hips square."; steps += "Switch sides."
            }
            Plank.BODY_SAW -> {
                keys = rep(base, body(-0.22f).handsAt(base.handL.x, 0.045f, 0.12f), "Rock back, 2 s", "Pull forward, 1 s")
                steps += "Forearm plank with your feet on towels on a smooth floor."; steps += "Push yourself back so your shoulders move past your elbows, then pull forward."; steps += "Keep your body straight the whole time."
            }
            Plank.ONE_ARM -> {
                val p = line(-0.05f, 0.1f, FW + 0.52f).straightLegs(0.35f).copy(elbowPole = v(-0.3, -1, 0.5), roll = 10f).let { it.handsAt(it.shoulderMid().x, FW, 0.05f) }.let { it.copy(handL = it.local(v(-0.1, 0.05, -0.2))) }
                keys = hold(p); steps += "Push-up position with your feet wide."; steps += "Shift your weight to one hand and lift the other onto your back."; steps += "Keep your hips square to the floor."
            }
            Plank.REVERSE_ELBOW, Plank.CRAB -> {
                val p = line(-0.05f, 0.08f, if (kind == Plank.CRAB) 0.62f else 0.32f, faceUp = true).straightLegs().copy(elbowPole = v(-1, 0, 0.1))
                    .let { it.handsAt(it.shoulderMid().x - (if (kind == Plank.CRAB) 0f else 0.25f), if (kind == Plank.CRAB) FW else 0.045f, 0.22f) }
                val crab = if (kind == Plank.CRAB) torso(v(-0.15, 0.48), v(0.3, 0.6), faceUp = true).copy(elbowPole = v(-1, 0, 0)).handsAt(0.32f, FW, 0.22f).feetAt(-0.55f, Dims.ANKLE_H, 0.14f) else p
                keys = hold(crab)
                steps += if (kind == Plank.CRAB) "Sit, hands behind you, feet flat, and lift your hips. Walk on hands and feet like a crab." else "Lie face up on your forearms and heels."
                steps += "Lift your hips until your body is straight. Squeeze your bum and hold."
            }
            Plank.BIRD_DOG, Plank.DONKEY, Plank.HYDRANT, Plank.STRAIGHT_HYDRANT -> {
                val pelvis = v(-0.25, 0.58)
                val p = torso(pelvis, pelvis + v(TO_SH, 0.02)).copy(kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0.2)).let { q -> q.handsAt(q.shoulderMid().x, FW, 0.18f) }
                    .legs { s -> hip(s) + v(-0.4, -0.5) }.copy(kneePole = v(0, -1, 0))
                val moved = when (kind) {
                    Plank.BIRD_DOG -> p.copy(handL = p.armAlong(-1, v(1, 0.05))).legs { s -> if (s > 0) legAlong(s, v(-1, 0.03)) else foot(s) }
                    // Thigh back level with the body, shin straight up, sole to the ceiling: the knee bends down-back.
                    Plank.DONKEY -> p.legs { s -> if (s > 0) hip(s) + v(-0.42, 0.40) else foot(s) }.copy(kneePole = v(1, -0.5, 0), kneePoleL = v(0, -1, 0))
                    Plank.STRAIGHT_HYDRANT -> p.legs { s -> if (s > 0) legAlong(s, v(-0.35, -0.05, sideZ(s) * 1f)) else foot(s) }
                    else -> p.legs { s -> if (s > 0) hip(s) + v(-0.4, -0.05, sideZ(s) * 0.4f) else foot(s) }.copy(kneePole = v(0, -1, 1))
                }
                keys = rep(p, moved, "Reach out, 1 s", "Back in, 1 s", 1f, 1f, 0.3f, 1f)
                steps += "On hands and knees, hands under shoulders, knees under hips."
                steps += when (kind) {
                    Plank.BIRD_DOG -> "Reach one arm forward and the opposite leg back until both are level. Don't let your hips tip."
                    Plank.DONKEY -> "Keep the knee bent and push one foot up toward the ceiling."
                    Plank.STRAIGHT_HYDRANT -> "Straighten one leg out to the side, level with your hips."
                    else -> "Keep the knee bent and lift it out to the side."
                }
                steps += "Bring it back and switch sides."
                return Motion(keys, props, steps, view = -30f, alternate = true)
            }
            else -> {
                keys = hold(if (kind == Plank.CRAWL) base.legs { s -> if (s > 0) hip(s) + v(0.25, -0.35) else foot(s) } else base, if (kind == Plank.HARDSTYLE) "Squeeze everything as hard as you can." else "Hold. Keep breathing.")
                steps += if (elbow) "Forearms on the floor, elbows under your shoulders." else "Hands on the floor under your shoulders, arms straight."
                steps += "Body in one straight line from heels to head. Don't let your hips sag or pike up."
                steps += if (kind == Plank.HARDSTYLE) "Squeeze your bum, thighs and fists, and pull your elbows toward your toes without moving them." else "Brace your stomach like you're about to be poked, and breathe."
            }
        }
        return Motion(keys, if (kind == Plank.BODY_SAW) props + Prop.Gear(Kit.FOOT_TOWELS) else props, steps, view = -28f, alternate = kind == Plank.BACK_KICK || kind == Plank.SUPERMAN || kind == Plank.ONE_ARM || kind == Plank.ONE_ARM_LEG)
    }

    enum class SidePlank { PLAIN, LEG_RAISE, STAR, COPENHAGEN, SIDE_HYPER }

    fun sidePlank(kind: SidePlank): Motion {
        // Lying on the left side, facing the camera, propped on the left forearm.
        val star = kind == SidePlank.STAR
        fun body(hipUp: Float): Pose {
            val base = Pose(pelvis = v(-0.1, hipUp), yaw = -90f, roll = -(90f - (if (star) 24f else 20f)))
            val p = base.copy(elbowPole = v(-0.4, 0, 1))
            val sh = p.shoulder(-1)
            val support = if (star) v(sh.x, FW, sh.z) else v(sh.x, 0.045, sh.z + 0.25f)
            val top = if (star) p.armAlong(1, V.Y) else p.local(v(0.03, 0.03, 0.27))
            val legs = when (kind) {
                SidePlank.COPENHAGEN -> p.legs { s -> if (s > 0) v(-0.95, 0.51, 0) else hip(s) + v(-0.3, -0.24, 0.1) }.copy(kneePoleL = v(1, 0, 0))
                else -> p.legs { s -> legAlong(s, -frame.u + frame.r * (0.09f * s)) }
            }
            return legs.copy(handL = support, handR = top, elbowPoleL = v(0.2, -1, 0))
        }
        val b = if (star) body(0.45f) else body(0.38f)
        val lifted = b.legs { s -> if (s > 0) legAlong(s, -frame.u + frame.r * 0.6f) else foot(s) }
        val keys = if (kind == SidePlank.LEG_RAISE || kind == SidePlank.STAR) rep(b, lifted, "Lift the top leg, 1 s", "Lower, 1 s", 1f, 1f) else hold(b)
        val props = if (kind == SidePlank.COPENHAGEN) listOf(Prop.Floor, Prop.Block(-1.15f, -0.65f, 0.42f, -0.3f, 0.3f)) else listOf(Prop.Floor)
        return Motion(keys, props,
            listOf(if (star) "Lie on your side and push up onto one straight arm." else "Lie on your side with your elbow under your shoulder.",
                if (kind == SidePlank.COPENHAGEN) "Rest your top foot on a bench, bottom leg hanging below." else "Stack your feet.",
                "Lift your hips until your body is straight from feet to head.",
                if (kind == SidePlank.LEG_RAISE || star) "Lift the top leg up and down without dropping your hips." else "Hold, then switch sides."),
            view = -90f + 90f, alternate = true)
    }

    enum class Crunch { CRUNCH, CROSS, REVERSE, SITUP, TUCK_UP, DECLINE, V_UP, INVERTED }

    fun crunch(kind: Crunch): Motion {
        val flat = Pose(pelvis = v(0, 0.12), pitch = -90f, yaw = 180f, kneePole = v(1, 0, 0.12), elbowPole = v(0, 0.2, 1))
        fun bentLegs(p: Pose) = p.legs { s -> v(-0.48, Dims.ANKLE_H, sideZ(s) * 0.12f) }
        fun handsHead(p: Pose) = p.arms { s -> local(v(-0.02, Dims.TORSO + 0.21f, 0.165f * s)) }
        val keys: List<Key>
        val steps: List<String>
        when (kind) {
            Crunch.REVERSE -> {
                val a = flat.legs { s -> hip(s) + v(0.15, 0.4) }.copy(kneePole = v(1, 0, 0.1)).arms { s -> v(0.0, 0.04, sideZ(s) * 0.3f) }
                val b = a.copy(pitch = -70f).legs { s -> hip(s) + v(0.33, 0.50) }
                keys = rep(a, b, "Curl your hips up, 1 s", "Lower slowly, 2 s", 1f, 2f)
                steps = listOf("Lie on your back with knees bent up over your hips.", "Curl your hips off the floor, bringing your knees toward your chest.", "Lower slowly without letting your feet drop.")
            }
            Crunch.V_UP, Crunch.TUCK_UP -> {
                val a = flat.legs { s -> legAlong(s, -frame.u) }.armsLocal(v(0, 1, 0.1))
                val b = torso(v(0, 0.1), v(-0.25, 0.48), faceUp = false).copy(pitch = -30f, yaw = 180f, arch = -0.5f).let { p ->
                    if (kind == Crunch.V_UP) p.legs { s -> legAlong(s, v(0.65, 0.7)) }.armsDir(v(0.85, 0.5)) else p.legs { s -> hip(s) + v(0.0, 0.3) + v(0.2, 0) }.armsDir(v(0.9, -0.2))
                }.let { torso(v(0, 0.1), v(0.32, 0.38), faceUp = true).copy(arch = -0.5f).let { q -> if (kind == Crunch.V_UP) q.legsDir(v(-0.7, 0.75)).armsDir(v(-0.75, 0.55)) else q.legs { s -> hip(s) + v(-0.36, 0.20) }.copy(kneePole = v(1, 0.4, 0)).arms { s -> armAlong(s, v(-0.9, 0.05, sideZ(s) * 0.3f)) } } }
                keys = rep(a, b, "Fold up, 1 s", "Lower slowly, 2 s", 1f, 2f)
                steps = listOf("Lie flat with arms overhead and legs straight.", if (kind == Crunch.V_UP) "Lift your arms and straight legs together and touch your toes at the top." else "Sit up and pull your knees in to meet your chest.", "Lower slowly back to flat without slamming down.")
            }
            else -> {
                val low = handsHead(bentLegs(flat))
                val lift = when (kind) { Crunch.SITUP, Crunch.DECLINE, Crunch.INVERTED -> 62f; else -> 28f }
                val upP = handsHead(bentLegs(flat.copy(pitch = -90f + lift, arch = -0.6f, nod = 15f).let { torso(it.pelvis, it.pelvis + v(cos(rad(lift)), sin(rad(lift))) * TO_SH, faceUp = true).copy(arch = -0.6f, nod = 15f, kneePole = v(1, 0, 0.12), elbowPole = v(0, 0.2, 1)) }))
                    .let { if (kind == Crunch.CROSS) it.copy(yaw = 165f) else it }
                keys = rep(low, upP, "Curl up, 1 s", "Lower slowly, 2 s", 1f, 2f)
                steps = listOf("Lie on your back, knees bent, feet flat. Fingers lightly by your head.",
                    if (lift > 40f) "Curl up all the way until your chest is near your knees." else "Curl your head and shoulders off the floor by squeezing your stomach. Don't pull on your neck.",
                    if (kind == Crunch.CROSS) "Twist to bring one elbow toward the opposite knee." else "Lower slowly back down.")
            }
        }
        return Motion(keys, listOf(Prop.Floor), steps, view = -25f, tilt = 14f, alternate = kind == Crunch.CROSS)
    }

    enum class Hollow { HOLD, BOAT, FLUTTER, SCISSOR, LEG_RAISE, WIPER, ARCH, SUPERMAN, LOCUST, BACK_LEG }

    fun hollow(kind: Hollow): Motion {
        val keys: List<Key>
        val steps: List<String>
        when (kind) {
            Hollow.ARCH, Hollow.SUPERMAN, Hollow.LOCUST, Hollow.BACK_LEG -> {
                val flat = Pose(pelvis = v(0, 0.13), pitch = 90f).copy(elbowPole = v(-1, 0, 0.3)).straightLegs().armsLocal(v(0, 1, 0.12))
                val up = Pose(pelvis = v(0, 0.12), pitch = 76f, arch = 0.8f, nod = -10f).copy(elbowPole = v(-1, 0, 0.3))
                    .legs { s -> if (kind == Hollow.BACK_LEG && s < 0) legAlong(s, v(-1, 0)) else legAlong(s, v(-1, 0.22)) }
                    .let { if (kind == Hollow.LOCUST || kind == Hollow.BACK_LEG) it.arms { s -> hip(s) + v(0.05, 0.08, sideZ(s) * 0.2f) } else it.armsLocal(v(0, 1, 0.12)) }
                keys = if (kind == Hollow.ARCH) hold(up) else rep(flat, up, "Lift, 1 s", "Lower, 2 s", 1f, 2f, 0.3f, 1.2f)
                steps = listOf("Lie face down with your arms " + if (kind == Hollow.LOCUST) "by your sides." else "stretched out in front.",
                    if (kind == Hollow.BACK_LEG) "Lift one straight leg off the floor, then the other." else "Lift your chest, arms and legs off the floor at the same time.",
                    "Squeeze your bum and keep your neck long, looking at the floor.", if (kind == Hollow.ARCH) "Hold." else "Lower slowly.")
            }
            else -> {
                val base = torso(v(0, 0.1), v(0.42, 0.24), faceUp = true).copy(arch = -0.5f, nod = 20f, elbowPole = v(0, 1, 0.2))
                val legs = base.legs { s -> legAlong(s, v(-1, 0.3, 0)) }.armsLocal(v(-0.1, 1, 0.1))
                keys = when (kind) {
                    Hollow.BOAT -> hold(torso(v(0, 0.1), v(0.3, 0.42), faceUp = true).copy(arch = -0.3f).legsDir(v(-0.65, 0.75)).armsDir(v(-1, 0.1)))
                    Hollow.FLUTTER, Hollow.SCISSOR -> {
                        val a = legs.legs { s -> legAlong(s, v(-1, if (s > 0) 0.45f else 0.15f, if (kind == Hollow.SCISSOR) sideZ(s) * 0.25f else 0f)) }
                        listOf(key(a, "Small quick kicks", 0f, 0.35f), key(Motion.mirror(a), "Keep your lower back down", 0f, 0.35f))
                    }
                    Hollow.LEG_RAISE -> {
                        val flat = Pose(pelvis = v(0, 0.12), pitch = -90f, yaw = 180f).legs { s -> legAlong(s, -frame.u + v(0, 0.12)) }.arms { s -> v(0.0, 0.04, sideZ(s) * 0.3f) }
                        rep(flat, flat.legsDir(v(0, 1)), "Lift your legs, 1 s", "Lower slowly, 2 s", 1f, 2f)
                    }
                    Hollow.WIPER -> {
                        val up = Pose(pelvis = v(0, 0.12), pitch = -90f, yaw = 180f).legsDir(v(0, 1)).arms { s -> v(0.15, 0.04, sideZ(s) * 0.7f) }
                        // The hips turn with the legs, so one leg lies over the other.
                        val side = up.copy(roll = 22f).legs { s -> legAlong(s, v(0, if (hip(s).z > 0) 0.24 else 0.52, 1)) }
                        listOf(key(up, "Lower to one side, 2 s", 0.3f, 2f), key(side, "Back up", 0.3f, 1.2f), key(up, "Other side", 0.3f, 2f), key(Motion.mirror(side), "Back up", 0.3f, 1.2f))
                    }
                    else -> hold(legs)
                }
                steps = when (kind) {
                    Hollow.BOAT -> listOf("Sit and lean back a little, lifting your feet so you balance on your bum.", "Straighten your legs if you can. Arms reach forward.", "Keep your chest up and hold.")
                    Hollow.LEG_RAISE -> listOf("Lie on your back, hands by your sides.", "Keep your legs straight and lift them until they point at the ceiling.", "Lower slowly. Stop just before your lower back lifts off the floor.")
                    Hollow.WIPER -> listOf("Lie on your back with arms out wide and legs straight up.", "Lower your legs slowly to one side, keeping your shoulders down.", "Bring them back up and go to the other side.")
                    else -> listOf("Lie on your back. Press your lower back into the floor.", "Lift your shoulders and straight legs a little off the floor, arms by your ears.",
                        if (kind == Hollow.FLUTTER || kind == Hollow.SCISSOR) "Kick your legs in small quick movements without letting your back arch." else "Make a banana shape and hold. Bend your knees to make it easier.")
                }
            }
        }
        return Motion(keys, listOf(Prop.Floor), steps, view = -25f, tilt = 12f)
    }

    enum class Rollout { KNEE_TOWEL, KNEE_WHEEL, STANDING, STRAIGHT, RINGS, ONE_ARM }

    fun rollout(kind: Rollout): Motion {
        val knees = kind == Rollout.KNEE_TOWEL || kind == Rollout.KNEE_WHEEL
        val hy = if (kind == Rollout.RINGS) 0.55f else 0.1f
        // Hands on the floor under the shoulders to begin with: knees or feet stay where they are throughout.
        val start = when {
            kind == Rollout.RINGS -> torso(v(-0.4, 0.82), v(0.05, 0.72)).copy(elbowPole = v(-1, 0, 0.1)).feetAt(-1.05f, Dims.ANKLE_H, 0.12f).handsAt(0.3f, hy, 0.17f)
            knees -> torso(v(-0.42, 0.55), v(0.03, 0.60)).copy(elbowPole = v(-1, 0, 0.1)).legs { s -> v(-0.84, 0.10, sideZ(s) * 0.1f) }.let { it.copy(kneePole = it.pole(0.3f, -1f, 0f)) }.handsAt(0.22f, hy, 0.17f)
            else -> torso(v(-0.62, 0.80), v(-0.24, 0.56)).copy(elbowPole = v(-1, 0, 0.1), kneePole = v(1, 0, 0.1)).feetAt(-1.05f, Dims.ANKLE_H, 0.12f).handsAt(0.02f, hy, 0.17f)
        }
        val out = if (knees) line(-0.42f, 0.06f, 0.3f, pivot = Dims.THIGH + Dims.HIP_DROP).kneel(0.1f).copy(arch = -0.2f, elbowPole = v(-1, 0, 0.1)).let { it.handsAt(it.shoulderMid().x + 0.5f, hy, 0.17f) }
            else line(-1.05f, 0.1f, 0.3f + hy * 0.4f).straightLegs().copy(arch = -0.2f, elbowPole = v(-1, 0, 0.1)).let { it.handsAt(it.shoulderMid().x + 0.52f, hy, 0.17f) }
        val props = when (kind) {
            Rollout.RINGS -> listOf(Prop.Floor, Prop.Rings(hy, 0.6f, 0.12f))
            Rollout.KNEE_TOWEL, Rollout.STANDING -> listOf(Prop.Floor, Prop.Gear(Kit.HAND_TOWELS))
            else -> listOf(Prop.Gear(Kit.WHEEL), Prop.Floor)
        }
        return Motion(rep(start, out, "Roll out slowly, 2 s", "Pull back in, 1.5 s", 2f, 1.5f), props,
            listOf(if (knees) "Kneel with your hands on the wheel or a towel on a smooth floor, under your shoulders." else "Start standing or in a pike, hands on the wheel.",
                "Tuck your bum under and brace your stomach so your back stays rounded, not sagging.",
                "Roll forward slowly as far as you can control, arms straight.", "Pull back in using your stomach, not your hips."), view = -28f)
    }

    enum class Flag { TUCK_NEG, ADV_TUCK, STRADDLE, FULL, PRESS, ONE_ARM }

    fun dragonFlag(kind: Flag): Motion {
        val props = listOf(Prop.Floor, Prop.Block(-0.9f, 0.95f, 0.42f, -0.3f, 0.3f))
        val sh = v(0.42, 0.56)
        fun at(deg: Float): Pose {
            val u = v(-cos(rad(deg)), sin(rad(deg)))
            // The head stays down on the bench as the body lifts, hands holding on beside it.
            val p = torso(sh + u * TO_SH, sh, faceUp = true).let { it.copy(nod = deg * 1.1f, elbowPole = it.pole(0.1f, 1.3f, 0.6f)) }.arms { s -> v(0.70, 0.505, sideZ(s) * 0.24f) }
            return when (kind) {
                Flag.TUCK_NEG -> p.legs { s -> hip(s) - frame.u * 0.08f + frame.f * 0.42f }.copy(kneePole = v(0, 1, 0))
                Flag.ADV_TUCK -> p.legs { s -> hip(s) - frame.u * 0.35f + frame.f * 0.2f }.copy(kneePole = v(-0.5, -0.5, 0.1))
                Flag.STRADDLE -> p.legs { s -> legAlong(s, -frame.u + frame.r * (0.5f * s)) }
                else -> p.legs { s -> legAlong(s, -frame.u) }
            }
        }
        return Motion(rep(at(80f), at(18f), "Lower as one piece, 3 s", "Raise back up, 1.5 s", 3f, 1.5f), props,
            listOf("Lie on a bench and hold on to it beside your head.", "Lift your body up so only your upper back touches, " + when (kind) { Flag.TUCK_NEG -> "knees tucked."; Flag.ADV_TUCK -> "knees bent, hips straight."; Flag.STRADDLE -> "legs wide."; else -> "body straight." },
                "Lower slowly as one piece, without bending at the hips.", "Stop before you touch down, then raise back up."), view = -25f)
    }

    enum class Sit { FOOT, ONE_LEG, TUCK, ONE_BENT, L, STRADDLE, V }

    /** Half the gap between the handles: room for the hips to pass. */
    private const val SIT_W = 0.35f

    fun lSit(kind: Sit, angle: Float = 0f, rings: Boolean = false): Motion {
        val hy = if (rings) 0.65f else 0.2f
        val sy = hy + 0.54f
        val props = mutableListOf<Prop>(Prop.Floor, if (rings) Prop.Rings(hy, 0.0f, SIT_W) else Prop.Handles(0f, SIT_W, hy - 0.08f))
        // The higher the legs, the farther the body leans back: hips fold only so far.
        // Past upright, the hips come up over the hands as the body tips back, and the fold gets tighter.
        val fold = 64f - (angle - 100f).coerceIn(0f, 70f) * 0.24f
        val lean = if (kind == Sit.V) minOf(6f, 90f - fold - angle) else 6f
        val p = Pose(pelvis = v(0, sy) - v(sin(rad(lean)), cos(rad(lean))) * TO_SH, pitch = lean).copy(elbowPole = v(-1, 0, 0.1)).let { it.handsAt(0.0f, hy, SIT_W) }
        val legs = when (kind) {
            Sit.FOOT -> p.legs { s -> v(0.85, Dims.ANKLE_H, sideZ(s) * 0.1f) }
            Sit.TUCK -> p.legs { s -> hip(s) + v(0.2, 0.0) + v(0.05, -0.15) }.copy(kneePole = v(1, 0.6, 0.1))
            Sit.ONE_LEG -> p.legs { s -> if (s > 0) legAlong(s, v(1, 0.02)) else v(0.4, Dims.ANKLE_H, sideZ(s) * 0.1f) }
            Sit.ONE_BENT -> p.legs { s -> if (s > 0) legAlong(s, v(1, 0.02)) else hip(s) + v(0.25, -0.15) }.copy(kneePoleL = v(1, 0.6, 0.1))
            Sit.STRADDLE -> p.legs { s -> legAlong(s, v(1, 0.02, sideZ(s) * 0.8f)) }
            Sit.L -> p.legsDir(v(1, 0.02))
            Sit.V -> minOf(angle, 90f - lean - fold).let { p.legsDir(v(cos(rad(it)), sin(rad(it)))) }
        }
        return Motion(hold(legs, "Push down hard. Hold.", 0.005f), props,
            listOf(if (rings) "Support yourself on the rings, arms straight." else "Hands on the floor beside your hips, or on two blocks or parallettes.",
                "Push down hard so your shoulders drop away from your ears and your bum lifts.",
                when (kind) {
                    Sit.FOOT -> "Keep your heels lightly on the floor."
                    Sit.TUCK -> "Pull your knees up to your chest."
                    Sit.ONE_LEG, Sit.ONE_BENT -> "Hold one leg straight out, the other bent or down."
                    Sit.STRADDLE -> "Legs straight and wide."
                    Sit.L -> "Legs straight and together, level with the floor."
                    Sit.V -> "Lift your straight legs as high as you can toward your face."
                }, "Hold, breathing slowly."), view = -30f)
    }

    fun backBridge(kind: Int = 0, oneLeg: Boolean = false, oneArm: Boolean = false): Motion {
        // 0 full wheel, 1 table, 2 head bridge, 3 reverse plank-ish
        val p = torso(v(-0.05, if (kind == 0) 0.72f else 0.5f), v(0.38, if (kind == 0) 0.42f else 0.46f), faceUp = true).copy(arch = if (kind == 0) 1.1f else 0.3f, elbowPole = v(0, 1, 0.3), nod = -30f)
            .handsAt(0.62f, FW, 0.24f).feetAt(-0.5f, Dims.ANKLE_H, 0.15f)
            .let { if (oneLeg) it.legs { s -> if (s < 0) legAlong(s, v(-0.5, 1)) else foot(s) } else it }
            .let { if (oneArm) it.copy(handL = it.local(v(0.30, 0.12, -0.12)), elbowPoleL = v(0, 0, 1)) else it }
        return Motion(hold(p, "Push your chest out. Hold."), listOf(Prop.Floor),
            listOf("Lie on your back, feet flat, hands by your ears with fingers pointing to your shoulders.", "Push up through your hands and feet, straightening your arms.", "Push your chest toward the wall behind you and hold. Come down slowly.") + (if (oneLeg) listOf("Lift one leg toward the ceiling, then switch.") else emptyList()) + (if (oneArm) listOf("Shift your weight and lift one hand, then switch.") else emptyList()),
            view = -30f, alternate = oneLeg || oneArm)
    }

    fun pallof(): Motion {
        val start = Pose().feetAt(0f, Dims.ANKLE_H, 0.17f).copy(kneePole = v(1, 0, 0.2), elbowPole = v(-0.6, -0.6, 0.8)).up(-0.04f).arms { s -> local(v(0.27, 0.32, 0.078f * s)) }
        val out = start.arms { s -> local(v(0.5, 0.34, 0.078f * s)) }
        return Motion(rep(start, out, "Press out, 1 s", "Hold, then back in", 1f, 1.5f, 0.3f, 2f), listOf(Prop.Floor, Prop.Strap(v(0.1, 1.15, 1.3))),
            listOf("Stand side-on to a band anchored at chest height, holding it at your chest.", "Press your hands straight out in front and don't let the band twist you.", "Hold two seconds, bring it back in. Do both sides."), view = -50f, alternate = true)
    }
}
