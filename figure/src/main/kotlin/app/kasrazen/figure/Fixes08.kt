package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.FW
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.hold
import app.kasrazen.figure.B.key
import app.kasrazen.figure.B.pole
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.torso
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.up
import kotlin.math.cos
import kotlin.math.sin

internal object Fixes08 {
    private const val A = 0.075f // ankle height standing

    fun of(e: Exercise): Motion? = when (e.id) {
        "donkey_kick", "bent_leg_fire_hydrant", "straight_leg_fire_hydrant" -> quadruped(e.id, Fixes.was(e))
        "reverse_plank" -> reversePlank(Fixes.was(e))
        "crab_walk" -> crabWalk(Fixes.was(e))
        "duck_walk" -> duckWalk(Fixes.was(e))
        "calf_raise" -> calfRaise(Fixes.was(e), false)
        "single_leg_calf_raise" -> calfRaise(Fixes.was(e), true)
        "calf_jump" -> pogo(Fixes.was(e))
        "kickthrough_burpee" -> Fixes.was(e).let { m -> m.tweak { if (yaw > 30f) copy(handL = local(v(0.27, 0.40, -0.14)), elbowPoleL = v(0.1, -1, 0.5),
            toeL = footL + v(0.12, -0.06), toeR = footR + v(0.08, 0.10, -0.12)) else this } }
        "one_leg_burpee" -> oneLegBurpee(Fixes.was(e))
        "tuck_jump" -> tuckJump(Fixes.was(e))
        "squat_jump" -> squatJump(Fixes.was(e))
        "teardrop_bow_pose" -> bow(Fixes.was(e))
        "tuck_jump_burpee" -> tuckBurpee(Fixes.was(e))
        "box_jump" -> boxJump(Fixes.was(e))
        "prone_kickback" -> prone(Fixes.was(e), 0)
        "locust_pose" -> prone(Fixes.was(e), 1)
        "back_leg_lift" -> prone(Fixes.was(e), 2)
        "bridge", "one_leg_bridge", "oa_bridge", "decline_bridge", "decline_one_leg_bridge", "angled_bridge" -> backBridge(e.id, Fixes.was(e))
        "wall_switch" -> wallSwitch(Fixes.was(e))
        "carioca" -> carioca(Fixes.was(e))
        "jogging" -> stride(Fixes.was(e), Sport.Gait.JOG, "Run tall, light steps")
        "run_3k" -> stride(Fixes.was(e), Sport.Gait.RUN, "Run tall, quick light steps")
        "a_march" -> stride(Fixes.was(e), Sport.Gait.MARCH, "Knee up, step down under the hip")
        "butt_kicks" -> stride(Fixes.was(e), Sport.Gait.BUTT_KICKS, "Heels up to your bum")
        "a_skip" -> stride(Fixes.was(e), Sport.Gait.A_SKIP, "Skip and punch the foot down")
        "high_knees" -> stride(Fixes.was(e), Sport.Gait.HIGH_KNEES, "Knees to hip height")
        else -> null
    }

    private fun Motion.of(keys: List<Key>, props: List<Prop> = this.props, view: Float = this.view, tilt: Float = this.tilt, sides: Boolean = alternate) =
        Motion(keys, props, steps, view, tilt, sides)

    private fun stride(m: Motion, g: Sport.Gait, say: String) =
        Motion(Stride.of(g).keys(say), listOf(Prop.Floor), m.steps, view = -10f, tilt = 6f)

    // ------------------------------------------------------------ hands and knees

    private fun quadruped(id: String, m: Motion): Motion {
        val base = torso(v(-0.25, 0.51), v(0.194, 0.63)).let { it.copy(elbowPole = it.pole(-1f, 0f, 0.2f), nod = -6f) }
        // Knees on the floor under the hips, shins and insteps lying back along it.
        val down = base.handsAt(base.shoulder(1).x, FW, 0.19f).legs { s -> hip(s) + v(-0.43, 0.085 - hip(s).y) }
            .let { p -> p.copy(kneePole = p.pole(0.7f, -0.7f, 0f), toeL = p.footL + v(-0.16, -0.05), toeR = p.footR + v(-0.16, -0.05)) }
        /** The right leg's target and which way its knee points (world). */
        fun moved(target: Pose.() -> V, pole: V, toe: V): Pose = down.copy(footR = down.target(), toeR = down.target() + toe,
            kneePole = down.frame.toLocal(pole.norm()), kneePoleL = down.kneePole)
        val rest = down.copy(kneePoleL = down.kneePole)
        val keys = when (id) {
            "donkey_kick" -> {
                val up = moved({ hip(1) + v(-0.49, 0.49) }, v(-0.7, -0.7, 0), v(-0.16, 0.04))
                listOf(key(rest, "Kick up to the ceiling", 0.3f, 1.1f), key(up, "Squeeze, then lower", 0.8f, 1.3f))
            }
            "bent_leg_fire_hydrant" -> {
                val out = moved({ hip(1) + v(-0.43, -0.15, 0.41) }, v(0.22, -0.07, 0.20), v(-0.16, -0.02))
                listOf(key(rest, "Lift your knee out to the side", 0.3f, 1.1f), key(out, "Hips level, then lower", 0.8f, 1.3f))
            }
            else -> {
                val low = moved({ hip(1) + v(-0.09, A - hip(1).y, 0.75) }, v(0.6, -0.8, 0), v(0.02, -0.06, 0.15))
                val level = moved({ hip(1) + v(-0.09, 0.02, 0.86) }, v(0.6, -0.8, 0), v(0.02, -0.02, 0.16))
                listOf(key(rest, "Straighten one leg to the side", 0.3f, 0.9f), key(low, "Lift it level with your hips", 0.1f, 0.9f),
                    key(level, "No twisting", 0.7f, 1.1f), key(low, "Bring it back", 0.05f, 0.9f))
            }
        }
        return m.of(keys, sides = true)
    }

    // ------------------------------------------------------------ belly up

    private fun reversePlank(m: Motion): Motion {
        val p = B.line(-0.05f, 0.08f, FW + 0.54f, faceUp = true).let { it.legs { s -> legAlong(s, -frame.u + frame.r * (0.03f * s)) } }.copy(elbowPole = v(-1, 0, 0.1))
        val q = p.handsAt(p.shoulder(1).x, FW, 0.23f)
        return m.of(hold(q, "Hips up, one straight line.", 0.006f))
    }

    private fun crabWalk(m: Motion): Motion {
        val base = torso(v(-0.15, 0.48), v(0.3, 0.6), faceUp = true).copy(elbowPole = v(-1, 0, 0)).handsAt(0.32f, FW, 0.24f)
            .legs { s -> v(-0.55, A, sideZ(s) * 0.14f) }
        val d = 0.07f
        // One hand and the opposite foot travel together; the planted pair slides back under the body.
        fun at(ax: Float, ay: Float, bx: Float, by: Float) = base.copy(
            handR = base.handR + v(ax, ay), footL = base.footL + v(ax, ay), handL = base.handL + v(bx, by), footR = base.footR + v(bx, by))
        val t = 0.3f
        val keys = listOf(at(d, 0f, -d, 0f), at(0f, 0f, 0f, 0.07f), at(-d, 0f, d, 0f), at(0f, 0.07f, 0f, 0f))
            .map { key(it, "Opposite hand and foot", 0f, t, Ease.LINEAR) }
        return m.of(keys)
    }

    private fun duckWalk(m: Motion): Motion {
        val d = 0.14f
        fun at(r: Float, ry: Float, l: Float, ly: Float, y: Float): Pose {
            val p = Pose(pelvis = v(-0.08, y), pitch = 26f, nod = -8f, kneePole = v(1, 0, 0.35), elbowPole = v(-0.3, -1, 0.5))
            fun foot(x: Float, lift: Float, s: Int) = v(x, A + lift + if (x < -0.05f) 0.04f else 0f, 0.14f * s)
            val fr = foot(0.02f + r, ry, 1); val fl = foot(0.02f + l, ly, -1)
            return p.copy(footR = fr, footL = fl, toeR = v(fr.x + 0.16f, 0.02f + ry, 0.17f), toeL = v(fl.x + 0.16f, 0.02f + ly, -0.17f))
                .arms { s -> armAlong(s, v(1, 0.05, 0.12f * s), Dims.ARM - 0.02f) }
        }
        val keys = listOf(at(d, 0f, -d, 0f, 0.39f), at(0f, 0f, 0f, 0.09f, 0.42f), at(-d, 0f, d, 0f, 0.39f), at(0f, 0.09f, 0f, 0f, 0.42f))
            .map { key(it, "Small steps, stay low", 0f, 0.38f, Ease.LINEAR) }
        return m.of(keys)
    }

    // ------------------------------------------------------------ calves

    private fun calfRaise(m: Motion, one: Boolean): Motion {
        // The old pause was a 10 ms move, which the player takes for a reset and fades the figure out.
        var down = m.keys[0].pose
        var top = m.keys[1].pose
        var props = m.props
        if (one) {
            fun fix(p: Pose): Pose {
                val q = p.copy(pelvis = p.pelvis + v(0, 0, 0.05))
                return q.copy(footL = q.hip(-1) + v(-0.36, -0.50, -0.03), toeL = null, kneePoleL = v(1, -0.2, 0))
                    .copy(handL = v(0.44, p.pelvis.y + 0.30f, -0.19), handR = v(0.44, p.pelvis.y + 0.30f, 0.23), elbowPole = v(-0.3, -1, 0.3))
            }
            down = fix(down); top = fix(top)
            val y = down.pelvis.y + 0.30f
            down = down.copy(handL = down.handL.copy(y = y), handR = down.handR.copy(y = y))
            top = top.copy(handL = down.handL, handR = down.handR)
            props = listOf(Prop.Floor, Prop.Wall(0.50f))
        }
        val keys = listOf(key(down, "Rise up, 1 s", 0.4f, 1f), key(top, "Pause, then lower slowly, 2 s", 0.9f, 2f))
        return m.of(keys, props, view = if (one) 24f else m.view)
    }

    private fun pogo(m: Motion): Motion {
        fun at(y: Float, foot: Float, toe: Float) = Pose(pelvis = v(0, y), elbowPole = v(-1, 0, 0.3), kneePole = v(1, 0, 0.05))
            .copy(footR = v(0, foot, 0.11), footL = v(0, foot, -0.11), toeR = v(0.15, toe, 0.12), toeL = v(0.15, toe, -0.12))
            .arms { s -> shoulder(s) + v(0.17, -0.42, 0.07f * s) }
        val on = at(Dims.STAND + 0.012f, A + 0.045f, 0.02f)
        val air = at(Dims.STAND + 0.15f, A + 0.17f, 0.11f)
        return m.of(listOf(key(on, "Bounce off the balls of your feet", 0.04f, 0.18f, Ease.OUT), key(air, "Stiff ankles, quick contacts", 0f, 0.18f, Ease.IN)))
    }

    // ------------------------------------------------------------ jumps and burpees

    private fun oneLegBurpee(m: Motion) = m.tweak {
        val plank = footR.x < -0.5f
        val squat = !plank && pelvis.y < 0.75f
        when {
            plank -> copy(footL = legAlong(-1, -frame.u - frame.f * 0.45f), kneePoleL = v(1, 0, 0))
            squat -> copy(footL = hip(-1) + v(-0.60, 0.10), kneePoleL = frame.toLocal(v(0.4, -1, 0).norm()))
            else -> this
        }
    }

    /** Knees pulled up to the chest, arms reaching for the shins. */
    private fun Pose.tuckUp() = copy(pitch = 18f, nod = 8f, kneePole = v(1, 0.6, 0.15), elbowPole = v(-1, -0.3, 0.4))
        .legs { s -> hip(s) + v(0.27, -0.19) }.arms { s -> armAlong(s, v(1, -0.45, sideZ(s) * 0.05f)) }

    /** Stretched out on the way up or down, toes still pointed. */
    private fun extended() = Pose(pelvis = v(0, Dims.STAND + 0.16f), pitch = 5f, kneePole = v(1, 0, 0.15))
        .copy(footL = v(-0.02, A + 0.17, -0.13), footR = v(-0.02, A + 0.17, 0.13), toeL = v(0.09, 0.11, -0.14), toeR = v(0.09, 0.11, 0.14))
        .arms { s -> armAlong(s, v(0.85, 0.35, sideZ(s) * 0.12f)) }

    /** The bottom of the squat with the chest up, knees travelling over the toes. */
    private fun Pose.chestUp() = copy(pitch = 34f, nod = -6f, pelvis = v(maxOf(pelvis.x, -0.15f), pelvis.y))

    private fun squatJump(m: Motion): Motion {
        val (top, bottom, air, land) = m.keys.map { it.pose }
        val low = bottom.chestUp()
        return m.of(listOf(key(top, "Dip down", 0.4f, 0.7f), key(low, "Jump up hard", 0.05f, 0.3f, Ease.OUT), key(air, "Land softly and sink", 0.05f, 0.33f, Ease.IN),
            // Touches down with the legs still long, then the hips give.
            key(Motion.blend(top, low, 0.3f), "Land softly and sink", 0f, 0.28f, Ease.OUT), key(land.chestUp(), "Stand tall", 0.15f, 0.6f)))
    }

    private fun tuckJump(m: Motion): Motion {
        val top = m.keys[0].pose; val bottom = m.keys[1].pose.chestUp(); val land = m.keys[3].pose.chestUp()
        val tuck = Pose(pelvis = v(0, Dims.STAND + 0.34f)).tuckUp()
        return m.of(listOf(
            key(top, "Dip down", 0.4f, 0.7f), key(bottom, "Jump up hard", 0.05f, 0.22f, Ease.OUT),
            key(extended(), "Knees to your chest", 0f, 0.22f, Ease.LINEAR), key(tuck, "Knees to your chest", 0.03f, 0.22f),
            key(extended(), "Land softly and sink", 0f, 0.2f, Ease.IN), key(Motion.blend(top, bottom, 0.3f), "Land softly and sink", 0f, 0.26f, Ease.OUT),
            key(land, "Stand tall", 0.12f, 0.6f),
        ))
    }

    private fun tuckBurpee(m: Motion): Motion {
        val k = m.keys
        val tuck = Pose(pelvis = v(0, Dims.STAND + 0.34f)).tuckUp()
        return m.of(listOf(k[0], k[1], k[2], k[3].copy(move = 0.26f),
            key(extended(), "Knees to your chest", 0f, 0.22f, Ease.LINEAR), key(tuck, "Knees to your chest", 0.03f, 0.22f),
            key(extended(), "Land softly", 0f, 0.24f, Ease.IN)))
    }

    private fun boxJump(m: Motion): Motion {
        val landed = m.keys.last().pose
        val st = m.keys[0].pose
        fun at(x: Float, y: Float, r: V, l: V, pitch: Float) = Pose(pelvis = v(x, y), pitch = pitch, kneePole = v(1, 0, 0.15))
            .copy(footR = r.copy(z = 0.14f), footL = l.copy(z = -0.14f)).arms { s -> armAlong(s, v(0.08, -1, sideZ(s) * 0.14f)) }
        val on = v(0.70, 0.4 + A)
        val tall = at(0.69f, 0.4f + Dims.STAND - 0.02f, on, on, 3f)
        val lift = at(0.60f, 1.27f, on, v(0.34, 0.62), 12f)
        val first = at(0.40f, 0.91f, on, v(0.15, A), 22f)
        val second = at(0.20f, 0.95f, v(0.35, 0.60), v(0.12, A), 12f)
        return m.of(m.keys.dropLast(1) + listOf(
            key(landed, "Stand up tall", 0.5f, 0.6f), key(tall, "Step down, one foot at a time", 0.4f, 0.4f),
            key(lift, "Step down, don't jump", 0f, 0.4f), key(first, "Step down, don't jump", 0.05f, 0.4f),
            key(second, "Step down, don't jump", 0f, 0.4f), key(st.copy(), "Reset", 0.1f, 0.3f)).dropLast(1))
    }

    // ------------------------------------------------------------ face down

    /** 0 one leg at a time with the arms forward; 1 locust; 2 both legs, arms by the sides. */
    private fun prone(m: Motion, kind: Int): Motion {
        fun Pose.sides(y: Float) = arms { s -> armAlong(s, v(-1, y, sideZ(s) * 0.27f)) }
        fun Pose.ahead() = arms { s -> armAlong(s, frame.toWorld(V(0f, 1f, 0.12f * s))) }
        fun Pose.back(yl: Float, yr: Float) = legs { s -> legAlong(s, v(-1, if (s < 0) yl else yr, sideZ(s) * 0.04f)) }
        val flat = Pose(pelvis = v(0, 0.13), pitch = 90f, elbowPole = v(-1, 0, 0.3)).back(0f, 0f)
        val keys = when (kind) {
            0 -> {
                val a = flat.ahead()
                val up = a.back(0f, 0.30f)
                listOf(key(a, "Lift one straight leg, 1 s", 0.3f, 1f), key(up, "Hips down. Lower slowly, 2 s", 1f, 2f))
            }
            1 -> {
                val low = flat.sides(-0.07f)
                val up = Pose(pelvis = v(0, 0.12), pitch = 76f, arch = 0.8f, nod = -8f, elbowPole = v(-1, 0, 0.3)).back(0.22f, 0.22f).sides(0.14f)
                listOf(key(low, "Lift chest, arms and legs", 0.5f, 1.2f), key(up, "Breathe and hold", 2f, 1.8f))
            }
            else -> {
                val low = flat.sides(-0.07f)
                val up = low.back(0.28f, 0.28f)
                listOf(key(low, "Lift both legs, 1 s", 0.3f, 1f), key(up, "Lower slowly, 2 s", 1f, 2f))
            }
        }
        return m.of(keys, sides = kind == 0)
    }

    private fun bow(m: Motion): Motion {
        // Feet high and back, so the kick takes the thighs off the floor as well as the chest.
        val p = Pose(pelvis = v(0, 0.17), pitch = 40f, arch = 1f, nod = -14f, elbowPole = v(-1, 0, 0.3)).legs { s -> v(-0.23, 0.72, sideZ(s) * 0.14f) }
            .let { it.copy(kneePole = it.pole(-1f, -0.35f, 0.25f)) }.arms { s -> v(-0.20, 0.73, sideZ(s) * 0.21f) }
        return m.of(hold(p, "Kick back into your hands. Breathe."))
    }

    // ------------------------------------------------------------ bridges

    private fun backBridge(id: String, m: Motion): Motion {
        val decline = id.startsWith("decline"); val angled = id == "angled_bridge"
        val one = id.contains("one_leg"); val arm = id == "oa_bridge"
        val base = if (angled) torso(v(0.13, 0.89), v(0.575, 1.02), faceUp = true)
            else torso(v(if (decline) 0.11f else 0.09f, if (decline) 0.85f else 0.82f), v(0.50, 0.615), faceUp = true)
        var p = base.copy(arch = if (angled) 0.9f else if (one) 0.85f else 1.05f, elbowPole = v(0, 1, 0.35), nod = -30f)
            .handsAt(if (angled) 0.66f else 0.55f, if (angled) 0.42f + FW else FW, 0.25f)
        p = p.legs { s ->
            if (one && s < 0) legAlong(s, v(-0.75, 1))
            else v(if (decline) -0.54f else if (angled) -0.10f else if (one) -0.42f else -0.20f, if (decline) 0.40f else A, sideZ(s) * 0.15f)
        }
        if (decline) p = p.copy(toeR = p.footR + v(-0.16, -0.05), toeL = if (one) null else p.footL + v(-0.16, -0.05))
        if (arm) p = p.copy(handL = p.local(v(0.30, 0.12, -0.12)), elbowPoleL = v(0, 0, 1))
        return m.of(hold(p, "Push your chest out. Hold.", 0.008f))
    }

    // ------------------------------------------------------------ drills

    private fun wallSwitch(m: Motion): Motion {
        val right = m.keys[0].pose; val left = m.keys[1].pose
        // Through the straight body line, so the hips never sag as the legs change over.
        val both = right.legs { s -> legAlong(s, -frame.u) }.copy(kneePoleL = right.kneePole)
        return m.of(listOf(
            key(right, "Switch legs fast", 0.55f, 0.14f, Ease.IN), key(both, "Drive the foot down", 0f, 0.14f, Ease.OUT),
            key(left, "Hold the knee high", 0.55f, 0.14f, Ease.IN), key(both, "Drive the foot down", 0f, 0.14f, Ease.OUT)))
    }

    /** Sideways on the spot: the planted foot slides back under the body while the other crosses over it. */
    private fun carioca(m: Motion): Motion {
        fun at(lx: Float, lz: Float, ly: Float, rx: Float, rz: Float, ry: Float, yaw: Float) =
            Pose(pelvis = v(0, 0.89f + (ly + ry) * 0.25f), yaw = yaw, pitch = 6f, elbowPole = v(-1, 0, 0.3), kneePole = v(1, 0, 0.08))
                .copy(footL = v(lx, A + ly, lz), footR = v(rx, A + ry, rz))
                .arms { s -> shoulder(s) + v(0.05, -0.12, sideZ(s) * 0.48f) }
        val h = 0.09f; val w = 0.29f; val c = 0.0f; val q = 0.14f
        val poses = listOf(
            at(-0.16f, -w, 0f, 0f, w, 0f, 0f), at(0.30f, -q, h, -0.12f, q, 0f, 16f),
            at(0.32f, -0.04f, 0f, -0.23f, 0.04f, 0f, 32f), at(0.30f, -q, 0f, -0.28f, q, h, 16f),
            at(0.16f, -w, 0f, 0f, w, 0f, 0f), at(-0.30f, -q, h, 0.12f, q, 0f, -16f),
            at(-0.30f, c, 0f, 0.20f, -c, 0f, -32f), at(-0.27f, -q, 0f, 0.26f, q, h, -14f))
        val says = listOf("Cross in front", "Cross in front", "Step out", "Step out", "Cross behind", "Cross behind", "Step out", "Step out")
        return m.of(poses.mapIndexed { i, p -> key(p, says[i], 0f, 0.2f, Ease.LINEAR) })
    }
}
