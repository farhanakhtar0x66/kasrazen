package app.kasrazen.figure

import app.kasrazen.figure.B.FW
import app.kasrazen.figure.B.TO_SH
import app.kasrazen.figure.B.arms
import app.kasrazen.figure.B.armsDir
import app.kasrazen.figure.B.armsLocal
import app.kasrazen.figure.B.handsAt
import app.kasrazen.figure.B.hold
import app.kasrazen.figure.B.key
import app.kasrazen.figure.B.kneel
import app.kasrazen.figure.B.legs
import app.kasrazen.figure.B.legsDir
import app.kasrazen.figure.B.line
import app.kasrazen.figure.B.pole
import app.kasrazen.figure.B.rep
import app.kasrazen.figure.B.shift
import app.kasrazen.figure.B.shoulderMid
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.straightLegs
import app.kasrazen.figure.B.torso
import app.kasrazen.figure.B.tucked
import app.kasrazen.figure.B.up
import kotlin.math.sqrt

/** Pushing, pulling, dips, overhead work and the static skills. */
internal object Upper {

    // ------------------------------------------------------------------ push-ups

    enum class Grip { NORMAL, WIDE, CLOSE }

    data class PushUp(
        /** Height the hands are on (0 floor, 0.45 bench, 0.75 table). */
        val hands: Float = 0f,
        /** Height the feet are on (decline). */
        val feet: Float = 0f,
        val knees: Boolean = false,
        val grip: Grip = Grip.NORMAL,
        /** Hands this far behind the shoulders (pseudo planche). */
        val lean: Float = 0f,
        val archer: Boolean = false,
        val oneArm: Boolean = false,
        val explosive: Boolean = false,
        val negative: Boolean = false,
        val rings: Boolean = false,
        /** Soles against a wall behind, a little off the floor. */
        val wall: Boolean = false,
    )

    fun pushUp(o: PushUp): Motion {
        val w = when (o.grip) { Grip.NORMAL -> 0.25f; Grip.WIDE -> 0.42f; Grip.CLOSE -> 0.09f }.let { if (o.oneArm) (if (o.rings) 0.12f else 0.04f) else if (o.lean > 0.15f) maxOf(it, 0.32f) else it }
        val hy = o.hands + FW + (if (o.rings) 0.05f else 0f)
        val dz = (w - Dims.SHOULDER_W)
        val reach = sqrt((Dims.ARM * Dims.ARM - dz * dz - o.lean * o.lean).coerceAtLeast(0.05f)) * 0.995f
        // On a raised surface the arms stand square to the body, not upright: the hands go ahead of the shoulders.
        val ahead = if (o.hands > 0.2f) 0.20f else 0f
        val topY = if (o.archer) hy + 0.42f else hy + sqrt(reach * reach - ahead * ahead)
        val botY = hy + (if (o.hands > 0.2f) 0.21f else if (o.rings) 0.20f else 0.17f) + o.lean * 0.3f
        fun body(sy: Float) = if (o.knees) line(-0.1f, 0.06f, sy, pivot = Dims.THIGH + Dims.HIP_DROP).kneel()
            else line(0f, if (o.wall) 0.32f else o.feet + 0.1f, sy).straightLegs(if (o.oneArm) 0.2f else 0.02f)
        val top0 = body(topY)
        val hx = top0.shoulderMid().x - o.lean + ahead
        val pole = when (o.grip) { Grip.CLOSE -> v(-0.25, -1, 0.15); Grip.WIDE -> v(-0.3, -0.5, 1); Grip.NORMAL -> v(-0.35, -0.9, 0.6) }
        fun withHands(p: Pose): Pose {
            var q = p.copy(elbowPole = pole, nod = 5f)
            q = q.handsAt(hx, hy, w)
            if (o.archer) q = q.copy(handL = v(hx, hy, q.sideZ(-1) * 0.62f))
            if (o.oneArm) q = q.copy(handL = q.local(v(-0.12, 0.05, -0.2)), elbowPoleL = v(-1, 0, 0.3))
            return q
        }
        val top = withHands(top0)
        val bottom = withHands(body(botY).let { if (o.archer) it.shift(v(0, 0, if (o.rings) 0.09 else 0.13)) else it })
        val props = buildList {
            if (o.grip == Grip.CLOSE && !o.rings) add(Prop.Gear(Kit.DIAMOND))
            add(Prop.Floor)
            if (o.hands > 0f && !o.rings) add(Prop.Block(hx - 0.035f, hx + 0.45f, o.hands, legs = o.hands > 0.6f))
            if (o.feet > 0f) add(Prop.Block(-0.35f, 0.1f, o.feet))
            if (o.rings) add(Prop.Rings(hy, hx, w))
            if (o.wall) add(Prop.Wall(-0.085f))
        }
        val keys = when {
            o.negative -> listOf(key(top, "Lower slowly, 4 s", 0.4f, 4f), key(bottom, "Knees down, push back up", 0.4f, 1.2f))
            o.explosive -> listOf(key(top, "Lower, 1.5 s", 0.4f, 1.5f, Ease.IN_OUT), key(bottom, "Push hard so your hands leave the floor", 0.1f, 0.35f, Ease.OUT),
                key(top.up(0.16f).arms { s -> hand(s) + v(0, 0.16) }, "Land soft", 0.05f, 0.35f, Ease.IN))
            else -> rep(top, bottom, "Lower, 2 s", "Press up, 1 s")
        }
        val steps = buildList {
            add(when {
                o.rings -> "Hold the rings under your shoulders, low to the floor."
                o.hands > 0.6f -> "Hands on the edge of a sturdy table, a little wider than your shoulders."
                o.hands > 0f -> "Hands on a bench or step, a little wider than your shoulders."
                o.grip == Grip.CLOSE -> "Hands close together under your chest."
                o.grip == Grip.WIDE -> "Hands wide, about one and a half times your shoulder width."
                o.oneArm -> "One hand under your chest, feet wide for balance, the other hand on your back."
                o.archer -> "One hand under your shoulder, the other far out to the side."
                else -> "Hands on the floor, just wider than your shoulders, fingers forward."
            })
            if (o.lean > 0f) add("Lean your shoulders forward past your hands and keep them there the whole time.")
            add(if (o.knees) "Knees on the floor, body straight from knees to head." else "Body in one straight line from heels to head. Squeeze your bum and brace your stomach.")
            if (o.feet > 0f) add("Feet up on the bench behind you.")
            if (o.wall) add("Soles flat against the wall behind you.")
            add(if (o.archer) "Lower toward the bent arm while the side arm stays straight." else "Lower for two seconds until your chest is a fist from the surface. Elbows go back at about forty-five degrees, not straight out.")
            if (o.explosive) add("Push up fast enough that your hands leave the floor, then land softly with bent elbows.")
            else add("Press back up until your arms are straight.")
        }
        return Motion(keys, props, steps, alternate = o.archer || o.oneArm)
    }

    fun wallPushUp(): Motion {
        val wall = 1.05f
        fun body(deg: Float): Pose {
            val th = rad(deg)
            val u = v(kotlin.math.cos(th), kotlin.math.sin(th))
            val pelvis = v(0, 0.075) + u * (Dims.LEG + Dims.HIP_DROP)
            return torso(pelvis, pelvis + u * TO_SH).copy(elbowPole = v(-0.3, -1, 0.6)).feet(v(0, 0.075, -0.1)).handsAt(wall - 0.06f, 1.32f, 0.26f)
        }
        val top = body(67f); val bottom = body(57f)
        return Motion(rep(top, bottom, "Lean in, 2 s", "Push away, 1 s"), listOf(Prop.Floor, Prop.Wall(wall)),
            listOf("Stand an arm's length from a wall.", "Hands on the wall at shoulder height, a bit wider than your shoulders.",
                "Body straight from heels to head, heels down.", "Bend your elbows and bring your chest close to the wall.", "Push back until your arms are straight."), view = 30f)
    }

    // ------------------------------------------------------------------ dips

    enum class DipKind { BARS, RINGS, BENCH, CHAIRS, FLOOR }

    /** [legs] in front: straight for an L-sit dip, tucked, or one raised on the floor. */
    enum class DipLegs { BACK, L, TUCK, ONE }

    fun dip(kind: DipKind, mode: Mode = Mode.REPS, legsAre: DipLegs = DipLegs.BACK): Motion {
        val props = mutableListOf<Prop>(Prop.Floor)
        val (top, bottom) = when (kind) {
            DipKind.BARS, DipKind.RINGS, DipKind.CHAIRS -> {
                val bar = if (kind == DipKind.CHAIRS) 0.48f else 1.2f
                val w = if (kind == DipKind.CHAIRS) 0.34f else 0.29f
                val wy = bar + 0.07f
                if (kind == DipKind.BARS) props += Prop.Dips(bar, w)
                if (kind == DipKind.RINGS) props += Prop.Rings(wy, 0f, w)
                if (kind == DipKind.CHAIRS) { props += Prop.Block(-0.2f, 0.2f, bar, -0.67f, -0.27f); props += Prop.Block(-0.2f, 0.2f, bar, 0.27f, 0.67f) }
                val sTop = wy + 0.54f
                fun at(sy: Float, lean: Float): Pose {
                    val sh = v(0.0, sy)
                    val pelvis = sh + v(-kotlin.math.sin(rad(lean)), -kotlin.math.cos(rad(lean))) * TO_SH
                    val p = torso(pelvis, sh).copy(elbowPole = v(-1, 0, 0.12))
                    val legs = if (kind == DipKind.CHAIRS) p.legs { s -> v(0.62, 0.075, sideZ(s) * 0.11f) }.copy(kneePole = v(0.4, 1, 0))
                        else when (legsAre) {
                            DipLegs.L -> p.legsDir(v(1, 0.05))
                            DipLegs.TUCK -> p.legs { s -> hip(s) + v(0.34, -0.36) }.copy(kneePole = v(1, 1, 0))
                            else -> p.legs { s -> hip(s) + v(-0.38, -0.7, 0) }.copy(kneePole = v(1, -0.3, 0))
                        }
                    return legs.handsAt(0f, wy, w)
                }
                at(sTop, 4f) to at(wy + if (kind == DipKind.CHAIRS) 0.28f else 0.24f, if (kind == DipKind.CHAIRS) 12f else 24f)
            }
            DipKind.BENCH, DipKind.FLOOR -> {
                val surf = if (kind == DipKind.BENCH) 0.45f else 0f
                if (kind == DipKind.BENCH) props += Prop.Block(-0.85f, -0.24f, surf)
                val wy = surf + FW
                fun at(sy: Float): Pose {
                    val sh = v(-0.17, sy)
                    val p = torso(sh + v(0.04, -TO_SH), sh).copy(elbowPole = v(-1, 0, 0.15))
                    return p.handsAt(-0.27f, wy, 0.27f).legs { s -> v(if (kind == DipKind.FLOOR) 0.5f else 0.62f, 0.075f, s * 0.12f) }
                }
                if (kind == DipKind.FLOOR) {
                    // Crab-style: hips up with arms straight, then bend the elbows and lower the hips toward the floor.
                    fun floor(pel: V, sy: Float) = torso(pel, v(-0.17, sy)).copy(elbowPole = v(-1, 0, 0.15))
                        .handsAt(-0.24f, wy, 0.22f).legs { s -> if (legsAre == DipLegs.ONE && s < 0) legAlong(s, v(1, 0.45)) else v(0.5f, 0.075f, s * 0.12f) }
                    floor(v(0.13, 0.30), wy + 0.52f) to floor(v(0.2, 0.13), wy + 0.31f)
                } else at(wy + 0.53f) to at(wy + 0.25f)
            }
        }
        val keys = when (mode) {
            Mode.HOLD -> hold(top, "Arms straight, shoulders pushed down. Hold.")
            Mode.NEGATIVE -> listOf(key(top, "Lower slowly, 4 s", 0.4f, 4f), key(bottom, "Step or jump back to the top", 0.3f, 1.2f))
            else -> rep(top, bottom, "Lower, 2 s", "Press up, 1 s")
        }
        val steps = buildList {
            add(when (kind) {
                DipKind.BARS -> "Hold the bars and lock your arms, shoulders pushed down away from your ears."
                DipKind.RINGS -> "Hold the rings at your sides with straight arms. Keep them still and close to your body."
                DipKind.CHAIRS -> "Two sturdy chairs either side of you, backs to the wall so they can't slide. Hands on the seats."
                DipKind.BENCH -> "Sit on the edge of a bench, hands beside your hips, fingers forward. Slide off so your weight is on your hands."
                DipKind.FLOOR -> "Sit on the floor, hands behind your hips, fingers toward you. Lift your hips."
            })
            if (mode == Mode.HOLD) add("Stay tall, chest up, and hold.")
            else {
                add("Bend your elbows straight back, not out, and lower until your upper arms are about level with the floor.")
                if (kind == DipKind.BARS || kind == DipKind.RINGS) add("Lean forward a little as you go down.")
                add("Press back up until your arms are straight. Stop if the front of your shoulder pinches.")
            }
        }
        return Motion(keys, props, steps, view = if (kind == DipKind.BENCH || kind == DipKind.FLOOR) -40f else -30f, alternate = legsAre == DipLegs.ONE)
    }

    enum class Mode { REPS, NEGATIVE, HOLD }

    // ------------------------------------------------------------------ pull-ups and hangs

    enum class PullGrip { OVER, UNDER, WIDE, NARROW }
    enum class PullKind { REPS, NEGATIVE, SCAP, ARCH_HANG, DEAD_HANG, ARCHER, L_SIT, CHEST, MUSCLE_UP, KNEE_RAISE, LEG_RAISE, TOES_TO_BAR, ROPE, MONKEY }

    private const val BAR = 2.3f

    fun pullUp(kind: PullKind, grip: PullGrip = PullGrip.OVER, rings: Boolean = false, oneArm: Boolean = false): Motion {
        val w = when (grip) { PullGrip.OVER -> 0.28f; PullGrip.UNDER -> 0.17f; PullGrip.WIDE -> 0.42f; PullGrip.NARROW -> 0.155f }.let { if (kind == PullKind.ARCHER) 0.55f else if (kind == PullKind.MUSCLE_UP) maxOf(it, 0.33f) else it }
        val wy = BAR - 0.05f
        val dz = w - Dims.SHOULDER_W
        val hangY = wy - sqrt(Dims.ARM * Dims.ARM - dz * dz) * 0.995f
        val pole = if (grip == PullGrip.UNDER) v(0.9, -1, 0.25) else v(0.15, -1, 0.9)
        fun body(sy: Float, lean: Float = 0f, x: Float = 0f): Pose {
            val sh = v(x, sy)
            val pelvis = sh + v(kotlin.math.sin(rad(lean)), -kotlin.math.cos(rad(lean))) * TO_SH
            return torso(pelvis, sh).copy(elbowPole = pole, underhand = grip == PullGrip.UNDER).handsAt(0f, wy, w)
                // One arm: the body hangs under the working hand, the other rests by the hip.
                .let { if (oneArm) it.shift(v(0, 0, -0.16)).copy(handR = v(0, wy, 0.06), handL = it.local(v(0.02, 0.10, -0.46)), elbowPoleL = v(-1, 0, 0.6)) else it }
        }
        fun Pose.hangLegs() = legsDir(v(0.08, -1))
        val hang = body(hangY).hangLegs()
        val top = body(BAR - if (rings) 0.24f else 0.2f, 8f, -0.1f).hangLegs().copy(nod = -10f)
        val props = mutableListOf<Prop>(Prop.Floor, if (rings) Prop.Rings(wy, 0f, w, if (kind == PullKind.MUSCLE_UP) 3.1f else 2.6f) else Prop.Bar(BAR))
        val steps = mutableListOf(
            when (grip) {
                PullGrip.UNDER -> "Hang from the bar with palms facing you, hands shoulder-width."
                PullGrip.WIDE -> "Hang from the bar with hands wide, palms away."
                PullGrip.NARROW -> "Hang from the bar with hands close together, palms away."
                PullGrip.OVER -> "Hang from the bar with palms away, hands a bit wider than your shoulders."
            },
        )
        val keys: List<Key> = when (kind) {
            PullKind.DEAD_HANG -> { steps += "Let your body hang long, but keep a little tension in your shoulders."; steps += "Breathe and hold."; hold(hang, "Hang. Breathe.", 0.008f) }
            PullKind.SCAP -> {
                steps += "Keep your arms straight the whole time."; steps += "Pull your shoulders down and back, lifting your body a few centimetres. Then let them rise again."
                rep(hang, hang.up(0.07f).copy(arch = 0.2f, pitch = -4f), "Shoulders down", "Let them rise", 1f, 1f, 0.4f, 0.8f)
            }
            PullKind.ARCH_HANG -> {
                steps += "Pull your shoulders down and back and push your chest up toward the bar."; steps += "Arms stay straight. Hold the arch."
                hold(body(hangY + 0.06f, -22f, -0.05f).copy(arch = 0.7f).legsDir(v(-0.25, -1)), "Chest up, arms straight. Hold.")
            }
            PullKind.NEGATIVE -> {
                steps += "Jump or step up so your chin is over the bar."; steps += "Lower yourself as slowly as you can, about four seconds, all the way to straight arms."
                listOf(key(top, "Lower slowly, 4 s", 0.5f, 4f), key(hang, "Step back up to the top", 0.5f, 0.9f))
            }
            PullKind.ARCHER -> {
                steps += "Pull toward one hand while the other arm stays nearly straight along the bar."; steps += "Lower under control and switch sides each rep."
                rep(hang, body(BAR - 0.25f, 8f, -0.08f).shift(v(0, 0, 0.2)).hangLegs(), "Pull to one side, 1 s", "Lower, 2 s", 1f, 2f)
            }
            PullKind.L_SIT -> {
                steps += "Lift your straight legs in front of you to make an L and keep them there."; steps += "Pull up until your chin clears the bar, then lower slowly."
                val l = { p: Pose -> p.legsDir(p.frame.f * 1f + v(0, 0.05)) }
                rep(l(hang), l(top), "Pull up, 1 s", "Lower, 2 s", 1f, 2f)
            }
            PullKind.KNEE_RAISE, PullKind.LEG_RAISE, PullKind.TOES_TO_BAR -> {
                val raised = when (kind) {
                    PullKind.KNEE_RAISE -> hang.copy(arch = -0.5f).legs { s -> hip(s) + v(0.40, -0.12) }.copy(kneePole = v(0.6, 1, 0.05))
                    PullKind.LEG_RAISE -> hang.copy(arch = -0.5f).legsDir(v(1, 0.05))
                    // The body leans back under the bar, so the legs come up in front of it.
                    else -> body(wy - 0.52f, 50f, -0.17f).copy(arch = -0.6f, nod = 15f).legs { s -> v(0.07, wy, sideZ(s) * (if (oneArm) 0.11f else 0.075f)) }.copy(kneePole = v(0.3, 1, 0))
                }
                steps += when (kind) {
                    PullKind.KNEE_RAISE -> "Bring your knees up to your chest without swinging."
                    PullKind.LEG_RAISE -> "Keep your legs straight and lift them until they are level with the floor."
                    else -> "Keep your legs straight and lift them all the way until your toes touch the bar."
                }
                steps += "Lower them slowly. If you start to swing, pause before the next one."
                rep(hang, raised, "Lift, 1 s", "Lower, 2 s", 1f, 2f)
            }
            PullKind.MUSCLE_UP -> {
                val high = body(BAR - 0.34f, 6f, -0.18f).hangLegs().copy(elbowPole = v(-0.4, -1, 0.8))
                val wide = grip == PullGrip.WIDE
                val over = body(BAR + 0.27f, -24f, 0.06f).copy(elbowPole = if (wide) v(-0.7, 0.1, 1) else v(-0.7, -0.5, 0.7)).legsDir(v(-0.1, -1)).handsAt(0f, BAR + 0.07f, w)
                // Shoulders level with the bar pass behind it, not through the hands.
                val turn = body(BAR + 0.02f, 4f, if (wide) -0.14f else -0.29f).hangLegs().copy(elbowPole = if (wide) v(-0.6, -0.6, 1) else v(-0.6, -0.9, 0.7)).handsAt(0f, BAR + 0.02f, w)
                val support = body(BAR + 0.07f + sqrt(Dims.ARM * Dims.ARM - dz * dz) * 0.985f, -8f, 0.02f).copy(elbowPole = v(-1, 0, 0.3)).legsDir(v(-0.05, -1)).handsAt(0f, BAR + 0.07f, w)
                steps += "Pull hard and high, aiming the bar at your lower chest."; steps += "At the top, lean forward over the bar and turn your wrists over it."
                steps += "Press down to straight arms above the bar, then lower back under control."
                listOf(key(hang, "Pull high and fast", 0.5f, 0.8f), key(high, "Lean over the bar", 0.05f, 0.25f), key(turn, "Lean over the bar", 0f, 0.25f), key(over, "Press up to straight arms", 0f, 0.7f),
                    key(support, "Lower back down, 3 s", 0.6f, 3f))
            }
            PullKind.ROPE -> {
                props[1] = Prop.Pole(0f, rope = true)
                steps.clear(); steps += "Grab the rope with both hands, one above the other."; steps += "Pull, then reach the lower hand above the top one, and repeat."; steps += "Climb down hand under hand. Never slide."
                // The rope runs in front of the face, not through it.
                val low = wy - 0.44f
                val a = body(low, 0f, -0.26f).copy(elbowPole = pole).arms { s -> v(0, if (s < 0) wy else wy - 0.38f, sideZ(s) * 0.05f) }.hangLegs()
                val b = body(low + 0.20f, 0f, -0.26f).copy(elbowPole = pole).arms { s -> v(0, if (s < 0) wy - 0.12f else wy + 0.12f, sideZ(s) * 0.05f) }.hangLegs()
                listOf(key(a, "Pull", 0.2f, 1f), key(b, "Reach higher", 0.2f, 1f))
            }
            PullKind.MONKEY -> {
                props[1] = Prop.Bar(BAR, 0f, posts = false); props += Prop.Bar(BAR, 0.4f, posts = false)
                steps.clear(); steps += "Hang from one rung with both hands."; steps += "Swing a little and reach forward to the next rung with one hand, then bring the other across."
                val a = hang.copy(roll = 0f).arms { s -> v(if (s < 0) 0f else 0.4f, wy, sideZ(s) * 0.17f) }
                val b = hang.shift(v(0.2, 0)).arms { s -> v(0.4f, wy, sideZ(s) * 0.17f) }
                listOf(key(a, "Reach to the next rung", 0.3f, 1f), key(b, "Bring the other hand", 0.3f, 1f))
            }
            PullKind.CHEST -> {
                steps += "Pull higher than usual until your chest touches the bar."; steps += "Lower under control to straight arms."
                rep(hang, body(BAR - 0.32f, 12f, -0.14f).hangLegs().copy(nod = -20f, arch = 0.3f), "Pull to chest, 1 s", "Lower, 2 s", 1f, 2f)
            }
            PullKind.REPS -> {
                steps += "Start from straight arms. Pull your shoulders down first, then pull until your chin is over the bar."
                steps += "Lower for two seconds all the way to straight arms. No kicking."
                rep(hang, top, "Pull up, 1 s", "Lower, 2 s", 1f, 2f)
            }
        }
        return Motion(keys, props, steps, view = -32f, tilt = 4f, alternate = kind == PullKind.ARCHER || oneArm)
    }

    // ------------------------------------------------------------------ rows

    enum class RowKind { BAR, TABLE, RINGS, TOWEL, CURL }

    /** [steep] 0 = body nearly flat under the bar, 1 = nearly upright. */
    fun row(kind: RowKind, steep: Float = 0.3f, archer: Boolean = false, oneArm: Boolean = false, hold: Boolean = false): Motion {
        if (kind == RowKind.TOWEL) return towelRow(steep, archer, oneArm)
        val bar = when (kind) { RowKind.TABLE, RowKind.CURL -> 0.75f; else -> 1.0f + steep * 0.5f }
        val wy = bar - 0.05f
        val w = if (archer) 0.55f else if (oneArm) 0.17f else 0.27f
        val pole = if (kind == RowKind.CURL) v(0.1, -1, 0.15) else v(-1, -0.2, 0.7)
        fun body(sy: Float, ax: Float): Pose = line(ax, 0.08f, sy, faceUp = true).let { p ->
            val q = p.straightLegs().copy(elbowPole = pole, underhand = kind == RowKind.CURL).handsAt(0f, wy, w)
            if (oneArm) q.copy(handL = q.local(v(0.1, 0.1, -0.15))) else q
        }
        val hangSy = wy - Dims.ARM * 0.99f
        val len = Dims.LEG + Dims.HIP_DROP + TO_SH
        val ax = -sqrt((len * len - (hangSy - 0.08f) * (hangSy - 0.08f)).coerceAtLeast(0.1f))
        val bottom = body(hangSy, ax)
        val top = body(wy - (if (kind == RowKind.CURL) 0.3f else 0.17f), ax).let { if (archer) it.shift(v(0, 0, -0.15)) else it }
        val props = mutableListOf<Prop>(Prop.Floor)
        when (kind) {
            RowKind.TABLE, RowKind.CURL -> props += Prop.Block(-0.05f, 0.85f, bar, -0.45f, 0.45f, legs = true)
            RowKind.RINGS -> props += Prop.Rings(wy, 0f, w)
            else -> props += Prop.Bar(bar)
        }
        val steps = listOf(
            when (kind) {
                RowKind.TABLE -> "Lie under a sturdy table and grip its edge, hands shoulder-width."
                RowKind.CURL -> "Lie under a table and hold its edge with palms facing you."
                RowKind.RINGS -> "Hold the rings and walk your feet forward until you hang back at an angle."
                else -> "Hang under a low bar with straight arms, heels on the floor."
            },
            "Body straight from heels to head. Squeeze your bum so your hips don't sag.",
            if (kind == RowKind.CURL) "Keep your elbows pointing at your feet and curl your forehead toward your hands." else "Pull your chest to your hands, elbows back past your body. Squeeze your shoulder blades together.",
            "Lower for two seconds until your arms are straight.",
        ) + if (archer) listOf("Pull toward one hand while the other arm stays straight to the side.") else emptyList()
        val keys = if (hold) hold(top, "Chest to the bar. Hold.") else rep(bottom, top, "Pull, 1 s", "Lower, 2 s", 1f, 2f)
        return Motion(keys, props, steps, view = -38f, alternate = archer || oneArm)
    }

    /** A towel looped round a door handle (or a pole), leaning back from it. */
    private fun towelRow(steep: Float, archer: Boolean, oneArm: Boolean): Motion {
        val door = 0.62f
        fun body(lean: Float, reach: Float): Pose {
            val feet = v(0.3, 0.075)
            val th = rad(90f + lean)
            val u = v(kotlin.math.cos(th), kotlin.math.sin(th))
            val pelvis = feet + u * (Dims.LEG + Dims.HIP_DROP)
            val p = torso(pelvis, pelvis + u * TO_SH).copy(elbowPole = v(-1, -0.3, 0.6)).feet(v(0.3, 0.075, -0.1))
            val sh = p.shoulderMid()
            // Pulled in, the hands come to the chest, above the belly.
            val toward = (v(door, if (reach < 0.45f) 1.36 else 1.05) - sh).norm()
            return p.arms { s -> sh + toward * reach + v(0, 0, sideZ(s) * (if (oneArm && s < 0) 0f else 0.13f)) }
                .let { if (oneArm) it.copy(handL = it.local(v(0.02, 0.10, -0.43)), elbowPoleL = v(-0.6, 0, 1)) else it }
        }
        val lean = 20f + (1 - steep) * 18f
        val bottom = body(lean, Dims.ARM * 0.98f); val top = body(lean - 12f, 0.36f)
        return Motion(rep(bottom, top, "Pull yourself in, 1 s", "Lean back, 2 s", 1f, 2f),
            listOf(Prop.Floor, Prop.Door(door, 1.05f)),
            listOf("Loop a towel round both handles of a closed door, or round a solid post.", "Hold both ends, feet close to the door, and lean back with straight arms.",
                "Keep your body straight and pull your chest to your hands.", "Lean back slowly until your arms are straight.", "The more you lean back, the harder it gets."),
            view = 28f, alternate = archer || oneArm)
    }

    // ------------------------------------------------------------------ overhead

    data class Pike(val feet: Float = 0f, val knees: Boolean = false, val wall: Boolean = false, val partial: Boolean = false)

    fun pike(o: Pike): Motion {
        val hands = v(0.0, FW)
        val hipH = if (o.feet > 0f) 0.98f + o.feet * 0.3f else 0.84f
        fun body(shY: Float, shX: Float): Pose {
            val pelvis = v(-0.46, hipH)
            val p = torso(pelvis, v(shX, shY)).copy(elbowPole = v(0, -1, 0.45), nod = -10f)
            val legs = when {
                o.knees -> p.legs { s -> v(-0.55, 0.06, sideZ(s) * 0.1f) }.copy(kneePole = v(0, -1, 0))
                else -> p.legs { s -> v(if (o.feet > 0f) -0.98f else -0.93f, o.feet + (if (o.feet > 0f) 0.105f else 0.08f), sideZ(s) * 0.1f) }
            }
            return legs.handsAt(hands.x, hands.y, 0.24f)
        }
        val top = body(0.6f, -0.12f)
        val bottom = body(if (o.partial) 0.42f else 0.3f, 0.0f)
        val props = mutableListOf<Prop>(Prop.Floor)
        if (o.feet > 0f) props += Prop.Block(-1.25f, -0.75f, o.feet)
        return Motion(rep(top, bottom, "Lower your head, 2 s", "Press up, 1 s"), props,
            listOf(
                if (o.knees) "Start on your knees with hands on the floor and hips high." else if (o.feet > 0f) "Feet up on a bench, hands on the floor, hips high so your body makes an upside-down V." else "Hands and feet on the floor, hips high, so your body makes an upside-down V.",
                "Bend your elbows and lower the top of your head toward the floor, just in front of your hands.",
                "Elbows go back, not out. Keep your hips high.",
                "Press back up until your arms are straight.",
            ), view = -25f)
    }

    enum class Hs { WALL_PLANK, WALL_HEADSTAND, WALL, FREE, HSPU_WALL, HSPU_FREE, HEADSTAND_PU, ONE_ARM, RING }

    fun handstand(kind: Hs): Motion {
        val props = mutableListOf<Prop>(Prop.Floor)
        val wallX = 0.24f
        val w = 0.24f
        fun inverted(shY: Float, lean: Float = 0f): Pose {
            val sh = v(0, shY)
            val p = torso(sh + v(kotlin.math.sin(rad(lean)), TO_SH), sh).copy(elbowPole = v(0.6, 0.2, 0.7))
            return p.handsAt(0f, FW, w)
        }
        val keys: List<Key>
        val steps: MutableList<String>
        when (kind) {
            Hs.WALL_PLANK -> {
                props += Prop.Wall(-1.31f)
                val q = torso(v(-0.54, 0.86), v(-0.09, 0.63)).copy(elbowPole = v(-0.3, -0.9, 0.5)).handsAt(0f, FW, w)
                    .legs { s -> v(-1.23, 1.02, sideZ(s) * 0.1f) }.copy(toeL = v(-1.26, 1.18, -0.1), toeR = v(-1.26, 1.18, 0.1))
                keys = hold(q, "Push the floor away. Hold."); steps = mutableListOf("Start in a push-up position with your feet against a wall.", "Walk your feet up the wall and your hands closer, until your body is at an angle.", "Push the floor away with straight arms and hold.");
            }
            Hs.WALL_HEADSTAND, Hs.HEADSTAND_PU -> {
                if (kind == Hs.WALL_HEADSTAND) props += Prop.Wall(wallX + 0.02f)
                // Hands and head make a triangle, hands in front of the face.
                val pole = v(0.7, -1, 0.35)
                val top = torso(v(0.0, 0.62 + TO_SH + 0.08), v(-0.02, 0.60)).copy(elbowPole = pole).handsAt(-0.2f, FW, 0.24f).legsDir(v(0.05, 1))
                val head = torso(v(0.0, 0.34 + TO_SH + 0.08), v(-0.02, 0.34)).copy(elbowPole = pole).handsAt(-0.2f, FW, 0.24f).legsDir(v(if (kind == Hs.WALL_HEADSTAND) 0.16 else 0.05, 1))
                if (kind == Hs.HEADSTAND_PU) {
                    keys = rep(head, top, "Press up, 1.5 s", "Lower to your head, 2 s", 1.5f, 2f)
                    steps = mutableListOf("Start in a headstand with your hands and head in a triangle.", "Press up until your arms are straight.", "Lower until the top of your head touches down again.")
                } else {
                    keys = hold(head, "Weight on your hands and head. Hold.")
                    steps = mutableListOf("Make a triangle with your hands and the top of your head, a hand's length from the wall.", "Walk your feet in and lift your legs up to rest on the wall.", "Push into your hands so your neck isn't taking all the weight.")
                }
            }
            Hs.WALL, Hs.FREE, Hs.ONE_ARM, Hs.RING -> {
                if (kind == Hs.WALL) props += Prop.Wall(wallX + 0.07f)
                if (kind == Hs.RING) props += Prop.Rings(FW + 0.08f, 0f, w, 2.9f)
                var p = inverted(FW + 0.548f).legsDir(v(if (kind == Hs.WALL) 0.26f else 0f, 1f))
                if (kind == Hs.RING) p = inverted(FW + 0.08f + 0.548f).legsDir(v(0, 1)).handsAt(0f, FW + 0.08f, w)
                if (kind == Hs.ONE_ARM) p = p.shift(v(0, 0, -0.1)).copy(roll = 6f, handR = p.local(v(0.0, 0.2, 0.55)))
                    .legs { s -> legAlong(s, v(0, 1, sideZ(s) * 0.45f)) }
                keys = hold(p, if (kind == Hs.WALL) "Stack up straight. Hold." else "Balance with your fingers. Hold.", 0.006f)
                steps = when (kind) {
                    Hs.WALL -> mutableListOf("Hands on the floor a hand's width from the wall.", "Kick up so your heels rest on the wall.", "Arms locked, push the floor away, squeeze your legs together and look at the floor between your hands.")
                    Hs.RING -> mutableListOf("Hold low rings and kick up with straight arms.", "Turn your hands out a little and keep the rings close to your body.", "Hold, keeping the rings steady.")
                    Hs.ONE_ARM -> mutableListOf("From a straddle handstand, shift your weight over one hand.", "Lift the other hand slowly, fingers first.", "Keep your shoulder pushing hard into the floor.")
                    else -> mutableListOf("Kick up into a handstand away from the wall.", "Arms locked, shoulders pushing up toward your ears, body in one line.", "Balance with your fingers: press them down if you tip over, ease off if you fall back.")
                }
            }
            Hs.HSPU_WALL, Hs.HSPU_FREE -> {
                val free = kind == Hs.HSPU_FREE
                if (!free) props += Prop.Wall(wallX + 0.07f)
                val top = inverted(FW + 0.548f).legsDir(v(if (free) 0.0 else 0.26, 1))
                val bottom = inverted(FW + 0.3f, 6f).legsDir(v(if (free) 0.0 else 0.20, 1)).copy(elbowPole = v(0.7, 0, 0.6))
                keys = rep(top, bottom, "Lower, 2 s", "Press up, 1.5 s", 2f, 1.5f)
                steps = mutableListOf(if (free) "Kick up into a handstand and find your balance." else "Kick up into a handstand with your heels on the wall.", "Lower slowly until your head touches the floor, elbows going forward and a little out.", "Press back up to straight arms.")
            }
        }
        // Seen from the side that leaves the wall behind the figure.
        val wall = kind == Hs.WALL || kind == Hs.WALL_HEADSTAND || kind == Hs.HSPU_WALL
        return Motion(keys, props, steps, view = if (wall) 35f else -35f, alternate = kind == Hs.ONE_ARM)
    }

    // ------------------------------------------------------------------ static skills

    enum class Shape { TUCK, ADV_TUCK, ONE_LEG, STRADDLE, FULL }

    /** Legs for a horizontal body in a given lever shape. */
    private fun Pose.leverLegs(shape: Shape): Pose = when (shape) {
        Shape.TUCK -> tucked()
        Shape.ADV_TUCK -> legs { s -> hip(s) - frame.u * 0.35f + frame.f * 0.12f }.copy(kneePole = v(-0.6, -0.4, 0.1))
        Shape.ONE_LEG -> legs { s -> if (s < 0) hip(s) - frame.u * 0.35f + frame.f * 0.12f else legAlong(s, -frame.u) }.copy(kneePole = v(-0.6, -0.4, 0.1))
        Shape.STRADDLE -> legs { s -> legAlong(s, -frame.u + frame.r * (0.75f * s)) }
        Shape.FULL -> legs { s -> legAlong(s, -frame.u) }
    }

    private fun shapeWords(shape: Shape) = when (shape) {
        Shape.TUCK -> "Pull your knees tight to your chest."
        Shape.ADV_TUCK -> "Knees bent, but your back flat and hips pushed out level with your shoulders."
        Shape.ONE_LEG -> "One leg straight, the other tucked."
        Shape.STRADDLE -> "Legs straight and wide apart."
        Shape.FULL -> "Legs straight and together, body in one line."
    }

    fun frontLever(shape: Shape, rows: Boolean = false): Motion {
        val wy = BAR - 0.05f
        val sh = v(-0.16, wy - 0.52f)
        val p = torso(sh - v(TO_SH, 0), sh, faceUp = true).copy(elbowPole = v(1, 0, 0.3)).handsAt(0f, wy, 0.28f).leverLegs(shape)
        val keys = if (rows) {
            val up = torso(v(-0.4, wy - 0.21f), v(0.02, wy - 0.21f), faceUp = true).copy(elbowPole = v(-1, -0.3, 0.6)).handsAt(0f, wy, 0.28f).leverLegs(shape)
            rep(p, up, "Row your chest to the bar, 1 s", "Lower to straight arms, 2 s", 1f, 2f)
        } else hold(p, "Arms straight, body level. Hold.", 0.006f)
        return Motion(keys, listOf(Prop.Floor, Prop.Bar(BAR)),
            listOf("Hang from the bar with straight arms.", "Push the bar down toward your hips and lean back until your body is level with the floor, facing up.", shapeWords(shape),
                if (rows) "Row your chest up to the bar, keeping your body level, then lower." else "Squeeze your shoulder blades down and hold. Keep your arms locked."), view = -30f, tilt = 6f)
    }

    /** Upside down on straight arms, body in one line. */
    fun invertedHang(): Motion {
        val wy = BAR - 0.05f
        val p = Pose(pelvis = v(-0.02, wy - 0.54f + TO_SH), pitch = -178f, elbowPole = v(0, -1, 0.4)).handsAt(0f, wy, 0.28f).legsDir(v(0, 1))
        return Motion(hold(p, "Body straight, upside down. Hold.", 0.006f), listOf(Prop.Floor, Prop.Rings(wy, 0f, 0.28f)),
            listOf("Hang from rings with straight arms.", "Tuck your knees, roll back until you are upside down, then straighten your legs to the ceiling.", "Squeeze your legs together, look at the floor and hold. Tuck and roll back down slowly."), view = -30f)
    }

    fun backLever(shape: Shape, skinTheCat: Boolean = false, onlyGerman: Boolean = false, folded: Shape = Shape.TUCK): Motion {
        val wy = BAR - 0.05f
        if (skinTheCat || onlyGerman) {
            val hang = torso(v(0, wy - 0.55f - TO_SH), v(0, wy - 0.55f)).handsAt(0f, wy, 0.28f).legsDir(v(0, -1))
            /** Turned [back] degrees backwards from hanging, on straight arms. */
            fun turned(back: Float, sh: V): Pose {
                val u = v(-kotlin.math.sin(rad(back)), kotlin.math.cos(rad(back)))
                return Pose(pelvis = sh - u * TO_SH, pitch = -back, elbowPole = v(0, -1, 0.4)).handsAt(0f, wy, 0.28f)
            }
            /** Tucked, half tucked or piked with straight legs. */
            fun Pose.fold() = when (folded) {
                Shape.TUCK -> tucked()
                Shape.ADV_TUCK -> legs { s -> hip(s) + frame.f * 0.42f - frame.u * 0.36f }.copy(kneePole = v(0.3, 1, 0))
                else -> legsDir(frame.f * 0.95f + frame.u * 0.28f)
            }
            val front = turned(85f, v(-0.10, wy - 0.53f)).fold()
            val inverted = turned(178f, v(0.02, wy - 0.54f)).fold()
            val behind = turned(222f, v(0.08, wy - 0.53f)).fold()
            // Hips folded, feet hanging to the floor, arms behind the back.
            val german = turned(252f, v(0.12, wy - 0.52f)).legsDir(v(-0.05, -1)).copy(kneePole = v(0.5, 1, 0))
            val lift = "Tuck and lift your knees through"; val under = "Lower your hips behind you, 2 s"; val home = "Come back through"
            val keys = if (onlyGerman) hold(german, "Shoulders open. Hold.") else listOf(
                key(hang, lift, 0.4f, 1.1f), key(front, lift, 0f, 0.8f), key(inverted, under, 0.2f, 0.9f), key(behind, under, 0f, 1f),
                key(german, home, 0.6f, 1f), key(behind, home, 0f, 0.9f), key(inverted, home, 0.1f, 0.8f), key(front, home, 0f, 1.1f))
            return Motion(keys, listOf(Prop.Floor, Prop.Rings(wy, 0f, 0.28f)),
                listOf("Hang from the bar or rings.", "Tuck your knees and roll them up through your arms until you are upside down.", "Slowly lower your hips down behind you as far as your shoulders allow.", "Come back the same way. Go slowly the first few times."), view = -30f)
        }
        val sh = v(0.16, wy - 0.5f)
        val p = torso(sh - v(TO_SH, 0), sh).copy(elbowPole = v(0, 1, 0.3)).handsAt(0f, wy, 0.28f).leverLegs(shape)
        return Motion(hold(p, "Arms straight, body level. Hold.", 0.006f), listOf(Prop.Floor, Prop.Bar(BAR)),
            listOf("Hang upside down, then lower your body behind you until it is level, facing the floor.", shapeWords(shape), "Arms straight and close to your body. Hold."), view = -30f, tilt = 6f)
    }

    fun planche(shape: Shape, rings: Boolean = false, pushUps: Boolean = false, lean: Boolean = false): Motion {
        val hy = FW + (if (rings) 0.12f else 0f)
        val props = mutableListOf<Prop>(Prop.Floor)
        if (rings) props += Prop.Rings(hy, 0.15f, 0.26f, 2.6f)
        if (lean) {
            val p = line(0f, 0.1f, hy + 0.5f).straightLegs().let { it.handsAt(it.shoulderMid().x - 0.25f, hy, 0.32f) }.copy(elbowPole = v(-0.3, -0.9, 0.6))
            return Motion(hold(p, "Lean forward over your hands. Hold."), props,
                listOf("Start at the top of a push-up with your fingers turned out a little.", "Lean your shoulders forward past your hands. Keep your arms locked.", "Round your upper back slightly and hold."))
        }
        val shY = if (shape == Shape.TUCK) 0.5f else 0.46f
        val sh = v(0.22, hy + shY)
        val hipUp = if (shape == Shape.TUCK) 0.1f else if (shape == Shape.ADV_TUCK) 0.02f else 0f
        val p = torso(sh + v(-TO_SH, hipUp), sh).copy(elbowPole = v(-0.3, -1, 0.4)).handsAt(0f, hy, 0.26f).leverLegs(shape).let {
            if (shape == Shape.TUCK) it.legs { s -> hip(s) + v(-0.08, -0.38) }.copy(kneePole = v(0, 1, 0)) else it
        }
        val keys = if (pushUps) {
            val low = torso(sh + v(-TO_SH - 0.05f, hipUp - 0.22f), sh + v(0.05, -0.24)).copy(elbowPole = v(-0.3, -0.3, 1)).handsAt(0f, hy, 0.26f).leverLegs(shape)
                .let { if (shape == Shape.TUCK) it.legs { s -> hip(s) + v(-0.14, -0.30) }.copy(kneePole = v(0, 1, 0)) else it }
            rep(p, low, "Lower, 2 s", "Press up, 1 s")
        } else hold(p, "Lean forward, arms locked. Hold.", 0.005f)
        return Motion(keys, props,
            listOf(if (rings) "Hold low rings, arms straight." else "Hands on the floor or parallettes, fingers turned out.", "Lean forward until your feet lift off the floor. Arms stay locked.", shapeWords(shape),
                if (pushUps) "Bend your arms to lower your whole body together, then press back up." else "Round your upper back slightly and push the floor away. Hold."))
    }

    fun frogStand(straightArms: Boolean = false, rings: Boolean = false): Motion {
        val hy = FW + if (rings) 0.12f else 0f
        // Straight arms hold the body higher. The knees rest outside the backs of the arms, the shins fold in behind.
        val up = hy - FW + if (straightArms) 0.07f else 0f
        val p = Pose(pelvis = v(-0.318, 0.58f + up), pitch = 95f, nod = -35f, elbowPole = if (straightArms) v(-1, 0, 0.6) else v(-0.4, -1, 0.7), kneePole = v(0.15, 0.28, 0.27))
            .handsAt(0.12f, hy, 0.24f).legs { s -> v(-0.42, 0.25f + up, sideZ(s) * 0.21f) }
        val props = mutableListOf<Prop>(Prop.Floor)
        if (rings) props += Prop.Rings(hy, 0.12f, 0.24f)
        return Motion(hold(p, "Weight forward on your hands. Hold.", 0.006f), props,
            listOf("Squat down and put your hands flat on the floor, shoulder-width.", "Rest your knees on the backs of your elbows.", "Lean forward until your feet float off the floor. Look slightly ahead and hold."))
    }

    fun elbowLever(): Motion {
        val p = torso(v(-0.2, 0.36), v(0.26, 0.38)).copy(pitch = 92f, elbowPole = v(-1, 0, 0.1)).handsAt(0f, FW, 0.12f).legsDir(v(-1, 0.04))
            .legs { s -> legAlong(s, v(-1, 0.04, sideZ(s) * 0.3f)) }
        return Motion(hold(p, "Balance on your elbows. Hold.", 0.005f), listOf(Prop.Floor),
            listOf("Hands on the floor close together, fingers pointing back or out.", "Dig your elbows into your stomach just above your hips.", "Lean forward and lift your legs until your body is level, balanced on your elbows."))
    }

    fun ironCross(maltese: Boolean = false): Motion {
        val top = 2.8f
        if (maltese) {
            val sh = v(0.2, 0.62)
            val p = torso(sh - v(TO_SH, 0), sh).copy(elbowPole = v(0, -1, 0)).arms { s -> shoulderMid() + v(-0.1, -0.2, sideZ(s) * 0.7f) }.leverLegs(Shape.FULL)
            return Motion(hold(p, "Arms wide, body level. Hold."), listOf(Prop.Floor, Prop.Rings(0.42f, 0.1f, 0.6f, top)),
                listOf("Support on the rings and lean forward like a planche.", "Spread your arms wide out to the sides while your body stays level.", "Hold with locked arms."))
        }
        val shY = 1.55f
        val p = torso(v(0, shY - TO_SH), v(0, shY)).copy(elbowPole = v(0, -1, 0)).arms { s -> shoulder(s) + v(0, 0.02, sideZ(s) * 0.54f) }.legsDir(v(0, -1))
        return Motion(hold(p, "Arms straight out. Hold.", 0.004f), listOf(Prop.Floor, Prop.Rings(shY + 0.02f, 0f, 0.73f, top)),
            listOf("Start in a support on the rings.", "Lower slowly with straight arms until they are straight out to your sides.", "Hold, pushing the rings down. Use bands or feet for help until you are strong enough."), view = -70f)
    }

    fun flag(shape: Shape, press: Boolean = false): Motion {
        // Side-on to a vertical pole: lying on the right side in the air, facing the camera.
        // The shoulders stay an arm's length from the pole, so neither arm crosses the body.
        fun at(roll: Float): Pose {
            val turned = Pose(yaw = -90f, roll = roll)
            return turned.copy(pelvis = v(-0.43, 1.15) - turned.frame.u * TO_SH, elbowPole = v(0, -1, -0.2)).arms { s -> v(-0.02, if (s > 0) 1.64 else 0.66, 0) }.let {
                when (shape) {
                    Shape.TUCK -> it.tucked()
                    Shape.STRADDLE -> it.legs { s -> legAlong(s, -frame.u + frame.f * (0.5f * s)) }
                    Shape.ADV_TUCK -> it.legs { s -> hip(s) - frame.u * 0.40f + frame.f * 0.30f }.copy(kneePole = v(1, 0, 0))
                    else -> it.legs { s -> legAlong(s, -frame.u) }
                }
            }
        }
        val p = at(-88f); val pose = at(-58f)
        return Motion(if (press) rep(pose, p, "Lift your legs up, 2 s", "Lower, 2 s", 2f, 2f) else hold(p, "Push with the bottom arm, pull with the top. Hold."),
            listOf(Prop.Floor, Prop.Pole(0f)),
            listOf("Grab a vertical pole with both hands, top hand overhand, bottom hand underhand, arms wide.", "Push hard with the bottom arm and pull with the top arm.", "Lift your body sideways until it is level. " + shapeWords(shape)), view = -12f)
    }

    // ------------------------------------------------------------------ fly and curl

    fun flye(rings: Boolean): Motion {
        val hy = if (rings) 0.2f else FW - 0.04f
        fun body(sy: Float, w: Float) = (if (rings) line(0f, 0.1f, sy).straightLegs() else line(0f, 0.06f, sy, pivot = Dims.THIGH + Dims.HIP_DROP).kneel()).copy(elbowPole = v(-0.2, 0.2, 1)).let { it.handsAt(it.shoulderMid().x, hy, w) }
        val top = body(hy + 0.54f, 0.24f)
        val bottom = body(hy + 0.25f, 0.62f)
        return Motion(rep(top, bottom, "Slide your hands apart, 2 s", "Pull them back together, 1 s"),
            if (rings) listOf(Prop.Floor, Prop.Rings(hy, 1.2f, 0.24f)) else listOf(Prop.Floor, Prop.Gear(Kit.HAND_TOWELS)),
            listOf(if (rings) "Hold low rings in a push-up position." else "Kneel with each hand on a towel or sock on a smooth floor.", "Arms almost straight, slide your hands out wide and lower your chest.", "Squeeze your chest to pull your hands back together under you."))
    }
}
