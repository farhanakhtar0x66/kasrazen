package app.kasrazen.figure

import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Family
import app.kasrazen.figure.Lower.Bridge
import app.kasrazen.figure.Lower.Crunch
import app.kasrazen.figure.Lower.Flag
import app.kasrazen.figure.Lower.Hinge
import app.kasrazen.figure.Lower.Hollow
import app.kasrazen.figure.Lower.OneLeg
import app.kasrazen.figure.Lower.Plank
import app.kasrazen.figure.Lower.Rollout
import app.kasrazen.figure.Lower.SidePlank
import app.kasrazen.figure.Lower.Sit
import app.kasrazen.figure.Lower.Split
import app.kasrazen.figure.Lower.Squat
import app.kasrazen.figure.Sport.Acro
import app.kasrazen.figure.Sport.Gait
import app.kasrazen.figure.Sport.Jump
import app.kasrazen.figure.Sport.Kick
import app.kasrazen.figure.Sport.Stance
import app.kasrazen.figure.Sport.Strike
import app.kasrazen.figure.Sport.Stroke
import app.kasrazen.figure.Sport.Warm
import app.kasrazen.figure.Upper.DipKind
import app.kasrazen.figure.Upper.Grip
import app.kasrazen.figure.Upper.Hs
import app.kasrazen.figure.Upper.Mode
import app.kasrazen.figure.Upper.Pike
import app.kasrazen.figure.Upper.PullGrip
import app.kasrazen.figure.Upper.PullKind
import app.kasrazen.figure.Upper.PushUp
import app.kasrazen.figure.Upper.RowKind
import app.kasrazen.figure.Upper.Shape

/** A ready-to-play demonstration: the moving figure, which parts work, and the words for the voice. */
class Demo(val motion: Motion, val work: Map<Part, Float>)

/** Picks the right demonstration for each exercise in the catalog. */
object Demos {
    private val cache = HashMap<String, Demo>()

    /** Standing at ease, for looking at the athlete itself. */
    val standing: Motion by lazy { Motion(B.hold(B.run { Pose().copy(kneePole = v(1, 0, .2)).feetAt(0f, Dims.ANKLE_H, .13f) }, "", .006f), view = -52f, tilt = 5f) }

    fun of(e: Exercise): Demo = synchronized(cache) {
        cache.getOrPut(e.id) { Demo(readable(motion(e)), Muscles.parts(e.muscles)) }
    }

    /**
     * Slows down a demo whose hands or feet move too fast to follow (jumping jacks, burpees,
     * sprints): what matters on a phone is seeing the shape of the move, not its real speed.
     */
    fun readable(m: Motion): Motion {
        val dt = 1f / 30f
        val n = (m.duration / dt).toInt().coerceAtLeast(2)
        val pts = (0..n).map { i -> Rig.solve(m.poseAt(i * dt)).let { s -> s.hand + s.ankle + s.knee } }
        val speeds = (1..n).flatMap { i -> pts[i].indices.map { j -> (pts[i][j] - pts[i - 1][j]).len / dt } }.sorted()
        val fast = speeds[(speeds.size * 0.95f).toInt().coerceAtMost(speeds.lastIndex)]
        val k = fast / MAX_SPEED
        return if (k <= 1.05f) m else m.slowed(k.coerceAtMost(2.2f))
    }

    /** m/s: a hand or foot moving faster than this (most of the time) is a blur on a phone screen. */
    private const val MAX_SPEED = 2.6f

    /** Everything said aloud for [e]: the name, how to do it, then the catalog's cues and safety note. */
    fun script(e: Exercise): List<String> {
        val steps = of(e).motion.steps
        val said = steps.joinToString(" ").lowercase()
        val cues = e.cues.filter { c -> c.lowercase().split(" ").filter { it.length > 4 }.count { it in said } < 3 }
        return listOf(e.name + ".") + steps + cues.map { it.trimEnd('.') + "." } + listOfNotNull(e.safety)
    }

    private fun shape(n: String): Shape = when {
        "advanced tuck" in n || "adv tuck" in n -> Shape.ADV_TUCK
        "tuck" in n || "ice cream" in n -> Shape.TUCK
        "one-leg" in n || "one leg" in n -> Shape.ONE_LEG
        "straddle" in n -> Shape.STRADDLE
        else -> Shape.FULL
    }

    fun motion(e: Exercise): Motion {
        return Variants.of(e) ?: chain(e)
    }

    /** The demo for a whole chain of progressions, told apart by name. */
    internal fun chain(e: Exercise): Motion {
        val n = e.name.lowercase()
        fun has(vararg k: String) = k.any { it in n }
        return when (e.chainId) {
            "pushup", "pushup_knuckle", "ring_pushup", "fingertip" -> when {
                has("wall push") && !has("pseudo", "maltese") -> Upper.wallPushUp()
                else -> Upper.pushUp(PushUp(
                    hands = if (has("incline")) 0.45f else 0f,
                    feet = if (has("decline")) 0.45f else 0f,
                    grip = when { has("diamond", "close") -> Grip.CLOSE; has("wide", "maltese", "crucifix") -> Grip.WIDE; else -> Grip.NORMAL },
                    lean = when { has("maltese", "crucifix") -> 0.32f; has("pseudo") -> 0.22f; else -> 0f },
                    archer = has("archer", "uneven", "side-to-side", "sliding"),
                    oneArm = has("one-arm", "one arm"), negative = has("negative"), rings = e.chainId == "ring_pushup" || has("ring", "rto"), wall = has("wall"),
                ))
            }
            "power_pushup" -> Upper.pushUp(PushUp(explosive = true, lean = if (has("extended")) 0.1f else 0f))
            "flye" -> Upper.flye(has("ring"))
            "dip", "dip_home", "ring_dip" -> {
                val kind = when {
                    e.chainId == "ring_dip" || has("ring") -> DipKind.RINGS
                    has("bench") -> DipKind.BENCH
                    has("floor") -> DipKind.FLOOR
                    has("chair") -> DipKind.CHAIRS
                    has("sphinx", "tiger") -> return Upper.pushUp(PushUp(grip = Grip.CLOSE))
                    else -> DipKind.BARS
                }
                Upper.dip(kind, when { has("support", "hold") -> Mode.HOLD; has("negative") -> Mode.NEGATIVE; else -> Mode.REPS },
                    when { has("tuck") -> Upper.DipLegs.TUCK; has("l-sit") -> Upper.DipLegs.L; has("single-leg") -> Upper.DipLegs.ONE; else -> Upper.DipLegs.BACK })
            }
            "pullup", "pullup_variety", "ring_pullup", "muscle_up" -> {
                val grip = when { has("chin") -> PullGrip.UNDER; has("wide") -> PullGrip.WIDE; has("narrow") -> PullGrip.NARROW; else -> PullGrip.OVER }
                val oneArm = has("one-arm") && !has("muscle", "straight")
                val kind = when {
                    has("scapular") -> PullKind.SCAP
                    has("arch hang") -> PullKind.ARCH_HANG
                    has("knee raise") -> PullKind.KNEE_RAISE
                    has("muscle-up", "muscle up") -> PullKind.MUSCLE_UP
                    has("negative") -> PullKind.NEGATIVE
                    oneArm -> PullKind.REPS
                    has("l-sit") -> PullKind.L_SIT
                    has("archer", "typewriter", "uneven", "around") -> PullKind.ARCHER
                    has("chest", "explosive", "clap", "pullover", "high") -> PullKind.CHEST
                    else -> PullKind.REPS
                }
                Upper.pullUp(kind, grip, rings = e.chainId == "ring_pullup" || has("ring"), oneArm = oneArm)
            }
            "pull_home" -> if (has("band")) Sport.warm(Warm.BAND) else Lower.hollow(Hollow.SUPERMAN)
            "row" -> when {
                has("vertical") -> Upper.row(RowKind.TOWEL, steep = 1f)
                else -> Upper.row(RowKind.BAR, steep = if (has("incline")) 0.7f else 0.25f, archer = has("archer"), oneArm = has("one-arm"))
            }
            "row_home" -> Upper.row(RowKind.TOWEL, steep = if (has("steep")) 0f else 0.5f, archer = has("archer"), oneArm = has("one-arm"))
            "biceps" -> Upper.row(RowKind.CURL, hold = has("isometric"))
            "front_lever" -> if (has("l-hang")) Upper.pullUp(PullKind.LEG_RAISE) else Upper.frontLever(shape(n))
            "fl_row" -> Upper.frontLever(shape(n), rows = true)
            "back_lever" -> when {
                has("german hang") && !has("pullout") -> Upper.backLever(Shape.FULL, onlyGerman = true)
                has("inverted hang") -> Upper.invertedHang()
                has("skin the cat") -> Upper.backLever(Shape.TUCK, skinTheCat = true)
                else -> Upper.backLever(shape(n))
            }
            "iron_cross" -> Upper.ironCross(maltese = has("victorian"))
            "planche", "planche_pushup", "ring_planche" -> when {
                has("maltese") -> Upper.ironCross(maltese = true)
                has("inverted cross") -> Upper.ironCross()
                has("lean") -> Upper.planche(Shape.FULL, lean = true)
                has("frog", "crow", "eight-angle", "crane", "pendant") -> Upper.frogStand(straightArms = has("straight-arm", "crane"), rings = has("ring"))
                has("handstand") -> Upper.handstand(Hs.FREE)
                else -> Upper.planche(shape(n), rings = has("ring"), pushUps = has("push-up"))
            }
            "elbow_lever" -> if (has("handstand")) Upper.handstand(Hs.ONE_ARM) else Upper.elbowLever()
            "handstand", "ring_handstand" -> Upper.handstand(when {
                has("ring") -> Hs.RING
                has("wall plank") -> Hs.WALL_PLANK
                has("headstand") -> Hs.WALL_HEADSTAND
                has("wall") -> Hs.WALL
                has("one-arm") -> Hs.ONE_ARM
                else -> Hs.FREE
            })
            "hspu" -> when {
                has("headstand push-up") && !has("wall") -> Upper.handstand(Hs.HEADSTAND_PU)
                has("freestanding handstand") -> Upper.handstand(Hs.HSPU_FREE)
                has("wall") -> Upper.handstand(Hs.HSPU_WALL)
                else -> Upper.pike(Pike(feet = if (has("decline")) 0.45f else 0f, knees = has("kneeling"), partial = has("partial")))
            }
            "squat" -> when {
                has("cossack") -> Lower.oneLeg(if (has("assisted")) OneLeg.ASSISTED_COSSACK else OneLeg.COSSACK)
                has("step-down") -> Lower.oneLeg(OneLeg.STEP_DOWN)
                has("partial pistol") -> Lower.oneLeg(OneLeg.PARTIAL_PISTOL)
                has("assisted pistol") -> Lower.oneLeg(OneLeg.ASSISTED_PISTOL)
                has("pistol", "one-leg press") -> Lower.oneLeg(OneLeg.PISTOL)
                has("assisted") -> Lower.squat(Squat.ASSISTED)
                has("parallel") -> Lower.squat(Squat.PARALLEL)
                has("hindu") -> Lower.squat(Squat.HINDU)
                has("paused") -> Lower.squat(Squat.PAUSED)
                has("tempo") -> Lower.squat(Squat.TEMPO)
                else -> Lower.squat(Squat.FULL)
            }
            "lunge" -> when {
                has("lateral") -> Lower.oneLeg(OneLeg.LATERAL_LUNGE)
                has("curtsy") -> Lower.split(Split.CURTSY)
                has("kicking") -> Lower.split(Split.KICKING)
                has("bulgarian") -> Lower.split(Split.BULGARIAN)
                has("deficit") -> Lower.split(Split.DEFICIT)
                has("jumping") -> Lower.split(Split.JUMPING)
                else -> Lower.split(Split.SPLIT)
            }
            "step_up" -> Lower.split(Split.STEP_UP)
            "shrimp" -> Lower.oneLeg(OneLeg.SHRIMP)
            "quad_iso" -> Lower.squat(when { has("sissy") -> Squat.SISSY; has("air sit") -> Squat.AIR_SIT; has("single-leg") -> Squat.ONE_LEG_WALL_SIT; else -> Squat.WALL_SIT })
            "nordic" -> when {
                has("deadlift") -> Lower.hinge(Hinge.ONE_LEG_DEADLIFT)
                has("90°") -> Lower.nordic(0.45f, bent = true)
                has("45°") -> Lower.nordic(0.65f, bent = true)
                has("short-range") -> Lower.nordic(0.45f)
                has("half-range") -> Lower.nordic(0.65f)
                has("harop") -> Lower.nordic(0.6f, bent = has("bent"))
                else -> Lower.nordic(1f, armsOverhead = has("overhead"))
            }
            "glute_bridge" -> Lower.bridge(when {
                has("tabletop") -> Bridge.REVERSE_TABLETOP
                has("one-leg sliding") -> Bridge.ONE_LEG_CURL
                has("ring leg curl") -> Bridge.RING_CURL
                has("sliding") -> Bridge.SLIDING_CURL
                has("one-leg") -> Bridge.ONE_LEG
                has("thrust") -> Bridge.HIP_THRUST
                else -> Bridge.GLUTE
            })
            "glute_iso" -> when {
                has("leg curl") -> Lower.hinge(Hinge.STANDING_CURL)
                has("bird dog") -> Lower.plank(Plank.BIRD_DOG)
                has("donkey") -> Lower.plank(Plank.DONKEY)
                has("hydrant") -> Lower.plank(if (has("straight-leg")) Plank.STRAIGHT_HYDRANT else Plank.HYDRANT)
                has("crab") -> Lower.plank(Plank.CRAB)
                else -> Lower.plank(Plank.REVERSE_ELBOW)
            }
            "calf" -> when {
                has("pogo") -> Lower.calfRaise(jump = true)
                has("duck") -> Sport.jump(Jump.DUCK_WALK)
                has("bunny") -> Sport.jump(Jump.BUNNY)
                else -> Lower.calfRaise(oneLeg = has("one-leg"))
            }
            "burpee" -> Sport.jump(if (has("tuck")) Jump.TUCK_BURPEE else Jump.BURPEE)
            "jump" -> when {
                has("squat jump") -> Lower.squat(Squat.JUMP)
                has("tuck") -> Lower.squat(Squat.TUCK_JUMP)
                has("step-up") -> Sport.jump(Jump.JUMPING_STEP_UP)
                has("depth") -> Sport.jump(Jump.DEPTH)
                else -> Sport.jump(Jump.BOX)
            }
            "sprint_plyo" -> when {
                has("pogo") -> Sport.jump(Jump.POGO)
                has("skip") -> Sport.run(Gait.A_SKIP)
                has("broad") -> Sport.jump(Jump.BROAD)
                has("hurdle") -> Sport.jump(Jump.HURDLE)
                has("single-leg hops") -> Sport.jump(Jump.ONE_LEG_HOP)
                has("hops") -> Sport.jump(Jump.BUNNY)
                else -> Sport.run(Gait.BOUNDS)
            }
            "back_extension" -> when {
                has("good morning") -> Lower.hinge(Hinge.GOOD_MORNING)
                has("kickback", "leg lift") -> Lower.hollow(Hollow.BACK_LEG)
                has("locust") -> Lower.hollow(Hollow.LOCUST)
                has("arch") -> Lower.hollow(Hollow.ARCH)
                else -> Lower.hollow(Hollow.SUPERMAN)
            }
            "bridge" -> when {
                has("reverse plank") -> Lower.plank(Plank.CRAB)
                has("shoulder bridge") -> Lower.bridge(Bridge.GLUTE)
                has("table") -> Lower.bridge(Bridge.REVERSE_TABLETOP)
                else -> Lower.backBridge(0, oneLeg = has("one-leg"), oneArm = has("one-arm"))
            }
            "plank" -> Lower.plank(when {
                has("elbow") -> Plank.ELBOW
                has("mountain") -> Plank.MOUNTAIN
                has("back kick") -> Plank.BACK_KICK
                has("crawl") -> Plank.CRAWL
                has("hardstyle") -> Plank.HARDSTYLE
                has("superman") -> Plank.SUPERMAN
                has("saw") -> Plank.BODY_SAW
                has("one-leg") -> Plank.ONE_ARM_LEG
                has("one-arm") -> Plank.ONE_ARM
                else -> Plank.HAND
            })
            "crunch" -> Lower.crunch(when {
                has("cross") -> Crunch.CROSS
                has("reverse") -> Crunch.REVERSE
                has("tuck") -> Crunch.TUCK_UP
                has("v-up") -> Crunch.V_UP
                has("decline") -> Crunch.DECLINE
                has("inverted") -> Crunch.INVERTED
                has("sit-up") -> Crunch.SITUP
                else -> Crunch.CRUNCH
            })
            "hollow" -> when {
                has("boat") -> Lower.hollow(Hollow.BOAT)
                has("flutter") -> Lower.hollow(Hollow.FLUTTER)
                has("scissor") -> Lower.hollow(Hollow.SCISSOR)
                has("tuck v-up") -> Lower.crunch(Crunch.TUCK_UP)
                has("seated pike") -> Lower.lSit(Sit.FOOT)
                has("corkscrew") -> Lower.hollow(Hollow.WIPER)
                else -> Lower.hollow(Hollow.HOLD)
            }
            "leg_raise" -> when {
                has("lying") -> Lower.hollow(Hollow.LEG_RAISE)
                has("knees") -> Upper.pullUp(PullKind.KNEE_RAISE)
                has("toes") -> Upper.pullUp(PullKind.TOES_TO_BAR)
                else -> Upper.pullUp(PullKind.LEG_RAISE)
            }
            "ab_wheel" -> Lower.rollout(when {
                has("kneeling towel") -> Rollout.KNEE_TOWEL
                has("kneeling") -> Rollout.KNEE_WHEEL
                has("standing towel") -> Rollout.STANDING
                has("ring") -> Rollout.RINGS
                has("one-arm") -> Rollout.ONE_ARM
                else -> Rollout.STRAIGHT
            })
            "dragon_flag" -> Lower.dragonFlag(when {
                has("advanced tuck") -> Flag.ADV_TUCK
                has("tuck") -> Flag.TUCK_NEG
                has("straddle", "one-leg") -> Flag.STRADDLE
                else -> Flag.FULL
            })
            "l_sit" -> {
                val angle = Regex("(\\d+)°").find(n)?.groupValues?.get(1)?.toFloat()
                when {
                    angle != null -> Lower.lSit(Sit.V, angle)
                    has("manna") -> Lower.lSit(Sit.V, 165f)
                    has("foot") -> Lower.lSit(Sit.FOOT)
                    has("one-leg-bent") -> Lower.lSit(Sit.ONE_BENT)
                    has("one-leg") -> Lower.lSit(Sit.ONE_LEG)
                    has("tuck") -> Lower.lSit(Sit.TUCK)
                    has("straddle") -> Lower.lSit(Sit.STRADDLE)
                    else -> Lower.lSit(Sit.L, rings = has("rto"))
                }
            }
            "side_plank" -> Lower.sidePlank(when {
                has("leg raise") -> SidePlank.LEG_RAISE
                has("star") -> SidePlank.STAR
                has("copenhagen") -> SidePlank.COPENHAGEN
                has("hyper") -> SidePlank.SIDE_HYPER
                else -> SidePlank.PLAIN
            })
            "oblique_hang" -> when {
                has("lying") -> Lower.hollow(Hollow.WIPER)
                has("knee") -> Upper.pullUp(PullKind.KNEE_RAISE)
                else -> Upper.pullUp(PullKind.TOES_TO_BAR)
            }
            "human_flag" -> Upper.flag(if (has("vertical")) Shape.FULL else shape(n), press = has("press"))
            "pallof" -> Lower.pallof()
            "run" -> Sport.run(if (has("jog")) Gait.JOG else Gait.RUN)
            "sprint" -> Sport.run(if (has("strides")) Gait.RUN else Gait.SPRINT)
            "sprint_warmup" -> when {
                has("jog") -> Sport.run(Gait.JOG)
                has("leg swings") -> Sport.warm(Warm.LEG_SWINGS)
                has("lunge") -> Lower.split(Split.WALKING)
                has("hip") -> Sport.warm(Warm.HIP_OPENERS)
                has("pogo") -> Sport.jump(Jump.POGO)
                else -> Sport.run(Gait.RUN)
            }
            "sprint_drills" -> Sport.run(when {
                has("march") -> Gait.MARCH
                has("butt") -> Gait.BUTT_KICKS
                has("skip") -> Gait.A_SKIP
                has("high knees") -> Gait.HIGH_KNEES
                has("carioca") -> Gait.CARIOCA
                has("wall drill") -> return Sport.warm(Warm.WALL_DRILL)
                has("bounds") -> Gait.BOUNDS
                has("dribbles") -> Gait.JOG
                else -> Gait.SPRINT
            })
            "stances" -> Sport.stance(when {
                has("one-leg") -> Stance.ONE_LEG
                has("front") -> Stance.FRONT
                has("combat", "kata") -> Stance.COMBAT
                has("back") -> Stance.BACK
                has("crouch") -> Stance.CROUCH
                has("cross") -> Stance.CROSS
                else -> Stance.HORSE
            })
            "strikes" -> Sport.strike(when {
                has("jab") -> Strike.JAB
                has("cross") -> Strike.CROSS
                has("hook") -> Strike.HOOK
                has("bag") -> Strike.BAG
                else -> Strike.SHADOW
            })
            "kicks" -> Sport.kick(when {
                has("45° front") -> Kick.FRONT_45
                has("snap") -> Kick.SNAP
                has("90° front") -> Kick.FRONT_90
                has("45° side") -> Kick.SIDE_45
                has("90° side") -> Kick.SIDE_90
                has("wheel") -> Kick.WHEEL
                has("tornado") -> Kick.TORNADO
                else -> Kick.ROUNDHOUSE
            })
            "acro" -> when {
                has("fall") -> Sport.acro(Acro.FALL)
                has("roll") -> Sport.acro(Acro.ROLL)
                has("prep") -> Sport.acro(Acro.CARTWHEEL_PREP)
                has("cartwheel") -> Sport.acro(Acro.CARTWHEEL)
                else -> Lower.squat(Squat.TUCK_JUMP)
            }
            "balance" -> Sport.acro(when {
                has("jacks") -> Acro.JACKS
                has("one-leg jump rope") -> Acro.ONE_LEG_ROPE
                has("rope") -> Acro.ROPE
                has("swallow", "arabesque") -> Acro.ARABESQUE
                has("skater") -> Acro.SKATER
                has("slackline") -> Acro.SLACKLINE
                else -> Acro.PARKOUR
            })
            "hang", "climbing" -> when {
                has("towel wring") -> Sport.warm(Warm.TOWEL_WRING)
                has("monkey") -> Upper.pullUp(PullKind.MONKEY)
                has("rope") -> Upper.pullUp(PullKind.ROPE)
                else -> Upper.pullUp(PullKind.DEAD_HANG)
            }
            "warmup" -> Sport.warm(when {
                has("band") -> Warm.BAND
                has("sky") -> Warm.SKY_REACH
                has("wrist") -> Warm.WRISTS
                has("bodyline") -> Warm.BODYLINE
                else -> Warm.DOG
            })
            "swim_warmup" -> when {
                has("circles") -> Sport.warm(Warm.ARM_CIRCLES)
                has("streamline") -> Sport.warm(Warm.STREAMLINE)
                has("kick") -> Sport.swim(Stroke.KICK)
                else -> Sport.swim(Stroke.FREESTYLE)
            }
            "swim_drills", "swim" -> Sport.swim(when {
                has("bubbles", "confidence") -> Stroke.BUBBLES
                has("glide") -> Stroke.GLIDE
                has("float") -> Stroke.FLOAT
                has("kick") && has("dolphin") -> Stroke.FLY
                has("kick") -> Stroke.KICK
                has("tread", "scull") -> Stroke.TREAD
                has("breast") -> Stroke.BREAST
                has("back") -> Stroke.BACK
                has("side") -> Stroke.SIDE
                has("butterfly") -> Stroke.FLY
                has("dive") -> Stroke.DIVE
                else -> Stroke.FREESTYLE
            })
            else -> byFamily(e)
        }
    }

    /** For anything a chain rule doesn't cover: the closest basic move for its family. */
    private fun byFamily(e: Exercise): Motion = when (e.family) {
        Family.PUSH -> Upper.pushUp(PushUp())
        Family.PULL -> if (Equip.PULLUP_BAR in e.equipment) Upper.pullUp(PullKind.REPS) else Upper.row(RowKind.TABLE)
        Family.CORE -> Lower.plank(Plank.ELBOW)
        Family.LEGS -> Lower.squat(Squat.FULL)
        Family.BACK -> Lower.hollow(Hollow.SUPERMAN)
        Family.RUN -> Sport.run(Gait.RUN)
        Family.SWIM -> Sport.swim(Stroke.FREESTYLE)
        Family.MARTIAL -> Sport.stance(Stance.COMBAT)
        Family.ACRO -> Sport.acro(Acro.ARABESQUE)
        Family.GRIP -> Upper.pullUp(PullKind.DEAD_HANG)
        Family.WARMUP -> Sport.warm(Warm.ARM_CIRCLES)
    }
}
