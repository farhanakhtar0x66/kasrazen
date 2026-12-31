package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.hold
import app.kasrazen.figure.B.key
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.pole
import app.kasrazen.figure.B.rep
import app.kasrazen.figure.B.shoulderMid
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.straightLegs
import app.kasrazen.figure.B.torso
import app.kasrazen.figure.B.tucked
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal object Fixes05 {
    fun of(e: Exercise): Motion? = when (e.id) {
        "tuck_back_lever" -> leverHold(e) { tucked() }.invoke(0.22f)
        "adv_tuck_back_lever" -> leverHold(e) { advTuck() }.invoke(0.32f)
        "one_leg_back_lever" -> leverHold(e) { legs { s -> if (s < 0) hip(s) - frame.u * 0.35f + frame.f * 0.12f else legAlong(s, -frame.u) }.copy(kneePole = v(-0.6, -0.4, 0.1)) }.invoke(0.38f)
        "straddle_back_lever" -> leverHold(e) { legs { s -> legAlong(s, -frame.u + frame.r * (0.75f * s)) } }.invoke(0.41f)
        "back_lever" -> leverHold(e) { straightLegs() }.invoke(0.44f)
        "back_lever_pullout" -> pullout(e)
        "bent_arm_pullup_to_bl" -> bentPullUp(e)
        "german_hang_pullout" -> germanPullout(e)
        "hs_lower_to_bl" -> handstandToLever(e)
        "iron_cross" -> Fixes.was(e).cross(0.5475f, 0.02f).let { m -> m.tweak(props = raiseRings(m.props, 0.1f)) { pointed(0.1f) } }
        "iron_cross_progression" -> Fixes.was(e).let { m -> m.tweak(props = raiseRings(m.props, 0.1f)) { pointed(0.1f) } }
        "assisted_iron_cross" -> Fixes.was(e).cross(0.5475f, 0.02f)
        "iron_cross_to_bl" -> crossToLever(e)
        "victorian_cross" -> victorian(e)
        "table_curl" -> tableCurl(e)
        "ring_curl" -> ringCurl(e)
        "pelican_pushup" -> pelican(e)
        "mountain_climber" -> climber(e)
        "plank_back_kick" -> Fixes.was(e).let { m -> Motion(listOf(m.keys[0], m.keys[1].copy(pose = m.keys[1].pose.run { legs { s -> if (s > 0) legAlong(s, -frame.u + v(0, 0.55)) else foot(s) } })), m.props, m.steps, m.view, m.tilt, m.alternate) }
        "superman_plank" -> Fixes.was(e).tweak { legs { s -> if (s > 0) legAlong(s, -frame.u + v(0, 0.45)) else foot(s) } }
        "oa_ol_plank" -> Fixes.was(e).tweak {
            legs { s -> if (s > 0) legAlong(s, -frame.u + v(0, 0.45)) else foot(s) }
                .let { it.copy(handL = it.armAlong(-1, it.frame.u + v(0, 0.1))) }
        }
        "army_crawl" -> crawl(e)
        "body_saw" -> bodySaw(e)
        "cross_crunch" -> crossCrunch(e)
        "reverse_crunch" -> reverseCrunch(e)
        "decline_sit_up" -> decline(e)
        "v_up" -> vUp(e)
        "scissor_kicks" -> scissor(e)
        "corkscrew" -> corkscrew(e, false)
        "reverse_corkscrew" -> corkscrew(e, true)
        "hanging_knees_to_chest" -> kneesToChest(e)
        "ab_slide_out_knees" -> rollout(e)
        "hanging_leg_raise", "lying_leg_raise" -> Fixes.was(e).tweak { pointToes() }
        else -> null
    }

    private const val WY = 2.3f - 0.05f

    private fun Motion.with(keys: List<Key>, props: List<Prop> = this.props, steps: List<String> = this.steps, view: Float = this.view, tilt: Float = this.tilt, sides: Boolean = alternate) =
        Motion(keys, props, steps, view, tilt, sides)

    /** Toes pointed along the shin, set outright so they never snap between the rig's two guesses. */
    private fun Pose.pointToes(): Pose {
        val knee = Rig.solve(this).knee
        return copy(toeL = footL + (footL - knee[0]).norm() * 0.16f, toeR = footR + (footR - knee[1]).norm() * 0.16f)
    }

    private fun Pose.toes(d: V) = copy(toeL = footL + d, toeR = footR + d)

    // ---------------------------------------------------------------- levers

    private fun Pose.advTuck() = legs { s -> hip(s) - frame.u * 0.35f + frame.f * 0.12f }.copy(kneePole = v(-0.6, -0.4, 0.1))

    /**
     * Hanging, turned [back] degrees backwards from a dead hang. The grip stays at x = 0 and the shoulders swing
     * [k] metres out so the weight stays under it; the arms are straight unless [reach] says shorter.
     */
    private fun hung(back: Float, k: Float, gripY: Float = WY, w: Float = 0.28f, reach: Float = 0.5485f): Pose {
        val u = v(-sin(rad(back)), cos(rad(back)))
        val x = -k * sin(rad(back))
        val dz = w - Dims.SHOULDER_W
        val sh = v(x, gripY - sqrt(maxOf(0.001f, reach * reach - dz * dz - x * x)))
        return Pose(pelvis = sh - u * B.TO_SH, pitch = -back, elbowPole = v(0, 0.2, 1)).handsAt(0f, gripY, w)
    }

    private fun leverHold(e: Exercise, shape: Pose.() -> Pose): (Float) -> Motion = { k ->
        val m = Fixes.was(e)
        m.with(hold(hung(268f, k).shape(), "Arms straight, body level. Hold.", 0.006f))
    }

    private fun pullout(e: Exercise): Motion {
        fun at(a: Float) = hung(a, 0.44f).straightLegs()
        val up = "Pull back up to upside down, 1.5 s"; val down = "Lower to the back lever, 3 s"
        return Fixes.was(e).with(listOf(key(at(268f), up, 0.6f, 0.5f), key(at(238f), up, 0f, 0.5f), key(at(208f), up, 0f, 0.5f),
            key(at(180f), down, 0.6f, 1f), key(at(208f), down, 0f, 1f), key(at(238f), down, 0f, 1f)))
    }

    private fun bentPullUp(e: Exercise): Motion {
        fun at(a: Float) = hung(a, 0.52f).straightLegs()
        fun bent(a: Float, r: Float) = hung(a, 0.50f, reach = r).straightLegs().copy(elbowPole = v(-0.2, -0.6, 1))
        val up = "Bend your arms and pull back up"; val down = "Lower slowly behind you, 3 s"
        return Fixes.was(e).with(listOf(key(at(180f), down, 0.6f, 1f), key(at(208f), down, 0f, 1f), key(at(238f), down, 0f, 1f),
            key(at(268f), up, 0.4f, 0.6f), key(bent(240f, 0.46f), up, 0f, 0.6f), key(bent(208f, 0.46f), up, 0f, 0.6f)))
    }

    private fun germanPullout(e: Exercise): Motion {
        val german = hung(232f, 0.29f).legsDir(v(-0.05, -1)).copy(kneePole = v(0.3, 1, 0))
        fun tuck(a: Float) = hung(a, 0.22f).tucked()
        val m = Fixes.was(e)
        val up = "Tuck and pull your hips back up"; val down = "Lower back down slowly"
        val keys = listOf(key(german, up, 0.7f, 0.8f), key(tuck(228f), up, 0f, 0.6f), key(tuck(204f), up, 0f, 0.6f),
            key(tuck(180f), down, 0.6f, 0.9f), key(tuck(204f), down, 0f, 0.9f), key(tuck(228f), down, 0f, 1f))
        return m.with(keys.map { it.copy(pose = it.pose.pointToes()) })
    }

    private fun handstandToLever(e: Exercise): Motion {
        val y = 1.30f; val w = 0.32f
        fun over(x: Float, h: Float, pole: V) = Pose(pelvis = v(x, y + h + B.TO_SH), pitch = -180f, elbowPole = pole).handsAt(0f, y, w).straightLegs()
        fun at(a: Float) = hung(a, 0.44f, y, w).straightLegs()
        val top = over(0f, 0.52f, v(-0.5, 0.1, 1)); val through = over(0.17f, 0.14f, v(-0.6, 0.1, 1)); val below = over(0.17f, -0.22f, v(-0.6, 0.1, 1))
        val bend = "Bend your arms and lower, 2 s"; val pass = "Pass between the rings"; val low = "Lower slowly behind you, 3 s"; val home = "Go back up"
        return Fixes.was(e).with(listOf(
            key(top, bend, 0.6f, 2f), key(through, pass, 0f, 0.8f), key(below, pass, 0f, 0.8f),
            key(at(180f), low, 0.2f, 1f), key(at(208f), low, 0f, 1f), key(at(238f), low, 0f, 1f),
            key(at(268f), "Hold, then go back up", 1f, 0.6f), key(at(238f), home, 0f, 0.6f), key(at(208f), home, 0f, 0.6f),
            key(at(180f), home, 0f, 0.7f), key(below, home, 0f, 0.7f), key(through, home, 0f, 1f)))
    }

    // ---------------------------------------------------------------- crosses

    private fun Motion.cross(out: Float, rise: Float) = tweak { arms { s -> shoulder(s) + v(0, rise, sideZ(s) * out) } }

    private fun raiseRings(props: List<Prop>, d: Float) = props.map { if (it is Prop.Rings) it.copy(y = it.y + d) else it }

    /** Hanging in the air: lifted by [d], toes pointed. */
    private fun Pose.pointed(d: Float): Pose {
        val p = copy(pelvis = pelvis + v(0, d), handL = handL + v(0, d), handR = handR + v(0, d), footL = footL + v(0, d), footR = footR + v(0, d))
        return p.copy(toeL = p.footL + v(0.07, -0.15), toeR = p.footR + v(0.07, -0.15))
    }

    private fun crossToLever(e: Exercise): Motion {
        val m = Fixes.was(e)
        val hy = 1.57f
        fun at(a: Float): Pose {
            val s = sin(rad(a))
            val x = 0.40f * s; val dy = 0.02f + 0.15f * s
            val z = Dims.SHOULDER_W + sqrt(maxOf(0f, 0.5485f * 0.5485f - x * x - dy * dy))
            val u = v(s, cos(rad(a)))
            val sh = v(x, hy - dy)
            return Pose(pelvis = sh - u * B.TO_SH, pitch = a, elbowPole = v(0, -1, 0), nod = -s * 8f).handsAt(0f, hy, z).straightLegs()
        }
        val out = "Lean forward until you are level, 3 s"; val back = "Back to the cross, 2 s"
        return m.with(listOf(key(at(0f), out, 0.8f, 1f), key(at(30f), out, 0f, 1f), key(at(60f), out, 0f, 1f),
            key(at(90f), back, 0.8f, 0.67f), key(at(60f), back, 0f, 0.67f), key(at(30f), back, 0f, 0.66f)))
    }

    private fun victorian(e: Exercise): Motion {
        val m = Fixes.was(e)
        val sh = v(0.2, 1.22)
        val p = torso(sh - v(B.TO_SH, 0), sh, faceUp = true).copy(elbowPole = v(-1, 0, 0)).arms { s -> shoulder(s) + v(-0.42, -0.12, sideZ(s) * 0.33f) }.straightLegs()
        return m.with(hold(p, "Face up, body level. Hold.", 0.004f), props = listOf(Prop.Floor, Prop.Rings(1.10f, -0.22f, 0.52f, 2.8f)))
    }

    // ---------------------------------------------------------------- curls

    private val PIVOT_LEN get() = Dims.LEG + Dims.HIP_DROP

    private fun under(ax: Float, sy: Float) = B.line(ax, 0.08f, sy, faceUp = true).straightLegs()

    private fun tableCurl(e: Exercise): Motion {
        val m = Fixes.was(e)
        val len = PIVOT_LEN + B.TO_SH
        val bar = 0.85f; val wy = bar - 0.05f
        val low = 0.265f
        val ax = -0.06f - sqrt(len * len - (low - 0.08f) * (low - 0.08f))
        fun body(sy: Float) = under(ax, sy).copy(elbowPole = v(0.1, -1, 0.15), underhand = true).handsAt(0f, wy, 0.24f)
        val top = body(0.52f).copy(nod = 12f)
        return m.with(rep(body(low), top, "Curl your forehead to the edge, 1 s", "Lower, 2 s", 1f, 2f),
            props = listOf(Prop.Floor, Prop.Block(-0.04f, 0.86f, bar, -0.45f, 0.45f, legs = true)), view = -30f)
    }

    private fun ringCurl(e: Exercise): Motion {
        val m = Fixes.was(e)
        val len = PIVOT_LEN + B.TO_SH
        val wy = 1.30f
        val low = wy - 0.546f
        val ax = -sqrt(len * len - (low - 0.08f) * (low - 0.08f))
        val bottom = under(ax, low).copy(elbowPole = v(0.2, -1, 0.15), underhand = true).handsAt(0f, wy, 0.26f)
        val th = rad(43.5f)
        val top = under(ax, 0.08f + len * sin(th)).copy(elbowPole = v(1, -0.5, 0.2), underhand = true, nod = 8f)
            .handsAt(ax + (len + 0.22f) * cos(th) - 0.17f * sin(th), wy - 0.02f, 0.20f)
        return m.with(rep(bottom, top, "Curl the rings to your forehead, 1 s", "Lower slowly, 2 s", 1f, 2f),
            props = listOf(Prop.Floor, Prop.Rings(wy, 0f, 0.24f)),
            steps = listOf("Hold the rings with your palms up and walk your feet forward until you hang back.",
                "Body straight from heels to head. Squeeze your bum so your hips don't sag.",
                "Keep your elbows high and curl the rings to your forehead.", "Lower for two seconds until your arms are straight."))
    }

    private fun pelican(e: Exercise): Motion {
        val m = Fixes.was(e)
        fun body(sy: Float) = B.line(0f, 0.1f, sy).straightLegs().copy(elbowPole = v(-0.3, -1, 0.45))
        val low = body(0.60f)
        val sx = low.shoulderMid().x
        val hx = sx - 0.45f; val hy = 0.875f
        fun Pose.grip() = handsAt(hx, hy, 0.33f)
        return m.with(rep(body(0.98f).grip(), low.grip(), "Lower with your arms going behind you, 3 s", "Curl back up, 2 s", 3f, 2f),
            props = listOf(Prop.Floor, Prop.Rings(hy, hx, 0.33f)))
    }

    // ---------------------------------------------------------------- planks

    private fun climber(e: Exercise): Motion {
        val m = Fixes.was(e)
        val base = B.line(-0.05f, 0.1f, B.FW + 0.54f).straightLegs(0.06f).copy(elbowPole = v(-0.3, -1, 0.5))
        val back = base.handsAt(base.shoulderMid().x, B.FW, 0.29f).copy(kneePole = v(1, 0, 0.1), kneePoleL = v(1, 0, 0.1))
        val a = back.legs { s -> if (s > 0) hip(s) + v(-0.04, -0.29, sideZ(s) * 0.03f) else foot(s) }.copy(kneePole = v(0.5, 1, 0.12))
        // Both feet change over together, the hips popping up to let the knees through.
        val up = torso(back.pelvis + v(0, 0.09), back.shoulderMid()).copy(elbowPole = back.elbowPole, handL = back.handL, handR = back.handR)
            .let { it.legs { s -> hip(s) + v(-0.45, -0.22, sideZ(s) * 0.07f) } }.copy(kneePole = v(0.8, 0.5, 0.4), kneePoleL = v(0.8, 0.5, 0.4))
        val b = Motion.mirror(a)
        val d = v(0.12, -0.10)
        return m.with(listOf(key(a.toes(d), "Drive one knee in", 0.06f, 0.2f), key(up.toes(d), "Switch", 0f, 0.2f), key(b.toes(d), "Drive the other knee in", 0.06f, 0.2f), key(up.toes(d), "Switch", 0f, 0.2f)))
    }

    private fun crawl(e: Exercise): Motion {
        val m = Fixes.was(e)
        val s = 0.13f
        val base = B.line(-0.05f, 0.1f, 0.36f).straightLegs(0.07f).copy(elbowPole = v(1, -0.2, 0.05))
        val hx = base.shoulderMid().x + 0.27f
        val footX = base.footR.x; val footY = base.footR.y; val footZ = kotlin.math.abs(base.footR.z)
        /** Body moved on [b]; each hand and foot at its own distance on, lifted by its own height. */
        fun at(b: Float, hl: Float, hr: Float, fl: Float, fr: Float, liftL: Float = 0f, liftR: Float = 0f): Pose {
            val o = -2 * s
            return base.copy(pelvis = base.pelvis + v(b + o, 0),
                handL = v(hx + hl + o, 0.045f + liftL, -0.13f), handR = v(hx + hr + o, 0.045f + liftR, 0.13f),
                footL = v(footX + fl + o, footY + liftR, -footZ), footR = v(footX + fr + o, footY + liftL, footZ)).toes(v(0.11, -0.09))
        }
        val h = s / 2
        val say = "Crawl forward on your forearms"
        val keys = mutableListOf<Key>()
        for (i in 0..1) {
            val d = 2 * s * i
            keys += key(at(d, d + h, d - h, d - h, d + h), say, 0.05f, 0.3f)
            keys += key(at(d + h, d + h, d + h, d + h, d + h, liftR = 0.06f), say, 0f, 0.3f)
            keys += key(at(d + s, d + h, d - h + 2 * s, d - h + 2 * s, d + h), say, 0.05f, 0.3f)
            keys += key(at(d + s + h, d + h + s, d - h + 2 * s, d - h + 2 * s, d + h + s, liftL = 0.06f), say, 0f, 0.3f)
        }
        keys += key(at(4 * s, 4 * s + h, 4 * s - h, 4 * s - h, 4 * s + h), say, 0.2f, 0.01f)
        return m.with(keys, steps = listOf("Forearms on the floor, elbows under your shoulders, body straight.",
            "Move one forearm and the opposite foot forward, then the other pair.",
            "Keep your hips low and level and count each forearm step."))
    }

    private fun bodySaw(e: Exercise): Motion {
        val m = Fixes.was(e)
        fun body(d: Float): Pose {
            val sy = 0.045f + sqrt(0.29f * 0.29f - d * d) + 0.03f
            return B.line(-0.05f - d, 0.1f, sy).straightLegs(0.03f).copy(elbowPole = v(1, -0.2, 0.05))
        }
        val hx = body(0f).shoulderMid().x + 0.265f
        fun at(d: Float) = body(d).handsAt(hx, 0.045f, 0.12f)
        val back = "Rock back, 2 s"; val fwd = "Pull forward, 1 s"
        return m.with(listOf(key(at(0f), back, 0.4f, 1f), key(at(0.09f), back, 0f, 1f), key(at(0.16f), fwd, 0.3f, 0.5f), key(at(0.09f), fwd, 0f, 0.5f)))
    }

    // ---------------------------------------------------------------- on the back

    private fun crossCrunch(e: Exercise): Motion {
        val m = Fixes.was(e)
        val low = m.keys[0].pose
        val th = rad(40f)
        val t = torso(low.pelvis + v(0, 0.015), low.pelvis + v(0, 0.015) + v(cos(th), sin(th)) * B.TO_SH, faceUp = true)
        val f = t.frame
        val a = rad(34f)
        val twisted = Frame(f.f * cos(a) + f.r * sin(a), f.u, f.r * cos(a) - f.f * sin(a))
        val up = low.copy(pelvis = t.pelvis, pitch = t.pitch, yaw = t.yaw, arch = -0.6f, nod = 15f, orient = twisted)
            .arms { s -> local(v(-0.02, Dims.TORSO + 0.21f, 0.165f * s)) }
        val d = v(-0.16, -0.06)
        return m.with(listOf(m.keys[0].copy(pose = low.toes(d)), m.keys[1].copy(pose = up.toes(d))))
    }

    private fun reverseCrunch(e: Exercise): Motion {
        val m = Fixes.was(e)
        val sh = v(B.TO_SH, 0.12)
        fun Pose.flatArms() = arms { s -> v(-0.05, 0.045, sideZ(s) * 0.29f) }
        val a = Pose(pelvis = v(0, 0.12), pitch = -90f, yaw = 180f, kneePole = v(1, 0, 0.1), elbowPole = v(0, 0.2, 1))
            .legs { s -> hip(s) + v(0.06, 0.40) }.flatArms()
        val h = 0.17f
        val up = torso(v(B.TO_SH - sqrt(B.TO_SH * B.TO_SH - h * h), sh.y + h), sh, faceUp = true)
        val b = a.copy(pelvis = up.pelvis, pitch = up.pitch, yaw = up.yaw, arch = -0.8f, nod = 22f)
            .legs { s -> hip(s) + v(0.36, 0.34) }
        return m.with(listOf(m.keys[0].copy(pose = a), m.keys[1].copy(pose = b)))
    }

    private fun decline(e: Exercise): Motion {
        val m = Fixes.was(e)
        val grade = 0.27f
        fun floor(x: Float) = (x - Prop.Slope.FOOT) * grade
        val pelvis = v(0, floor(0f) + 0.115f)
        fun at(pitch: Float, arch: Float, nod: Float): Pose {
            val p = Pose(pelvis = pelvis, pitch = pitch, arch = arch, nod = nod, elbowPole = v(0, 0.2, 1))
                .legs { s -> v(0.50, floor(0.50f) + 0.085f, sideZ(s) * 0.12f) }
            return p.copy(kneePole = p.pole(-0.1f, 1f, 0.12f)).arms { s -> local(v(-0.02, Dims.TORSO + 0.21f, 0.165f * s)) }
        }
        return m.with(listOf(m.keys[0].copy(pose = at(-104f, 0f, 8f)), m.keys[1].copy(pose = at(-20f, -0.4f, 12f))),
            props = listOf(Prop.Floor, Prop.Slope(grade), Prop.Bar(floor(0.46f) + 0.19f, 0.47f)),
            steps = listOf("Lie on a slope with your head lower and your feet hooked at the top.",
                "Curl all the way up until your chest is near your knees.", "Lower slowly under control."), view = -25f)
    }

    private fun vUp(e: Exercise): Motion {
        val m = Fixes.was(e)
        val pelvis = v(0, 0.11)
        val th = rad(64f); val leg = rad(68f)
        val t = torso(pelvis, pelvis + v(cos(th), sin(th)) * B.TO_SH, faceUp = true).copy(arch = -0.5f, nod = 8f, elbowPole = v(0, -0.3, 1))
        val l = t.legsDir(v(-cos(leg), sin(leg)))
        val up = l.arms { s -> val toe = l.foot(s) + v(0.0, 0.07, 0); shoulder(s) + (toe - shoulder(s)).norm() * minOf((toe - shoulder(s)).len, Dims.ARM - 0.003f) }
        val a = m.keys[0].pose
        return m.with(listOf(m.keys[0].copy(pose = a.toes(v(-0.07, 0.145))), m.keys[1].copy(pose = up.toes(v(-0.15, 0.06)))))
    }

    private fun scissor(e: Exercise): Motion {
        val m = Fixes.was(e)
        val p = m.keys[0].pose
        fun at(yR: Float, zR: Float, yL: Float, zL: Float) = p.legs { s -> legAlong(s, v(-1, if (s > 0) yR else yL, sideZ(s) * (if (s > 0) zR else zL))) }
        val open = at(0.30f, 0.30f, 0.30f, 0.30f)
        val right = at(0.54f, -0.16f, 0.07f, -0.16f)
        val left = at(0.07f, -0.16f, 0.54f, -0.16f)
        return m.with(listOf(key(open, "Cross one leg over", 0f, 0.55f), key(right, "Open", 0.05f, 0.55f), key(open, "Cross the other over", 0f, 0.55f), key(left, "Open", 0.05f, 0.55f)))
    }

    private fun corkscrew(e: Exercise, lift: Boolean): Motion {
        val m = Fixes.was(e)
        val sh = v(B.TO_SH, 0.12)
        val way = if (lift) -1f else 1f
        fun at(deg: Float): Pose {
            val c = cos(rad(deg)); val sn = sin(rad(deg)) * way
            val drop = (1 - c) / 2
            val h = if (lift) 0.19f * (1 - drop) * (1 - drop) else 0f
            val t = torso(v(B.TO_SH - sqrt(B.TO_SH * B.TO_SH - h * h), sh.y + h), sh, faceUp = true)
            // The pole sits between "up" and "headward", so straight legs never line up with it.
            val p = t.copy(roll = 4f * sn, arch = -h * 3f, nod = h * 100f, kneePole = v(1, 1, 0), elbowPole = v(1, 0, 0))
                .arms { s -> armAlong(s, v(-0.08, -0.07, sideZ(s) * 0.53f)) }
            val dir = v(-drop + (if (lift) 0.25f * (1 - drop) else 0f), 1f - 0.72f * drop, 0.62f * sn)
            return p.legs { s -> legAlong(s, dir + frame.r * (0.05f * s), Dims.LEG - 0.001f) }.pointToes()
        }
        val says = listOf("Circle your legs to one side", "Down and around", "Down and around", "Across the bottom", "Across to the other side", "And back up", "And back up", "And back up")
        val keys = (0..7).map { i -> key(at(i * 45f), says[i], if (i == 0) 0.2f else 0f, 0.5f) }
        return m.with(keys, sides = true)
    }

    // ---------------------------------------------------------------- hanging and kneeling

    private fun kneesToChest(e: Exercise): Motion {
        val m = Fixes.was(e)
        val hang = m.keys[0].pose
        val sh = hang.shoulderMid() + v(-0.07, 0.01)
        fun tuckAt(lean: Float, x: Float, y: Float, arch: Float): Pose {
            val pelvis = sh + v(sin(rad(lean)), -cos(rad(lean))) * B.TO_SH
            val t = torso(pelvis, sh)
            return hang.copy(pelvis = t.pelvis, pitch = t.pitch, arch = arch, kneePole = v(0.6, 1, 0.08), toeL = null, toeR = null)
                .legs { s -> hip(s) + v(x, y) }
        }
        val mid = tuckAt(14f, 0.22f, -0.32f, -0.3f)
        val top = tuckAt(32f, 0.27f, 0.20f, -0.8f)
        return m.with(listOf(key(hang, "Lift, 1 s", 0.5f, 0.5f), key(mid, "Lift, 1 s", 0f, 0.5f), key(top, "Curl your hips and lower, 2 s", 0.3f, 1f), key(mid, "Lower, 2 s", 0f, 1f)))
    }

    private fun rollout(e: Exercise): Motion {
        val m = Fixes.was(e)
        val start = m.keys[0].pose; val out = m.keys[1].pose
        // Knees and feet stay exactly where they are, knees pointing into the floor in both.
        val a = start.copy(footL = out.footL, footR = out.footR).let { it.copy(kneePole = it.pole(0.2f, -1f, 0f)) }
        val b = out.let { it.copy(kneePole = it.pole(0.2f, -1f, 0f)) }
        return m.with(listOf(m.keys[0].copy(pose = a), m.keys[1].copy(pose = b)))
    }
}
