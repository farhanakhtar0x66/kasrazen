package app.kasrazen.figure

import app.kasrazen.figure.B.FW
import app.kasrazen.figure.B.TO_SH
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
import app.kasrazen.figure.B.line
import app.kasrazen.figure.B.rep
import app.kasrazen.figure.B.shift
import app.kasrazen.figure.B.shoulderMid
import app.kasrazen.figure.B.sideZ
import app.kasrazen.figure.B.straightLegs
import app.kasrazen.figure.B.torso
import app.kasrazen.figure.B.up
import kotlin.math.cos
import kotlin.math.sin

/** Running, swimming, martial arts, acrobatics, jumps and warm-ups. */
internal object Sport {
    private fun stand(w: Float = 0.11f) = Pose().feetAt(0f, Dims.ANKLE_H, w)

    // ------------------------------------------------------------------ running

    enum class Gait { JOG, RUN, SPRINT, HIGH_KNEES, BUTT_KICKS, A_SKIP, MARCH, CARIOCA, BOUNDS }

    /** Running on the spot: the legs and arms cycle; the body stays in frame. */
    fun run(g: Gait): Motion {
        val lean = when (g) { Gait.SPRINT -> 14f; Gait.BOUNDS -> 10f; Gait.JOG -> 4f; else -> 7f }
        val stride = when (g) { Gait.SPRINT -> 1.25f; Gait.JOG -> 0.75f; Gait.MARCH, Gait.HIGH_KNEES, Gait.BUTT_KICKS, Gait.A_SKIP -> 0.6f; else -> 1f }
        // Demo pace: slower than real life so each phase of the stride can be seen.
        val period = when (g) { Gait.SPRINT -> 0.42f; Gait.JOG -> 0.6f; Gait.MARCH -> 0.9f; Gait.A_SKIP -> 0.65f; else -> 0.5f }
        val h = Dims.STAND - 0.06f
        fun phase(a: Float): Pose {
            // a in [0,1): 0 right foot strikes, 0.5 left foot strikes.
            var p = Pose(pelvis = v(0, h + 0.03f * cos(a * 4 * Math.PI.toFloat()))).copy(pitch = lean, elbowPole = v(-1, -0.6, 0.15), kneePole = v(1, 0, 0.05))
            fun leg(s: Int, t: Float): V {
                // t: 0 strike, 0..0.4 stance (foot goes back on the floor), 0.4..1 swing (knee drives up and through)
                val hip = p.hip(s)
                return if (t < 0.4f) {
                    val k = t / 0.4f
                    v(hip.x + stride * (0.2f - 0.45f * k), 0.09, hip.z)
                } else {
                    val k = (t - 0.4f) / 0.6f
                    val knee = when (g) { Gait.HIGH_KNEES, Gait.A_SKIP, Gait.MARCH -> 0.62f; Gait.SPRINT -> 0.5f; Gait.BUTT_KICKS -> 0.1f; else -> 0.35f }
                    val back = if (g == Gait.BUTT_KICKS) 0.35f else 0.2f
                    v(hip.x + stride * (-0.25f + 0.45f * k) - back * sin(k * Math.PI.toFloat()) * (if (g == Gait.BUTT_KICKS) 1f else 0.6f),
                        0.09f + (knee + 0.25f) * sin(k * Math.PI.toFloat()), hip.z)
                }
            }
            val r = a; val l = (a + 0.5f) % 1f
            p = p.copy(footR = leg(1, r), footL = leg(-1, l))
            // Arms swing opposite to the legs, elbows near 90°.
            fun arm(s: Int, t: Float): V {
                val swing = cos(t * 2 * Math.PI.toFloat())
                return p.local(v(0.05 + 0.2f * swing * (stride * 0.8f), Dims.TORSO - 0.3f + 0.08f * swing.coerceAtLeast(0f), 0.22f * s))
            }
            return p.copy(handR = arm(1, l), handL = arm(-1, r), toeR = null, toeL = null)
        }
        val keys = (0 until 8).map { i -> key(phase(i / 8f), "", 0f, period * 2 / 8f, Ease.LINEAR) }
        val words = when (g) {
            Gait.JOG -> listOf("Run tall at an easy pace, one you could hold a conversation at.", "Short, light steps landing under your hips, not out in front.", "Relaxed shoulders, arms swinging forward and back.", "Walk whenever you need to. That's part of the plan.")
            Gait.SPRINT -> listOf("Lean forward from the ankles, not the waist.", "Drive your knees up and punch the ground down and back.", "Pump your arms hard, hands from hip to cheek.", "Stay relaxed in the face and shoulders. Walk back to recover.")
            Gait.HIGH_KNEES -> listOf("Run on the spot, bringing each knee up to hip height.", "Stay on the balls of your feet and pump your arms.")
            Gait.BUTT_KICKS -> listOf("Jog forward, flicking each heel up to your bum.", "Keep your knees pointing down and stay quick.")
            Gait.A_SKIP -> listOf("Skip forward, driving one knee up to hip height each skip.", "Snap the foot down under your hip.")
            Gait.MARCH -> listOf("March forward tall, lifting each knee to hip height.", "Toes pulled up, foot lands under your hip.")
            Gait.CARIOCA -> listOf("Move sideways, crossing one foot in front, then behind the other.", "Let your hips rotate, shoulders stay square.")
            Gait.BOUNDS -> listOf("Leap forward from one leg to the other in long springy strides.", "Drive the front knee up and hang in the air.")
            Gait.RUN -> listOf("Run tall, landing lightly under your hips.", "Keep a steady effort you can hold for the whole distance.", "Arms swing forward and back, not across your body.")
        }
        return Motion(keys, listOf(Prop.Floor), words, view = -10f, tilt = 6f)
    }

    // ------------------------------------------------------------------ swimming

    enum class Stroke { FREESTYLE, BREAST, BACK, FLY, SIDE, KICK, FLOAT, FLOAT_BACK, TREAD, GLIDE, BUBBLES, DIVE }

    fun swim(s: Stroke): Motion {
        val water = 1.0f
        val y = water - 0.08f
        val props = listOf(Prop.Water(water))
        fun prone(roll: Float = 0f) = Pose(pelvis = v(0, y), pitch = 88f, roll = roll, nod = -30f, elbowPole = v(-0.3, 1, 0.6), kneePole = v(1, 0, 0.1))
        fun supine() = Pose(pelvis = v(0, y + 0.02f), pitch = -86f, yaw = 180f, nod = 15f, elbowPole = v(0, -1, 0.5))
        val keys: List<Key>
        val steps: List<String>
        when (s) {
            Stroke.FREESTYLE, Stroke.FLY -> {
                val fly = s == Stroke.FLY
                fun phase(a: Float): Pose {
                    val p = prone(if (fly) 0f else 25f * sin(a * 2 * Math.PI.toFloat())).copy(pelvis = v(0, y + if (fly) 0.08f * sin(a * 2 * Math.PI.toFloat()) else 0f))
                    fun arm(side: Int, t: Float): V {
                        val sh = p.shoulder(side)
                        // t 0: reaching forward; 0..0.5 pull under the body to the hip; 0.5..1 recovery over the water.
                        return if (t < 0.5f) {
                            val k = t / 0.5f
                            sh + v(0.55 * cos(k * Math.PI.toFloat()) , -0.5 * sin(k * Math.PI.toFloat()) - 0.05, p.sideZ(side) * 0.05f)
                        } else {
                            val k = (t - 0.5f) / 0.5f
                            sh + v(-0.5 * cos(k * Math.PI.toFloat()), 0.3 * sin(k * Math.PI.toFloat()) + 0.02, p.sideZ(side) * 0.12f)
                        }
                    }
                    fun leg(side: Int, t: Float) = p.legAlong(side, v(-1, 0.12f * sin(t * 2 * Math.PI.toFloat() * (if (fly) 2f else 3f)), p.sideZ(side) * 0.05f))
                    val tl = if (fly) a else a; val tr = if (fly) a else (a + 0.5f) % 1f
                    return p.copy(handL = arm(-1, tl), handR = arm(1, tr), footL = leg(-1, a), footR = leg(1, if (fly) a else a + 0.17f))
                }
                keys = (0 until 10).map { key(phase(it / 10f), if (it < 5) "Pull under your body" else "Recover over the water", 0f, if (fly) 0.17f else 0.2f, Ease.LINEAR) }
                steps = if (fly) listOf("Both arms pull together under your body and sweep out over the water.", "Two dolphin kicks per stroke, the body moving like a wave from the chest.", "Breathe forward as your arms finish the pull.")
                else listOf("Lie flat on the water, face down, looking at the bottom.", "Reach one arm forward, then pull it under your body back to your hip.", "Bring it forward over the water while the other arm pulls.", "Small fast kicks from the hips, legs nearly straight.", "Roll to the side to breathe as an arm recovers.")
            }
            Stroke.BACK -> {
                fun phase(a: Float): Pose {
                    val p = supine().copy(roll = 20f * sin(a * 2 * Math.PI.toFloat()))
                    fun arm(side: Int, t: Float): V {
                        val ang = t * 2 * Math.PI.toFloat()
                        return p.armAlong(side, v(cos(ang), sin(ang) * 0.9f - 0.15f, p.sideZ(side) * 0.25f))
                    }
                    return p.copy(handL = arm(-1, a), handR = arm(1, (a + 0.5f) % 1f)).legs { sd -> legAlong(sd, -frame.u + v(0, 0.08f * sin(a * 6 * Math.PI.toFloat() + sd))) }
                }
                keys = (0 until 10).map { key(phase(it / 10f), "Windmill arms, steady kick", 0f, 0.22f, Ease.LINEAR) }
                steps = listOf("Float on your back, ears in the water, hips high.", "One arm at a time comes straight up out of the water and over, entering little finger first.", "Pull under the water to your thigh.", "Steady kicks from the hips, toes just breaking the surface.")
            }
            Stroke.BREAST -> {
                val glide = prone().copy(nod = -45f).armsLocal(v(0, 1, 0.08)).legs { sd -> legAlong(sd, v(-1, 0, sideZ(sd) * 0.05f)) }
                val pull = prone().copy(nod = 10f, pitch = 78f).arms { sd -> shoulderMid() + v(0.15, -0.3, sideZ(sd) * 0.3f) }
                    .legs { sd -> hip(sd) + v(-0.25, 0.1, sideZ(sd) * 0.22f) }.copy(kneePole = v(0, -1, 0.8))
                val kick = prone().copy(nod = -40f).armsLocal(v(0, 1, 0.08)).legs { sd -> legAlong(sd, v(-1, 0, sideZ(sd) * 0.5f)) }
                keys = listOf(key(glide, "Glide", 0.6f, 0.6f), key(pull, "Pull out and in, breathe, bend your knees", 0.1f, 0.5f), key(kick, "Shoot arms forward and kick", 0.05f, 0.5f))
                steps = listOf("Glide face down with arms stretched forward.", "Sweep your hands out and back in under your chin while you lift your head to breathe.", "Bend your knees, turn your feet out and kick them round and together.", "Glide again before the next stroke.")
            }
            Stroke.SIDE -> {
                val a = Pose(pelvis = v(0, y), yaw = -90f, roll = -88f, nod = 0f).let { it.copy(handL = it.armAlong(-1, it.frame.u), handR = it.local(v(0.1, 0.2, 0.1))) }.legs { sd -> legAlong(sd, -frame.u) }
                val b = a.copy(handL = a.local(v(0.15, 0.4, -0.1)), handR = a.armAlong(1, -a.frame.u)).legs { sd -> legAlong(sd, -frame.u + frame.f * (0.5f * sd)) }
                keys = rep(a, b, "Pull and scissor kick", "Glide", 0.6f, 0.8f)
                steps = listOf("Lie on your side in the water, bottom arm reaching ahead.", "Pull the bottom arm down while the top arm pushes back, and open your legs like scissors.", "Snap the legs together and glide.")
            }
            Stroke.KICK, Stroke.GLIDE -> {
                val p = prone().copy(nod = -10f).armsLocal(v(0, 1, 0.1))
                val k = p.legs { sd -> legAlong(sd, v(-1, if (sd > 0) 0.12f else -0.12f)) }
                keys = if (s == Stroke.GLIDE) hold(p, "Push off and glide, arms by your ears", 0.004f) else listOf(key(k, "Kick from your hips", 0f, 0.3f), key(Motion.mirror(k), "Small fast kicks", 0f, 0.3f))
                steps = if (s == Stroke.GLIDE) listOf("Push off the wall with both feet.", "Arms stretched past your ears, hands together, face in the water.", "Stay long and straight until you slow down.")
                else listOf("Hold a float out in front with straight arms.", "Kick from your hips with nearly straight legs and floppy ankles.", "Keep the kicks small and quick.")
            }
            Stroke.FLOAT, Stroke.FLOAT_BACK -> {
                val p = if (s == Stroke.FLOAT) prone().copy(nod = -10f).arms { sd -> armAlong(sd, frame.u + frame.r * (0.9f * sd)) }.legs { sd -> legAlong(sd, -frame.u + frame.r * (0.4f * sd)) }
                    else supine().arms { sd -> armAlong(sd, frame.u * 0.2f + frame.r * (1f * sd)) }.legs { sd -> legAlong(sd, -frame.u + frame.r * (0.3f * sd)) }
                keys = hold(p, "Relax and float", 0.008f)
                steps = listOf(if (s == Stroke.FLOAT) "Take a breath, put your face in and spread your arms and legs like a star." else "Lie back with your ears in the water, arms out wide.", "Push your tummy up and let the water hold you.", "Breathe slowly and stay relaxed.")
            }
            Stroke.TREAD, Stroke.BUBBLES -> {
                val p = Pose(pelvis = v(0, water - 0.55f), pitch = 8f, elbowPole = v(0, 1, 0.6), kneePole = v(1, 0, 0.6)).arms { sd -> local(v(0.25, 0.25, 0.45f * sd)) }
                    .legs { sd -> hip(sd) + v(0.1, -0.45, sideZ(sd) * 0.18f) }
                val q = p.arms { sd -> local(v(0.32, 0.25, 0.25f * sd)) }.legs { sd -> hip(sd) + v(-0.1, -0.5, sideZ(sd) * 0.1f) }
                keys = if (s == Stroke.BUBBLES) rep(p, p.up(-0.28f), "Breathe in, then go under", "Blow bubbles out, come up", 1f, 1.5f, 0.5f, 1.5f)
                    else listOf(key(p, "Sweep hands out", 0f, 0.6f), key(q, "And in. Legs cycle.", 0f, 0.6f))
                steps = if (s == Stroke.BUBBLES) listOf("Stand in water you can touch the bottom in.", "Breathe in, put your face in, and breathe out slowly through your nose and mouth.", "Come up, breathe in, repeat until it feels easy.")
                else listOf("Stay upright in deep water, head above the surface.", "Sweep your hands flat out and in under the surface.", "Cycle your legs like riding a bike, or kick like an eggbeater.")
            }
            Stroke.DIVE -> {
                val a = Pose(pelvis = v(0, 0.75), pitch = 70f).copy(kneePole = v(1, 0, 0.1)).feetAt(0f, Dims.ANKLE_H, 0.1f).armsDir(v(0.3, -1))
                val b = Pose(pelvis = v(0.8, 0.9), pitch = 105f).armsLocal(v(0, 1, 0.05)).legs { sd -> legAlong(sd, -frame.u) }
                keys = listOf(key(a, "Arms point down, weight forward", 0.5f, 0.6f), key(b, "Push off and enter hands first", 0.6f, 0.6f))
                steps = listOf("Toes curled over the edge, knees bent, arms pointing at the water.", "Lean forward until you start to fall, then push off with your legs.", "Enter hands first, head tucked between your arms. Only dive into deep water.")
            }
        }
        return Motion(keys, if (s == Stroke.DIVE) listOf(Prop.Floor) else props, steps, view = -20f, tilt = 14f)
    }

    // ------------------------------------------------------------------ martial arts

    enum class Stance { ONE_LEG, FRONT, COMBAT, BACK, CROUCH, CROSS, HORSE }

    fun stance(s: Stance): Motion {
        val p = when (s) {
            Stance.ONE_LEG -> stand().legs { sd -> if (sd < 0) hip(sd) + v(0.25, -0.5) else foot(sd) }.copy(kneePoleL = v(1, 0.2, 0.1)).armsDir(v(0, -0.3, 1))
                .let { it.arms { sd -> shoulder(sd) + v(0, -0.1, sideZ(sd) * 0.5f) } }
            Stance.FRONT -> Pose(pelvis = v(0.1, 0.82)).copy(kneePole = v(1, 0, 0.1)).legs { sd -> if (sd > 0) v(0.55, Dims.ANKLE_H, sideZ(sd) * 0.15f) else v(-0.45, Dims.ANKLE_H, sideZ(sd) * 0.12f) }.guard()
            Stance.COMBAT -> Pose(pelvis = v(0, 0.92), yaw = 25f).copy(kneePole = v(1, 0, 0.2)).legs { sd -> if (sd < 0) v(0.25, Dims.ANKLE_H, -0.12f) else v(-0.25, Dims.ANKLE_H, 0.16f) }.guard()
            Stance.BACK -> Pose(pelvis = v(-0.15, 0.8), yaw = 70f).copy(kneePole = v(1, 0, 0.6)).legs { sd -> if (sd < 0) v(0.35, Dims.ANKLE_H, -0.05f) else v(-0.3, Dims.ANKLE_H, 0.05f) }.guard()
            Stance.CROUCH -> Pose(pelvis = v(-0.1, 0.62), pitch = 25f).copy(kneePole = v(1, 0, 0.4)).feetAt(0f, Dims.ANKLE_H, 0.3f).guard()
            Stance.CROSS -> Pose(pelvis = v(0, 0.78)).copy(kneePole = v(1, 0, 0.1)).legs { sd -> if (sd < 0) v(0.05, Dims.ANKLE_H, 0.06f) else v(-0.1, 0.15, -0.12f) }.guard()
            Stance.HORSE -> Pose(pelvis = v(0, 0.66)).copy(kneePole = v(1, 0, 0.9)).feetAt(0.05f, Dims.ANKLE_H, 0.42f).copy(fists = true, elbowPole = v(-1, -0.2, 0.2)).arms { sd -> local(v(0.15, 0.2, 0.18f * sd)) }
        }
        val words = when (s) {
            Stance.ONE_LEG -> listOf("Stand on one leg with the other knee lifted, arms out for balance.", "Fix your eyes on a point ahead and hold.")
            Stance.FRONT -> listOf("Long step forward, front knee bent over the toes, back leg straight.", "Hips and shoulders face forward. Hands up in guard.")
            Stance.COMBAT -> listOf("Feet shoulder-width apart, one foot a step ahead, turned slightly sideways.", "Knees soft, weight on the balls of your feet.", "Hands up by your chin, elbows in.")
            Stance.BACK -> listOf("Turn sideways. Most of your weight on the back leg, back knee bent.", "Front foot light, pointing forward.")
            Stance.CROUCH -> listOf("Feet wide, sink low with your chest up.", "Hands up, ready to move.")
            Stance.CROSS -> listOf("Cross one foot behind the other, knees bent.", "Stay low and balanced.")
            Stance.HORSE -> listOf("Feet very wide, toes forward.", "Sink down as if sitting on a horse, knees pushed out, back straight.", "Fists at your hips. Hold.")
        }
        return Motion(hold(p, "Hold the stance. Breathe."), listOf(Prop.Floor), words, view = -40f)
    }

    enum class Strike { JAB, CROSS, HOOK, SHADOW, BAG }

    fun strike(s: Strike): Motion {
        val base = Pose(pelvis = v(0, 0.92), yaw = 25f).copy(kneePole = v(1, 0, 0.2)).legs { sd -> if (sd < 0) v(0.25, Dims.ANKLE_H, -0.12f) else v(-0.25, Dims.ANKLE_H, 0.16f) }.guard()
        val jab = base.copy(handL = base.armAlong(-1, v(1, 0.05, 0.12)), elbowPoleL = v(0, -1, -0.3))
        val cross = base.copy(yaw = -10f, pelvis = base.pelvis + v(0.04, 0)).guard().let { it.copy(handR = it.armAlong(1, v(1, 0.06, -0.15)), handL = it.handL) }
        val hook = base.copy(yaw = -15f).guard().let { it.copy(handL = it.local(v(0.35, Dims.TORSO, -0.05)), elbowPoleL = v(0, 0.3, -1)) }
        val props = if (s == Strike.BAG) listOf(Prop.Floor, Prop.Bag(0.85f)) else listOf(Prop.Floor)
        val keys = when (s) {
            Strike.JAB -> listOf(key(base, "Snap the lead hand out", 0.5f, 0.15f, Ease.OUT), key(jab, "And straight back to guard", 0.05f, 0.3f))
            Strike.CROSS -> listOf(key(base, "Turn your back hip and punch", 0.5f, 0.2f, Ease.OUT), key(cross, "Back to guard", 0.05f, 0.35f))
            Strike.HOOK -> listOf(key(base, "Turn your lead side and hook", 0.5f, 0.2f, Ease.OUT), key(hook, "Back to guard", 0.05f, 0.35f))
            else -> listOf(key(base, "Jab", 0.3f, 0.15f, Ease.OUT), key(jab, "", 0.05f, 0.2f), key(base, "Cross", 0f, 0.2f, Ease.OUT), key(cross, "", 0.05f, 0.25f), key(base, "Hook", 0f, 0.2f, Ease.OUT), key(hook, "Move", 0.05f, 0.35f))
        }
        val words = when (s) {
            Strike.JAB -> listOf("Stand in your fighting stance, hands up.", "Snap the lead hand straight out, turning the palm down at the end.", "Bring it straight back to your chin. The other hand stays home.")
            Strike.CROSS -> listOf("From your stance, push off the back foot and turn your back hip forward.", "Punch the back hand straight out, palm down.", "Bring it straight back to guard.")
            Strike.HOOK -> listOf("Turn your lead hip and shoulder in, elbow bent at about ninety degrees.", "Swing the fist across at chin height, arm level with the floor.", "Return to guard.")
            Strike.SHADOW -> listOf("Move around in your stance and throw combinations at the air.", "Jab, cross, hook. Keep your hands up and your chin down.", "Breathe out on every punch. Rounds of two to three minutes.")
            Strike.BAG -> listOf("Wrap your hands or wear gloves.", "Stand a jab's length from the bag and throw combinations.", "Move after every combination. Rounds of two to three minutes.")
        }
        return Motion(keys, props, words, view = -55f)
    }

    enum class Kick { FRONT_45, SNAP, FRONT_90, SIDE_45, ROUNDHOUSE, SIDE_90, WHEEL, TORNADO }

    fun kick(k: Kick): Motion {
        val base = Pose(pelvis = v(0, 0.92), yaw = 25f).copy(kneePole = v(1, 0, 0.2)).legs { sd -> if (sd < 0) v(0.25, Dims.ANKLE_H, -0.12f) else v(-0.25, Dims.ANKLE_H, 0.16f) }.guard()
        val height = when (k) { Kick.FRONT_45, Kick.SIDE_45 -> 0.55f; Kick.SNAP -> 0.75f; else -> 1.0f }
        val chamber: Pose
        val ext: Pose
        when (k) {
            Kick.FRONT_45, Kick.SNAP, Kick.FRONT_90 -> {
                chamber = base.copy(yaw = 10f).legs { sd -> if (sd > 0) hip(sd) + v(0.35, -0.1 + height * 0.1f) else v(0.05, Dims.ANKLE_H, -0.1f) }.copy(kneePole = v(1, 0.5, 0.1)).guard()
                ext = chamber.legs { sd -> if (sd > 0) legAlong(sd, v(1, height - 0.45f)) else foot(sd) }.copy(pitch = -8f).guard()
            }
            Kick.SIDE_45, Kick.SIDE_90 -> {
                chamber = base.copy(yaw = 80f).legs { sd -> if (sd > 0) hip(sd) + v(0.25, -0.15, 0.0) else v(0.0, Dims.ANKLE_H, -0.05f) }.copy(kneePole = v(1, 0.5, 0)).guard()
                ext = chamber.copy(roll = -25f).guard().let { it.legs { sd -> if (sd > 0) legAlong(sd, frame.r + v(0, height - 0.6f)) else v(0.0, Dims.ANKLE_H, -0.05f) } }
            }
            else -> {
                chamber = base.copy(yaw = 70f).legs { sd -> if (sd > 0) hip(sd) + v(0.0, -0.2, 0.0) + v(0.25, 0.2) else v(0.0, Dims.ANKLE_H, -0.05f) }.copy(kneePole = v(0, 1, 1)).guard()
                ext = chamber.copy(roll = -22f).guard().let { it.legs { sd -> if (sd > 0) legAlong(sd, v(0.9, height - 0.5f, 0.3)) else v(0.0, Dims.ANKLE_H, -0.05f) } }
            }
        }
        val keys = listOf(key(base, "Lift the knee", 0.5f, 0.3f), key(chamber, "Kick out", 0.05f, 0.2f, Ease.OUT), key(ext, "Pull it back", 0.15f, 0.25f), key(chamber, "Set it down", 0.05f, 0.35f))
        val words = when (k) {
            Kick.FRONT_45, Kick.FRONT_90, Kick.SNAP -> listOf("From your stance, lift the back knee up in front of you.", "Snap the foot forward, hitting with the ball of the foot, toes pulled back.", "Pull the foot back to the knee before putting it down. Hands stay up.")
            Kick.SIDE_45, Kick.SIDE_90 -> listOf("Lift the knee across your body and turn sideways on the standing foot.", "Push the heel straight out to the side, body leaning away.", "Pull it back and set it down. Start low, height comes with flexibility.")
            else -> listOf("Pivot on the standing foot so the heel points at the target.", "Lift the knee to the side and whip the shin round level with the floor.", "Turn the hips over fully, then pull back to stance.")
        }
        return Motion(keys, listOf(Prop.Floor), words, view = -45f, alternate = true)
    }

    // ------------------------------------------------------------------ acrobatics and balance

    enum class Acro { FALL, ROLL, CARTWHEEL_PREP, CARTWHEEL, ARABESQUE, SKATER, JACKS, ROPE, ONE_LEG_ROPE, SLACKLINE, PARKOUR }

    fun acro(a: Acro): Motion {
        val keys: List<Key>
        val steps: List<String>
        val props = mutableListOf<Prop>(Prop.Floor)
        when (a) {
            Acro.ROLL, Acro.FALL -> {
                val squat = Pose(pelvis = v(-0.15, 0.45), pitch = 55f, arch = -0.7f, nod = 35f).copy(kneePole = v(1, 0.3, 0.3)).feetAt(0f, Dims.ANKLE_H, 0.12f).handsAt(0.45f, FW, 0.2f)
                val tuck = Pose(pelvis = v(0.15, 0.62), pitch = 140f, arch = -1f, nod = 45f).copy(kneePole = v(1, 0, 0.2)).legs { s -> hip(s) + frame.f * 0.32f + frame.u * 0.15f }.handsAt(0.45f, FW, 0.2f)
                val back = Pose(pelvis = v(0.55, 0.28), pitch = 230f, arch = -1f, nod = 45f).copy(kneePole = v(1, 0, 0.2)).legs { s -> hip(s) + frame.f * 0.3f + frame.u * 0.12f }.armsLocal(v(0.5, -0.3, 0.3))
                val sit = Pose(pelvis = v(0.75, 0.3), pitch = 340f, arch = -0.8f, nod = 20f).copy(kneePole = v(1, 0, 0.2)).legs { s -> v(1.05, Dims.ANKLE_H, sideZ(s) * 0.12f) }.armsLocal(v(1, 0.2, 0.15))
                val upP = Pose(pelvis = v(1.0, 0.6), pitch = 370f).copy(kneePole = v(1, 0, 0.2)).feetAt(1.05f, Dims.ANKLE_H, 0.12f).armsDir(v(1, 0.3))
                keys = if (a == Acro.FALL) {
                    val stand = Pose(pelvis = v(0.0, 0.62), pitch = 20f).copy(kneePole = v(1, 0, 0.2)).feetAt(0f, Dims.ANKLE_H, 0.15f).armsDir(v(1, 0.2))
                    val sitF = Pose(pelvis = v(-0.25, 0.14), pitch = -20f, arch = -0.6f, nod = 35f).copy(kneePole = v(1, 0, 0.2)).feetAt(0.2f, Dims.ANKLE_H, 0.15f).armsDir(v(1, 0.3))
                    val roll = torso(v(-0.3, 0.14), v(-0.68, 0.2), faceUp = true).copy(arch = -0.8f, nod = 40f, kneePole = v(1, 0, 0.2)).legs { s -> hip(s) + v(0.25, 0.35) }.arms { s -> shoulder(s) + v(0.15, -0.15, sideZ(s) * 0.4f) }
                    listOf(key(stand, "Squat low", 0.4f, 0.6f), key(sitF, "Sit back and round your back", 0.1f, 0.5f), key(roll, "Roll back, chin tucked, arms slap the floor", 0.5f, 0.8f), key(sitF, "Roll forward and stand", 0.2f, 0.7f))
                } else listOf(key(squat, "Hands down, chin to chest", 0.5f, 0.6f), key(tuck, "Push off and roll over your back", 0f, 0.5f), key(back, "Stay round", 0f, 0.45f), key(sit, "Reach forward", 0f, 0.45f), key(upP, "Stand up", 0.5f, 0.8f))
                steps = if (a == Acro.FALL) listOf("Squat down low.", "Sit back onto your bum and roll onto your rounded back, chin tucked to your chest.", "Slap the floor with your arms to spread the impact. Never land on your hands or head.")
                else listOf("Squat with your hands on a mat in front of your feet.", "Tuck your chin to your chest so your head stays out of the way.", "Push off your feet and roll over your rounded back, not your head.", "Reach your arms forward to come up to standing.")
            }
            Acro.CARTWHEEL, Acro.CARTWHEEL_PREP -> {
                // Done side-on, travelling along z, facing the camera.
                val tall = Pose(pelvis = v(0, Dims.STAND), yaw = -90f).feetAt(0f, Dims.ANKLE_H, 0.18f).arms { s -> armAlong(s, v(0, 1, sideZ(s) * 0.35f)) }
                val lean = Pose(pelvis = v(0, 0.95, 0.1), yaw = -90f, roll = 45f).copy(kneePole = v(1, 0, 0)).legs { s -> if (s > 0) v(0, Dims.ANKLE_H, 0.15) else legAlong(s, -frame.u - frame.r * 0.5f) }
                    .arms { s -> armAlong(s, frame.u + frame.r * (0.3f * s)) }
                val inverted = Pose(pelvis = v(0, 1.1, 0.75), yaw = -90f, roll = 180f).legs { s -> legAlong(s, -frame.u + frame.r * (0.9f * s)) }.arms { s -> v(0, FW, 0.75f + sideZ(s) * 0.28f) }
                val land = Pose(pelvis = v(0, 0.95, 1.4), yaw = -90f, roll = 315f).copy(kneePole = v(1, 0, 0)).legs { s -> if (s < 0) v(0, Dims.ANKLE_H, 1.3) else legAlong(s, -frame.u + frame.r * 0.5f) }
                    .arms { s -> armAlong(s, frame.u + frame.r * (0.3f * s)) }
                val end = Pose(pelvis = v(0, Dims.STAND, 1.5), yaw = -90f, roll = 360f).feetAt(0f, Dims.ANKLE_H, 0.18f).let { it.feetAt(0f, Dims.ANKLE_H, 0.18f).legs { s -> v(0, Dims.ANKLE_H, 1.5f + sideZ(s) * 0.18f) } }.arms { s -> armAlong(s, v(0, 1, sideZ(s) * 0.35f)) }
                keys = if (a == Acro.CARTWHEEL_PREP) {
                    val prep = Pose(pelvis = v(0, 0.8, 0.45), yaw = -90f, roll = 120f).legs { s -> if (s > 0) v(0, Dims.ANKLE_H, 0.0) else legAlong(s, -frame.u - frame.r * 0.3f) }.arms { s -> v(0, FW, 0.55f + sideZ(s) * 0.25f) }
                    listOf(key(tall, "Arms up, step in", 0.4f, 0.8f), key(lean, "Hands down beside you", 0f, 0.6f), key(prep, "Kick your hips up over your hands", 0.4f, 0.8f), key(lean, "Come back down", 0f, 0.8f))
                } else listOf(key(tall, "Arms up, lunge in", 0.4f, 0.6f), key(lean, "One hand, then the other", 0f, 0.4f), key(inverted, "Legs wide over the top", 0f, 0.4f), key(land, "Land one foot at a time", 0f, 0.5f), key(end, "Finish tall", 0.6f, 0.01f))
                steps = listOf("Stand side-on with arms up, a lunge step forward.", "Reach down and place one hand, then the other, in a line along the floor.", "Kick your legs up and over wide, like the spokes of a wheel.", "Land one foot then the other and finish standing tall.")
                return Motion(keys, props, steps, view = 0f, tilt = 6f)
            }
            Acro.ARABESQUE -> {
                val p = Pose(pelvis = v(0, Dims.STAND - 0.02f), pitch = 70f).legs { s -> if (s < 0) legAlong(s, v(-1, 0.05)) else v(0.02, Dims.ANKLE_H, sideZ(s) * 0.08f) }
                    .arms { s -> armAlong(s, v(0, 0, sideZ(s) * 1f)) }
                keys = hold(p, "Body level like a T. Hold.")
                steps = listOf("Stand on one leg.", "Tip forward while the other leg lifts straight behind you, until your body is level like a T.", "Arms out to the sides for balance. Hold and switch.")
                return Motion(keys, props, steps, view = -20f, alternate = true)
            }
            Acro.SKATER -> {
                val a1 = Pose(pelvis = v(0, 0.82, 0.3), pitch = 30f).copy(kneePole = v(1, 0, 0.2)).legs { s -> if (s > 0) v(0, Dims.ANKLE_H, 0.42) else v(-0.3, 0.2, 0.25) }.armsDir(v(0.5, -0.4, -0.6))
                keys = listOf(key(a1, "Leap sideways", 0.2f, 0.45f), key(Motion.mirror(a1), "Land on one foot", 0.2f, 0.45f))
                steps = listOf("Stand on one leg.", "Leap sideways onto the other leg, landing softly with a bent knee.", "Swing your arms across like a speed skater, then leap back.")
                return Motion(keys, props, steps, view = -70f)
            }
            Acro.JACKS -> {
                val a1 = stand(0.11f).armsDir(v(0.1, -1))
                val b1 = stand(0.11f).up(0.03f).feetAt(0f, Dims.ANKLE_H, 0.38f).arms { s -> armAlong(s, v(0, 1, sideZ(s) * 0.5f)) }
                keys = listOf(key(a1, "Jump out, arms up", 0.05f, 0.3f), key(b1, "Jump in, arms down", 0.05f, 0.3f))
                steps = listOf("Stand tall, feet together.", "Jump your feet out wide while your arms swing up overhead.", "Jump back in. Stay light on the balls of your feet.")
                return Motion(keys, props, steps, view = -75f)
            }
            Acro.ROPE, Acro.ONE_LEG_ROPE -> {
                val base = stand(0.09f).copy(elbowPole = v(-1, 0, 0.3)).arms { s -> local(v(0.05, 0.08, 0.32f * s)) }
                val upP = base.up(0.08f).legs { s -> if (a == Acro.ONE_LEG_ROPE && s < 0) hip(s) + v(0.05, -0.65) else foot(s) + v(0, 0.08) }
                    .copy(toeR = null, toeL = null).arms { s -> local(v(0.1, 0.06, 0.32f * s)) }
                val b = base.legs { s -> if (a == Acro.ONE_LEG_ROPE && s < 0) hip(s) + v(0.05, -0.65) else foot(s) }
                keys = listOf(key(b, "Small hop", 0f, 0.18f), key(upP, "Turn the rope with your wrists", 0f, 0.18f))
                steps = listOf(if (a == Acro.ONE_LEG_ROPE) "Skip on one foot, then switch." else "Hold the handles at hip height, elbows close to your sides.", "Turn the rope with your wrists, not your arms.", "Small hops on the balls of your feet, just high enough to clear the rope.")
                return Motion(keys, listOf(Prop.Floor), steps, view = -40f)
            }
            else -> {
                val p = stand(0.05f).legs { s -> if (s < 0) v(0.25, 0.35, -0.02) else foot(s) }.copy(kneePoleL = v(1, 0.5, 0.1)).arms { s -> armAlong(s, v(0, 0.2, sideZ(s) * 1f)) }
                keys = hold(p, "Eyes ahead. Balance.")
                steps = if (a == Acro.SLACKLINE) listOf("Step up onto the line with one foot, knee bent, eyes on the anchor ahead.", "Arms up and out, loose.", "Stand, breathe, then try a step.")
                else listOf("Start with simple vaults, balance walks and precise jumps at low height.", "Land softly on the balls of your feet with bent knees.", "Build up slowly. Never jump from heights you can't land from.")
            }
        }
        return Motion(keys, props, steps, view = -30f)
    }

    // ------------------------------------------------------------------ jumps and conditioning

    enum class Jump { BOX, DEPTH, JUMPING_STEP_UP, BROAD, BURPEE, TUCK_BURPEE, HURDLE, BUNNY, DUCK_WALK, POGO, SKIP }

    fun jump(j: Jump): Motion {
        val props = mutableListOf<Prop>(Prop.Floor)
        val stand = stand(0.14f).armsDir(v(0.1, -1))
        val load = Pose(pelvis = v(-0.2, 0.66), pitch = 38f).copy(kneePole = v(1, 0, 0.2)).feetAt(0f, Dims.ANKLE_H, 0.14f).armsDir(v(-0.5, -1))
        val keys: List<Key>
        val steps: List<String>
        when (j) {
            Jump.BOX, Jump.DEPTH, Jump.JUMPING_STEP_UP -> {
                props += Prop.Block(0.45f, 1.0f, 0.5f)
                val air = Pose(pelvis = v(0.4, 1.15), pitch = 15f).copy(kneePole = v(1, 0, 0.2)).legs { s -> hip(s) + v(0.25, -0.45) }.armsDir(v(0.5, 0.6))
                val landed = Pose(pelvis = v(0.62, 0.5 + 0.7f), pitch = 30f).copy(kneePole = v(1, 0, 0.2)).feetAt(0.7f, 0.5f + Dims.ANKLE_H, 0.14f).armsDir(v(1, 0.2))
                keys = listOf(key(stand, "Swing your arms back and dip", 0.4f, 0.5f), key(load, "Jump up onto the box", 0.05f, 0.35f, Ease.OUT), key(air, "Land softly", 0f, 0.35f, Ease.IN), key(landed, "Stand up, then step down", 0.8f, 1f))
                steps = listOf("Stand a short step from a sturdy box.", "Swing your arms back, dip, then jump up and land on the box with both feet.", "Land softly in a half squat, knees over toes.", "Stand up tall and step down. Don't jump down.")
            }
            Jump.BURPEE, Jump.TUCK_BURPEE -> {
                val down = Pose(pelvis = v(-0.15, 0.5), pitch = 60f).copy(kneePole = v(1, 0, 0.2)).feetAt(0f, Dims.ANKLE_H, 0.14f).handsAt(0.4f, FW, 0.22f)
                val plank = line(-0.75f, 0.1f, FW + 0.54f).straightLegs().copy(elbowPole = v(-0.3, -1, 0.5)).handsAt(0.4f, FW, 0.22f)
                val air = stand.up(if (j == Jump.TUCK_BURPEE) 0.4f else 0.25f).arms { s -> armAlong(s, v(0, 1, sideZ(s) * 0.2f)) }
                    .let { if (j == Jump.TUCK_BURPEE) it.legs { s -> hip(s) + v(0.3, -0.25) }.copy(kneePole = v(1, 0.3, 0.2)) else it.legs { s -> foot(s) + v(0, 0.25) } }
                keys = listOf(key(stand, "Squat, hands down", 0.2f, 0.4f), key(down, "Jump your feet back", 0f, 0.3f), key(plank, "Jump your feet in", 0.1f, 0.3f), key(down, "Jump up", 0f, 0.3f, Ease.OUT), key(air, "Land softly", 0f, 0.35f, Ease.IN))
                steps = listOf("From standing, squat and put your hands on the floor.", "Jump your feet back to a plank.", "Jump your feet back in to your hands.", if (j == Jump.TUCK_BURPEE) "Jump up and pull your knees to your chest." else "Jump up with your arms overhead.")
            }
            Jump.BROAD, Jump.HURDLE, Jump.BUNNY -> {
                val air = Pose(pelvis = v(0.45, 1.05), pitch = 25f).copy(kneePole = v(1, 0, 0.2)).legs { s -> hip(s) + v(0.3, -0.5) }.armsDir(v(1, 0.5))
                val land = Pose(pelvis = v(0.75, 0.65), pitch = 38f).copy(kneePole = v(1, 0, 0.2)).feetAt(0.95f, Dims.ANKLE_H, 0.14f).armsDir(v(1, 0))
                keys = listOf(key(stand, "Swing your arms back and dip", 0.4f, 0.5f), key(load, "Jump forward", 0.05f, 0.35f, Ease.OUT), key(air, "Land with soft knees", 0f, 0.35f, Ease.IN), key(land, "Stick the landing", 1f, 0.01f))
                steps = listOf("Feet hip-width apart.", "Swing your arms back, dip, then swing them forward and jump as far as you can.", "Land on both feet with soft knees and hold the landing.", "Walk back and go again.")
            }
            Jump.DUCK_WALK -> {
                val a = Pose(pelvis = v(-0.1, 0.38), pitch = 30f).copy(kneePole = v(1, 0, 0.3)).legs { s -> if (s > 0) v(0.25, Dims.ANKLE_H, 0.15) else v(-0.1, Dims.ANKLE_H, -0.15) }.armsDir(v(1, 0))
                keys = listOf(key(a, "Step", 0.1f, 0.5f), key(Motion.mirror(a), "Step", 0.1f, 0.5f))
                steps = listOf("Squat all the way down.", "Walk forward while staying low, small steps.", "Keep your chest up.")
            }
            else -> {
                val down = stand(0.12f).copy(toeL = v(0.15, 0.02, -0.12), toeR = v(0.15, 0.02, 0.12)).up(0.03f).armsDir(v(0.15, -1))
                val air = down.up(0.12f).legs { s -> foot(s) + v(0, 0.12) }.copy(toeL = null, toeR = null)
                keys = listOf(key(down, "Bounce", 0f, 0.22f, Ease.OUT), key(air, "Quick contacts", 0f, 0.22f, Ease.IN))
                steps = listOf("Stand tall and bounce on the balls of your feet.", "Knees almost straight, ankles stiff like springs.", "Spend as little time on the floor as you can.")
            }
        }
        return Motion(keys, props, steps, view = -30f)
    }

    // ------------------------------------------------------------------ warm-ups

    enum class Warm { BAND, SKY_REACH, WRISTS, BODYLINE, DOG, ARM_CIRCLES, STREAMLINE, LEG_SWINGS, HIP_OPENERS, WALL_DRILL, TOWEL_WRING }

    fun warm(w: Warm): Motion {
        val props = mutableListOf<Prop>(Prop.Floor)
        val keys: List<Key>
        val steps: List<String>
        when (w) {
            Warm.BAND -> {
                val a = stand().armsDir(v(1, 0.05)).copy(elbowPole = v(0, -1, 0.3))
                val b = stand().arms { s -> armAlong(s, v(0.05, 0.05, sideZ(s) * 1f)) }
                keys = rep(a, b, "Pull the band apart", "Back in slowly", 1f, 1.5f)
                steps = listOf("Hold a band in front at shoulder height, arms straight.", "Pull it apart until it touches your chest, squeezing your shoulder blades.", "Return slowly. Then do the same overhead and behind.")
            }
            Warm.SKY_REACH -> {
                val low = Pose(pelvis = v(-0.25, 0.42), pitch = 42f).copy(kneePole = v(1, 0, 0.35)).feetAt(0f, Dims.ANKLE_H, 0.17f).arms { s -> v(0.15, 0.25, sideZ(s) * 0.15f) }
                val reach = Pose(pelvis = v(-0.22, 0.44), pitch = 15f).copy(kneePole = v(1, 0, 0.35)).feetAt(0f, Dims.ANKLE_H, 0.17f).arms { s -> armAlong(s, v(0.1, 1, sideZ(s) * 0.15f)) }
                keys = rep(low, reach, "Reach up, chest tall", "Back down", 1.2f, 1f, 0.6f, 0.8f)
                steps = listOf("Squat all the way down, holding your feet or ankles.", "Reach one arm up to the sky, then the other, keeping your chest up.", "Stay low the whole time.")
            }
            Warm.WRISTS -> {
                val base = torso(v(-0.25, 0.56), v(0.2, 0.6)).copy(kneePole = v(0, -1, 0), elbowPole = v(-1, 0, 0.2)).handsAt(0.22f, FW, 0.18f).legs { s -> hip(s) + v(-0.38, -0.48) }
                val fwd = torso(v(-0.15, 0.56), v(0.35, 0.58)).copy(kneePole = v(0, -1, 0), elbowPole = v(-1, 0, 0.2)).handsAt(0.22f, FW, 0.18f).legs { s -> v(-0.62, 0.13, sideZ(s) * 0.12f) }
                keys = rep(base, fwd, "Rock forward over your hands", "Rock back", 1.2f, 1.2f)
                steps = listOf("On hands and knees, hands under your shoulders.", "Rock gently forward over your hands, then back.", "Turn your fingers to the sides, then backwards, and repeat. Circle your wrists.")
            }
            Warm.BODYLINE -> {
                val hollow = torso(v(0, 0.1), v(0.42, 0.24), faceUp = true).copy(arch = -0.5f, nod = 20f).legs { s -> legAlong(s, v(-1, 0.3, 0)) }.armsLocal(v(-0.1, 1, 0.1))
                val arch = Pose(pelvis = v(0, 0.12), pitch = 76f, arch = 0.8f, nod = -10f).legs { s -> legAlong(s, v(-1, 0.22)) }.armsLocal(v(0, 1, 0.12))
                keys = listOf(key(hollow, "Hollow: lower back down", 3f, 1.2f), key(arch, "Arch: chest and legs up", 3f, 1.2f))
                steps = listOf("Hold a hollow body on your back: lower back pressed down, shoulders and legs just off the floor.", "Roll over and hold an arch: chest, arms and legs lifted.", "Keep your arms by your ears for both.")
            }
            Warm.DOG -> {
                val down = torso(v(-0.46, 0.86), v(-0.08, 0.56)).copy(elbowPole = v(-1, 0, 0.2)).handsAt(0.15f, FW, 0.24f).feetAt(-0.95f, Dims.ANKLE_H, 0.12f)
                val upP = line(-0.95f, 0.12f, 0.65f).copy(arch = 1f, nod = -25f).straightLegs().let { it.handsAt(0.15f, FW, 0.24f) }
                keys = rep(down, upP, "Lower your hips, chest forward", "Push hips back up", 1.5f, 1.5f, 1f, 1f)
                steps = listOf("Start with hands and feet on the floor, hips high, heels reaching down.", "Lower your hips and push your chest forward and up between your arms.", "Push back to hips high. Move with your breath.")
            }
            Warm.ARM_CIRCLES, Warm.STREAMLINE -> {
                if (w == Warm.STREAMLINE) {
                    val p = stand(0.05f).arms { s -> armAlong(s, v(0, 1, sideZ(s) * -0.02f)) }
                    keys = hold(p, "Squeeze your arms to your ears. Hold.")
                    steps = listOf("Stand tall and reach both arms overhead, one hand on top of the other.", "Squeeze your arms against your ears and stretch tall.", "Hold, then lean gently to each side.")
                } else {
                    keys = (0 until 8).map { i ->
                        val a = i / 8f * 2 * Math.PI.toFloat()
                        key(stand().arms { s -> armAlong(s, v(sin(a) * 0.9f, -cos(a), sideZ(s) * 0.35f)) }, "Big slow circles", 0f, 0.3f, Ease.LINEAR)
                    }
                    steps = listOf("Stand tall with your arms relaxed.", "Swing both arms in big circles forward, then backward.", "Start small and make them bigger.")
                }
            }
            Warm.LEG_SWINGS -> {
                val a = stand().handsAt(0.0f, 1.25f, 0.4f).copy(elbowPole = v(0, -1, 0.3)).legs { s -> if (s > 0) legAlong(s, v(0.8, -0.6)) else foot(s) }
                val b = a.legs { s -> if (s > 0) legAlong(s, v(-0.5, -0.85)) else foot(s) }
                props += Prop.Wall(0.0f).let { Prop.Pole(0.0f) }
                keys = listOf(key(a, "Swing forward", 0f, 0.6f), key(b, "And back", 0f, 0.6f))
                steps = listOf("Hold a wall or post beside you.", "Swing one leg forward and back, letting the range grow.", "Then swing it side to side in front of you. Switch legs.")
                return Motion(keys, props, steps, view = -10f, alternate = true)
            }
            Warm.HIP_OPENERS -> {
                val a = stand().legs { s -> if (s > 0) hip(s) + v(0.25, -0.45, 0.0) else foot(s) }.copy(kneePole = v(1, 0.5, 0.1))
                val b = stand().legs { s -> if (s > 0) hip(s) + v(-0.1, -0.45, sideZ(s) * 0.4f) else foot(s) }.copy(kneePole = v(0, 0.5, 1))
                keys = listOf(key(a, "Knee up in front", 0f, 0.7f), key(b, "Open it out to the side", 0f, 0.7f))
                steps = listOf("Stand tall, hands on your hips.", "Lift one knee in front and circle it out to the side, then lower.", "Do it in and out, then switch legs.")
                return Motion(keys, props, steps, view = -40f, alternate = true)
            }
            Warm.WALL_DRILL -> {
                props += Prop.Wall(1.15f)
                val a = line(-0.1f, 0.12f, 1.25f).copy(elbowPole = v(0, -1, 0.3)).straightLegs().handsAt(1.1f, 1.3f, 0.25f)
                val b = a.legs { s -> if (s > 0) hip(s) + v(0.3, -0.35) else foot(s) }.copy(kneePole = v(1, 0.3, 0.1))
                keys = listOf(key(b, "Switch legs fast", 0.3f, 0.25f), key(Motion.mirror(b).handsAt(1.1f, 1.3f, 0.25f), "Hold the knee high", 0.3f, 0.25f))
                steps = listOf("Lean into a wall at about forty-five degrees, hands on it.", "Lift one knee to hip height, toes pulled up.", "Switch legs quickly, driving the foot down under your hips.")
                return Motion(keys, props, steps, view = 25f)
            }
            Warm.TOWEL_WRING -> {
                val a = stand().copy(elbowPole = v(-1, -0.4, 0.3)).arms { s -> local(v(0.35, 0.28, 0.08f * s)) }
                keys = listOf(key(a, "Twist hard one way", 0.4f, 0.6f), key(a.arms { s -> local(v(0.35, 0.28 + 0.04f * s, 0.08f * s)) }, "Then the other", 0.4f, 0.6f))
                steps = listOf("Hold a rolled towel in front of you with both hands.", "Wring it hard like you're squeezing water out.", "Switch directions. Squeeze for a few seconds each way.")
            }
        }
        return Motion(keys, props, steps, view = -30f)
    }
}
