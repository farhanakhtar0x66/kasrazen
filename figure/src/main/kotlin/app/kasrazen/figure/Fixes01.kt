package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import kotlin.math.sqrt

internal object Fixes01 {
    fun of(e: Exercise): Motion? = when (e.id) {
        // Head held back so the chest leads.
        "wall_pushup" -> Fixes.was(e).tweak { copy(nod = -18f) }
        "archer_pushup", "knuckle_archer_pushup", "ring_archer_pushup", "rto_archer_pushup" -> archer(e, 0.52f, 0.18f, 0.15f)
        "partial_archer_pushup" -> archer(e, 0.44f, 0.13f, 0.17f)
        "sliding_pushup" -> sliding(e)
        "incline_oa_pushup", "straddle_oa_pushup", "one_arm_pushup", "decline_one_arm_pushup", "ring_straddle_oa_pushup", "ring_oa_pushup" -> oneArm(e)
        "knuckle_oa_pushup_negative" -> oneArmNegative(e)
        "crucifix_pushup" -> spread(e, w = 0.62f, back = 0.06f, high = 0.32f, low = 0.14f)
        "wall_maltese_pushup", "ring_wall_maltese_pushup" -> spread(e, w = 0.54f, back = 0.24f, high = 0.33f, low = 0.21f, wall = true, rings = e.id.startsWith("ring"))
        "rto_maltese_pushup" -> spread(e, w = 0.54f, back = 0.24f, high = 0.33f, low = 0.21f, rings = true)
        "extended_pushup" -> extended()
        "explosive_pushup", "clap_pushup", "aztec_pushup" -> air(e)
        "depth_pushup" -> depth(e)
        "adv_tuck_planche" -> Fixes.was(e).tweak {
            val q = raised(0.03f).copy(arch = -0.4f)
            with(B) { q.legs { s -> hip(s) + v(-0.22, -0.30) }.copy(kneePole = q.pole(0.6f, -0.8f, 0f), kneePoleL = null) }
        }
        "straddle_planche" -> Fixes.was(e).tweak { raised(0.03f) }
        "pendant_pose" -> pendant(e)
        "eight_angle_pose" -> eightAngle(e)
        else -> null
    }

    private fun Pose.raised(d: Float) = copy(pelvis = pelvis + v(0, d), footL = footL + v(0, d), footR = footR + v(0, d))

    /** A straight body on its toes with the shoulders [sy] high. */
    private fun plank(sy: Float, ankle: Float = 0.1f, spread: Float = 0.02f): Pose = with(B) { line(0f, ankle, sy).straightLegs(spread) }
        // Toes named outright, so a low plank doesn't turn the feet over.
        .let { p -> if (ankle > 0.15f) p else p.copy(toeL = v(p.footL.x + 0.144, 0.01, p.footL.z), toeR = v(p.footR.x + 0.144, 0.01, p.footR.z)) }

    private fun handHeight(id: String) = B.FW + when {
        id.startsWith("ring") || id.startsWith("rto") -> 0.05f
        id.startsWith("knuckle") -> 0.02f
        else -> 0f
    }

    private fun finish(e: Exercise, p: Pose) = p.copy(fists = e.id.startsWith("knuckle"), underhand = e.id.startsWith("rto"))

    /** Both hands stay wide and planted; the body goes down over one of them, then over the other. */
    private fun archer(e: Exercise, w: Float, shift: Float, rise: Float): Motion {
        val was = Fixes.was(e)
        val hy = handHeight(e.id)
        val out = w - Dims.SHOULDER_W
        val top0 = plank(hy + sqrt(0.545f * 0.545f - out * out), spread = 0.1f)
        val x = with(B) { top0.shoulderMid().x }
        fun hands(p: Pose) = finish(e, with(B) { p.handsAt(x, hy, w) }.copy(nod = 5f))
        val top = hands(top0).copy(elbowPole = v(-0.3, -0.6, 1), elbowPoleL = v(-0.3, -0.6, 1))
        val low = hands(plank(hy + rise, spread = 0.1f).let { it.copy(pelvis = it.pelvis + v(0, 0, shift), footL = top0.footL, footR = top0.footR, toeL = top0.toeL, toeR = top0.toeR) })
            .copy(elbowPole = v(-0.8, -0.4, 0.6), elbowPoleL = v(-0.3, 0.3, 1))
        val props = was.props.map { if (it is Prop.Rings) Prop.Rings(hy, x, w) else it }
        val help = if (e.id == "partial_archer_pushup") "Lower over one hand. The other arm helps, bending a little." else "Lower over one hand while the other arm stays straight."
        val start = when {
            e.id.startsWith("knuckle") -> "Make fists and put them wide on the floor, wrists straight."
            props.any { it is Prop.Rings } -> "Hold low rings, hands wide" + (if (e.id.startsWith("rto")) ", palms turned forward." else ".")
            else -> "Hands on the floor, far wider than your shoulders."
        }
        return Motion(listOf(Key(top, 0.3f, 2f, "Lower to one side, 2 s"), Key(low, 0.3f, 1.2f, "Press up"), Key(top, 0.3f, 2f, "Now the other side"), Key(Motion.mirror(low), 0.3f, 1.2f, "Press up")),
            props, listOf(start, "Body in one straight line from heels to head.", help, "Press back up and repeat on the other side."), was.view, was.tilt)
    }

    /** One hand stays under the shoulder while the other slides out on its towel and back. */
    private fun sliding(e: Exercise): Motion {
        val was = Fixes.was(e)
        val hy = B.FW; val w = 0.27f
        val high = sqrt(0.545f * 0.545f - 0.08f * 0.08f)
        val top0 = plank(hy + high, spread = 0.08f)
        val x = with(B) { top0.shoulderMid().x }
        fun at(f: Float): Pose {
            val p = plank(hy + lerp(high, 0.15f, f), spread = 0.08f)
            return p.copy(pelvis = p.pelvis + v(0, 0, 0.04f * f), footL = top0.footL, footR = top0.footR, toeL = top0.toeL, toeR = top0.toeR, nod = 5f,
                handR = v(x, hy, w), handL = v(x, hy, -lerp(w, 0.66f, f)), elbowPole = v(-0.6, -0.6, 0.6), elbowPoleL = v(-0.4, -0.3, 1))
        }
        val steps = listOf("Start in a push-up with a towel under one hand.", "Body in one straight line from heels to head.",
            "Slide that hand out to the side as you lower on the other arm.", "Pull it back in as you press up.")
        val down = listOf(Key(at(0f), 0.4f, 0.5f, "Slide out and lower, 2 s")) + listOf(0.25f, 0.5f, 0.75f).map { Key(at(it), 0f, 0.5f, "Slide out and lower, 2 s") }
        val up = listOf(Key(at(1f), 0.3f, 0.35f, "Pull it in and press up")) + listOf(0.75f, 0.5f, 0.25f).map { Key(at(it), 0f, 0.35f, "Pull it in and press up") }
        return Motion(down + up, was.props, steps, was.view, was.tilt, true)
    }

    /** The free hand laid on the small of the back. */
    private fun Pose.behind() = copy(handL = local(v(-0.17, 0.14, -0.04)), elbowPoleL = v(-0.4, 0.0, 1))

    /** Names the toes of feet on the floor, so a low plank doesn't turn them over. */
    private fun Pose.toesDown() = if (footR.y > 0.15f) this else copy(toeL = v(footL.x + 0.144, 0.01, footL.z), toeR = v(footR.x + 0.144, 0.01, footR.z))

    private fun oneArm(e: Exercise): Motion {
        val was = Fixes.was(e)
        // Not quite as deep, so a heavier chest doesn't swallow the working arm.
        return Motion(was.keys.mapIndexed { i, k -> k.copy(pose = (if (i == 1 && "straddle" !in e.id) k.pose.copy(pelvis = k.pose.pelvis + v(0, 0.025)) else k.pose).behind().toesDown()) },
            was.props.map { if (it is Prop.Rings) it.copy(one = true) else it }, was.steps, was.view, was.tilt, was.alternate)
    }

    private fun oneArmNegative(e: Exercise): Motion {
        val was = Fixes.was(e)
        val top = was.keys.maxBy { it.pose.pelvis.y }.pose.behind().toesDown()
        val low0 = was.keys.minBy { it.pose.pelvis.y }.pose
        val low = low0.copy(pelvis = low0.pelvis + v(0, 0.025)).behind().toesDown()
        fun Pose.both() = copy(handL = v(handR.x, handR.y, -0.30), elbowPoleL = v(-0.35, -0.9, 0.6))
        fun Pose.side() = copy(handL = v(handR.x - 0.08, shoulder(-1).y * 0.7f, -0.48), elbowPoleL = v(-0.7, 0.0, 1))
        // Round the side of the body, never through it.
        fun Pose.around() = copy(handL = local(v(-0.24, 0.20, -0.36)), elbowPoleL = v(-0.5, 0.1, 1))
        return Motion(listOf(Key(top, 0.6f, 4f, "Lower slowly on one fist, 4 s", Ease.LINEAR), Key(low, 0.2f, 0.4f, "Put the other fist down", Ease.IN), Key(low.around(), 0f, 0.4f, "Put the other fist down", Ease.LINEAR), Key(low.side(), 0f, 0.5f, "Put the other fist down", Ease.OUT),
            Key(low.both(), 0.3f, 1.3f, "Press up with both"), Key(top.both(), 0.4f, 0.5f, "Free hand behind your back", Ease.IN), Key(top.side(), 0f, 0.4f, "Free hand behind your back", Ease.LINEAR), Key(top.around(), 0f, 0.4f, "Free hand behind your back", Ease.OUT)),
            was.props, listOf("Make a fist under your chest, feet wide, the other hand on your back.", "Lower slowly on that arm, taking about four seconds.", "Put the other fist down and press up with both.", "Change sides."), was.view, was.tilt, true)
    }

    /** Hands [w] out from the middle and [back] behind the shoulders, which go from [high] to [low] above them. */
    private fun spread(e: Exercise, w: Float, back: Float, high: Float, low: Float, wall: Boolean = false, rings: Boolean = false): Motion {
        val was = Fixes.was(e)
        val hy = B.FW + if (rings) 0.05f else 0f
        val ankle = if (wall) 0.32f else 0.1f
        val top0 = plank(hy + high, ankle)
        val x = with(B) { top0.shoulderMid().x } - back
        fun at(p: Pose) = finish(e, with(B) { p.handsAt(x, hy, w) }.copy(nod = 0f, elbowPole = v(-0.5, 0.2, 1)))
        val props = was.props.map { if (it is Prop.Rings) Prop.Rings(hy, x, w) else it }
        val keys = B.rep(at(top0), at(plank(hy + low, ankle)), "Lower slowly, 3 s", "Press up, 2 s", 3f, 2f)
        return Motion(keys, props, was.steps, was.view, was.tilt)
    }

    /** Hands far out ahead of the head, a short press. */
    private fun extended(): Motion {
        val x = with(B) { plank(0.28f).shoulderMid().x } + 0.50f
        fun at(sy: Float) = with(B) { plank(sy, spread = 0.03f).handsAt(x, FW, 0.24f) }.copy(elbowPole = v(-0.6, 0.1, 1), nod = -5f)
        return Motion(B.rep(at(0.30f), at(0.18f), "Lower, 2 s", "Press up, 1.5 s", 2f, 1.5f), listOf(Prop.Floor),
            listOf("Put your hands on the floor far out in front of your head.", "Brace so your body is straight as a board.", "Lower until your chest is just off the floor.", "Press up. The range is short."), view = -28f)
    }

    private fun air(e: Exercise): Motion {
        val was = Fixes.was(e)
        // Toes named in every pose, so the feet don't flick over as they leave and land.
        fun Pose.toes() = copy(toeL = footL + v(0.144, -0.09), toeR = footR + v(0.144, -0.09))
        val top = was.keys[0].pose.toes(); val low = was.keys[1].pose.toes()
        val sy = with(B) { top.shoulderMid().y }
        val x = top.handR.x
        fun planted(y: Float) = with(B) { plank(y).handsAt(x, top.handR.y, top.handR.z) }.copy(elbowPole = top.elbowPole, nod = 5f)
        val soft = planted(sy - 0.14f)
        val clap = e.id == "clap_pushup"
        val aztec = e.id == "aztec_pushup"
        val peak = when {
            aztec -> was.keys[2].pose.let { p -> p.copy(toeL = p.footL + v(0.10, -0.137), toeR = p.footR + v(0.10, -0.137)) }
            clap -> plank(sy + 0.15f).copy(elbowPole = v(-0.2, -0.3, 1), nod = 5f).let { p -> with(B) { p.arms { s -> v(x + 0.02, 0.36, sideZ(s) * 0.075f) } } }
            else -> plank(sy + 0.10f).copy(elbowPole = top.elbowPole, nod = 5f).let { p -> with(B) { p.handsAt(x + 0.01f, top.handR.y + 0.15f, top.handR.z) } }
        }
        val up = if (aztec) 0.4f else if (clap) 0.3f else 0.22f
        val say = if (clap) "Push hard and clap" else if (aztec) "Push hard and touch your toes" else "Push so your hands leave the floor"
        return Motion(listOf(Key(top, 0.4f, 1.3f, "Lower, 1.5 s"), Key(low, 0.1f, 0.3f, say, Ease.IN), Key(top, 0f, up, say, Ease.OUT), Key(peak, if (aztec) 0.04f else 0f, up, say, Ease.IN),
            Key(top, 0f, 0.28f, "Land with soft elbows", Ease.OUT), Key(soft, 0.15f, 0.55f, "Land with soft elbows")), was.props, was.steps, was.view, was.tilt)
    }

    private fun depth(e: Exercise): Motion {
        val was = Fixes.was(e)
        val x = was.keys[0].pose.handR.x
        val top = was.keys[0].pose; val low = was.keys[2].pose
        val floor = Upper.pushUp(Upper.PushUp()).keys[0].pose
        val high = B.FW + 0.10f
        fun Pose.hands(y: Float, w: Float) = with(B) { handsAt(x, y, w) }
        val land = top.copy(pelvis = top.pelvis + v(0, -0.09))
        return Motion(listOf(
            Key(top, 0.6f, 0.2f, "Hop your hands off the blocks", Ease.IN),
            Key(top.hands(high + 0.06f, 0.33f), 0f, 0.22f, "Drop to the floor between them", Ease.IN),
            Key(floor.hands(B.FW, 0.21f), 0f, 0.4f, "Catch yourself softly", Ease.OUT),
            Key(low, 0.15f, 0.3f, "Explode back up", Ease.IN),
            Key(floor.hands(B.FW, 0.21f), 0f, 0.2f, "Explode back up", Ease.OUT),
            Key(top.copy(pelvis = top.pelvis + v(0, 0.05)).hands(high + 0.07f, 0.36f), 0f, 0.2f, "Land on the blocks", Ease.IN),
            Key(top, 0f, 0.25f, "Land on the blocks", Ease.OUT),
            Key(land, 0.1f, 0.45f, "Land on the blocks")), was.props, was.steps, was.view, was.tilt)
    }

    private fun pendant(e: Exercise): Motion {
        val was = Fixes.was(e)
        val p = with(B) { Pose(pelvis = v(-0.30, 0.485), pitch = 72f, nod = -20f, elbowPole = v(-0.6, -0.5, 0.6), kneePole = v(0, 1, 0)).handsAt(0.11f, FW, 0.27f) }
            .let { q -> with(B) { q.legs { s -> hip(s) + q.frame.f * (0.19f + 0.075f * s) - q.frame.u * 0.05f - q.frame.r * (0.01f * s) } } }
            // Toes pointed back, clear of the floor.
            .let { q -> q.copy(toeL = q.footL + v(-0.16, -0.05), toeR = q.footR + v(-0.16, -0.05)) }
        return Motion(B.hold(p, "Tuck tight and lift. Hold.", 0.005f), was.props, was.steps, was.view, was.tilt)
    }

    /** Both legs out past one arm, ankles crossed: one leg over the arm, the other under it. */
    private fun eightAngle(e: Exercise): Motion {
        val was = Fixes.was(e)
        // Turned on the spine so the right hip is on top and neither leg has to pass through the other.
        val flat = Frame.of(84f, 0f, 0f); val a = rad(40f); val c = kotlin.math.cos(a); val t = kotlin.math.sin(a)
        val turned = Frame(flat.f * c + flat.r * t, flat.u, flat.r * c - flat.f * t)
        val p = with(B) {
            Pose(orient = turned, pelvis = v(-0.24, 0.40), nod = -25f, elbowPole = v(-1, 0.1, 0.3), kneePole = v(-1, 0, 0), kneePoleL = v(1, 0, 0))
                .handsAt(0.10f, FW, 0.22f).legs { s -> if (s > 0) v(0.05, 0.47, 0.82) else v(0.05, 0.30, 0.78) }
        }
        return Motion(B.hold(p, "Legs out to the side. Hold.", 0.005f), was.props, was.steps, was.view, was.tilt, true)
    }
}
