package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.armsDir
import app.kasrazen.figure.B.armsLocal
import app.kasrazen.figure.B.feetAt
import app.kasrazen.figure.B.guard
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.hold
import app.kasrazen.figure.B.key
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.shoulderMid
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.tucked
import app.kasrazen.figure.B.up
import kotlin.math.cos
import kotlin.math.sin

internal object Fixes10 {
    fun of(e: Exercise): Motion? = when (e.id) {
        "straight_punch" -> punches(e, Punch.CROSS)
        "hook_punch" -> punches(e, Punch.HOOK)
        "shadow_boxing" -> punches(e, Punch.SHADOW)
        "boxing_bag" -> punches(e, Punch.BAG)
        "front_kick_45" -> frontKick(e, 45)
        "front_kick" -> frontKick(e, 70)
        "front_kick_90" -> frontKick(e, 90)
        "side_kick_45" -> sideKick(e, false)
        "side_kick_90" -> sideKick(e, true)
        "roundhouse_kick" -> roundhouse(e)
        "wheel_kick" -> wheel(e)
        "tornado_kick" -> tornado(e)
        "forward_roll" -> roll(e)
        "cartwheel" -> cartwheel(e, false)
        "v_cartwheel" -> cartwheel(e, true)
        "aerial_cartwheel" -> aerial(e)
        "jumping_jacks" -> jacks(e)
        "jump_rope" -> rope(e, false)
        "one_leg_jump_rope" -> rope(e, true)
        "swallow_pose" -> Fixes.was(e).tweak { copy(pitch = 84f, nod = -14f).arms { s -> armAlong(s, v(0, 0, sideZ(s) * 1f)) } }
        "skater_hops" -> skater(e)
        "slackline" -> slackline(e)
        "face_in_water", "swim_basics" -> faceIn(e)
        "push_glide_drill" -> pushGlide(e)
        "streamline_kick" -> streamlineKick(e)
        "side_kick" -> if (e.chainId == "kicks") null else Fixes.was(e).tweak {
            copy(handR = armAlong(1, -frame.u + frame.r * 0.13f + frame.f * 0.14f)).pointed()
        }
        "sidestroke", "combat_sidestroke" -> Fixes.was(e).tweak { pointed() }
        "catch_up" -> crawl(e, Crawl.CATCH_UP)
        "single_arm_free" -> crawl(e, Crawl.SINGLE)
        "fingertip_drag" -> crawl(e, Crawl.DRAG)
        "fist_drill" -> crawl(e, Crawl.FIST)
        "bilateral_breathing" -> crawl(e, Crawl.BILATERAL)
        "butterfly" -> Motion(flyKeys("Pull under your body", "Sweep out and over"), WATER_PROPS, Fixes.was(e).steps, -20f, 14f)
        "backstroke" -> Motion(backKeys("Windmill arms, steady kick"), WATER_PROPS, Fixes.was(e).steps, -20f, 14f)
        "breaststroke" -> Motion(breastKeys(null), WATER_PROPS, Fixes.was(e).steps, -20f, 14f)
        "individual_medley" -> medley(e)
        "sculling" -> sculling(e)
        "underwater_dolphin" -> dolphin(e)
        "open_turn" -> openTurn(e)
        "flip_turn" -> flipTurn(e)
        "dive_start" -> dive(e)
        "floating" -> floating(e)
        "treading_water" -> treading(e)
        else -> null
    }

    private const val PI = kotlin.math.PI.toFloat()
    private const val ANKLE = Dims.ANKLE_H

    // ---------------------------------------------------------------- boxing

    private enum class Punch { CROSS, HOOK, SHADOW, BAG }

    private fun punches(e: Exercise, kind: Punch): Motion {
        val old = Fixes.was(e)
        val base = Sport.fighting()
        val jab = base.copy(handL = base.armAlong(-1, v(1, 0.05, 0.12)), elbowPoleL = v(0, -1, -0.3))
        // The back heel lifts and turns out, so the hip can come through.
        val turned = base.copy(yaw = 18f, pelvis = base.pelvis + v(0.05, -0.01)).copy(footR = v(-0.23, 0.13, 0.17), toeR = v(-0.09, 0.015, 0.13)).guard()
        val cross = turned.copy(handR = turned.armAlong(1, v(1, 0.05, -0.17)))
        // The hook: elbow out at shoulder height, forearm across, the lead foot turning in with the hip.
        val load = base.copy(yaw = -12f).guard().let { it.copy(handL = it.local(v(0.24, Dims.TORSO - 0.05, -0.40)), elbowPoleL = v(0, 0.0, 1)) }
        val turnIn = base.copy(yaw = -52f, footL = v(0.25, 0.11, -0.12), toeL = v(0.34, 0.015, 0.02)).guard()
        val hook = turnIn.copy(handL = turnIn.local(v(0.36, Dims.TORSO - 0.02, -0.02)), elbowPoleL = v(0, 0.0, 1))
        val jabs = listOf(key(base, "Jab", 0.3f, 0.14f, Ease.OUT), key(jab, "Back to guard", 0.05f, 0.22f))
        val crosses = listOf(key(base, "Turn your back hip and punch", 0.05f, 0.18f, Ease.OUT), key(cross, "Back to guard", 0.06f, 0.3f))
        val hooks = listOf(key(base, "Load the lead side", 0.08f, 0.2f), key(load, "Swing across", 0f, 0.15f, Ease.OUT), key(hook, "Back to guard", 0.08f, 0.35f))
        // A short step in and out again: one foot moves at a time, lifted clear of the floor.
        val l1 = base.copy(pelvis = base.pelvis + v(0.07, 0.0), footL = v(0.34, 0.12, -0.12))
        val l2 = base.copy(pelvis = base.pelvis + v(0.08, 0.0), footL = v(0.42, ANKLE, -0.12))
        val r1 = l2.copy(pelvis = base.pelvis + v(0.14, 0.0), footR = v(-0.16, 0.12, 0.16))
        val on = l2.copy(pelvis = base.pelvis + v(0.17, 0.0), footR = v(-0.08, ANKLE, 0.16)).guard()
        val b1 = on.copy(pelvis = base.pelvis + v(0.10, 0.0), footR = v(-0.17, 0.12, 0.16))
        val b2 = on.copy(pelvis = base.pelvis + v(0.08, 0.0), footR = v(-0.25, ANKLE, 0.16))
        val b3 = b2.copy(pelvis = base.pelvis + v(0.03, 0.0), footL = v(0.34, 0.12, -0.12))
        val stepIn = listOf(key(base, "Step in", 0.05f, 0.14f, Ease.LINEAR), key(l1.guard(), "Step in", 0f, 0.14f, Ease.LINEAR), key(l2.guard(), "Step in", 0f, 0.14f, Ease.LINEAR), key(r1.guard(), "Step in", 0f, 0.14f, Ease.LINEAR))
        val stepOut = listOf(key(on, "Step back out", 0.12f, 0.14f, Ease.LINEAR), key(b1.guard(), "Step back out", 0f, 0.14f, Ease.LINEAR), key(b2.guard(), "Step back out", 0f, 0.14f, Ease.LINEAR), key(b3.guard(), "Move", 0f, 0.14f, Ease.LINEAR))
        val keys = when (kind) {
            Punch.CROSS -> listOf(key(base, "Turn your back hip and punch", 0.6f, 0.2f, Ease.OUT), key(cross, "Back to guard", 0.12f, 0.35f))
            Punch.HOOK -> listOf(key(base, "Load the lead side", 0.5f, 0.25f), key(load, "Swing across", 0f, 0.17f, Ease.OUT), key(hook, "Back to guard", 0.15f, 0.4f))
            else -> jabs + crosses + hooks + stepIn + stepOut
        }
        val props = if (kind == Punch.BAG) listOf(Prop.Floor, Prop.Bag(0.82f)) else old.props
        return Motion(keys, props, old.steps, old.view, old.tilt)
    }

    // ---------------------------------------------------------------- kicks

    /** The lead (left) foot stays where the stance had it; the weight moves over it and it pivots. */
    private val SUPPORT = v(0.25, ANKLE, -0.12)
    private fun over(yaw: Float, roll: Float = 0f, pitch: Float = 0f, toe: V): Pose =
        Pose(pelvis = v(0.21, 0.925, -0.08), yaw = yaw, roll = roll, pitch = pitch, footL = SUPPORT, toeL = SUPPORT + v(toe.x, -0.05, toe.z),
            kneePoleL = v(1, 0, 0.15))

    private fun kickMotion(e: Exercise, chamber: Pose, ext: Pose, recoil: String = "Pull it back"): Motion {
        val old = Fixes.was(e)
        val base = Sport.fighting()
        val keys = listOf(key(base, "Lift the knee", 0.5f, 0.35f), key(chamber, "Kick out", 0.08f, 0.22f, Ease.OUT), key(ext, recoil, 0.25f, 0.3f), key(chamber, "Set it down", 0.08f, 0.45f))
        return Motion(keys, old.props, old.steps, old.view, old.tilt, alternate = true)
    }

    private fun frontKick(e: Exercise, height: Int): Motion {
        val knee = when (height) { 45 -> v(0.12, -0.43); 70 -> v(0.24, -0.38); else -> v(0.32, -0.30) }
        val leg = when (height) { 45 -> v(1, -0.9); 70 -> v(1, -0.42); else -> v(1, 0.02) }
        val lean = when (height) { 45 -> -3f; 70 -> -7f; else -> -13f }
        fun at(pitch: Float) = over(10f, pitch = pitch, toe = v(0.14, 0, -0.09)).copy(kneePole = v(1, 0.5, 0.1))
            .guard().copy(elbowPole = v(-0.3, -0.7, 0.8))
        val chamber = at(0f).legs { s -> if (s > 0) hip(s) + knee else foot(s) }
        val ext = at(lean).legs { s -> if (s > 0) legAlong(s, v(leg.x, leg.y, 0.03)) else foot(s) }
        return kickMotion(e, chamber, ext)
    }

    private fun sideKick(e: Exercise, high: Boolean): Motion {
        fun at(roll: Float) = over(75f, roll, toe = v(-0.09, 0, -0.14)).copy(kneePole = v(1, 0.6, 0.1)).guard()
        val chamber = at(-6f).legs { s -> if (s > 0) hip(s) + frame.f * 0.18f + frame.r * 0.22f - frame.u * (if (high) 0.18f else 0.34f) else foot(s) }
        val ext = at(if (high) -36f else -14f).legs { s -> if (s > 0) legAlong(s, v(1, if (high) 0.03 else -0.8, 0.02)) else foot(s) }
        return kickMotion(e, chamber, ext)
    }

    private fun roundhouse(e: Exercise): Motion {
        val chamber = over(48f, -12f, toe = v(-0.02, 0, -0.165)).copy(kneePole = v(1, 0.3, 0.3)).guard().copy(elbowPole = v(-0.3, -0.5, 1))
            .legs { s -> if (s > 0) hip(s) + frame.f * -0.02f + frame.r * 0.46f - frame.u * 0.18f else foot(s) }
        val ext = over(78f, -30f, toe = v(-0.12, 0, -0.12)).copy(kneePole = v(1, 0.3, 0.3)).guard().copy(elbowPole = v(-0.3, -0.5, 1))
            .legs { s -> if (s > 0) legAlong(s, v(1, 0.12, -0.05)) else foot(s) }
        return kickMotion(e, chamber, ext)
    }

    /** The same spin and jump as before, but the standing foot stays put under the weight. */
    private fun wheel(e: Exercise): Motion {
        val old = Fixes.was(e)
        fun Pose.stood() = copy(footL = SUPPORT, pelvis = v(0.21, pelvis.y, -0.08), kneePoleL = v(1, 0, 0.15))
        val k = old.keys
        val turn = k[1].pose.let { p -> val q = p.stood(); q.copy(footR = q.hip(1) + q.frame.f * 0.24f + q.frame.r * 0.20f - q.frame.u * 0.30f) }
        val hit = k[2].pose.let { p -> val q = p.stood(); q.copy(footR = q.legAlong(1, v(0.95, 0.26, -0.15))) }
        val through = k[3].pose.let { p -> val q = p.stood(); q.copy(footR = q.hip(1) + v(0.30, -0.14, 0.30)).arms { s -> hand(s) + frame.f * 0.11f + frame.r * (0.07f * s) } }
        return Motion(listOf(k[0], k[1].copy(pose = turn), k[2].copy(pose = hit), k[3].copy(pose = through), k[4]), old.props, old.steps, old.view, old.tilt)
    }

    /** A real step round before the jump, so neither foot skates across the floor. */
    private fun tornado(e: Exercise): Motion {
        val old = Fixes.was(e)
        val k = old.keys
        val base = k[0].pose
        val step = base.copy(yaw = -90f, pelvis = v(0.12, 0.90), footL = base.footL, footR = v(0.05, 0.24, 0.06), kneePole = v(1, 0.3, 0.15)).guard()
        val plant = k[1].pose.let { p -> p.copy(pelvis = v(0.12, 0.86), footR = v(0.20, ANKLE, -0.31), footL = v(-0.08, 0.24, 0.12), kneePole = v(1, 0.3, 0.15)) }
        return Motion(listOf(k[0].copy(move = 0.28f), key(step, "Step round, back to the target", 0f, 0.28f), k[1].copy(pose = plant), k[2], k[3], k[4]), old.props, old.steps, old.view, old.tilt)
    }

    // ---------------------------------------------------------------- acrobatics

    private fun roll(e: Exercise): Motion {
        val old = Fixes.was(e)
        val k = old.keys
        /** Rolls on the shoulders and the back of the tucked head, never through the floor. */
        fun Pose.onFloor(): Pose {
            val s = Rig.solve(this)
            val up = maxOf(0.150f - s.head.y, 0.155f - minOf(s.shoulder[0].y, s.shoulder[1].y), 0.150f - s.pelvis.y, 0f)
            fun V.raised() = if (y > 0.13f) this + v(0, up) else this
            return copy(pelvis = pelvis + v(0, up), footL = footL.raised(), footR = footR.raised(), handL = handL.raised(), handR = handR.raised(), toeL = toeL?.raised(), toeR = toeR?.raised())
        }
        // As the shoulders come over, the hands leave the floor and go for the shins, over the chest.
        fun Pose.shins(f: Float, u: Float) = arms { s -> local(v(f, u, 0.20f * s)) }.copy(elbowPole = v(0.4, -1, 0.6))
        val tuck = k[1].pose.copy(nod = 75f)
        val back = k[2].pose.copy(nod = 72f).shins(0.44f, 0.36f)
        val over = Motion.blend(tuck, back, 0.45f).shins(0.44f, 0.44f)
        val up = k[3].pose.copy(nod = 40f)
        val stand = Pose(pelvis = v(1.05, Dims.STAND - 0.015f), kneePole = v(1, 0, 0.1)).feetAt(1.05f, ANKLE, 0.12f).armsDir(v(1, -0.25))
        fun between(a: Pose, b: Pose, say: String, seconds: Float) = (0 until 6).map { i -> key((if (i == 0) a else Motion.blend(a, b, i / 6f)).onFloor().let { if (a === tuck) it.copy(flat = maxOf(0f, 1f - i / 2f)) else it.copy(flat = 0f) }, say, 0f, seconds / 6, Ease.LINEAR) }
        val turn = k[1].move + k[2].move
        return Motion(listOf(k[0]) + between(tuck, over, k[1].say, turn * 0.35f) + between(over, back, k[1].say, turn * 0.30f) + between(back, up, k[2].say, turn * 0.35f) +
            listOf(k[3].copy(pose = up), k[4].copy(hold = 0f, move = 0.55f), key(stand, "Stand tall", 0.6f, 0.02f)), old.props, old.steps, old.view, old.tilt)
    }

    /** Hand, hand, foot, foot along one line, travelling to the figure's right (towards -x). */
    private fun wheelPoses(v_: Boolean): List<Pose> {
        fun Pose.reach() = arms { s -> armAlong(s, frame.u + frame.r * (0.35f * s)) }
        fun upright(x: Float, roll: Float) = Pose(pelvis = v(x, Dims.STAND - 0.01f), yaw = -90f, roll = roll).legs { s -> v(x - 0.18f * s, ANKLE, 0) }.reach()
        // The V-cartwheel keeps the legs low and in front of the hips; the full one takes them straight over the top.
        val drop = if (v_) 0.06f else 0f
        fun Pose.wide(s: Int, spread: Float) = legAlong(s, -frame.u + frame.r * (spread * s) + v(0, 0, if (v_) 0.75f else 0f))
        val tall = upright(0f, 0f)
        val lunge = Pose(pelvis = v(-0.18, 0.84), yaw = -90f, roll = 38f, kneePole = v(1, 0, 0.1))
            .legs { s -> if (s > 0) v(-0.45, ANKLE, 0) else v(0.16, ANKLE, 0) }.reach()
        val h1 = Pose(pelvis = v(-0.30, 0.70), yaw = -90f, roll = 90f, kneePole = v(1, 0, 0.1))
            .legs { s -> if (s > 0) v(-0.45, ANKLE, 0) else legAlong(s, v(1, 0.15, 0)) }
            .let { it.copy(handR = v(-0.60, B.FW, 0), handL = it.armAlong(-1, v(-1, 0.32, 0))) }
        val h2 = Pose(pelvis = v(-0.70, 0.99 - drop), yaw = -90f, roll = 135f)
            .let { p -> p.legs { s -> p.wide(s, 0.55f) }.copy(handR = v(-0.60, B.FW, 0), handL = p.armAlong(-1, p.frame.u - p.frame.r * 0.32f), nod = -10f) }
        val top = Pose(pelvis = v(-0.90, 1.09 - drop), yaw = -90f, roll = 180f)
            .let { p -> p.legs { s -> p.wide(s, 0.42f) }.arms { s -> v(-0.93f + 0.33f * s, B.FW, 0) }.copy(nod = -10f) }
        val f1 = Pose(pelvis = v(-1.12, 0.99 - drop), yaw = -90f, roll = 238f, kneePole = v(1, 0, 0.1))
            .let { p -> p.legs { s -> if (s < 0) v(-1.68, 0.34, 0) else p.wide(s, 0.40f) }.copy(handL = v(-1.26, B.FW, 0), handR = p.armAlong(1, p.frame.u + p.frame.r * 0.35f)) }
        val f2 = Pose(pelvis = v(-1.45, 0.82), yaw = -90f, roll = 292f, kneePole = v(1, 0, 0.1))
            .let { p -> p.legs { s -> if (s < 0) v(-1.62, ANKLE, 0) else legAlong(s, v(-1, 0.1, 0)) }.reach() }
        val end = upright(-1.8f, 360f)
        // The hands go down pointing across the line and stay so.
        return listOf(tall, lunge, h1, h2, top, f1, f2, end).map { it.copy(fingers = -top.frame.f) }
    }

    private fun cartwheel(e: Exercise, v_: Boolean): Motion {
        val old = Fixes.was(e)
        val p = wheelPoses(v_)
        val t = if (v_) 1.25f else 1f
        return Motion(listOf(key(p[0], "Arms up, step into a lunge", 0.4f, 0.45f), key(p[1], "Reach down", 0f, 0.35f * t, Ease.LINEAR),
            key(p[2], "First hand", 0f, 0.3f * t, Ease.LINEAR), key(p[3], "Second hand, kick over", 0f, 0.25f * t, Ease.LINEAR),
            key(p[4], "Legs wide over the top", 0f, 0.3f * t, Ease.LINEAR), key(p[5], "First foot down", 0f, 0.3f * t, Ease.LINEAR),
            key(p[6], "Then the other", 0f, 0.45f, Ease.LINEAR), key(p[7], "Finish tall", 0.7f, 0.02f)), old.props, old.steps, old.view, old.tilt)
    }

    private fun aerial(e: Exercise): Motion {
        val old = Fixes.was(e)
        val p = wheelPoses(false)
        fun Pose.tuckArms() = arms { s -> local(v(0.24, 0.34, 0.22f * s)) }.copy(elbowPole = v(-0.3, -0.6, 1))
        val dive = Pose(pelvis = v(-0.45, 0.82), yaw = -90f, roll = 80f, kneePole = v(1, 0, 0.1))
            .legs { s -> if (s > 0) v(-0.50, ANKLE, 0) else legAlong(s, v(1, 0.45, 0)) }.tuckArms()
        val air = p[4].let { q -> q.copy(pelvis = v(-0.98, 1.36)).let { r -> r.legs { s -> legAlong(s, -frame.u + frame.r * (0.7f * s)) } }.tuckArms() }
        val down = p[5].let { q -> q.copy(pelvis = v(-1.25, 1.10)).let { r -> r.legs { s -> if (s < 0) v(-1.74, 0.46, 0) else legAlong(s, -frame.u + frame.r * 0.55f) } }.tuckArms() }
        return Motion(listOf(key(p[0], "Run up and hurdle", 0.4f, 0.4f), key(p[1], "Drive the chest down", 0f, 0.3f, Ease.LINEAR),
            key(dive, "Kick the back leg hard", 0f, 0.3f, Ease.LINEAR), key(air, "No hands, legs over", 0f, 0.3f, Ease.LINEAR),
            key(down, "First foot down", 0f, 0.25f, Ease.LINEAR), key(p[6], "Then the other", 0f, 0.45f, Ease.LINEAR), key(p[7], "Finish tall", 0.7f, 0.02f)), old.props, old.steps, old.view, old.tilt)
    }

    // ---------------------------------------------------------------- hops and balance

    private fun jacks(e: Exercise): Motion {
        val old = Fixes.was(e)
        val closed = old.keys[0].pose
        val open = old.keys[1].pose
        // Both feet leave the floor on the way out and on the way in, instead of sliding.
        val air = closed.up(0.07f).feetAt(0f, ANKLE + 0.09f, 0.24f).arms { s -> armAlong(s, v(0.08, 0.02, sideZ(s) * 1f)) }
        return Motion(listOf(key(closed, "Jump out, arms up", 0.05f, 0.21f, Ease.OUT), key(air, "Jump out, arms up", 0f, 0.21f, Ease.IN),
            key(open, "Jump in, arms down", 0.05f, 0.21f, Ease.OUT), key(air, "Jump in, arms down", 0f, 0.21f, Ease.IN)), old.props, old.steps, old.view, old.tilt)
    }

    private fun rope(e: Exercise, oneLeg: Boolean): Motion {
        val old = Fixes.was(e)
        fun Pose.hands() = arms { s -> local(v(0.14, 0.10, 0.31f * s)) }.copy(elbowPole = v(-1, -0.2, 0.15))
        // Land on the balls of the feet, heels just off the floor.
        fun Pose.balls() = legs { s -> if (oneLeg && s < 0) foot(s) else foot(s) + v(0, 0.035) }.let { p ->
            p.copy(toeR = v(p.footR.x + 0.147f, 0.018f, p.footR.z), toeL = if (oneLeg) null else v(p.footL.x + 0.147f, 0.018f, p.footL.z))
        }
        val land = old.keys[0].copy(pose = old.keys[0].pose.up(0.015f).balls().hands()); val air = old.keys[1].copy(pose = old.keys[1].pose.hands())
        if (!oneLeg) return Motion(listOf(land, air), old.props, old.steps, old.view, old.tilt)
        // Four hops on each foot; the feet change over in the air.
        val four = (0 until 4).flatMap { listOf(land, air) }
        fun other(k: Key) = k.copy(pose = Motion.mirror(k.pose))
        val say = "Four on one foot, then switch in the air"
        return Motion((four + four.map(::other)).map { it.copy(say = if (it.pose.pelvis.y > land.pose.pelvis.y + 0.02f) it.say else say) },
            old.props.map { if (it is Prop.Gear) it.copy(turns = 8) else it }, old.steps, old.view, old.tilt)
    }

    private fun skater(e: Exercise): Motion {
        val old = Fixes.was(e)
        val a = old.keys[0].pose
        val fly = Pose(pelvis = v(0, 0.95, 0.0), pitch = 24f, kneePole = v(1, 0, 0.2)).legs { s -> hip(s) + v(-0.12, -0.66, 0.10f * s) }.armsDir(v(1, -0.45, 0))
        return Motion(listOf(key(a, "Leap sideways", 0.35f, 0.3f, Ease.OUT), key(fly, "Land on one foot", 0f, 0.3f, Ease.IN),
            key(Motion.mirror(a), "Leap back", 0.35f, 0.3f, Ease.OUT), key(Motion.mirror(fly), "Stick the landing", 0f, 0.3f, Ease.IN)), old.props, old.steps, old.view, old.tilt)
    }

    private fun slackline(e: Exercise): Motion {
        val old = Fixes.was(e)
        val p = old.keys[0].pose
        val line = 0.32f
        val placed = old.keys[1].pose.copy(pelvis = v(0.13, line + 0.83f, 0.01), footL = v(0.32, line + ANKLE, -0.005), roll = 2f)
        return Motion(listOf(old.keys[0].copy(move = 1f), key(placed, "Set it on the line, shift your weight", 0.6f, 1f)), old.props, old.steps, old.view, old.tilt, alternate = true)
    }

    // ---------------------------------------------------------------- water

    private const val WATER = 1.0f
    private val WATER_PROPS = listOf<Prop>(Prop.Water(WATER))
    private const val SWIM_Y = WATER - 0.08f

    /** Toes pointed, in line with the shin. */
    private fun Pose.pointed(): Pose {
        val s = Rig.solve(this)
        fun toe(i: Int, foot: V) = foot + (s.ankle[i] - s.knee[i]).norm() * Dims.FOOT
        return copy(toeL = toe(0, footL), toeR = toe(1, footR))
    }

    /** Turns the body about its own long axis; + lifts the right side of a face-down swimmer. */
    private fun Pose.rolled(deg: Float): Pose {
        val fr = Frame.of(pitch, roll, yaw)
        val c = cos(rad(deg)); val s = sin(rad(deg))
        return copy(orient = Frame(fr.f * c + fr.r * s, fr.u, fr.r * c - fr.f * s))
    }

    private fun prone(nod: Float = -12f, y: Float = SWIM_Y, pitch: Float = 88f) =
        Pose(pelvis = v(0, y), pitch = pitch, nod = nod, elbowPole = v(-1, 0.1, 0.8), kneePole = v(1, 0, 0.1))
    private fun supine() = Pose(pelvis = v(0, WATER - 0.06f), pitch = -86f, yaw = 180f, nod = 15f, elbowPole = v(-0.6, -0.8, 0.6), kneePole = v(1, 0, 0.1))

    /** A hand on a path given as (forward, up, out) points from its shoulder, smoothly closed. */
    private fun Pose.onPath(side: Int, path: List<V>, t: Float): V {
        val n = path.size
        val x = (((t % 1f) + 1f) % 1f) * n
        val i = x.toInt() % n; val k = x - x.toInt()
        val p = lerp(path[i], path[(i + 1) % n], k)
        return shoulder(side) + frame.f * p.x + frame.u * p.y + frame.r * (p.z * side)
    }

    private val FREE = listOf(v(0.02, 0.54, 0.0), v(0.22, 0.45, 0.03), v(0.37, 0.14, -0.05), v(0.27, -0.22, 0.0),
        v(0.05, -0.51, 0.07), v(-0.13, -0.30, 0.24), v(-0.19, 0.04, 0.31), v(-0.13, 0.36, 0.19))
    private val DRAG = listOf(v(0.02, 0.54, 0.0), v(0.22, 0.45, 0.03), v(0.37, 0.14, -0.05), v(0.27, -0.22, 0.0),
        v(0.05, -0.51, 0.07), v(-0.03, -0.38, 0.30), v(-0.04, -0.02, 0.36), v(-0.03, 0.36, 0.26))

    private enum class Crawl { PLAIN, CATCH_UP, SINGLE, DRAG, FIST, BILATERAL }

    private const val STEPS = 16

    /** One freestyle pose. [tl]/[tr] are each arm's place in its stroke (0 = reaching ahead). */
    private fun freePose(tl: Float, tr: Float, roll: Float, beat: Float, path: List<V>, drag: Boolean = false): Pose {
        val p = prone(y = SWIM_Y).rolled(roll)
        fun arm(side: Int, t: Float): V {
            var h = p.onPath(side, path, t)
            // Fingertips trail along the surface through the recovery.
            val u = ((t % 1f) + 1f) % 1f
            if (drag && u > 0.55f && u < 0.95f) h = h.copy(y = WATER)
            return h
        }
        return p.copy(handL = arm(-1, tl), handR = arm(1, tr))
            .legs { s -> legAlong(s, v(-1, 0.13f * sin(beat * 2 * PI) * s, sideZ(s) * 0.09f)) }.pointed()
    }

    private fun freeKeys(say: (Int) -> String, move: Float = 0.11f): List<Key> = (0 until STEPS).map { i ->
        val t = i / STEPS.toFloat()
        key(freePose(t, t + 0.5f, 26f * sin(t * 2 * PI), t * 3f, FREE), say(i), 0f, move, Ease.LINEAR)
    }

    private fun crawl(e: Exercise, kind: Crawl): Motion {
        val old = Fixes.was(e)
        val keys: List<Key> = when (kind) {
            Crawl.CATCH_UP, Crawl.SINGLE -> {
                // One arm strokes while the other waits, stretched out in front.
                fun one(side: Int, i: Int): Key {
                    val t = i / STEPS.toFloat()
                    val roll = (if (kind == Crawl.SINGLE && t >= 0.5f) 52f else 30f) * sin(t * 2 * PI) * side
                    val p = freePose(if (side < 0) t else 0f, if (side > 0) t else 0f, roll, t * 3f, FREE)
                    val say = if (t < 0.5f) "One arm pulls" else if (kind == Crawl.SINGLE) "Breathe to this side, recover" else "Recover and touch hands"
                    return key(p, say, if (kind == Crawl.CATCH_UP && i == 0) 0.25f else 0f, 0.11f, Ease.LINEAR)
                }
                if (kind == Crawl.SINGLE) (0 until STEPS).map { one(1, it) } else (0 until STEPS).map { one(1, it) } + (0 until STEPS).map { one(-1, it) }
            }
            Crawl.BILATERAL -> (0 until 3 * STEPS).map { i ->
                val t = (i % STEPS) / STEPS.toFloat()
                val stroke = 2 * (i / STEPS) + (if (t < 0.5f) 1 else 2)
                val breath = stroke % 3 == 0
                key(freePose(t, t + 0.5f, (if (breath) 58f else 22f) * sin(t * 2 * PI), t * 3f, FREE), if (breath) "Roll and breathe" else "Breathe out, face down", 0f, 0.11f, Ease.LINEAR)
            }
            Crawl.DRAG -> (0 until STEPS).map { i ->
                val t = i / STEPS.toFloat()
                key(freePose(t, t + 0.5f, 30f * sin(t * 2 * PI), t * 3f, DRAG, drag = true), "High elbow, fingertips on the water", 0f, 0.14f, Ease.LINEAR)
            }
            else -> freeKeys({ if (it < STEPS / 2) "Pull under your body" else "Recover over the water" })
        }
        return Motion(if (kind == Crawl.FIST) keys.map { it.copy(pose = it.pose.copy(fists = true)) } else keys, WATER_PROPS, old.steps, -20f, 14f)
    }

    private val FLY = listOf(v(0.03, 0.52, 0.14), v(0.25, 0.42, 0.18), v(0.40, 0.12, 0.02), v(0.26, -0.22, 0.0),
        v(0.02, -0.49, 0.12), v(-0.12, -0.24, 0.46), v(-0.18, 0.12, 0.52), v(-0.10, 0.42, 0.34))

    private fun flyKeys(under: String, over: String): List<Key> = (0 until STEPS).map { i ->
        val t = i / STEPS.toFloat()
        // Chest up to breathe as the pull finishes; the wave runs from chest to hips to feet.
        val breath = maxOf(0f, cos((t - 0.5f) * 2 * PI))
        val p = prone(nod = -8f - 26f * breath, y = SWIM_Y + 0.05f * sin(t * 4 * PI + 1.2f) + 0.03f * breath, pitch = 90f - 17f * breath + 6f * sin(t * 4 * PI))
            .copy(arch = 0.3f * sin(t * 4 * PI - 0.8f))
        val q = p.copy(handL = p.onPath(-1, FLY, t), handR = p.onPath(1, FLY, t))
            .legs { s -> legAlong(s, v(-1, -0.26f * sin(t * 4 * PI - 1.6f), sideZ(s) * 0.02f)) }.pointed()
        key(q, if (t < 0.5f) under else over, 0f, 0.11f, Ease.LINEAR)
    }

    private val BACK = listOf(v(-0.08, 0.53, 0.14), v(-0.20, 0.30, 0.38), v(-0.12, 0.02, 0.42), v(-0.14, -0.28, 0.24),
        v(-0.02, -0.53, 0.10), v(0.34, -0.40, 0.08), v(0.55, 0.0, 0.05), v(0.38, 0.39, 0.09))

    private fun backKeys(say: String): List<Key> = (0 until STEPS).map { i ->
        val t = i / STEPS.toFloat()
        // The right arm recovers in the first half, so the right shoulder comes up then.
        val p = supine().rolled(-30f * sin(t * 2 * PI))
        val q = p.copy(handL = p.onPath(-1, BACK, t), handR = p.onPath(1, BACK, t + 0.5f))
            .legs { s -> legAlong(s, -frame.u + v(0, 0.14f * sin(t * 6 * PI) * s) + frame.r * (0.06f * s)) }.pointed()
        key(q, say, 0f, 0.13f, Ease.LINEAR)
    }

    private fun breastKeys(say: String?): List<Key> {
        fun Pose.at(f: Float, u: Float, out: Float) = arms { s -> shoulder(s) + frame.f * f + frame.u * u + frame.r * (out * s) }
        fun Pose.straight(spread: Float = 0.04f) = legs { s -> legAlong(s, v(-1, -0.03, sideZ(s) * spread)) }.pointed()
        val glide = prone(nod = -6f, pitch = 89f).at(0.03f, 0.54f, -0.13f).straight()
        val sweep = prone(nod = -16f, pitch = 80f).at(0.16f, 0.40f, 0.30f).straight()
        val breathe = prone(nod = -30f, pitch = 66f, y = SWIM_Y - 0.02f).at(0.30f, 0.12f, -0.10f)
            .legs { s -> hip(s) + v(-0.17, 0.02, sideZ(s) * 0.22f) }.copy(elbowPole = v(-0.1, -0.3, 1), kneePole = v(1, 0, 0.5))
        val shoot = prone(nod = -8f, pitch = 86f).at(0.08f, 0.53f, -0.11f)
            .legs { s -> legAlong(s, v(-1, -0.12, sideZ(s) * 0.50f)) }.copy(kneePole = v(1, 0, 0.5))
        return listOf(key(glide, say ?: "Glide", 0.7f, 0.4f), key(sweep, say ?: "Sweep the hands out", 0f, 0.35f, Ease.LINEAR),
            key(breathe, say ?: "Hands in under your chin, breathe, heels up", 0.06f, 0.4f), key(shoot, say ?: "Shoot forward and kick round", 0f, 0.35f, Ease.OUT))
    }

    private fun medley(e: Exercise): Motion {
        val free = freeKeys({ "Front crawl" })
        fun part(k: List<Key>) = k.dropLast(1) + k.last().copy(move = 0.02f)
        fun named(k: List<Key>, say: String) = k.map { it.copy(say = say) }
        val old = Fixes.was(e)
        return Motion(part(named(flyKeys("", ""), "Butterfly")) + part(backKeys("Backstroke")) + part(breastKeys("Breaststroke")) + part(free),
            WATER_PROPS, old.steps, -20f, 14f)
    }

    private fun sculling(e: Exercise): Motion {
        val old = Fixes.was(e)
        fun at(w: Float, y: Float, k: Float): Pose = prone(nod = -16f).copy(elbowPole = v(-1, 0, 0.9))
            .arms { s -> shoulderMid() + v(0.40, y, sideZ(s) * w) }
            .legs { s -> legAlong(s, v(-1, 0.07f * k * s, sideZ(s) * 0.05f)) }.pointed()
        val keys = listOf(key(at(0.33f, -0.19f, 1f), "Sweep out", 0f, 0.3f, Ease.LINEAR), key(at(0.23f, -0.25f, 0f), "Press the water", 0f, 0.3f, Ease.LINEAR),
            key(at(0.11f, -0.19f, -1f), "Sweep in", 0f, 0.3f, Ease.LINEAR), key(at(0.23f, -0.15f, 0f), "Press the water", 0f, 0.3f, Ease.LINEAR))
        return Motion(keys, old.props, old.steps, old.view, old.tilt)
    }

    private fun dolphin(e: Exercise): Motion {
        val old = Fixes.was(e)
        val keys = (0 until 8).map { i ->
            val a = i / 8f * 2 * PI
            val p = prone(nod = -4f, y = 0.72f + 0.05f * sin(a - 0.7f), pitch = 89f + 9f * sin(a)).copy(arch = 0.35f * sin(a - 0.3f))
            val q = p.arms { s -> armAlong(s, frame.u - frame.r * (0.19f * s)) }.legsDir(v(-1, -0.27f * sin(a - 1.7f))).pointed()
            key(q, if (i < 4) "Press your chest" else "Snap your legs", 0f, 0.11f, Ease.LINEAR)
        }
        return Motion(keys, old.props, old.steps, old.view, old.tilt)
    }

    private fun Pose.streamline() = arms { s -> armAlong(s, frame.u - frame.r * (0.19f * s)) }

    private fun streamlineKick(e: Exercise): Motion {
        val old = Fixes.was(e)
        return old.tweak { copy(nod = -6f).streamline().pointed() }
    }

    private fun pushGlide(e: Exercise): Motion {
        val old = Fixes.was(e)
        val wall = 1.05f; val y = WATER - 0.14f
        fun flat(x: Float) = Pose(pelvis = v(x, y), pitch = 89f, yaw = 180f, nod = -6f, kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0.8))
        val coil = flat(0.36f).streamline().legs { s -> v(wall - 0.11f, y - 0.10f, sideZ(s) * 0.11f) }
            .let { it.copy(toeL = it.footL + v(0, 0.17), toeR = it.footR + v(0, 0.17)) }
        val drive = flat(0.16f).streamline().legs { s -> v(wall - 0.12f, y - 0.06f, sideZ(s) * 0.10f) }.let { it.copy(toeL = it.footL + v(0, 0.17), toeR = it.footR + v(0, 0.17)) }
        val push = flat(-0.12f).streamline().legsDir(v(1, -0.02)).pointed()
        val far = flat(-0.75f).streamline().legsDir(v(1, -0.02)).pointed()
        val slow = flat(-0.95f).copy(pelvis = v(-0.95, y - 0.04f)).streamline().legsDir(v(1, -0.12)).pointed()
        val stand = Pose(pelvis = v(-1.0, 0.93), yaw = 180f, pitch = 6f, elbowPole = v(-0.3, -1, 0.6)).feetAt(-1.0f, ANKLE + 0.025f, 0.12f)
            .arms { s -> local(v(0.25, 0.20, 0.28f * s)) }
        val keys = listOf(key(coil, "Feet on the wall, arms past your ears", 0.8f, 0.3f, Ease.IN), key(drive, "Push off and stay long", 0f, 0.2f, Ease.LINEAR), key(push, "Push off and stay long", 0f, 0.7f, Ease.LINEAR),
            key(far, "Glide, face down", 0f, 1.1f, Ease.OUT), key(slow, "Stand up when you slow", 0.2f, 0.9f), key(stand, "Back to the wall", 0.6f, 0.02f))
        return Motion(keys, WATER_PROPS + Prop.Wall(wall), old.steps, 20f, 14f)
    }

    private fun openTurn(e: Exercise): Motion {
        val old = Fixes.was(e)
        val wall = 1.05f; val y = WATER - 0.16f
        val touch = old.keys[0].pose.let { p -> p.legs { s -> foot(s) + v(0, 0, sideZ(s) * 0.05f) } }.copy(kneePole = v(1, 0, 0.6), kneePoleL = null).pointed()
        // Knees tuck under the body, one hand leaves the wall and leads it round; the body stays low and level.
        val tuck = Pose(pelvis = v(0.12, y - 0.02f), pitch = 72f, arch = -0.5f, nod = -20f, kneePole = v(1, 0, 0.8), elbowPole = v(-0.4, -0.3, 1))
            .legs { s -> hip(s) + v(0.22 + 0.05 * s, -0.33, sideZ(s) * 0.155f) }.pointed()
            .copy(handR = v(wall - 0.08f, WATER - 0.02f, 0.20), handL = v(0.22, y - 0.12f, -0.44))
        val turn = Pose(pelvis = v(0.17, y - 0.02f), pitch = 72f, yaw = 90f, arch = -0.5f, nod = -15f, kneePole = v(1, 0, 0.9), elbowPole = v(-0.4, -0.3, 1))
            .let { p -> p.legs { s -> hip(s) + v(0.30, -0.26) + frame.r * (0.14f * s) } }.arms { s -> local(v(0.30, 0.38, 0.22f * s)) }.pointed()
        val plant = Pose(pelvis = v(0.22, y), pitch = 88f, yaw = 180f, nod = -8f, kneePole = v(1, 0, 0.6), elbowPole = v(-1, 0, 0.8)).rolled(80f)
            .streamline().legs { s -> v(wall - 0.17f, y + 0.14f * s, 0) }
            .let { it.copy(toeL = it.footL + v(0, 0.02, -0.17), toeR = it.footR + v(0, 0.02, -0.17)) }
        val drive = plant.copy(pelvis = v(0.06, y)).streamline()
        fun glide(x: Float, r: Float) = Pose(pelvis = v(x, y), pitch = 89f, yaw = 180f, nod = -6f, kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0.8)).rolled(r)
            .streamline().legsDir(v(1, 0)).pointed()
        val keys = listOf(key(touch, "Touch with both hands", 0.3f, 0.55f), key(tuck, "Tuck your knees", 0f, 0.35f, Ease.LINEAR), key(turn, "Turn, one hand over", 0f, 0.35f, Ease.LINEAR),
            key(plant, "Plant your feet on your side", 0.15f, 0.25f, Ease.IN), key(drive, "Push off and turn onto your front", 0f, 0.18f, Ease.LINEAR), key(glide(-0.20f, 50f), "Push off and turn onto your front", 0f, 0.4f, Ease.LINEAR), key(glide(-0.60f, 0f), "Glide before your first stroke", 0.7f, 0.02f))
        return Motion(keys, old.props, old.steps, old.view, old.tilt)
    }

    private fun flipTurn(e: Exercise): Motion {
        val old = Fixes.was(e)
        val k = old.keys
        val y = WATER - 0.16f
        val reach = k[0].pose.copy(nod = 10f).pointed()
        val tuck = k[1].pose.let { it.shift(v(0, 0.14f)) }
        val plant = k[2].pose
        fun glide(x: Float, r: Float) = Pose(pelvis = v(x, y), pitch = 89f, yaw = 180f, nod = -4f, kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0.8)).rolled(r)
            .streamline().legsDir(v(1, 0)).pointed()
        val keys = listOf(k[0].copy(pose = reach), k[1].copy(pose = tuck), k[2].copy(pose = plant),
            key(glide(-0.20f, 180f), "Glide on your back", 0.2f, 0.45f, Ease.LINEAR), key(glide(-0.40f, 90f), "Rotate onto your front", 0f, 0.45f, Ease.LINEAR), key(glide(-0.60f, 0f), "Glide face down", 0.6f, 0.02f))
        return Motion(keys, old.props, old.steps, old.view, old.tilt)
    }

    private fun Pose.shift(d: V) = copy(pelvis = pelvis + d)

    private fun dive(e: Exercise): Motion {
        val old = Fixes.was(e)
        val deck = 0.75f; val water = 0.70f
        fun ready(x: Float, y: Float, pitch: Float) = Pose(pelvis = v(x, y), pitch = pitch, nod = 25f, kneePole = v(1, 0, 0.12), elbowPole = v(-1, 0.2, 0.6))
            .feetAt(0f, deck + ANKLE, 0.11f).armsDir(v(0.45, -1))
        fun fly(x: Float, y: Float, pitch: Float) = Pose(pelvis = v(x, y), pitch = pitch, nod = 12f, kneePole = v(1, 0, 0.1), elbowPole = v(-1, 0, 0.8))
            .streamline().let { p -> p.legsDir(-p.frame.u) }.pointed()
        val keys = listOf(key(ready(-0.10f, deck + 0.64f, 68f), "Knees bent, arms at the water", 0.8f, 0.5f), key(ready(0.20f, deck + 0.66f, 92f), "Lean until you start to fall", 0f, 0.25f, Ease.IN),
            key(fly(0.85f, deck + 0.58f, 103f), "Push off, hands lead", 0f, 0.3f, Ease.LINEAR), key(fly(1.50f, 0.90f, 118f), "Enter through one hole", 0f, 0.35f, Ease.LINEAR),
            key(fly(2.05f, 0.42f, 98f), "Level out and glide", 0f, 0.5f, Ease.LINEAR), key(fly(2.45f, 0.42f, 89f), "Glide", 0.5f, 0.02f))
        return Motion(keys, listOf(Prop.Block(-0.75f, 0.12f, deck), Prop.Water(water), Prop.Floor), old.steps, -15f, 12f)
    }

    private fun floating(e: Exercise): Motion {
        val old = Fixes.was(e)
        fun star(r: Float, nod: Float, dy: Float = 0f) = prone(nod = nod, y = SWIM_Y + dy).copy(elbowPole = v(-1, 0, 0.6)).rolled(r)
            .arms { s -> armAlong(s, frame.u * 0.75f + frame.r * (0.75f * s)) }.legs { s -> legAlong(s, -frame.u + frame.r * (0.36f * s)) }.pointed()
        val keys = listOf(key(star(0f, -6f), "Float on your front, face in", 2f, 0.9f), key(star(0f, -6f, 0.015f), "Turn over", 0f, 0.9f, Ease.IN),
            key(star(90f, 0f), "Turn over", 0f, 0.9f, Ease.OUT), key(star(180f, 10f), "On your back, ears in, belly up", 2f, 0.9f),
            key(star(180f, 10f, 0.015f), "Turn back", 0f, 0.9f, Ease.IN), key(star(90f, 0f), "Turn back", 0f, 0.9f, Ease.OUT))
        return Motion(keys, old.props, listOf("Take a breath, put your face in and spread your arms and legs like a star.", "Roll onto your back, ears in the water, and push your tummy up.", "Breathe slowly and stay relaxed."), old.view, 24f)
    }

    private fun treading(e: Exercise): Motion {
        val old = Fixes.was(e)
        val water = 1.60f
        val keys = (0 until 8).map { i ->
            val a = i / 8f * 2 * PI
            val p = Pose(pelvis = v(0, water - 0.53f + 0.012f * sin(a * 2)), pitch = 8f, elbowPole = v(-0.3, -1, 0.7), kneePole = v(1, 0, 0.9))
            val w = 0.36f + 0.13f * sin(a)
            val q = p.arms { s -> local(v(0.31 + 0.04f * cos(a), 0.30, w * s)) }
                // Eggbeater: knees wide and high, the shins circle one after the other.
                .legs { s -> val b = a + if (s > 0) PI else 0f; hip(s) + v(0.08f + 0.15f * cos(b), -0.52f + 0.09f * sin(b), sideZ(s) * (0.26f + 0.11f * sin(b))) }
            key(q, if (i < 4) "Scull out, legs cycle" else "Scull in, keep cycling", 0f, 0.17f, Ease.LINEAR)
        }
        return Motion(keys, listOf(Prop.Floor, Prop.Water(water)), old.steps, -35f, 10f)
    }

    /** Bend far enough that the face really is under the surface. */
    private fun faceIn(e: Exercise): Motion {
        val old = Fixes.was(e)
        val keys = old.keys.toMutableList()
        val last = keys.last()
        keys[keys.size - 1] = last.copy(pose = last.pose.copy(pelvis = v(-0.18, 0.77), pitch = 54f))
        return Motion(keys, old.props, old.steps, old.view, old.tilt, old.alternate)
    }
}
