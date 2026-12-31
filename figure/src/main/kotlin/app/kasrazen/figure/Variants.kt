package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise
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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Exercises whose movement differs from the rest of their chain, by ID. [Demos] looks here first. */
internal object Variants {
    private const val BAR = 2.3f
    private const val WY = BAR - 0.05f
    private const val ANKLE = Dims.ANKLE_H
    private val floor = listOf<Prop>(Prop.Floor)
    private fun stand(w: Float = 0.11f) = Pose().feetAt(0f, ANKLE, w)

    /** The same demo with every pose changed. */
    private fun Motion.with(props: List<Prop> = this.props, steps: List<String> = this.steps, sides: Boolean = alternate, f: Pose.() -> Pose) =
        Motion(keys.map { it.copy(pose = it.pose.f()) }, props, steps, view, tilt, sides)

    fun of(e: Exercise): Motion? = Fixes.of(e) ?: base(e)

    /** Before [Fixes]. */
    fun base(e: Exercise): Motion? = when (e.id) {
        "reverse_hyperextension" -> reverseHyper()
        "hyperextension" -> hyper(angled = false)
        "angled_hyperextension" -> hyper(angled = true)
        "prone_lat_pulldown" -> prone(pull = true)
        "reverse_snow_angels" -> prone(pull = false)
        "back_widow" -> backWidow()
        "floor_slide_pulldown" -> floorSlide()
        "back_leg_lift" -> backLegLift()
        "crab_walk" -> crabWalk()
        "head_bridge" -> headBridge(false)
        "oa_head_bridge" -> headBridge(true)
        "teardrop_bow_pose" -> bow()
        "decline_bridge" -> declineBridge(false)
        "decline_one_leg_bridge" -> declineBridge(true)
        "bridge_backbend" -> backbend()
        "decline_sit_up" -> declineSitUp()
        "inverted_sit_up" -> invertedSitUp()
        "corkscrew" -> corkscrew(1)
        "reverse_corkscrew" -> corkscrew(-1)
        "seated_pike_leg_lift" -> seatedPike()
        "hanging_oblique_knee_raise" -> obliqueKnees()
        "windshield_wiper" -> hangingWiper()
        "one_arm_toes_to_bar" -> Upper.pullUp(Upper.PullKind.TOES_TO_BAR, oneArm = true)
        "l_hang" -> Motion(hold(hang().legsDir(v(1, 0.05)).copy(arch = -0.4f), "Legs level. Hold.", 0.006f), listOf(Prop.Floor, Prop.Bar(BAR)),
            listOf("Hang from the bar with straight arms.", "Lift your straight legs until they are level with the floor.", "Pull the bar down toward your hips and hold."), view = -32f, tilt = 4f)
        "weighted_ab_wheel" -> Lower.rollout(Lower.Rollout.STRAIGHT).let { m -> m.with(m.props + Prop.Gear(Kit.BACK_PLATE)) { this } }
        "ankle_weight_toes_to_bar" -> Upper.pullUp(Upper.PullKind.TOES_TO_BAR).let { m -> m.with(m.props + Prop.Gear(Kit.FEET_WEIGHT)) { this } }
        "weighted_dragon_flag" -> Lower.dragonFlag(Lower.Flag.FULL).let { m -> m.with(m.props + Prop.Gear(Kit.FEET_WEIGHT)) { this } }
        "elevated_friction_pistol" -> Lower.oneLeg(Lower.OneLeg.PISTOL).let { m -> m.with(listOf(Prop.Floor, Prop.Block(-0.16f, 0.26f, 0.26f)), listOf("Stand on one leg on a low, sturdy box with the other leg out in front.") + m.steps.drop(1)) {
            v(0, 0.26).let { d -> shift(d).copy(footL = footL + d, footR = footR + d, handL = handL + d, handR = handR + d) } } }
        "weighted_pistol_squat" -> Lower.oneLeg(Lower.OneLeg.PISTOL).let { m -> m.with(listOf<Prop>(Prop.Gear(Kit.PLATE)) + m.props, listOf("Stand on one leg, holding a weight in front of your chest.") + m.steps.drop(1)) { arms { s -> local(v(0.36, 0.54, 0.13f * s)) }.copy(elbowPole = v(-0.2, -0.3, 1)) } }
        "towel_curl" -> towelCurl()
        "uneven_pullup" -> unevenPullUp()
        "switchgrip_pullup" -> switchGrip()
        "typewriter_pullup" -> acrossTheBar(circle = false)
        "around_the_world_pullup" -> acrossTheBar(circle = true)
        "kipping_muscle_up" -> kipping()
        "explosive_pullup" -> Upper.pullUp(Upper.PullKind.CHEST).let { m -> Motion(listOf(m.keys[0].copy(say = "Pull as fast as you can", move = 0.4f, ease = Ease.OUT), m.keys[1].copy(pose = m.keys[1].pose.up(0.05f), hold = 0.05f)), m.props, listOf("Hang from the bar.", "Pull as fast as you can, chest toward the bar.", "Lower slowly."), m.view, m.tilt) }
        "rope_climbing" -> ropeClimb()
        "vertical_flag" -> Upper.flag(Upper.Shape.FULL, press = true).let { m -> Motion(hold(m.keys[0].pose, "Push with the bottom arm, pull with the top. Hold.", 0.006f), m.props, listOf("Grab a vertical pole with both hands, arms wide.", "Push hard with the bottom arm and pull with the top arm.", "Lift your feet off the floor and hold your body at a steep angle."), m.view, m.tilt) }
        "kata" -> kata()
        "bunny_hop" -> bunnyHop()
        "skips_for_height" -> skipsForHeight()
        "fast_leg" -> Sport.run(Sport.Gait.JOG).let { m -> val fast = Sport.run(Sport.Gait.HIGH_KNEES).keys.take(4); Motion(m.keys + m.keys.take(4) + fast.map { it.copy(move = 0.09f, say = "One fast cycle") } + m.keys.takeLast(4), m.props, listOf("Jog easily.", "Every third step, whip one leg through a fast cycle, heel to hip.", "Strike down and go back to the jog."), m.view, m.tilt) }
        "towel_door_row_pause" -> Demos.chain(e).let { m -> Motion(listOf(m.keys[0], m.keys[1].copy(hold = 2f, move = 3f, say = "Hold 2 s, then lean back, 3 s")), m.props, m.steps, m.view, m.tilt, m.alternate) }
        "archer_towel_door_row" -> Demos.chain(e).let { m -> m.with(steps = m.steps.take(2) + listOf("One hand pulls to your chest while the other only guides with a longer arm.", "Lean back slowly, then switch sides."), sides = true) { this }.let { a -> Motion(listOf(a.keys[0], a.keys[1].copy(pose = a.keys[1].pose.let { p -> p.copy(yaw = -16f, handL = p.handL + v(0.13, -0.06, -0.02)) })), a.props, a.steps, a.view, a.tilt, true) } }
        "beginner_shrimp_squat" -> freeShrimp(toes = true)
        "intermediate_shrimp_squat" -> freeShrimp(toes = false)
        "l_sit_muscle_up" -> Upper.pullUp(Upper.PullKind.MUSCLE_UP, rings = true).with(steps = listOf("Hang from the rings and lift your straight legs to an L.", "Pull high and lean over the rings with your legs still up.", "Press to straight arms, then lower under control.")) { legs { s -> legAlong(s, v(1, 0.02)) } }
        "oa_straight_muscle_up" -> Upper.pullUp(Upper.PullKind.MUSCLE_UP).with(sides = true) { shift(v(0, 0, -0.16)).let { p -> p.copy(handR = p.handR.copy(z = 0.18f), handL = p.local(v(0.04, 0.10, -0.52)), elbowPole = p.elbowPole.copy(z = 1.0f), elbowPoleL = v(-0.6, 0, 1)) } }
        "mu_negative" -> negative(Upper.pullUp(Upper.PullKind.MUSCLE_UP), listOf(4, 3, 2, 1, 0), "Step back up to the top")
        "wall_headstand_pushup_negative" -> negative(Upper.handstand(Upper.Hs.HSPU_WALL), listOf(0, 1), "Kick back up")
        "straight_leg_ab_wheel_negative" -> negative(Lower.rollout(Lower.Rollout.STRAIGHT), listOf(0, 1), "Knees down and walk back up")
        "fingertip_pushup" -> Upper.pushUp(Upper.PushUp()).let { m -> m.with(listOf<Prop>(Prop.Gear(Kit.FINGERTIPS)) + m.props, listOf("Spread your fingers and stand on the tips, fingers slightly bent.") + m.steps.drop(1)) { up(0.035f).arms { s -> hand(s) + v(-0.02, 0.085) } } }
        "side_to_side_pushup" -> sideToSide()
        "angled_bridge" -> angledBridge()
        "tuck_up_crunch" -> tuckUpCrunch()
        "straight_leg_ab_wheel_ramp" -> rampRollout()
        "ring_pallof_press" -> Demos.chain(e).let { m -> m.with(listOf(Prop.Floor, Prop.Strap(v(0.1, 2.7, 0.95), ring = true)), listOf("Stand side-on to a hanging ring and hold it at your chest with the strap tight.", "Press your hands straight out in front and don't let it twist you.", "Hold two seconds, bring it back in. Do both sides.")) { this } }
        "sprint" -> Sport.run(Sport.Gait.SPRINT).let { m -> m.with(steps = listOf("Lean forward from the ankles, your whole body in one line.", "Push hard, long and low for the first steps.", "Rise a little with every step until you run tall.")) { copy(pitch = pitch + 14f) } }
        "strides", "build_up_runs" -> Sport.run(Sport.Gait.RUN).let { m -> Motion(m.keys.map { it.copy(move = it.move * 0.8f) }, m.props, if (e.id == "strides") listOf("Run fast but relaxed, about three quarters of your best.", "Stay tall with quick, light steps.", "Walk back between runs.") else listOf("Start at a jog.", "Build smoothly until you are at about 80%.", "Walk back to recover."), m.view, m.tilt) }
        "speed_bounds" -> Demos.chain(e).let { m -> Motion(m.keys.map { it.copy(move = it.move * 0.75f) }, m.props, listOf("Bound from leg to leg at speed.", "Long strides, but quick off the ground.", "Count your contacts and try to use one fewer."), m.view, m.tilt) }
        "easy_kick_25" -> kickBoard()
        "bobbing_bubbles" -> inShallows(hold = true, walk = false)
        "swim_basics" -> inShallows(hold = false, walk = true)
        "face_in_water" -> inShallows(hold = false, walk = false)
        "downward_dog_pushup" -> Demos.chain(e).let { m -> m.with(steps = listOf("Hips high, feet wide apart, hands shoulder-width.") + m.steps.drop(1)) { legs { s -> foot(s).copy(z = sideZ(s) * 0.30f) } } }
        "sphinx_pushup" -> tigerBend().let { m -> Motion(listOf(m.keys[1].copy(hold = 0.5f), m.keys[0]), m.props, listOf("Start on your forearms, elbows under your shoulders, body straight.", "Press through your palms until your arms are straight.", "Lower back onto your forearms slowly."), m.view, m.tilt) }
        "two_finger_pushup" -> Upper.pushUp(Upper.PushUp()).let { m -> m.with(listOf<Prop>(Prop.Gear(Kit.TWO_FINGERS)) + m.props, listOf("Stand on the thumb and first finger of each hand, the other fingers folded in.") + m.steps.drop(1)) { up(0.035f).arms { s -> hand(s) + v(-0.02, 0.085) } } }
        "fingertip_hang" -> Upper.pullUp(Upper.PullKind.DEAD_HANG).let { m -> m.with(listOf<Prop>(Prop.Gear(Kit.FINGERTIPS)) + m.props + Prop.Block(0.16f, 0.62f, 0.45f), listOf("Hook just your fingertips over the bar or a ledge.", "Rest your feet on a chair in front of you to take some of the weight.", "Keep the holds short. Take less weight on your feet as you get stronger.")) { legs { s -> v(0.34, 0.45f + ANKLE, sideZ(s) * 0.10f) }.copy(kneePole = v(1, 0.2, 0.1)) } }
        "partial_archer_pushup" -> Demos.chain(e).let { m -> m.with(steps = listOf("One hand under your shoulder, the other out to the side with a little bend in the elbow.") + m.steps.drop(1)) { copy(handL = handL.copy(z = sideZ(-1) * 0.50f), elbowPoleL = v(-0.35, -0.6, 1)) } }
        "straddle_oa_pushup", "ring_straddle_oa_pushup" -> Demos.chain(e).let { m -> m.with(steps = m.steps + "The wider your feet, the easier it is. Bring them closer as you get stronger.") { straightLegs(0.42f) } }
        "oa_plank" -> Demos.chain(e).with { straightLegs(0.14f) }
        "straddle_oa_row" -> Demos.chain(e).with { straightLegs(0.34f) }
        "one_leg_nordic" -> Lower.nordic(1f).let { m -> m.with(steps = listOf(m.steps[0], "Lift one foot free and keep that thigh in line with your body.") + m.steps.drop(2), sides = true) { legs { s -> if (s < 0) v(-0.17, 0.46, sideZ(s) * 0.12f) else foot(s) }.copy(kneePoleL = v(0.2, -1, 0.1)) } }
        "high_one_arm_pullup" -> Demos.chain(e).let { m -> Motion(m.keys.mapIndexed { i, k -> if (i == 1) k.copy(pose = k.pose.up(0.07f), say = "Pull your chest up to the bar") else k }, m.props, m.steps, m.view, m.tilt, m.alternate) }
        "russian_dip" -> forearmDip().let { m -> val deep = Upper.dip(Upper.DipKind.BARS).keys[1].pose; Motion(listOf(key(m.keys[0].pose, "Lower, 2 s", 0.4f, 1.8f), key(deep, "Roll back onto your forearms", 0.1f, 0.9f), key(m.keys[1].pose, "Roll forward again", 0.4f, 0.9f), key(deep, "Press up, 1 s", 0.1f, 1f)), m.props, listOf("Lower into a deep dip.", "Roll back until your forearms rest on the bars.", "Roll forward into the dip again and press up."), m.view) }
        "oa_elbow_lever" -> Upper.elbowLever().with(sides = true) { copy(handL = armAlong(-1, v(1, 0.05, -0.7)), elbowPoleL = v(0, 0, 1)).legs { s -> legAlong(s, -frame.u + v(0, 0.02)) } }
        "oa_handstand_progression" -> shiftToOneHand()
        "iron_cross_progression" -> Upper.ironCross().let { m -> m.with(listOf(Prop.Floor, Prop.Rings(1.26f, 0f, 0.64f, 2.8f)), listOf("Start in a support on the rings.", "Lower with locked arms only as far as you control, arms out at an angle.", "Hold. Go lower over months, with bands to help.")) { arms { s -> v(0, 1.24, sideZ(s) * 0.64f) } } }
        "fingertip_drag" -> Sport.swim(Sport.Stroke.FINGER_DRAG)
        "bilateral_breathing" -> Sport.swim(Sport.Stroke.BILATERAL)
        "combat_sidestroke" -> Sport.swim(Sport.Stroke.COMBAT)
        "rto_dip" -> turnedOut(e).let { m -> Motion(m.keys.mapIndexed { i, k -> k.copy(pose = k.pose.copy(turnout = if (i == 0) 40f else 0f)) }, m.props, m.steps.take(1) + "Turn the rings out at the top. Let them turn back as you lower." + m.steps.drop(2), m.view, m.tilt) }
        "rto_45_dip", "rto_75_dip", "rto_90_dip" -> e.id.substringAfter("rto_").substringBefore("_").toFloat().let { a -> turnedOut(e).let { m -> m.with(steps = m.steps.take(1) + "Keep the rings turned out ${a.toInt()}° the whole way${if (a == 90f) ", palms straight ahead" else ""}." + m.steps.drop(2)) { copy(turnout = a) } } }
        "rto_pushup", "rto_archer_pushup", "rto_pp_pushup", "rto_support_hold", "rto_l_sit" -> turnedOut(e)
        "shrimp_squat" -> shrimp(both = false, step = 0f)
        "two_hand_shrimp_squat" -> shrimp(both = true, step = 0f)
        "elevated_two_hand_shrimp_squat" -> shrimp(both = true, step = 0.18f)
        "sliding_pushup" -> Upper.pushUp(Upper.PushUp(archer = true)).let { m -> m.with(m.props + Prop.Gear(Kit.HAND_TOWELS)) { this } }
        "uphill_sprint" -> hill()
        "stair_sprint" -> stairs()
        "wicket_runs" -> wickets()
        "resisted_sprint" -> Sport.run(Sport.Gait.SPRINT).let { m -> m.with(m.props + Prop.Tether(v(-1.9, 1.0, 0)), listOf("A partner or band holds you back lightly.", "Lean in and push hard, like a start.", "You should still move fast.")) { copy(pitch = pitch + 8f) } }
        "hurdle_hops" -> Sport.jump(Sport.Jump.HURDLE).let { m -> m.with(listOf(Prop.Floor, Prop.Cone(0.42f, 0f, 0.26f)), listOf("Stand in front of a low cone.", "Dip and hop over it with both feet, knees up.", "Land softly and go straight into the next one.")) { this } }
        "kick_board" -> kickBoard()
        "one_arm_ab_wheel" -> Lower.rollout(Lower.Rollout.ONE_ARM).with(sides = true) { copy(handR = handR.copy(z = 0.15f), handL = local(v(-0.10, 0.06, -0.24)), elbowPoleL = v(-0.6, 0, 1)) }
        "oa_dragon_flag" -> Lower.dragonFlag(Lower.Flag.FULL).with(sides = true) { copy(handL = local(v(0.17, 0.14, -0.10)), elbowPoleL = v(-0.4, 0, 1)) }
        "dragon_press", "ol_dragon_press", "oa_dragon_press" -> dragonPress(oneLeg = e.id == "ol_dragon_press", oneArm = e.id == "oa_dragon_press")
        "wide_grip_l_sit" -> Lower.lSit(Lower.Sit.L).let { m -> m.with(listOf(Prop.Floor, Prop.Handles(0f, 0.42f, 0.12f))) { up(-0.04f).legs { s -> foot(s) - v(0, 0.04) }.arms { s -> v(0, 0.2, sideZ(s) * 0.42f) } } }
        "side_hyperextension" -> sideHyper()
        "ankle_dribbles" -> Sport.run(Sport.Gait.DRIBBLES)
        "b_march" -> Sport.run(Sport.Gait.B_MARCH)
        "b_skip" -> Sport.run(Sport.Gait.B_SKIP)
        "straight_leg_bound" -> Sport.run(Sport.Gait.STRAIGHT)
        "single_leg_bounds" -> Sport.jump(Sport.Jump.ONE_LEG_HOP)
        "carioca" -> carioca()
        "wheel_kick" -> wheelKick()
        "tornado_kick" -> tornadoKick()
        "aerial_cartwheel" -> aerial()
        "handspring" -> handspring()
        "front_flip" -> frontFlip()
        "slackline" -> slackline()
        "parkour" -> Sport.jump(Sport.Jump.BROAD).with(listOf(Prop.Floor, Prop.Block(-0.18f, 0.26f, 0.22f), Prop.Block(0.78f, 1.22f, 0.22f)),
            listOf("Stand on a low, solid edge with a second one a short jump away.", "Swing your arms back, dip and jump across.", "Land on both feet, quietly, and hold your balance.", "Add distance before you add height. Learn rolls and low vaults next.")) { v(0, 0.22).let { d -> shift(d).copy(footL = footL + d, footR = footR + d, handL = handL + d, handR = handR + d) } }
        "deep_step_up" -> Lower.split(Lower.Split.STEP_UP, step = 0.42f).let { m -> Motion(m.keys, m.props, listOf("Stand facing a sturdy box about knee high.") + m.steps.drop(1), m.view, m.tilt, m.alternate) }
        "gym_climbing", "mountain_climbing" -> climb()
        "band_lat_pulldown" -> bandPulldown()
        "assisted_cossack_squat" -> Lower.oneLeg(Lower.OneLeg.COSSACK).with(listOf(Prop.Floor, Prop.Pole(0.62f))) { copy(handL = v(0.56, 1.0, -0.02), elbowPoleL = v(0, -1, 0.4)) }
        "tuck_one_leg_nordic" -> Lower.nordic(1f).with(sides = true) { legs { s -> if (s < 0) hip(s) + frame.f * 0.34f - frame.u * 0.34f else foot(s) }.copy(kneePoleL = v(1, 1, 0.1)) }
        "kickthrough_burpee" -> kickthroughBurpee()
        "roll_burpee" -> rollBurpee()
        "one_leg_burpee" -> Sport.jump(Sport.Jump.BURPEE).with(sides = true) {
            legs { s -> if (s > 0) foot(s) else if (pitch > 70f) legAlong(s, -frame.u - frame.f * 0.25f) else hip(s) - frame.f * 0.30f - frame.u * 0.50f }.arms { s -> hand(s) + v(0, 0, sideZ(s) * -0.03f) }.copy(kneePoleL = v(1, -0.3, 0))
        }
        "jump_step_up" -> jumpingStepUp()
        "depth_jump" -> depthJump()
        "towel_pullup" -> towelPullUp()
        "clap_pullup" -> clapPullUp()
        "pullover" -> barPullover()
        "wide_row" -> Upper.row(Upper.RowKind.BAR, steep = 0.25f).with { arms { s -> hand(s).copy(z = sideZ(s) * 0.42f) } }
        "front_lever_negative" -> levers(listOf(inverted() to "Lower as slowly as you can, 4 s", lever() to "Tuck and go back up"), 0.4f, listOf(3.5f, 1.2f))
        "fl_to_inverted" -> levers(listOf(lever() to "Pull your hips up to the rings, 1.5 s", inverted() to "Lower to the lever, 3 s"), 0.6f, listOf(1.5f, 3f))
        "hanging_pull_fl_to_inverted" -> levers(listOf(hang() to "Pull up into the lever", lever() to "Keep pulling until you are upside down", inverted() to "Lower through the lever", lever() to "And back to the hang"), 0.2f, listOf(1.3f, 1.3f, 1.5f, 1.3f))
        "pull_360" -> levers(listOf(hang() to "Pull through the front lever", lever() to "On to upside down", inverted() to "Lower behind into the back lever", backLever() to "Pull back up", inverted() to "Lower to the front lever", lever() to "Back to the hang"), 0.1f, listOf(1.2f, 1.2f, 1.4f, 1.4f, 1.4f, 1.2f))
        "tuck_ice_cream_maker" -> levers(listOf(turned(90f, v(-0.16, WY - 0.52f)).tucked() to "Pull up to the top, 1 s", turned(22f, v(-0.20, WY - 0.24f)).copy(elbowPole = v(0.15, -1, 0.9)).tucked() to "Lean back into the lever, 2 s"), 0.4f, listOf(1.2f, 2f))
        "adv_tuck_skin_the_cat" -> Upper.backLever(Upper.Shape.TUCK, skinTheCat = true, folded = Upper.Shape.ADV_TUCK)
        "pike_skin_the_cat" -> Upper.backLever(Upper.Shape.TUCK, skinTheCat = true, folded = Upper.Shape.FULL)
        "back_lever_pullout" -> levers(listOf(backLever() to "Pull back up to upside down, 1.5 s", inverted() to "Lower to the back lever, 3 s"), 0.6f, listOf(1.5f, 3f))
        "hs_lower_to_bl" -> handstandToLever()
        "bent_arm_pullup_to_bl" -> levers(listOf(inverted() to "Lower slowly behind you, 3 s", backLever() to "Pull back up"), 0.6f, listOf(3f, 1.5f))
        "german_hang_pullout" -> Upper.backLever(Upper.Shape.TUCK, skinTheCat = true).let { m -> Motion(listOf(m.keys[4], m.keys[5], m.keys[6].copy(hold = 0.5f), m.keys[3]), m.props, listOf("Start in the German hang, arms behind you, feet hanging down.", "Tuck your knees and pull your hips back up over your shoulders.", "Lower back down slowly."), m.view, m.tilt) }
        "assisted_iron_cross" -> Upper.ironCross().let { m -> m.with(m.props + Prop.Block(-0.25f, 0.25f, 0.11f)) { this } }
        "iron_cross_to_bl" -> crossToLever()
        "inverted_cross" -> invertedCross()
        "victorian_cross" -> victorian()
        "ring_curl" -> Upper.row(Upper.RowKind.RINGS, steep = 0.7f).with { copy(underhand = true, elbowPole = v(1, -0.5, 0.25)) }
        "pelican_pushup" -> pelican()
        "lalanne_pushup" -> lalanne().let { m -> m.with(listOf<Prop>(Prop.Gear(Kit.FINGERTIPS)) + m.props) { up(0.03f).arms { s -> hand(s) + v(-0.03, 0.085) } } }
        "tiger_bend_pushup" -> tigerBend()
        "knuckle_pushup" -> knuckles(Upper.PushUp())
        "knuckle_diamond_pushup" -> knuckles(Upper.PushUp(grip = Upper.Grip.CLOSE), 0.18f)
        "knuckle_pp_pushup" -> knuckles(Upper.PushUp(lean = 0.22f), 0.36f)
        "knuckle_archer_pushup" -> knuckles(Upper.PushUp(archer = true))
        "uneven_pushup" -> unevenPushUp()
        "depth_pushup" -> depthPushUp()
        "clap_pushup" -> airPushUp(clap = true)
        "aztec_pushup" -> airPushUp(clap = false)
        "eight_angle_pose" -> eightAngle()
        "pendant_pose" -> pendant()
        "sa_planche_to_hs" -> plancheToHandstand()
        "tuck_handstand" -> Upper.handstand(Upper.Hs.FREE).with(steps = listOf("Kick up into a handstand.", "Bend your knees to your chest and keep your hips over your shoulders.", "Balance with your fingers and hold.")) { tucked() }
        "one_leg_elbow_lever" -> Upper.elbowLever().with(sides = true) { legs { s -> if (s < 0) hip(s) - frame.u * 0.36f + frame.f * 0.16f else legAlong(s, -frame.u) }.copy(kneePoleL = v(-0.5, -0.5, 0.1)) }
        "elbow_lever" -> Upper.elbowLever().with { legs { s -> legAlong(s, -frame.u + v(0, 0.02)) } }
        "ring_elbow_lever" -> Upper.elbowLever().let { m -> m.with(listOf(Prop.Floor, Prop.Rings(FW + 0.12f, 0f, 0.14f))) { up(0.12f).legs { s -> foot(s) + v(0, 0.12) }.arms { s -> hand(s) + v(0, 0.12) } } }
        "oa_straddle_elbow_lever" -> Upper.elbowLever().with(sides = true) { copy(handL = armAlong(-1, v(1, 0.05, -0.7)), elbowPoleL = v(0, 0, 1)) }
        "oa_elbow_lever_press" -> leverPress()
        "straight_oa_handstand" -> Upper.handstand(Upper.Hs.ONE_ARM).with { legs { s -> legAlong(s, v(0, 1, sideZ(s) * 0.02f)) } }
        "accel_30", "accel_40" -> start(threePoint = true)
        "crouch_start_30", "race_model_100" -> start(threePoint = false)
        "falling_start_20" -> fallingStart()
        "flip_turn" -> turn(flip = true)
        "open_turn" -> turn(flip = false)
        "catch_up" -> crawl(oneArm = false)
        "single_arm_free" -> crawl(oneArm = true)
        "fist_drill" -> Sport.swim(Sport.Stroke.FREESTYLE).with { copy(fists = true) }
        "individual_medley" -> medley()
        "side_kick" -> if (e.chainId == "kicks") null else sideKickSwim()
        "sculling" -> sculling()
        "underwater_dolphin" -> dolphin()
        "ring_shoulder_stand" -> ringInverted(0.26f, null)
        "ring_hspu" -> ringInverted(0.26f, 0.24f)
        "ring_strap_hspu" -> ringInverted(0.26f, 0.24f).let { m -> m.with(steps = listOf("Kick up to a handstand on low rings and rest your feet against the straps.", "Lower slowly until your shoulders are near the rings, feet sliding down the straps.", "Press back up and turn the rings out.")) { legs { s -> v(foot(s).x, foot(s).y - 0.03f, sideZ(s) * 0.21f) } } }
        "ring_wide_hspu" -> ringInverted(0.26f, 0.38f)
        "impossible_dip" -> forearmDip().let { m -> Motion(m.keys.mapIndexed { i, k -> k.copy(say = if (i == 0) "Lower onto your forearms, 2 s" else "Press straight up from your forearms") }, m.props, listOf("Start at the top of a dip with locked arms.", "Lower until your forearms rest on the bars.", "Press back up from there without swinging forward first."), m.view) }
        "korean_dip" -> koreanDip()
        "bulgarian_dip" -> wideDip(0.37f, rings = false)
        "cross_dip" -> wideDip(0.42f, rings = false)
        "ring_wide_dip" -> wideDip(0.38f, rings = true)
        else -> null
    }

    // ------------------------------------------------------------------ back and bridges

    private fun reverseHyper(): Motion {
        val top = 0.72f
        fun at(d: V) = Pose(pelvis = v(0, top + 0.14f), pitch = 88f, nod = -15f, elbowPole = v(-0.3, -0.3, 1)).legsDir(d).handsAt(0.76f, top + FW, 0.30f)
        return Motion(rep(at(v(-0.38, -1)), at(v(-1, 0.03)), "Lift your legs, 1 s", "Lower slowly, 2 s", 1f, 2f), listOf(Prop.Floor, Prop.Block(0.17f, 1.1f, top, -0.36f, 0.36f, legs = true)),
            listOf("Lie face down on a sturdy table with your hips at the edge and your legs hanging.", "Hold the table and lift your straight legs until they are level with your body.", "Lower them slowly."), view = -28f)
    }

    private fun hyper(angled: Boolean): Motion {
        fun Pose.crossed() = copy(elbowPole = v(-0.2, -0.5, 1)).arms { s -> local(v(0.27, 0.36, 0.11f * s)) }
        val steps = listOf(if (angled) "Rest your hips on a low bench with your feet anchored on the floor." else "Lie face down with your hips at the edge of a table and your feet anchored.",
            "Hands by your chest. Lower your upper body slowly.", "Rise until your body is straight, not further.")
        if (angled) {
            fun at(p: Float) = Pose(pelvis = v(0, 0.82), pitch = p, nod = -5f, kneePole = v(1, 0, 0.1)).legsDir(v(-0.74, -0.70)).crossed()
            return Motion(rep(at(46f), at(112f), "Lower, 2 s", "Rise, 1 s"), listOf(Prop.Floor, Prop.Block(-0.40f, -0.14f, 0.36f), Prop.Bar(0.36f, -0.62f)), steps, view = -28f)
        }
        fun at(p: Float) = Pose(pelvis = v(0, 0.88), pitch = p, nod = -5f, kneePole = v(1, 0, 0.1)).legsDir(v(-1, 0)).crossed()
        return Motion(rep(at(88f), at(150f), "Lower, 2 s", "Rise, 1 s"), listOf(Prop.Floor, Prop.Block(-1.1f, -0.16f, 0.73f, -0.36f, 0.36f, legs = true), Prop.Bar(0.97f, -0.80f)), steps, view = -28f)
    }

    private fun prone(pull: Boolean): Motion {
        val up = Pose(pelvis = v(0, 0.12), pitch = 78f, arch = 0.7f, nod = -8f, elbowPole = v(-0.2, -1, 1)).legsDir(v(-1, 0.05))
        if (pull) return Motion(rep(up.armsLocal(v(0, 1, 0.14)), up.arms { s -> local(v(0.03, 0.56, 0.47f * s)) }, "Pull your elbows to your ribs, 1.5 s", "Reach back out, 1.5 s", 1.5f, 1.5f), floor,
            listOf("Lie face down with your arms overhead and lift your chest and arms.", "Pull your elbows down to your ribs as if pulling a bar.", "Squeeze, then reach back out."), view = -25f, tilt = 14f)
        val hips = up.arms { s -> local(v(0.02, -0.06, 0.36f * s)) }.copy(elbowPole = v(-1, 0, 0.4)); val side = up.armsLocal(v(0, 0.05, 1)).copy(elbowPole = v(-1, 0, 0.4)); val over = up.armsLocal(v(0, 1, 0.2)).copy(elbowPole = v(-1, 0, 0.4))
        return Motion(listOf(key(hips, "Sweep your arms out", 0.3f, 0.9f), key(side, "And overhead", 0f, 0.9f), key(over, "Sweep back", 0.3f, 0.9f), key(side, "To your hips", 0f, 0.9f)), floor,
            listOf("Lie face down with your arms by your hips and lift your chest.", "Sweep straight arms out and overhead without touching the floor.", "Sweep them back slowly."), view = -25f, tilt = 18f)
    }

    private fun backWidow(): Motion {
        fun at(deg: Float, arch: Float) = Pose(pelvis = v(0, 0.12), pitch = -90f + deg, yaw = 180f, arch = arch, kneePole = v(1, 0, 0.12), elbowPole = v(-1, -0.2, 0.5))
            .legs { s -> v(-0.48, ANKLE, sideZ(s) * 0.12f) }.arms { s -> local(v(0.24, 0.30, 0.37f * s)) }
        return Motion(rep(at(0f, 0f), at(12f, 0.35f), "Drive your elbows down, 1 s", "Lower, 2 s", 1f, 2f, 0.3f, 1f), floor,
            listOf("Lie on your back with your knees bent, elbows on the floor and forearms up.", "Drive your elbows into the floor to lift your upper back.", "Hold for a second and lower slowly."), view = -25f, tilt = 12f)
    }

    private fun floorSlide(): Motion {
        fun at(x: Float, p: Float) = Pose(pelvis = v(x, 0.13), pitch = p, nod = -10f, elbowPole = v(-0.3, -0.4, 1)).legsDir(v(-1, 0)).handsAt(0.86f, 0.09f, 0.30f)
        return Motion(rep(at(0f, 88f), at(0.24f, 80f), "Pull yourself forward, 1.5 s", "Slide back, 2 s", 1.5f, 2f), floor,
            listOf("Lie face down on a smooth floor with your arms ahead and your hands planted.", "Pull your body forward to your hands, elbows in and chest up.", "Slide back slowly."), view = -28f, tilt = 12f)
    }

    private fun backLegLift(): Motion {
        fun at(d: V) = Pose(pelvis = v(0, 0.13), pitch = 88f, elbowPole = v(-1, 0, 0.4)).legsDir(d).arms { s -> v(0.02, 0.09, sideZ(s) * 0.36f) }
        return Motion(rep(at(v(-1, 0)), at(v(-1, 0.28)), "Lift both legs, 1 s", "Lower slowly, 2 s", 1f, 2f, 0.3f, 1f), floor,
            listOf("Lie face down with your arms by your sides.", "Lift both straight legs together and squeeze your bum.", "Lower slowly."), view = -25f, tilt = 12f)
    }

    private fun crabWalk(): Motion {
        val base = torso(v(-0.15, 0.48), v(0.3, 0.6), faceUp = true).copy(elbowPole = v(-1, 0, 0)).handsAt(0.32f, FW, 0.24f).feetAt(-0.55f, ANKLE, 0.14f)
        val step = base.legs { s -> if (s < 0) foot(s) + v(-0.10, 0.09) else foot(s) + v(0.06, 0) }.arms { s -> if (s > 0) hand(s) + v(-0.09, 0.09) else hand(s) + v(0.05, 0) }
        return Motion(listOf(key(step, "Opposite hand and foot", 0.05f, 0.6f), key(Motion.mirror(step), "Step, step", 0.05f, 0.6f)), floor,
            listOf("Sit, hands behind you, feet flat, and lift your hips.", "Walk on your hands and feet, moving the opposite hand and foot together.", "Keep your hips high."), view = -30f)
    }

    private fun headBridge(oneArm: Boolean): Motion {
        val p = torso(v(-0.08, 0.60), v(0.32, 0.36), faceUp = true).copy(arch = 0.9f, elbowPole = v(0.2, 1, 0.3), nod = -62f).handsAt(0.42f, FW, 0.27f).feetAt(-0.5f, ANKLE, 0.15f)
            .let { if (oneArm) it.copy(handL = it.local(v(0.30, 0.12, -0.14)), elbowPoleL = v(0, 0, 1)) else it }
        return Motion(hold(p, "Hips high. Breathe.", 0.006f), floor, listOf("Lie on your back, feet flat, hands by your ears.", "Push your hips up and roll onto the top of your head, sharing the weight with your hands.",
            if (oneArm) "Lift one hand off the floor and hold, then switch." else "Push your chest out and hold."), view = -30f, alternate = oneArm)
    }

    private fun bow(): Motion {
        val p = Pose(pelvis = v(0, 0.17), pitch = 58f, arch = 1f, nod = -25f, elbowPole = v(-1, 0, 0.3)).legs { s -> v(-0.14, 0.60, sideZ(s) * 0.17f) }.let { it.copy(kneePole = it.pole(-1f, -0.2f, 0.25f)) }.arms { s -> v(-0.10, 0.62, sideZ(s) * 0.17f) }
        return Motion(hold(p, "Kick back into your hands. Breathe."), floor, listOf("Lie face down, bend your knees and hold your ankles.", "Kick back into your hands to lift your chest and thighs.", "Hold and breathe, then lower slowly."), view = -28f)
    }

    private fun declineBridge(oneLeg: Boolean): Motion {
        val p = torso(v(-0.05, 0.80), v(0.36, 0.45), faceUp = true).copy(arch = 1f, elbowPole = v(0, 1, 0.3), nod = -30f).handsAt(0.58f, FW, 0.24f)
            .legs { s -> if (oneLeg && s < 0) legAlong(s, v(-0.4, 1)) else v(-0.58, 0.40, sideZ(s) * 0.15f) }
            .let { p -> p.copy(toeR = p.footR + v(-0.16, -0.05), toeL = if (oneLeg) null else p.footL + v(-0.16, -0.05)) }
        return Motion(hold(p, "Push your chest out. Hold."), listOf(Prop.Floor, Prop.Block(-1f, -0.45f, 0.32f)), listOf("Lie on your back with your feet up on a low bench, hands by your ears.", "Push up through your hands and feet.",
            if (oneLeg) "Lift one leg toward the ceiling, then switch." else "Push your chest over your hands and hold."), view = -30f, alternate = oneLeg)
    }

    private fun backbend(): Motion {
        fun at(x: Float, y: Float, p: Float, arch: Float) = Pose(pelvis = v(x, y), pitch = p, arch = arch, nod = p * 0.25f, elbowPole = v(0, 1, 0.3)).feetAt(0f, ANKLE, 0.15f).let { it.copy(kneePole = it.pole(1f, 0.3f, 0.1f)) }
        val up = at(0f, Dims.STAND - 0.02f, 0f, 0f).armsLocal(v(0, 1, 0.12)); val lean = at(0.10f, 0.90f, -42f, 0.9f).armsLocal(v(0, 1, 0.12)); val reach = at(-0.10f, 0.84f, -90f, 1.1f).armsLocal(v(-0.1, 1, 0.12))
        val bridge = at(-0.42f, 0.72f, -128f, 1.1f).handsAt(-1.05f, FW, 0.24f)
        return Motion(listOf(key(up, "Hips forward, reach back", 0.4f, 1.1f), key(lean, "Keep reaching", 0f, 0.9f), key(reach, "Hands to the floor", 0f, 0.8f), key(bridge, "Push back up", 0.7f, 1f), key(reach, "Hips lead", 0f, 0.9f), key(lean, "Stand tall", 0f, 1f)), floor,
            listOf("Stand with your feet hip-width apart and arms overhead.", "Push your hips forward and reach back for the floor. Practise against a wall first.", "Land softly on your hands in a bridge, then come back the same way."), view = -28f)
    }

    // ------------------------------------------------------------------ core

    private fun declineSitUp(): Motion {
        val m = Lower.crunch(Lower.Crunch.SITUP)
        return m.with(listOf(Prop.Floor, Prop.Block(-1.15f, -0.52f, 0.40f)), listOf("Lie on your back with your feet hooked over a bench.", "Curl all the way up until your chest is near your knees.", "Lower slowly under control.")) { legs { s -> v(-0.68, 0.475, sideZ(s) * 0.12f) }.let { it.copy(kneePole = it.pole(0.1f, 1f, 0.12f)) } }
    }

    private fun invertedSitUp(): Motion {
        val bar = 1.75f; val hip = v(0.02, bar - 0.31f)
        fun at(p: Float): Pose {
            val q = Pose(pitch = p, yaw = 180f, arch = -0.4f, nod = 10f, elbowPole = v(0, 0.2, 1))
            return q.copy(pelvis = hip + q.frame.u * Dims.HIP_DROP).legs { s -> v(-0.40, bar - 0.10f, sideZ(s) * 0.10f) }.let { it.copy(kneePole = it.pole(0.4f, 1f, 0f)) }.arms { s -> local(v(-0.02, Dims.TORSO + 0.21f, 0.165f * s)) }
        }
        return Motion(listOf(key(at(182f), "Curl up toward your knees", 0.5f, 0.7f), key(at(222f), "Curl up toward your knees", 0f, 0.6f), key(at(256f), "Lower slowly", 0.3f, 1f), key(at(222f), "Lower slowly", 0f, 1f)), listOf(Prop.Floor, Prop.Bar(bar)),
            listOf("Hang by your knees from a sturdy bar, over something soft.", "Curl your chest up toward your knees.", "Lower slowly until you hang straight."), view = -28f)
    }

    private fun corkscrew(way: Int): Motion {
        val lifted = way < 0
        val base = Pose(pelvis = v(0, if (lifted) 0.17 else 0.12), pitch = if (lifted) -98f else -90f, yaw = 180f).arms { s -> v(0.15, 0.04, sideZ(s) * 0.7f) }
        fun side(z: Int) = base.copy(roll = 18f * z).legs { s -> legAlong(s, v(-0.25, if (hip(s).z * z > 0) 0.45 else 0.74, 0.8f * z)) }
        val up = base.legsDir(v(0, 1)); val low = base.legsDir(v(-1, 0.32))
        return Motion(listOf(key(up, "Circle your legs to one side", 0.2f, 1f), key(side(way), "Down and around", 0f, 1f), key(low, "Across to the other side", 0f, 1f), key(side(-way), "And back up", 0f, 1f)), floor,
            listOf("Lie on your back with your arms wide and your legs straight up.", "Draw a big circle with your feet, keeping your shoulders down.", if (lifted) "Let your hips lift as your legs come round. Go slowly." else "Keep your lower back pressed down, then circle the other way."), view = -25f, tilt = 14f)
    }

    private fun seatedPike(): Motion {
        fun at(y: Float) = Pose(pelvis = v(0, 0.13), pitch = -8f, elbowPole = v(-1, 0, 0.3), kneePole = v(0, 1, 0)).handsAt(-0.22f, FW, 0.27f).legsDir(v(1, y))
        return Motion(rep(at(0.0f), at(0.34f), "Lift, 1 s", "Lower, 1 s", 1f, 1f, 0.2f, 0.4f), floor, listOf("Sit with your legs straight and together, hands on the floor just behind your hips.", "Lift both straight legs without leaning back.", "Lower them until they almost touch, and repeat."), view = -28f)
    }

    private fun hang(): Pose = torso(v(0, WY - 0.54f - TO_SH), v(0, WY - 0.54f)).copy(elbowPole = v(0.15, -1, 0.9)).handsAt(0f, WY, 0.28f).legsDir(v(0.06, -1))

    private fun obliqueKnees(): Motion {
        val up = hang().copy(yaw = 32f, arch = -0.4f).legs { s -> hip(s) + frame.f * 0.40f - v(0, 0.12) }.copy(kneePole = v(0.6, 1, 0.05))
        return Motion(rep(hang(), up, "Knees up to one side, 1 s", "Lower, 2 s", 1f, 2f), listOf(Prop.Floor, Prop.Bar(BAR)),
            listOf("Hang from the bar with straight arms.", "Turn your hips and lift your knees toward one elbow.", "Lower slowly and switch sides."), view = -40f, tilt = 4f, alternate = true)
    }

    private fun hangingWiper(): Motion {
        val base = torso(v(0.18, WY - 0.52f - TO_SH * 0.64f), v(-0.17, WY - 0.52f)).copy(pitch = -50f, arch = -0.6f, nod = 15f, elbowPole = v(0.15, -1, 0.9), kneePole = v(0.3, 1, 0))
            .let { it.copy(pelvis = v(-0.17, WY - 0.52f) - it.frame.u * TO_SH) }.handsAt(0f, WY, 0.28f)
        val up = base.legs { s -> legAlong(s, v(0.12, 1, sideZ(s) * -0.02f)) }
        fun side(z: Int) = base.copy(roll = 14f * z).legs { s -> legAlong(s, v(0.55, if (hip(s).z * z > 0) 0.42 else 0.68, 0.75f * z)) }
        return Motion(listOf(key(up, "Swing your legs to one side", 0.1f, 1f), key(side(1), "Back over", 0.1f, 1f), key(up, "To the other side", 0.1f, 1f), key(side(-1), "Back over", 0.1f, 1f)), listOf(Prop.Floor, Prop.Bar(BAR)),
            listOf("Hang from the bar and lift your legs until your toes reach it.", "Swing your legs from side to side like a windshield wiper.", "Keep it slow and controlled."), view = -45f, tilt = 4f)
    }

    private fun sideHyper(): Motion {
        fun at(r: Float) = Pose(pelvis = v(-0.1, 0.20), yaw = -90f, roll = -(90f - r), elbowPole = v(0, 0.2, 1)).legs { s -> legAlong(s, v(-1, if (s > 0) 0.05 else -0.07, 0)) }
            .let { it.copy(handR = it.local(v(-0.02, Dims.TORSO + 0.21, 0.165)), handL = it.local(v(0.30, 0.22, -0.02)), elbowPoleL = v(0.3, 0.2, 1)) }
        return Motion(rep(at(8f), at(32f), "Lift your upper body, 1 s", "Lower slowly, 2 s", 1f, 2f), listOf(Prop.Floor, Prop.Bar(0.42f, -0.94f)),
            listOf("Lie on your side with your feet anchored under a couch.", "Lift your upper body sideways off the floor.", "Lower slowly, then switch sides."), view = 0f, alternate = true)
    }

    // ------------------------------------------------------------------ running

    private fun carioca(): Motion {
        fun at(l: V, r: V, yaw: Float) = Pose(pelvis = v(0, 0.88), yaw = yaw, pitch = 6f, elbowPole = v(-1, 0, 0.3), kneePole = v(1, 0, 0.05)).copy(footL = l, footR = r).arms { s -> shoulder(s) + v(0.05, -0.12, sideZ(s) * 0.48f) }
        val wide = at(v(0, ANKLE, -0.24), v(0, ANKLE, 0.24), 0f)
        val front = at(v(0.42, ANKLE, 0.0), v(-0.32, ANKLE, 0.0), 14f); val behind = at(v(-0.42, 0.11, 0.0), v(0.28, ANKLE, 0.0), -14f)
        return Motion(listOf(key(wide, "Cross in front", 0f, 0.45f), key(front, "Step out", 0f, 0.45f), key(wide, "Cross behind", 0f, 0.45f), key(behind, "Step out", 0f, 0.45f)), floor,
            listOf("Move sideways, crossing one foot in front, then behind the other.", "Let your hips rotate while your shoulders stay square.", "Go both ways."), view = -55f, tilt = 8f)
    }

    private fun start(threePoint: Boolean): Motion {
        val set = Pose(pelvis = v(-0.22, 0.82), pitch = 114f, nod = -25f, elbowPole = v(-0.3, 0, 1), kneePole = v(1, 0.3, 0)).copy(footL = v(-0.12, 0.10, -0.10), footR = v(-0.60, 0.13, 0.10)).handsAt(0.24f, FW, 0.24f)
            .let { if (threePoint) it.copy(handL = it.local(v(-0.16, 0.06, -0.30)), elbowPoleL = v(-1, 0.3, 0.3)) else it }
        fun drive(s0: Int, x: Float, p: Float) = Pose(pelvis = v(x, 0.92), pitch = p, elbowPole = v(-1, -0.4, 0.2), kneePole = v(1, 0.3, 0)).legs { s -> if (s == s0) hip(s) + v(0.30, -0.34) else hip(s) + v(-0.44, -0.72) }
            .arms { s -> local(if (s == s0) v(-0.18, 0.18, 0.28f * s) else v(0.30, 0.34, 0.24f * s)) }
        return Motion(listOf(key(set, "Set", 1.1f, 0.3f, Ease.OUT), key(drive(1, 0.15f, 48f), "Drive out low", 0f, 0.35f), key(drive(-1, 0.5f, 38f), "Push the ground back", 0f, 0.35f), key(drive(1, 0.85f, 28f), "Rise gradually", 0.4f, 0.02f)), floor,
            listOf(if (threePoint) "One hand on the ground, hips a little higher than your shoulders." else "Both hands behind the line, front foot about two feet back, hips up on set.", "Drive out low with long, hard pushes.", "Rise to upright bit by bit."), view = -12f, tilt = 6f)
    }

    private fun fallingStart(): Motion {
        val tall = stand().arms { s -> armAlong(s, v(0.03, -1, sideZ(s) * 0.12f)) }; val u = rad(66f)
        val lean = v(0, ANKLE).let { a -> val d = v(cos(u), sin(u)); val hip = a + d * (Dims.LEG + Dims.HIP_DROP); torso(hip, hip + d * TO_SH) }.feetAt(0f, ANKLE, 0.11f).arms { s -> armAlong(s, v(0.1, -1, sideZ(s) * 0.16f)) }
        val go = Pose(pelvis = v(0.45, 0.90), pitch = 30f, elbowPole = v(-1, -0.4, 0.2), kneePole = v(1, 0.3, 0)).legs { s -> if (s > 0) hip(s) + v(0.32, -0.36) else hip(s) + v(-0.44, -0.72) }.arms { s -> local(if (s > 0) v(-0.18, 0.18, 0.28) else v(0.30, 0.34, -0.24)) }
        return Motion(listOf(key(tall, "Fall forward from your ankles", 0.5f, 0.9f, Ease.IN), key(lean, "Step just before you fall", 0f, 0.3f, Ease.OUT), key(go, "Push out hard", 0.5f, 0.02f)), floor,
            listOf("Stand tall with your feet together.", "Fall forward from your ankles, body straight.", "At the last moment, step and sprint."), view = -12f, tilt = 6f)
    }

    // ------------------------------------------------------------------ kicks and acrobatics

    private fun wheelKick(): Motion {
        val base = Sport.fighting()
        fun Pose.kicking(d: (Pose) -> V) = legs { s -> if (s > 0) d(this) else v(0.04, ANKLE, -0.05) }.guard().copy(elbowPole = v(-0.3, -0.5, 1))
        val turn = base.copy(yaw = -130f, kneePole = v(1, 0.4, 0.2)).kicking { it.hip(1) + it.frame.f * 0.24f + it.frame.r * 0.20f - it.frame.u * 0.30f }
        val hit = base.copy(yaw = -240f, roll = -22f, kneePole = v(1, 0, 0.3)).kicking { it.legAlong(1, v(0.95, 0.26, -0.15)) }
        val through = base.copy(yaw = -300f, roll = -12f, kneePole = v(1, 0.2, 0.3)).kicking { it.hip(1) + v(0.30, -0.10, 0.30) }
        val home = base.copy(yaw = -385f).guard()
        return Motion(listOf(key(base, "Spin on your front foot", 0.5f, 0.45f), key(turn, "Look over your shoulder", 0f, 0.4f), key(hit, "Heel sweeps through", 0f, 0.35f), key(through, "Bring it round", 0f, 0.4f), key(home, "Back to your stance", 0.4f, 0.02f)), floor,
            listOf("From your stance, spin backwards on your front foot.", "Spot the target over your shoulder and sweep your heel through it.", "Let the spin carry you back to your stance."), view = -45f)
    }

    private fun tornadoKick(): Motion {
        val base = Sport.fighting()
        val turn = base.copy(yaw = -150f, pelvis = v(0, 0.86), kneePole = v(1, 0.2, 0.15)).legs { s -> if (s < 0) v(-0.02, ANKLE, 0.10) else v(0.10, ANKLE, -0.18) }.guard()
        val jump = base.copy(yaw = -245f, pelvis = v(0.08, 1.18), kneePole = v(1, 0.5, 0.15)).let { p -> p.legs { s -> hip(s) + frame.f * 0.26f - frame.u * (if (s < 0) 0.30f else 0.46f) } }.guard()
        val hit = base.copy(yaw = -308f, roll = -20f, pelvis = v(0.12, 1.20), kneePole = v(1, 0.3, 0.3)).let { p -> p.legs { s -> if (s > 0) legAlong(s, v(1, 0.32)) else hip(s) + v(-0.10, -0.66, -0.04) } }.guard().copy(elbowPole = v(-0.3, -0.5, 1))
        val land = base.copy(yaw = -385f, pelvis = v(0.05, 0.84)).legs { s -> foot(s) + v(0.05, 0) }.guard()
        return Motion(listOf(key(base, "Turn your back", 0.5f, 0.45f), key(turn, "Jump and keep turning", 0.05f, 0.35f, Ease.OUT), key(jump, "Whip the kick round in the air", 0f, 0.3f), key(hit, "Land softly", 0f, 0.4f, Ease.IN), key(land, "Back to your stance", 0.5f, 0.02f)), floor,
            listOf("From your stance, turn your back and keep spinning.", "Jump off, knee up, and throw a roundhouse kick in the air.", "Land softly with bent knees. Learn it on a soft mat."), view = -45f)
    }

    /** A short sequence: guard, punch, front kick, low block in a wide stance. */
    private fun kata(): Motion {
        val punch = Sport.strike(Sport.Strike.CROSS).keys; val kick = Sport.kick(Sport.Kick.FRONT_45).keys
        val low = Sport.stance(Sport.Stance.HORSE).keys[0].pose.shift(v(0, 0.06)); val front = Sport.stance(Sport.Stance.FRONT).keys[0].pose
        return Motion(listOf(key(punch[0].pose, "Guard", 0.5f, 0.3f), key(punch[1].pose, "Punch", 0.4f, 0.4f), key(kick[1].pose, "Knee up", 0.05f, 0.25f), key(kick[2].pose, "Kick", 0.2f, 0.3f), key(kick[1].pose, "Pull it back", 0.05f, 0.45f), key(front, "Front stance", 0.6f, 0.7f), key(low, "Low stance", 0.7f, 0.7f)), floor,
            listOf("Learn a fixed sequence of stances, punches and kicks.", "Make each move precise before you make it fast.", "Finish every technique with a short pause."), view = -45f)
    }

    private fun bunnyHop(): Motion {
        fun low(x: Float) = Pose(pelvis = v(x - 0.16f, 0.46), pitch = 36f, kneePole = v(1, 0, 0.25)).feetAt(x, ANKLE, 0.12f).arms { s -> local(v(0.38, 0.48, 0.12f * s)) }.copy(elbowPole = v(-0.2, -1, 0.7))
        fun air(x: Float) = Pose(pelvis = v(x, 0.66), pitch = 26f, kneePole = v(1, 0, 0.25)).legs { s -> v(x + 0.12f, 0.24, sideZ(s) * 0.12f) }.arms { s -> local(v(0.38, 0.48, 0.12f * s)) }.copy(elbowPole = v(-0.2, -1, 0.7))
        return Motion(listOf(key(low(0f), "Hop forward", 0.2f, 0.28f, Ease.OUT), key(air(0.22f), "Land soft, stay low", 0f, 0.28f, Ease.IN), key(low(0.45f), "Hop forward", 0.08f, 0.28f, Ease.OUT), key(air(0.67f), "Land soft, stay low", 0f, 0.28f, Ease.IN), key(low(0.9f), "Stay low", 0.4f, 0.02f)), floor,
            listOf("Squat low with your feet together.", "Hop forward with small jumps, staying in the squat.", "Land softly and go straight into the next hop."), view = -25f)
    }

    private fun skipsForHeight(): Motion {
        val a = Pose(pelvis = v(0, 1.14), pitch = 4f, elbowPole = v(-0.6, -1, 0.3), kneePole = v(1, 0.2, 0.05)).legs { s -> if (s > 0) hip(s) + v(0.36, -0.40) else hip(s) + v(-0.06, -0.84) }.copy(handL = v(0.24, 1.98, -0.24), handR = v(-0.16, 1.18, 0.27))
        val down = Pose(pelvis = v(0, 0.88), pitch = 10f, elbowPole = v(-1, -0.4, 0.3), kneePole = v(1, 0.1, 0.05)).legs { s -> if (s > 0) v(0.03, ANKLE, 0.09) else hip(s) + v(-0.12, -0.60) }.arms { s -> local(v(0.10, 0.18, 0.29f * s)) }
        return Motion(listOf(key(a, "Drive the knee and arm up", 0.06f, 0.42f, Ease.IN), key(down, "Land and go again", 0.03f, 0.40f, Ease.OUT), key(Motion.mirror(a), "Drive the knee and arm up", 0.06f, 0.42f, Ease.IN), key(Motion.mirror(down), "Land and go again", 0.03f, 0.40f, Ease.OUT)), floor,
            listOf("Skip with one knee and the opposite arm driving up.", "Go for height on every skip.", "Land lightly and go again at once."), view = -14f, tilt = 6f)
    }

    private fun aerial(): Motion {
        val m = Sport.acro(Sport.Acro.CARTWHEEL)
        val top = m.keys[2].pose.let { p -> p.shift(v(0, 0.22)).legs { s -> foot(s) + v(0, 0.22) }.arms { s -> local(v(0.27, 0.30, 0.16f * s)) }.copy(elbowPole = v(-0.3, -0.6, 1)) }
        return Motion(m.keys.toMutableList().also { it[2] = it[2].copy(pose = top, say = "Kick hard, no hands") }, m.props,
            listOf("Take a strong run-up and hurdle.", "Dive your chest down as your back leg kicks up hard and over.", "Land one foot then the other. Keep your hands near the ground at first."), m.view, m.tilt)
    }

    private fun handspring(): Motion {
        val step = Pose(pelvis = v(0, 0.90), pitch = 8f, kneePole = v(1, 0, 0.1)).copy(footR = v(0.26, ANKLE, 0.11), footL = v(-0.30, 0.14, -0.11)).armsLocal(v(0, 1, 0.14))
        val down = Pose(pelvis = v(0.42, 0.86), pitch = 112f, nod = -10f, kneePole = v(1, 0, 0.1)).legs { s -> if (s > 0) v(0.26, ANKLE, 0.11) else legAlong(s, v(-1, 0.25)) }.handsAt(0.95f, 0.22f, 0.24f)
        val over = Pose(pelvis = v(0.98, FW + 0.545f + TO_SH), pitch = 180f).handsAt(0.98f, FW, 0.24f).legs { s -> legAlong(s, v(if (s > 0) -0.45 else 0.10, 1)) }
        val fly = Pose(pelvis = v(1.38, 1.10), pitch = 262f, arch = 0.6f, kneePole = v(1, 0, 0.1)).armsLocal(v(-0.1, 1, 0.14)).legsDir(v(1, -0.05))
        val land = Pose(pelvis = v(1.72, 0.84), pitch = 338f, arch = 0.5f, kneePole = v(1, 0, 0.1)).armsLocal(v(0, 1, 0.14)).feetAt(1.92f, ANKLE, 0.12f)
        val tall = Pose(pelvis = v(1.92, Dims.STAND - 0.01), pitch = 360f).armsLocal(v(0, 1, 0.14)).feetAt(1.92f, ANKLE, 0.12f)
        return Motion(listOf(key(step, "Hurdle and reach long", 0.4f, 0.45f), key(down, "Hands down, kick over", 0f, 0.35f), key(over, "Push through your shoulders", 0f, 0.35f), key(fly, "Feet over", 0f, 0.35f), key(land, "Land on both feet", 0.1f, 0.4f), key(tall, "Stand tall, arms up", 0.6f, 0.02f)), floor,
            listOf("Hurdle into a long handstand, arms by your ears.", "Kick hard and push through your shoulders so your hands leave the floor.", "Land on both feet with your arms still up."), view = -12f, tilt = 6f)
    }

    private fun frontFlip(): Motion {
        val tall = stand(0.13f).armsLocal(v(0, 1, 0.14))
        val dip = Pose(pelvis = v(-0.12, 0.72), pitch = 26f, kneePole = v(1, 0, 0.2)).feetAt(0f, ANKLE, 0.13f).armsLocal(v(0.6, 0.8, 0.14))
        val rise = Pose(pelvis = v(0.10, 1.20), pitch = 12f, kneePole = v(1, 0, 0.1)).armsLocal(v(0.1, 1, 0.14)).legs { s -> hip(s) + v(-0.06, -0.85, 0.02f * sideZ(s)) }
        fun ball(x: Float, y: Float, p: Float) = Pose(pelvis = v(x, y), pitch = p, arch = -0.8f, nod = 30f, elbowPole = v(0, -0.4, 1)).tucked().arms { s -> local(v(0.40, 0.14, 0.24f * s)) }
        val open = Pose(pelvis = v(0.72, 1.12), pitch = 352f, kneePole = v(1, 0, 0.1)).legs { s -> hip(s) + v(0.08, -0.74, 0.03f * sideZ(s)) }.armsLocal(v(0.8, 0.5, 0.2))
        val land = Pose(pelvis = v(0.72, 0.66), pitch = 392f, kneePole = v(1, 0, 0.2)).feetAt(0.92f, ANKLE, 0.13f).armsLocal(v(1, 0.5, 0.15))
        return Motion(listOf(key(tall, "Dip and swing", 0.3f, 0.45f), key(dip, "Jump up, not forward", 0.05f, 0.28f, Ease.OUT), key(rise, "Tuck tight", 0f, 0.28f), key(ball(0.30f, 1.40f, 120f), "Tuck tight", 0f, 0.28f), key(ball(0.52f, 1.38f, 245f), "Spot the landing", 0f, 0.3f), key(open, "Open up", 0f, 0.3f, Ease.IN), key(land, "Land softly", 0.7f, 0.02f)), floor,
            listOf("Dip and jump straight up, arms high.", "Tuck fast and tight to spin forward.", "Open when you see the floor and land with soft knees. Learn it on a mat or with a coach."), view = -20f, tilt = 6f)
    }

    private fun slackline(): Motion {
        val line = 0.32f
        val p = Pose(pelvis = v(0.02, line + 0.84f), kneePole = v(1, 0, 0.35), elbowPole = v(0, -1, 0.2)).copy(footR = v(-0.02, line + ANKLE, 0.0), footL = v(0.30, line + 0.20f, -0.03)).arms { s -> shoulder(s) + v(0.02, if (s > 0) 0.20 else 0.28, sideZ(s) * 0.44f) }
        val q = p.shift(v(0, 0, 0.02)).copy(roll = 5f, footL = v(0.30, line + 0.10f, -0.01)).arms { s -> shoulder(s) + v(0.02, if (s > 0) 0.30 else 0.12, sideZ(s) * 0.45f) }
        return Motion(listOf(key(p, "Eyes ahead, arms up", 0.4f, 1f), key(q, "Place the next foot on the line", 0.4f, 1f)), listOf(Prop.Floor, Prop.Block(-1f, 1.1f, line, -0.03f, 0.03f, legs = true)),
            listOf("Step up onto the line with one foot, knee bent, eyes on the anchor ahead.", "Arms up and out, loose.", "Breathe, then place the other foot in front."), view = -40f, tilt = 8f, alternate = true)
    }

    private fun climb(): Motion {
        val wall = 0.50f
        val a = Pose(pelvis = v(0.02, 1.05), pitch = -4f, nod = -12f, elbowPole = v(-0.6, -1, 0.6), kneePole = v(1, 0.3, 0.7))
            .copy(handR = v(wall - 0.05, 1.98, 0.24), handL = v(wall - 0.05, 1.56, -0.30), footR = v(wall - 0.18, 0.62, 0.26), footL = v(wall - 0.18, 0.32, -0.18))
        return Motion(listOf(key(a, "Push with your legs", 0.4f, 1f), key(Motion.mirror(a), "Reach for the next hold", 0.4f, 1f)), listOf(Prop.Floor, Prop.Wall(wall)),
            listOf("Stand up on your feet and keep your hips close to the wall.", "Push with your legs and reach with one hand at a time.", "Straight arms when you can."), view = 40f, tilt = 4f)
    }

    private fun bandPulldown(): Motion {
        val p = Pose(pelvis = v(0, 0.53)).kneel(0.08f).copy(kneePole = v(1, 0, 0.1))
        val up = p.copy(elbowPole = v(0, -1, 0.8)).arms { s -> armAlong(s, v(0.45, 1, sideZ(s) * 0.12f)) }; val down = p.arms { s -> local(v(0.16, 0.44, 0.32f * s)) }.copy(elbowPole = v(-0.3, -1, 0.6))
        return Motion(rep(up, down, "Pull your elbows to your ribs, 1 s", "Control the way back, 2 s", 1f, 2f), listOf(Prop.Floor, Prop.Strap(v(0.75, 2.2, 0))),
            listOf("Anchor a band high and kneel facing it, arms up.", "Pull your elbows down to your ribs.", "Let the band rise slowly."), view = -40f)
    }

    // ------------------------------------------------------------------ jumps

    private val loaded get() = Pose(pelvis = v(-0.2, 0.66), pitch = 38f, kneePole = v(1, 0, 0.2)).feetAt(0f, ANKLE, 0.14f)

    private fun kickthroughBurpee(): Motion {
        val m = Sport.jump(Sport.Jump.BURPEE)
        // One hand stays planted. The body opens over it and the leg threads through to the far side.
        fun open(yaw: Float, roll: Float, y: Float, leg: Pose.() -> V) = Pose(pelvis = v(-0.02, y), yaw = yaw, roll = roll, pitch = 14f, kneePole = v(1, 0.4, 0.1), elbowPole = v(-0.4, 0, 1))
            .let { it.copy(footL = v(-0.60, ANKLE, 0.05), footR = it.leg(), handR = v(0.50, FW, 0.36), handL = it.local(v(0.34, 0.62, -0.22)), elbowPoleL = v(-0.3, -0.5, 1)) }
        val kick = open(70f, 34f, 0.56f) { legAlong(1, v(0.55, -0.24, -1)) }
        return Motion(listOf(m.keys[0], m.keys[1], m.keys[2].copy(say = "Lift one hand, turn and kick one leg through", move = 0.55f), key(kick, "Back to the plank", 0.25f, 0.55f), m.keys[2], m.keys[3], m.keys[4]), floor,
            listOf("Do a burpee down to the plank.", "Jump in, turn and kick one leg through in front of you, one hand on the floor.", "Return, jump up and switch sides next time."), m.view, m.tilt, alternate = true)
    }

    private fun rollBurpee(): Motion {
        val roll = Sport.acro(Sport.Acro.FALL).keys; val jump = Sport.jump(Sport.Jump.BURPEE).keys[4]
        return Motion(roll.map { it.copy(hold = 0.05f) } + key(roll[0].pose, "Jump up", 0f, 0.35f, Ease.OUT) + jump, floor,
            listOf("Squat down and roll onto your rounded back, chin tucked.", "Roll forward onto your feet.", "Jump up with your arms overhead and land softly."), view = -30f)
    }

    private fun jumpingStepUp(): Motion {
        val top = 0.30f
        val a = Pose(pelvis = v(0.17, 0.92), pitch = 12f, kneePole = v(1, 0, 0.1), elbowPole = v(-1, -0.2, 0.3)).legs { s -> if (s > 0) v(0.50, top + ANKLE, 0.10) else v(-0.02, 0.10, -0.10) }.arms { s -> local(if (s > 0) v(-0.14, 0.12, 0.30) else v(0.28, 0.24, -0.27)) }
        val air = Pose(pelvis = v(0.24, 1.34), pitch = 6f, kneePole = v(1, 0, 0.1), elbowPole = v(-1, -0.2, 0.3)).legs { s -> hip(s) + v(if (s > 0) 0.14 else 0.04, -0.70) }.arms { s -> local(v(0.12, 0.20, 0.32f * s)) }
        return Motion(listOf(key(a, "Drive up and switch in the air", 0.15f, 0.35f, Ease.OUT), key(air, "Land with the other foot up", 0f, 0.35f, Ease.IN), key(Motion.mirror(a), "And again", 0.15f, 0.35f, Ease.OUT), key(Motion.mirror(air), "Land softly", 0f, 0.35f, Ease.IN)), listOf(Prop.Floor, Prop.Block(0.30f, 0.80f, top)),
            listOf("Put one foot on a low, sturdy step.", "Drive up hard and switch feet in the air.", "Land softly with the other foot on the step."), view = -30f)
    }

    private fun depthJump(): Motion {
        val top = 0.35f
        val on = stand(0.13f).shift(v(-0.38, top)).feetAt(-0.38f, top + ANKLE, 0.13f).armsDir(v(0.1, -1))
        val off = Pose(pelvis = v(0.05, 1.18), pitch = 8f, kneePole = v(1, 0, 0.15)).legs { s -> hip(s) + v(if (s > 0) 0.26 else 0.10, -0.68) }.arms { s -> armAlong(s, v(-0.2, -1, sideZ(s) * 0.35f)) }
        val dip = loaded.shift(v(0.42, 0.06)).feetAt(0.42f, ANKLE, 0.14f).arms { s -> armAlong(s, v(-0.5, -1, sideZ(s) * 0.2f)) }
        val high = Pose(pelvis = v(0.45, 1.24), kneePole = v(1, 0, 0.1)).legs { s -> hip(s) + v(-0.02, -0.84, 0.03f * sideZ(s)) }.armsLocal(v(0.05, 1, 0.16))
        return Motion(listOf(key(on, "Step off, don't jump", 0.5f, 0.45f), key(off, "Land and spring straight up", 0f, 0.3f, Ease.IN), key(dip, "As high as you can", 0.02f, 0.3f, Ease.OUT), key(high, "Land softly", 0.05f, 0.35f, Ease.IN), key(dip, "Stick it", 0.5f, 0.02f)), listOf(Prop.Floor, Prop.Block(-0.65f, -0.18f, top)),
            listOf("Stand on a low box and step off.", "As soon as you land, jump straight up as high as you can.", "Keep the time on the floor short and land softly."), view = -30f)
    }

    /** Sprinting up a slope: the same stride, each foot on the ground under it. */
    private fun hill(): Motion {
        val slope = Prop.Slope(0.15f)
        return Sport.run(Sport.Gait.SPRINT).let { m -> m.with(listOf(Prop.Floor, slope), listOf("Find a gentle hill.", "Lean into it, drive your knees and push the ground back.", "Walk down to recover.")) { copy(pelvis = pelvis + v(0, slope.at(0f)), pitch = pitch + 4f).legs { s -> foot(s) + v(0, slope.at(foot(s).x)) }.arms { s -> hand(s) + v(0, slope.at(0f)) } } }
    }

    private fun stairs(): Motion {
        val rise = 0.17f; val run = 0.30f
        /** Foot [s0] on step [n], the other pushing off two steps below. */
        fun at(n: Int, s0: Int) = Pose(pelvis = v(n * run - 0.13f, n * rise + 0.80f), pitch = 22f, elbowPole = v(-1, -0.4, 0.2), kneePole = v(1, 0.2, 0))
            .legs { s -> v((if (s == s0) n else n - 2) * run, (if (s == s0) n else n - 2) * rise + ANKLE + if (s == s0) 0f else 0.03f, sideZ(s) * 0.10f) }
            .arms { s -> local(if (s == s0) v(-0.16, 0.18, 0.28f * s) else v(0.28, 0.32, 0.25f * s)) }
        /** Half way: the trailing foot swings up over the edge. */
        fun mid(n: Int, s0: Int) = Pose(pelvis = v(n * run + 0.04f, n * rise + 0.90f), pitch = 18f, elbowPole = v(-1, -0.4, 0.2), kneePole = v(1, 0.3, 0))
            .legs { s -> if (s == s0) v(n * run, n * rise + ANKLE, sideZ(s) * 0.10f) else hip(s) + v(0.17, -0.36) }.arms { s -> local(v(0.06, 0.22, 0.29f * s)) }
        /** The heel comes up behind before the foot swings forward, so the toes miss the next edge. */
        fun lift(n: Int, s0: Int) = Pose(pelvis = v(n * run - 0.05f, n * rise + 0.86f), pitch = 20f, elbowPole = v(-1, -0.4, 0.2), kneePole = v(1, 0.2, 0))
            .legs { s -> if (s == s0) v(n * run, n * rise + ANKLE, sideZ(s) * 0.10f) else v((n - 2) * run - 0.04f, (n - 2) * rise + 0.52f, sideZ(s) * 0.10f) }.arms { s -> local(v(if (s == s0) -0.05 else 0.17, 0.22, 0.29f * s)) }
        val steps = (1..5).map { Prop.Block(it * run - 0.09f, it * run + if (it == 5) 0.45f else run - 0.09f, it * rise, -0.42f, 0.42f) }
        return Motion(listOf(key(at(2, 1), "Drive up", 0.1f, 0.18f, Ease.LINEAR), key(lift(2, 1), "", 0f, 0.16f, Ease.LINEAR), key(mid(2, 1), "", 0f, 0.24f, Ease.LINEAR), key(at(3, -1), "Pump your arms", 0f, 0.18f, Ease.LINEAR), key(lift(3, -1), "", 0f, 0.16f, Ease.LINEAR), key(mid(3, -1), "", 0f, 0.24f, Ease.LINEAR), key(at(4, 1), "Whole foot on the step", 0f, 0.18f, Ease.LINEAR), key(lift(4, 1), "", 0f, 0.16f, Ease.LINEAR), key(mid(4, 1), "", 0f, 0.24f, Ease.LINEAR), key(at(5, -1), "Walk back down", 0.4f, 0.02f)),
            listOf<Prop>(Prop.Floor) + steps, listOf("Run up the stairs, one or two steps at a time.", "Drive your knees and pump your arms.", "Walk back down carefully."), view = -22f, tilt = 6f)
    }

    /** Fast steps along a line of small cones. */
    private fun wickets(): Motion {
        fun drive(s0: Int, x: Float) = Pose(pelvis = v(x, 0.93), pitch = 8f, elbowPole = v(-1, -0.4, 0.2), kneePole = v(1, 0.3, 0)).legs { s -> if (s == s0) hip(s) + v(0.28, -0.42) else hip(s) + v(-0.36, -0.76) }
            .arms { s -> local(if (s == s0) v(-0.18, 0.18, 0.28f * s) else v(0.30, 0.34, 0.24f * s)) }
        val gap = 0.62f
        return Motion((0..4).map { key(drive(if (it % 2 == 0) 1 else -1, it * gap), "Step over each one", if (it == 0) 0.1f else 0f, if (it == 4) 0.02f else 0.36f, Ease.LINEAR) }, listOf<Prop>(Prop.Floor) + (0..4).map { Prop.Cone(it * gap + 0.02f, 0f, 0.14f) },
            listOf("Set out small cones or shoes with even spacing.", "Run tall and step over each one, knee up and foot down under your hip.", "Keep the rhythm quick and even."), view = -14f, tilt = 6f)
    }

    // ------------------------------------------------------------------ hanging

    private fun towelPullUp(): Motion {
        val drop = 0.27f
        return Upper.pullUp(Upper.PullKind.REPS, Upper.PullGrip.NARROW).let { m -> m.with(m.props + Prop.Towels(BAR), listOf("Hang two towels over the bar and grip them hard.", "Pull up until your chin is level with your hands.", "Lower for two seconds to straight arms.")) {
            up(-drop).shift(v(-0.05, 0)).arms { s -> v(0, WY - drop, sideZ(s) * 0.23f) }.legs { s -> hip(s) + v(-0.24, -0.72) }.copy(kneePole = v(1, -0.2, 0))
        } }
    }

    /** Up to one hand and along the bar to the other: staying high, or as one big circle. */
    private fun acrossTheBar(circle: Boolean): Motion {
        val w = 0.50f; val low = WY - sqrt(0.55f * 0.55f - (w - 0.19f) * (w - 0.19f)) * 0.995f
        fun at(y: Float, z: Float, x: Float = -0.11f) = torso(v(x + 0.03f, y - TO_SH), v(x, y)).shift(v(0, 0, z)).copy(elbowPole = v(0.15, -1, 0.9), nod = -8f).arms { s -> v(0, WY, sideZ(s) * w) }.legsDir(v(0.06, -1))
        val bottom = at(low, 0f, 0f); val high = BAR - 0.27f
        val keys = if (circle) listOf(key(bottom, "Pull to one hand", 0.3f, 1f), key(at(high - 0.06f, 0.17f), "Across the top", 0f, 0.8f), key(at(high + 0.04f, 0f), "Across the top", 0f, 0.8f), key(at(high - 0.06f, -0.17f), "Lower on the other side", 0f, 1.4f))
            else listOf(key(bottom, "Pull to one hand", 0.3f, 1f), key(at(high, 0.18f), "Slide along the bar", 0.1f, 1.2f), key(at(high, -0.18f), "Slide back", 0.1f, 1.2f), key(at(high, 0.18f), "Lower slowly", 0.1f, 1.8f))
        return Motion(keys, listOf(Prop.Floor, Prop.Bar(BAR)), if (circle) listOf("Hang with a wide grip.", "Pull up toward one hand, move across the top and lower on the other side.", "Trace a big circle with your chin, then go the other way.")
            else listOf("Hang with a wide grip and pull up to one hand.", "Stay high and slide your chin along the bar to the other hand.", "Go across and back, then lower slowly."), view = -58f, tilt = 4f)
    }

    private fun kipping(): Motion {
        val m = Upper.pullUp(Upper.PullKind.MUSCLE_UP)
        fun swing(lean: Float, x: Float) = m.keys[0].pose.let { h -> h.copy(pitch = -lean, arch = -lean / 30f).let { p -> p.copy(pelvis = v(x, h.shoulderMid().y + 0.01f) - p.frame.u * TO_SH) }.legsDir(v(sin(rad(lean * 1.5f)), -cos(rad(lean * 1.5f)))) }
        return Motion(listOf(key(m.keys[0].pose, "Swing", 0.2f, 0.4f), key(swing(-16f, 0.10f), "Swing", 0f, 0.5f), key(swing(24f, -0.13f), "Drive your hips up and pull", 0f, 0.45f, Ease.OUT)) + m.keys.drop(1), m.props,
            listOf("Swing from an arch to a hollow under the bar.", "As your legs come forward, drive your hips up and pull hard.", "Lean over the bar and press to straight arms."), m.view, m.tilt)
    }

    private fun ropeClimb(): Motion {
        val m = Upper.pullUp(Upper.PullKind.ROPE)
        /** Knees up in front, feet pinching the rope. */
        fun Pose.pinch(y: Float) = legs { s -> v(0.03, y, sideZ(s) * 0.055f) }.copy(kneePole = v(1, 0.3, 0.7))
        val a = m.keys[0].pose; val b = m.keys[1].pose; val foot = a.pelvis.y - 0.42f
        return Motion(listOf(key(a.pinch(a.pelvis.y - 0.74f), "Knees up", 0.1f, 0.7f), key(a.pinch(foot), "Pinch the rope and stand up", 0.15f, 0.9f), key(b.pinch(foot), "Reach higher", 0.2f, 0.02f)), m.props,
            listOf("Hold the rope and bring your knees up.", "Pinch the rope between your feet and push with your legs.", "Reach higher with your hands and repeat. Climb down hand under hand."), m.view, m.tilt)
    }

    /** Backwards round the bar: pull up, legs over, and up on top. */
    private fun barPullover(): Motion {
        val m = Upper.pullUp(Upper.PullKind.MUSCLE_UP)
        /** Turned [back] degrees round the bar, which lies in the fold of the hips. */
        fun round(back: Float, flex: Float, grip: Float): Pose {
            val f = v(cos(rad(back)), sin(rad(back))); val u = v(-sin(rad(back)), cos(rad(back)))
            return Pose(pelvis = v(0, BAR) - f * 0.185f - u * 0.10f, pitch = -back, elbowPole = v(-0.7, -0.4, 0.8), kneePole = v(1, 0, 0.1)).handsAt(0f, grip, 0.30f).legsDir(u * -cos(rad(flex)) + f * sin(rad(flex)))
        }
        val pull = Pose(pelvis = v(0.12, BAR - 0.62f), pitch = -42f, elbowPole = v(-0.2, -1, 0.8), kneePole = v(1, 0, 0.1)).handsAt(0f, WY, 0.30f).legsDir(v(0.9, 0.45))
        return Motion(listOf(key(m.keys[0].pose, "Pull up and kick your legs up", 0.4f, 0.8f), key(pull, "Legs up and over the bar", 0f, 0.6f), key(round(115f, 62f, WY), "Hips to the bar", 0f, 0.7f), key(round(200f, 60f, BAR + 0.03f), "Roll round the bar", 0f, 0.7f), key(round(285f, 14f, BAR + 0.07f).up(0.02f).legsDir(v(-0.99, -0.12)), "Lift your chest", 0f, 0.7f),
            key(m.keys[4].pose, "Lower back down", 0.7f, 1f), key(m.keys[3].pose, "Lower back down", 0f, 0.6f), key(m.keys[2].pose, "Lower back down", 0f, 0.4f), key(m.keys[1].pose, "Lower back down", 0f, 0.9f)), m.props,
            listOf("Pull your chest toward the bar and kick your legs up in front.", "Bring your hips to the bar and let your legs fall over it.", "Roll backwards round the bar and lift your chest to finish on straight arms."), m.view, m.tilt)
    }

    /** The body held level off the floor on the upper back alone, the hands pressing down beside the hips. */
    private fun dragonPress(oneLeg: Boolean, oneArm: Boolean): Motion {
        val sh = v(0.42, 0.13)
        fun at(deg: Float): Pose = torso(sh + v(-cos(rad(deg)), sin(rad(deg))) * TO_SH, sh, faceUp = true).let { p -> p.copy(nod = 14f, elbowPole = v(-0.1, 0, 1)) }
            .arms { s -> v(-0.08, 0.05, sideZ(s) * 0.30f) }.legs { s -> if (oneLeg && s < 0) hip(s) - frame.u * 0.35f + frame.f * 0.24f else legAlong(s, -frame.u) }.copy(kneePoleL = if (oneLeg) v(1, 0, 0.1) else null)
            .let { if (oneArm) it.copy(handL = it.local(v(0.17, 0.14, -0.10)), elbowPoleL = v(-0.4, 0, 1)) else it }
        return Motion(rep(at(12f), at(0f), "Lower, 2 s", "Press the hands down, lift until level", 2f, 1.5f, 2f, 0.3f), floor,
            listOf(if (oneArm) "Lie on your back with one hand on the floor by your hip." else "Lie on your back with your hands on the floor by your hips.", "Press down hard and lift your body off the floor in one piece, resting only on your upper back.",
                if (oneLeg) "Hold it level with one leg straight and the other bent." else "Hold it level, dead straight from shoulders to toes.", "Lower slowly. Get a solid dragon flag first."), view = -28f, alternate = oneLeg || oneArm)
    }

    /** A bridge with the hands up on a bench. */
    private fun angledBridge(): Motion {
        val top = 0.42f
        val p = torso(v(-0.06, 0.78), v(0.36, 0.68), faceUp = true).copy(arch = 0.9f, elbowPole = v(0, 1, 0.3), nod = -30f).handsAt(0.66f, top + FW, 0.24f).legs { s -> v(-0.46, ANKLE, sideZ(s) * 0.15f) }
        return Motion(hold(p, "Push your chest out. Hold."), listOf(Prop.Floor, Prop.Block(0.52f, 1.10f, top)), listOf("Lie back over the edge of a bed or bench, feet flat on the floor.", "Hands by your ears on the bench, fingers toward your shoulders.", "Push up until your arms are straight and hold. Lower the bench as you get more flexible."), view = -30f)
    }

    /** Knees stay up, the chest curls to them. */
    private fun tuckUpCrunch(): Motion {
        val flat = Pose(pelvis = v(0, 0.12), pitch = -90f, yaw = 180f, kneePole = v(1, 0.3, 0.12), elbowPole = v(0, 0.2, 1))
        fun Pose.head() = arms { s -> local(v(-0.02, Dims.TORSO + 0.21f, 0.165f * s)) }
        val low = flat.legs { s -> hip(s) + v(-0.36, 0.38) }.head()
        val up = torso(flat.pelvis, flat.pelvis + v(cos(rad(34f)), sin(rad(34f))) * TO_SH, faceUp = true).copy(arch = -0.6f, nod = 15f, kneePole = v(1, 0.3, 0.12), elbowPole = v(0, 0.2, 1)).legs { s -> hip(s) + v(-0.24, 0.40) }.head()
        return Motion(rep(low, up, "Curl up, knees in, 1 s", "Lower slowly, 2 s", 1f, 2f), floor, listOf("Lie on your back with your knees up over your hips, fingers lightly by your head.", "Curl your ribs toward your hips as your knees come in to meet you.", "Lower slowly. Don't pull on your neck."), view = -25f, tilt = 14f)
    }

    /** The whole rollout turned to go up a ramp, which stops the wheel sooner. */
    private fun rampRollout(): Motion {
        val slope = Prop.Slope(0.18f); val a = kotlin.math.atan(0.18f); val deg = a * 180f / Math.PI.toFloat()
        fun turn(p: V): V { val x = p.x - Prop.Slope.FOOT; return V(Prop.Slope.FOOT + x * cos(a) - p.y * sin(a), x * sin(a) + p.y * cos(a), p.z) }
        return Lower.rollout(Lower.Rollout.STRAIGHT).let { m -> m.with(m.props + slope, listOf("Put the wheel at the foot of a ramp and stand behind it, legs straight.") + m.steps[1] + "Roll up the ramp slowly. The slope slows the wheel for you." + "Pull back in using your stomach. Use a flatter ramp as you get stronger.") {
            copy(pelvis = turn(pelvis), pitch = pitch - deg, footL = turn(footL), footR = turn(footR), handL = turn(handL), handR = turn(handR), toeL = null, toeR = null) } }
    }

    /** Standing in chest-deep water: breathe in, face under, bubbles out. */
    private fun inShallows(hold: Boolean, walk: Boolean): Motion {
        val deep = 1.25f; val edge = 0.54f
        val hands: Pose.() -> Pose = { if (hold) handsAt(edge - 0.02f, deep + 0.02f, 0.20f) else arms { s -> local(v(0.36, 0.30, 0.30f * s)) } }
        val up = Pose(pelvis = v(0, 0.90), pitch = 4f, elbowPole = v(-0.2, -1, 0.7), kneePole = v(1, 0, 0.1)).feetAt(0f, ANKLE, 0.13f).hands()
        val under = (if (hold) Pose(pelvis = v(-0.08, 0.42), pitch = 26f, nod = 14f) else Pose(pelvis = v(-0.16, 0.80), pitch = 42f, nod = 22f)).copy(elbowPole = v(-0.2, -1, 0.7), kneePole = v(1, 0, 0.1)).feetAt(0f, ANKLE, 0.13f).hands()
        val props = listOf(Prop.Floor, Prop.Water(deep)) + if (hold) listOf(Prop.Block(edge, edge + 0.4f, deep)) else emptyList()
        val step = up.copy(footR = v(0.16, 0.30, 0.13), pelvis = v(0, 0.89))
        val keys = listOf(key(up, "Breathe in", 0.5f, 1f), key(under, if (hold) "Sink and hum bubbles out" else "Face in, blow bubbles", 1.6f, 1f))
        return Motion(if (walk) listOf(key(up, "Walk slowly", 0.1f, 0.6f), key(step, "Walk slowly", 0f, 0.6f), key(up, "Walk slowly", 0f, 0.6f), key(Motion.mirror(step), "Walk slowly", 0f, 0.6f)) + keys else keys, props,
            if (hold) listOf("Hold the wall in water you can stand in.", "Breathe in, sink under and hum bubbles out through your nose.", "Come up, breathe in and repeat with an easy rhythm.")
            else if (walk) listOf("Stay in the shallow end where you can stand, near the wall.", "Walk around slowly and feel the water hold you.", "Then breathe in and put your face in for a moment.")
            else listOf("Stand in water up to your chest.", "Breathe in, put your face in and blow bubbles out slowly to a count of five.", "Come up calmly and breathe in."), view = -28f, tilt = 10f)
    }

    private fun unevenPullUp(): Motion {
        val low = WY - 0.27f
        fun at(y: Float, x: Float, lean: Float) = v(x, y, 0.05).let { sh -> Pose(pelvis = sh - v(-sin(rad(lean)), cos(rad(lean))) * TO_SH, pitch = -lean, elbowPole = v(0.15, -1, 0.9)).legsDir(v(0.06, -1)).copy(handR = v(0, WY, 0.28), handL = v(0, low, -0.26)) }
        return Motion(rep(at(WY - 0.52f, 0f, 0f), at(BAR - 0.24f, -0.12f, 6f), "Pull up, 1 s", "Lower, 2 s", 1f, 2f), listOf(Prop.Floor, Prop.Bar(BAR), Prop.Towels(BAR, -1)), listOf("One hand on the bar, the other on a towel hung over it.", "Pull mostly with the top hand.", "Lower slowly, and switch sides each set."), view = -32f, tilt = 4f)
    }

    private fun switchGrip(): Motion {
        val over = Upper.pullUp(Upper.PullKind.CHEST); val hang = over.keys[0].pose; val top = over.keys[1].pose.up(-0.06f)
        fun Pose.under() = copy(underhand = true, elbowPole = v(0.6, -1, 0.5)).arms { s -> hand(s).copy(z = sideZ(s) * 0.24f) }
        fun Pose.off() = shift(v(-0.08, 0.06)).let { p -> p.arms { s -> local(v(0.42, 0.48, 0.24f * s)) } }.copy(elbowPole = v(0.1, -1, 0.7))
        return Motion(listOf(key(hang, "Pull up fast", 0.4f, 0.6f, Ease.OUT), key(top, "Let go and turn your hands", 0f, 0.26f), key(top.off(), "Turn your hands", 0f, 0.10f), key(top.off().copy(underhand = true), "Catch it underhand", 0f, 0.28f), key(top.under(), "Lower slowly", 0.05f, 1.6f),
            key(hang.under(), "Pull up fast", 0.4f, 0.6f, Ease.OUT), key(top.under(), "Let go and turn your hands", 0f, 0.26f), key(top.off().copy(underhand = true), "Turn your hands", 0f, 0.10f), key(top.off(), "Catch it overhand", 0f, 0.28f), key(top, "Lower slowly", 0.05f, 1.6f)), over.props,
            listOf("Pull up fast with your palms facing away.", "At the top, let go, turn your hands and catch the bar with palms toward you.", "Lower slowly, and switch back next time."), over.view, over.tilt)
    }

    /** Only the way down, slowly: [order] of the move's own poses from the top, then back to the start at once. */
    private fun negative(m: Motion, order: List<Int>, back: String): Motion {
        val last = order.size - 1
        return Motion(order.mapIndexed { i, k -> key(m.keys[k].pose, if (i < last) "Lower slowly, 4 s" else back, if (i == 0) 0.5f else if (i == last) 0.6f else 0f, if (i == last) 0.03f else 4f / last) }, m.props,
            listOf("Get to the top any way you can.", "Lower as slowly as you can, about four seconds, all the way down.", "$back and repeat."), m.view, m.tilt)
    }

    private fun sideToSide(): Motion {
        val m = Upper.pushUp(Upper.PushUp()); val top = m.keys[0].pose.handsAt(m.keys[0].pose.handR.x, FW, 0.48f).up(-0.05f); val low = m.keys[1].pose.handsAt(top.handR.x, FW, 0.48f)
        fun over(z: Float) = low.shift(v(0, 0, z)).legs { s -> foot(s) }
        return Motion(listOf(key(top, "Lower over one hand", 0.3f, 1.3f), key(over(0.17f), "Slide across low", 0.1f, 1.1f), key(over(-0.17f), "Press up from the other side", 0.1f, 1f)), m.props,
            listOf("Push-up position with your hands wide.", "Lower over one hand, then slide across to the other, staying low.", "Press up from there and go back the other way."), m.view, m.tilt)
    }

    /** The same ring demo with the rings turned out, palms forward. */
    private fun turnedOut(e: Exercise): Motion = Demos.chain(e).let { m -> m.with(steps = m.steps.take(1) + "Turn the rings out so your palms face forward." + m.steps.drop(1)) { copy(underhand = true) } }

    // ------------------------------------------------------------------ holding a foot, a towel, a board

    /** Holding the back foot with one hand or [both], on the floor or on a [step]. */
    private fun shrimp(both: Boolean, step: Float): Motion {
        val grasp = if (both) -2 else -1; val inward = if (both) -0.07f else -0.10f
        val top = stand().up(step).copy(kneePole = v(1, 0, 0.12), kneePoleL = v(1, -0.4, 0), grasp = grasp, elbowPole = v(-1, 0, 0.5)).legs { s -> if (s < 0) v(-0.32, step + 0.72, inward) else v(0, step + ANKLE, 0.10) }
        val low = Pose(pelvis = v(-0.14, step + 0.40), pitch = 24f, kneePole = v(1, 0, 0.12), kneePoleL = v(0.2, -1, 0), grasp = grasp, elbowPole = v(-1, 0, 0.5)).legs { s -> if (s < 0) v(-0.42, step + 0.42, inward) else v(0, step + ANKLE, 0.10) }
        fun Pose.reach() = arms { s -> if (both || s < 0) hip(s) + v(-0.20, 0.06, sideZ(s) * 0.12f) else armAlong(s, v(1, 0.1)) }
        return Motion(rep(top.reach(), low.reach(), "Lower until the back knee touches, 2 s", "Stand up, 1 s"), if (step > 0f) listOf(Prop.Floor, Prop.Block(-0.75f, 0.24f, step)) else floor,
            listOf(if (step > 0f) "Stand on a low step on one leg." else "Stand on one leg.", if (both) "Hold the other foot behind you with both hands." else "Hold the other foot behind you with one hand.", "Lower until the back knee touches, leaning forward a little.", "Drive back up."), view = -40f, alternate = true)
    }

    /** A shrimp squat without holding the foot: knee and [toes] land together, or the knee alone. */
    private fun freeShrimp(toes: Boolean): Motion {
        val m = Lower.oneLeg(Lower.OneLeg.SHRIMP)
        val low = m.keys[1].pose.let { p -> if (toes) p.copy(footL = v(-0.52, 0.10, p.footL.z), toeL = v(-0.40, 0.03, p.footL.z)) else p.copy(footL = v(-0.50, 0.30, p.footL.z), toeL = null) }
        return Motion(rep(m.keys[0].pose, low, if (toes) "Lower until knee and toes touch, 2 s" else "Lower until only the knee touches, 2 s", "Stand up, 1 s"), m.props,
            listOf("Stand on one leg with the other bent behind you, arms out in front for balance.", if (toes) "Lower until the back knee and toes touch the floor together, leaning forward a little." else "Lower until the back knee touches the floor, keeping that foot in the air.",
                if (toes) "Drive up so the knee and toes leave the floor at the same time." else "Drive back up through the front heel."), m.view, m.tilt, true)
    }

    private fun towelCurl(): Motion {
        val p = stand(0.10f).copy(elbowPole = v(-1, -0.6, 0.2), kneePole = v(1, 0, 0.1), underhand = true).arms { s -> local(v(0.30, 0.10, 0.17f * s)) }
        return Motion(hold(p, "Curl up as hard as you can. Hold.", 0.004f), listOf(Prop.Strap(v(0.06, 0.02, 0)), Prop.Floor), listOf("Stand on the middle of a towel and hold an end in each hand.", "Elbows by your sides at ninety degrees, pull up as hard as you can.", "Hold the squeeze and breathe."), view = -40f)
    }

    private fun kickBoard(): Motion {
        val m = Sport.swim(Sport.Stroke.KICK)
        return m.with(listOf<Prop>(Prop.Gear(Kit.BOARD)) + m.props, listOf("Hold the board's top edge with straight arms.", "Kick from your hips with loose ankles.", "Toes pointed, small fast kicks.")) { copy(nod = -30f).arms { s -> shoulderMid() + v(0.52, 0.06, sideZ(s) * 0.10f) } }
    }

    // ------------------------------------------------------------------ hanging, on straight arms

    private fun clapPullUp(): Motion {
        val m = Upper.pullUp(Upper.PullKind.CHEST)
        val top = m.keys[1].pose.up(-0.06f)
        // The hands leave the bar and meet in front of the chest while the body floats.
        val clap = top.shift(v(-0.08, 0.06)).let { p -> p.arms { s -> local(v(0.40, 0.45, 0.10f * s)) } }.copy(elbowPole = v(0.1, -1, 0.4))
        return Motion(listOf(key(m.keys[0].pose, "Pull as fast as you can", 0.5f, 0.6f, Ease.OUT), key(top, "Let go and clap", 0f, 0.22f), key(clap, "Catch the bar", 0.05f, 0.22f), key(top, "Lower slowly, 2 s", 0.05f, 2f)), m.props,
            listOf("Hang from the bar and pull up as fast as you can.", "At the top, let go, clap and grab the bar again.", "Catch it softly and lower slowly."), m.view, m.tilt)
    }

    /** Hanging on straight arms, turned [back] degrees backwards. */
    private fun turned(back: Float, sh: V): Pose {
        val u = v(-sin(rad(back)), cos(rad(back)))
        return Pose(pelvis = sh - u * TO_SH, pitch = -back, elbowPole = v(0, -1, 0.4)).handsAt(0f, WY, 0.28f)
    }
    private fun lever() = turned(90f, v(-0.16, WY - 0.52f)).straightLegs()
    private fun inverted() = turned(178f, v(-0.02, WY - 0.54f)).straightLegs()
    private fun backLever() = turned(268f, v(0.16, WY - 0.50f)).copy(elbowPole = v(0, 1, 0.3)).straightLegs()
    private fun levers(at: List<Pair<Pose, String>>, hold: Float, moves: List<Float>) = Motion(at.mapIndexed { i, (p, say) -> key(p, say, if (i % 2 == 0 || at.size == 2) hold else 0.1f, moves[i]) },
        listOf(Prop.Floor, Prop.Rings(WY, 0f, 0.28f)), listOf("Hang from rings or a bar with straight arms.") + at.map { it.second + "." }.distinct(), view = -30f, tilt = 6f)

    /** From a handstand on low rings, down between them and into the back lever. */
    private fun handstandToLever(): Motion {
        val y = 1.30f; val w = 0.32f; val down = v(0, y - WY + 0.02f)
        fun over(x: Float, h: Float) = Pose(pelvis = v(x, y + h + TO_SH), pitch = -180f, elbowPole = v(-0.5, 0.1, 1)).handsAt(0f, y, w).straightLegs()
        val top = over(0f, 0.52f); val through = over(0.17f, 0.16f); val hang = inverted().shift(down).handsAt(0f, y, w)
        return Motion(listOf(key(top, "Bend your arms and lower, 2 s", 0.6f, 2f), key(through, "Pass between the rings", 0.1f, 1.4f), key(hang, "Lower slowly behind you, 3 s", 0.2f, 3f), key(backLever().shift(down).handsAt(0f, y, w), "Hold, then go back up", 1f, 1.4f), key(hang, "Go back up", 0f, 1.2f), key(through, "Go back up", 0f, 1.4f)),
            listOf(Prop.Floor, Prop.Rings(y, 0f, w, 2.9f)), listOf("Start in a steady handstand on low rings.", "Bend your arms and lower until your shoulders pass between the rings.", "Straighten your arms upside down, then lower your body behind you until it is level.", "Hold the back lever with straight arms."), view = -30f, tilt = 6f)
    }

    private fun crossToLever(): Motion {
        val m = Upper.ironCross(); val cross = m.keys[0].pose
        val sh = cross.shoulderMid()
        val level = torso(sh + v(0.10, 0.04) - v(TO_SH, 0), sh + v(0.10, 0.04)).copy(elbowPole = v(0, -1, 0), handL = cross.handL, handR = cross.handR).straightLegs()
        return Motion(rep(cross, level, "Lean forward until you are level, 3 s", "Back to the cross, 2 s", 3f, 2f, 0.8f, 0.8f), m.props, listOf("Hold a cross on the rings.", "Lean forward with locked arms until your body is level.", "Come back slowly."), view = -40f)
    }

    private fun invertedCross(): Motion {
        val y = 0.95f
        val p = Pose(pelvis = v(0, y + TO_SH), pitch = 180f, elbowPole = v(0, -1, 0)).arms { s -> shoulder(s) + v(0, -0.02, sideZ(s) * 0.54f) }.legsDir(v(0, 1))
        return Motion(hold(p, "Upside down, arms straight out. Hold.", 0.004f), listOf(Prop.Floor, Prop.Rings(y, 0f, 0.73f, 2.8f)), listOf("Start in a handstand on the rings.", "Lower slowly with straight arms until they are out to your sides.", "Hold, keeping the rings still."), view = -70f)
    }

    private fun victorian(): Motion {
        val sh = v(0.2, 0.80)
        val p = torso(sh - v(TO_SH, 0), sh, faceUp = true).copy(elbowPole = v(-1, 0, 0)).arms { s -> shoulder(s) + v(-0.30, -0.10, sideZ(s) * 0.44f) }.straightLegs()
        return Motion(hold(p, "Face up, body level. Hold.", 0.004f), listOf(Prop.Floor, Prop.Rings(0.7f, -0.1f, 0.63f, 2.8f)), listOf("Lie back between the rings with your arms out and down by your sides.", "Push the rings down until your whole body is level, facing up.", "Hold with locked arms."), view = -35f)
    }

    // ------------------------------------------------------------------ pushing

    private fun pelican(): Motion {
        fun body(sy: Float) = line(0f, 0.1f, sy).straightLegs().copy(nod = 0f, elbowPole = v(1, -0.2, 0.25))
        val low = body(0.60f); val x = low.shoulderMid().x - 0.47f
        fun Pose.grip() = handsAt(x, 0.78f, 0.34f)
        return Motion(rep(body(0.98f).grip(), low.grip(), "Lower with your arms behind you, 3 s", "Curl back up, 2 s", 3f, 2f), listOf(Prop.Floor, Prop.Rings(0.78f, x, 0.34f)),
            listOf("Lean forward on low rings, feet on the floor.", "Lower your chest while your arms straighten out behind you.", "Curl yourself back up with your biceps. This is hard on the tendons, so build up slowly."), view = -30f)
    }

    private fun lalanne(): Motion {
        val x = line(0f, 0.1f, 0.27f).shoulderMid().x + 0.50f
        fun at(sy: Float) = line(0f, 0.1f, sy).straightLegs(0.03f).copy(elbowPole = v(-0.6, 0.1, 1), nod = -5f).handsAt(x, FW, 0.24f)
        return Motion(rep(at(0.27f), at(0.17f), "Lower, 2 s", "Press up, 1.5 s", 2f, 1.5f), floor, listOf("Lie face down with your arms stretched far out in front.", "Press your whole body off the floor, straight as a board.", "Lower slowly until you almost touch."), view = -28f)
    }

    private fun tigerBend(): Motion {
        fun body(sy: Float) = line(0f, 0.1f, sy).straightLegs(0.03f).copy(elbowPole = v(1, -0.25, 0.12))
        val x = body(0.34f).shoulderMid().x + 0.27f
        return Motion(rep(body(0.585f).handsAt(x, FW, 0.17f), body(0.35f).handsAt(x, 0.055f, 0.17f), "Lower onto your forearms, 2 s", "Press up to straight arms, 1.5 s", 2f, 1.5f), floor,
            listOf("Start in a push-up with your hands a little ahead of your shoulders.", "Bend your elbows straight back until your forearms rest on the floor.", "Press back up to straight arms. Start from your knees if you need to."), view = -28f)
    }

    private fun knuckles(o: Upper.PushUp, width: Float? = null): Motion = Upper.pushUp(o).let { m ->
        m.with(steps = listOf("Make fists and put your knuckles flat on the floor, wrists straight.") + m.steps.drop(1)) { copy(fists = true).arms { s -> hand(s) + v(0, 0.02) }.let { p -> if (width == null) p else p.arms { s -> hand(s).copy(z = sideZ(s) * width) } } }
    }

    private fun unevenPushUp(): Motion {
        val m = Upper.pushUp(Upper.PushUp()); val x = m.keys[0].pose.handR.x; val high = 0.08f
        return m.with(listOf(Prop.Floor, Prop.Block(x - 0.12f, x + 0.24f, high, 0.24f, 0.52f)), listOf("One hand on a thick book or low step, the other on the floor.", "Lower evenly. The low hand does most of the work.", "Press up. Switch sides each set.")) {
            up(0.02f).copy(handR = v(x, FW + high, 0.33), handL = v(x, FW, -0.34))
        }
    }

    private fun depthPushUp(): Motion {
        val m = Upper.pushUp(Upper.PushUp(explosive = true)); val x = m.keys[0].pose.handR.x; val high = 0.10f
        val top = m.keys[0].pose.up(0.07f).handsAt(x, FW + high, 0.38f); val low = m.keys[1].pose.handsAt(x, FW, 0.19f); val air = m.keys[2].pose.up(0.04f)
        return Motion(listOf(key(top, "Drop to the floor between them", 0.5f, 0.25f, Ease.IN), key(air.up(-0.10f).handsAt(x, FW + 0.17f, 0.24f), "Catch yourself low", 0f, 0.3f, Ease.IN), key(low, "Explode back up", 0.05f, 0.35f, Ease.OUT), key(air.handsAt(x, FW + 0.24f, 0.30f), "Land on the blocks", 0f, 0.3f, Ease.IN)),
            listOf(Prop.Floor, Prop.Block(x - 0.12f, x + 0.24f, high, 0.28f, 0.56f), Prop.Block(x - 0.12f, x + 0.24f, high, -0.56f, -0.28f)),
            listOf("Start with your hands on two low blocks.", "Drop to the floor between them and catch yourself with bent elbows.", "Explode straight back up onto the blocks."), m.view, m.tilt)
    }

    private fun airPushUp(clap: Boolean): Motion {
        val m = Upper.pushUp(Upper.PushUp(explosive = true)); val top = m.keys[0].pose; val x = top.handR.x
        val peak = if (clap) top.up(0.20f).arms { s -> v(x + 0.02, 0.34, sideZ(s) * 0.075f) }.copy(elbowPole = v(-0.2, -0.3, 1))
            else Pose(pelvis = v(x - 0.55f, 1.08), pitch = 124f, nod = 20f, kneePole = v(1, 0, 0.1)).legs { s -> hip(s) + v(0.06, -0.85) }.arms { s -> foot(s) + v(0.10, 0.18, sideZ(s) * 0.10f) }
        return Motion(listOf(key(top, "Lower, 1.5 s", 0.4f, 1.2f), key(m.keys[1].pose, if (clap) "Explode and clap" else "Explode and touch your toes", 0.1f, 0.35f, Ease.OUT), key(peak, "Land with soft elbows", 0.08f, 0.35f, Ease.IN)), floor,
            listOf("Lower into a push-up.", if (clap) "Push so hard that your hands leave the floor, and clap." else "Push so hard that your whole body leaves the floor, pike and touch your toes.", "Land softly with bent elbows."), m.view, m.tilt)
    }

    private fun eightAngle(): Motion {
        val p = Pose(pelvis = v(-0.26, 0.40), pitch = 84f, nod = -25f, elbowPole = v(-0.8, 0.1, 0.5), kneePole = v(0, 0, 1)).handsAt(0.10f, FW, 0.22f)
            .legs { s -> legAlong(s, v(if (s > 0) -0.22 else -0.52, if (s > 0) 0.18 else -0.02, 1)) }
        return Motion(hold(p, "Legs out to the side. Hold.", 0.005f), floor, listOf("Sit, hook one leg over your upper arm and cross your ankles.", "Lean forward, bend your elbows and lift your hips.", "Stretch both legs out to the side and hold, then switch."), view = -62f, tilt = 16f, alternate = true)
    }

    private fun pendant(): Motion {
        val p = Pose(pelvis = v(-0.33, 0.44), pitch = 66f, nod = -20f, elbowPole = v(-0.5, -0.6, 0.6), kneePole = v(0, 1, 0)).handsAt(0.10f, FW, 0.26f).legs { s -> hip(s) + frame.f * 0.29f - frame.u * 0.12f }
        return Motion(hold(p, "Tuck tight and lift. Hold.", 0.005f), floor, listOf("Kneel with your ankles crossed and your hands beside your knees.", "Press down, round your back and lift your knees and feet off the floor.", "Tuck tight and hold."), view = -30f)
    }

    private fun plancheToHandstand(): Motion {
        val low = Upper.planche(Upper.Shape.STRADDLE).keys[0].pose
        val high = Upper.handstand(Upper.Hs.FREE).keys[0].pose.let { p -> p.legs { s -> legAlong(s, -frame.u + frame.r * (0.75f * s)) } }.handsAt(0f, FW, 0.26f)
        return Motion(rep(low, high, "Press up on straight arms, 3 s", "Lower back, 3 s", 3f, 3f, 0.5f, 0.7f), floor, listOf("Hold a straddle planche with locked arms.", "Lift your hips over your shoulders and press up to a handstand, legs wide.", "Lower back down slowly."), view = -30f)
    }

    private fun leverPress(): Motion {
        val low = of("oa_elbow_lever")!!.keys[0].pose
        val high = Upper.handstand(Upper.Hs.ONE_ARM).keys[0].pose.let { p -> p.copy(handL = p.handR, handR = p.handL, roll = -p.roll, pelvis = p.pelvis.mirrorZ()) }.let { p -> p.copy(handR = v(0, FW, 0.12), handL = p.local(v(0.0, 0.2, -0.55))).legs { s -> legAlong(s, v(0, 1, sideZ(s) * 0.45f)) } }
        return Motion(rep(low, high, "Press up from the lever, 3 s", "Lower back, 3 s", 3f, 3f, 0.6f, 0.6f), floor, listOf("Hold a one-arm elbow lever.", "Lift your hips and press up to a one-arm handstand, legs wide.", "Lower back under control."), view = -35f, alternate = true)
    }
    private fun of(id: String) = if (id == "oa_elbow_lever") Upper.elbowLever().with(sides = true) { copy(handL = armAlong(-1, v(1, 0.05, -0.7)), elbowPoleL = v(0, 0, 1)) } else null

    private fun ringInverted(bend: Float, width: Float?): Motion {
        val m = Upper.handstand(Upper.Hs.RING); val top = m.keys[0].pose; val hy = top.handR.y; val w = width ?: 0.24f
        val high = top.shift(v(0, sqrt(0.548f * 0.548f - (w - 0.19f) * (w - 0.19f)) - 0.546f)).handsAt(0f, hy, w).legsDir(v(0, 1))
        val low = top.shift(v(0, bend - 0.548f)).copy(elbowPole = v(0.7, 0, 0.6)).handsAt(0f, hy, w).legsDir(v(0, 1)).up(0.06f).legs { s -> foot(s) + v(0, 0.06) }
        val props = listOf(Prop.Floor, Prop.Rings(hy, 0f, w, 2.9f))
        return if (width == null) Motion(hold(low, "Shoulders by the rings. Hold.", 0.005f), props, listOf("Hold low rings and roll up until your shoulders rest by your hands.", "Keep your elbows in and your body straight.", "Hold, keeping the rings steady."), m.view)
        else Motion(rep(high, low, "Lower, 2 s", "Press up, 1.5 s", 2f, 1.5f), props, listOf("Kick up to a handstand on low rings.", "Lower slowly until your shoulders are near the rings.", "Press back up and turn the rings out."), m.view)
    }

    /** From a straddle handstand on both hands, the weight goes over one and the other comes off the floor. */
    private fun shiftToOneHand(): Motion {
        val m = Upper.handstand(Upper.Hs.ONE_ARM); val one = m.keys[0].pose; val z = one.handL.z
        val both = one.copy(pelvis = one.pelvis.copy(z = 0f), roll = 0f, handR = one.handL.copy(z = -z)).legs { s -> legAlong(s, v(0, 1, sideZ(s) * 0.45f)) }
        val over = both.shift(v(0, -0.01, z * 0.30f)).copy(roll = 3f)
        return Motion(listOf(key(both, "Shift over one hand", 0.5f, 1f), key(over, "Lift the other hand", 0.6f, 0.5f), key(over.copy(handR = over.handR + v(0, 0.13, -z * 0.10f)), "Put it back", 0.7f, 0.5f), key(over, "Back to the middle", 0.1f, 1f)), m.props,
            listOf("Kick up into a wide straddle handstand.", "Lean until your weight is over one hand, the other only touching with its fingertips.", "Lift that hand for a moment, then put it back. Switch sides."), m.view, m.tilt, true)
    }

    private fun forearmDip(): Motion {
        val m = Upper.dip(Upper.DipKind.BARS); val top = m.keys[0].pose; val wy = top.handR.y
        val rest = torso(v(-0.24, wy + 0.29f - TO_SH), v(-0.24, wy + 0.29f)).legs { s -> hip(s) + v(-0.30, -0.74) }.copy(kneePole = v(1, -0.3, 0)).handsAt(0f, wy, 0.29f).copy(elbowPole = v(-0.4, -1, 0.1))
        return Motion(rep(top, rest, "Roll back onto your forearms, 2 s", "Roll forward and press up, 1.5 s", 2f, 1.5f), m.props, listOf("Start at the top of a dip with locked arms.", "Lower and roll back until your forearms rest on the bars.", "Roll forward over your hands and press back up."), m.view)
    }

    private fun koreanDip(): Motion {
        val bar = 1.2f; val x = -0.24f
        fun at(y: Float, sx: Float, lean: Float) = v(sx, bar + 0.07f + y).let { sh -> torso(sh - v(sin(rad(lean)), cos(rad(lean))) * TO_SH, sh) }.legs { s -> hip(s) + v(0.06, -0.84) }.handsAt(x, bar + 0.07f, 0.27f).copy(elbowPole = v(-1, 0, 0.35))
        return Motion(rep(at(0.49f, -0.02f, -4f), at(0.27f, 0.04f, 6f), "Lower, 2 s", "Press up, 1.5 s", 2f, 1.5f), listOf(Prop.Floor, Prop.Bar(bar, x)), listOf("Sit up onto a bar and hold it behind your back.", "Lower until your elbows are bent behind you.", "Press back up. Build up shoulder mobility first."), view = -40f)
    }

    private fun wideDip(w: Float, rings: Boolean): Motion {
        val m = Upper.dip(if (rings) Upper.DipKind.RINGS else Upper.DipKind.BARS); val wy = m.keys[0].pose.handR.y
        val less = 0.54f - sqrt(0.55f * 0.55f - (w - 0.19f) * (w - 0.19f)) + 0.004f
        return m.with(listOf(Prop.Floor, if (rings) Prop.Rings(wy, 0f, w) else Prop.Dips(1.2f, w)), listOf("Hold ${if (rings) "the rings" else "the bars"} wider than usual, arms straight.") + m.steps.drop(1)) {
            val top = pelvis.y > m.keys[1].pose.pelvis.y + 0.1f
            (if (top) up(-less).legs { s -> foot(s) - v(0, less) } else this).arms { s -> hand(s).copy(z = sideZ(s) * w) }.copy(elbowPole = v(-0.8, 0, 0.7))
        }
    }

    // ------------------------------------------------------------------ swimming

    private const val WATER = 1.0f
    private val pool = listOf<Prop>(Prop.Water(WATER))
    private fun prone(roll: Float = 0f) = Pose(pelvis = v(0, WATER - 0.08f), pitch = 88f, roll = roll, nod = -20f, elbowPole = v(-0.3, 1, 0.6), kneePole = v(1, 0, 0.1))

    private fun turn(flip: Boolean): Motion {
        val wall = 1.05f; val y = WATER - 0.16f
        val glide = Pose(pelvis = v(-0.35, y), pitch = -88f, elbowPole = v(0, -1, 0.4), kneePole = v(1, 0, 0.1)).armsLocal(v(0, 1, 0.1)).legsDir(v(1, 0))
        val plant = Pose(pelvis = v(0.26, y), pitch = -88f, elbowPole = v(0, -1, 0.4), kneePole = v(1, 0, 0.1)).armsLocal(v(0, 1, 0.1)).legs { s -> v(wall - 0.11f, y - 0.08f, sideZ(s) * 0.12f) }
            .let { p -> p.copy(toeL = p.footL + v(0, 0.17), toeR = p.footR + v(0, 0.17)) }
        val keys = if (flip) {
            val reach = prone().shift(v(-0.55, 0)).arms { s -> local(v(0.03, 0.0, 0.32f * s)) }.legsDir(v(-1, 0))
            val tuck = Pose(pelvis = v(0.10, y - 0.02f), pitch = 172f, arch = -0.8f, nod = 30f).tucked().arms { s -> local(v(0.10, 0.02, 0.36f * s)) }
            listOf(key(reach, "Chin to your chest and somersault", 0.2f, 0.5f), key(tuck, "Feet to the wall", 0f, 0.45f), key(plant, "Push off on your back", 0.1f, 0.4f, Ease.OUT), key(glide, "Glide and turn over", 0.6f, 0.02f))
        } else {
            val touch = prone().shift(v(0.02, 0)).handsAt(wall - 0.07f, WATER - 0.06f, 0.16f).legsDir(v(-1, -0.05))
            val tuck = Pose(pelvis = v(0.10, y - 0.16f), pitch = 4f, arch = -0.4f).tucked().arms { s -> local(v(0.34, 0.36, 0.24f * s)) }
            listOf(key(touch, "Touch with both hands", 0.2f, 0.5f), key(tuck, "Tuck and turn", 0f, 0.45f), key(plant, "Plant your feet and push off", 0.1f, 0.4f, Ease.OUT), key(glide, "Glide before your first stroke", 0.6f, 0.02f))
        }
        return Motion(keys, pool + Prop.Wall(wall), if (flip) listOf("On your last stroke, tuck your chin and somersault.", "Plant your feet on the wall and push off on your back.", "Rotate onto your front while you glide.") else listOf("Touch the wall with both hands.", "Tuck your knees, turn and plant your feet.", "Push off and glide before your first stroke."), view = 20f, tilt = 14f)
    }

    private fun crawl(oneArm: Boolean): Motion {
        val front = v(0.52, -0.06, 0.03)
        fun stroke(t: Float) = if (t < 0.5f) v(0.55 * cos(t * 2 * PI), -0.5 * sin(t * 2 * PI) - 0.05, 0.05) else v(-0.5 * cos((t - 0.5f) * 2 * PI), 0.3 * sin((t - 0.5f) * 2 * PI) + 0.02, 0.12)
        fun at(side: Int, t: Float, k: Int): Pose {
            val p = prone(18f * sin(t * 2 * PI) * side)
            return p.arms { s -> shoulder(s) + (if (s == side) stroke(t) else front).let { it.copy(z = it.z * sideZ(s)) } }.legs { s -> legAlong(s, v(-1, 0.12f * (if ((k % 2 == 0) == (s > 0)) 1f else -1f), sideZ(s) * 0.05f)) }
        }
        val one = (0 until 8).map { key(at(1, it / 8f, it), if (it < 4) "One arm pulls" else "Recover over the water", 0f, 0.22f, Ease.LINEAR) }
        val two = (0 until 8).map { key(at(-1, it / 8f, it), if (it < 4) "Then the other pulls" else "Touch hands in front", 0f, 0.22f, Ease.LINEAR) }
        return Motion(if (oneArm) one else one + two, pool, if (oneArm) listOf("Swim with one arm while the other stays stretched out in front.", "Breathe to the working side.", "Switch arms each length.")
            else listOf("Keep one hand waiting in front.", "The other arm does a full stroke and touches it.", "Then switch."), view = -20f, tilt = 14f)
    }

    private fun medley(): Motion {
        fun part(s: Sport.Stroke, say: String) = Sport.swim(s).keys.map { it.copy(say = say) }.let { it.dropLast(1) + it.last().copy(move = 0.02f) }
        return Motion(part(Sport.Stroke.FLY, "Butterfly") + part(Sport.Stroke.BACK, "Backstroke") + part(Sport.Stroke.BREAST, "Breaststroke") + part(Sport.Stroke.FREESTYLE, "Front crawl"), pool,
            listOf("Swim the four strokes in order: butterfly, backstroke, breaststroke, front crawl.", "Practise the turn between each pair.", "Spread your effort evenly."), view = -20f, tilt = 14f)
    }

    private fun sideKickSwim(): Motion {
        val a = Sport.swim(Sport.Stroke.SIDE).keys[0].pose.let { p -> p.copy(handR = p.armAlong(1, -p.frame.u + p.frame.r * 0.35f + p.frame.f * 0.12f)) }
        fun kick(k: Float) = a.legs { s -> legAlong(s, -frame.u + frame.f * (k * s)) }
        return Motion(listOf(key(kick(0.16f), "Steady kick from the hips", 0f, 0.35f), key(kick(-0.16f), "Bottom arm stays long", 0f, 0.35f)), pool, listOf("Lie on your side with your bottom arm stretched forward, top arm on your hip.", "Kick steadily from the hips.", "Look down and rotate to breathe."), view = -20f, tilt = 14f)
    }

    private fun sculling(): Motion {
        val p = prone().legsDir(v(-1, -0.02)).copy(elbowPole = v(-0.2, 0.2, 1))
        fun at(w: Float, y: Float) = p.arms { s -> shoulderMid() + v(0.42, y, sideZ(s) * w) }
        return Motion(listOf(key(at(0.30f, -0.18f), "Press in", 0f, 0.5f), key(at(0.13f, -0.22f), "And out", 0f, 0.5f)), pool, listOf("Float face down with your arms in front, elbows high.", "Sweep your hands in and out in small figure-eights.", "Feel the water press on your palms."), view = -20f, tilt = 14f)
    }

    private fun dolphin(): Motion {
        fun at(k: Float) = prone().copy(pelvis = v(0, 0.72 + 0.05 * k), pitch = 88f + 9f * k, arch = 0.35f * k, nod = -8f).armsLocal(v(0, 1, 0.1)).legsDir(v(-1, -0.26f * k))
        return Motion(listOf(key(at(1f), "Press your chest", 0f, 0.4f), key(at(-1f), "Snap your legs", 0f, 0.4f)), pool, listOf("Push off under water with your arms squeezed over your head.", "Move like a wave from your chest to your toes.", "Kick small and fast, and come up before you need air."), view = -20f, tilt = 14f)
    }

    private const val PI = kotlin.math.PI.toFloat()
}
