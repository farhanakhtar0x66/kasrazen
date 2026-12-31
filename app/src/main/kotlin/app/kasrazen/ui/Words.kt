package app.kasrazen.ui

import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Tier
import app.kasrazen.engine.model.Track
import app.kasrazen.engine.rpg.Stat

/** Plain names for engine enums. One place, so the copy stays consistent. */
object Words {
    fun slot(s: Slot) = when (s) {
        Slot.H_PUSH -> "Push"
        Slot.V_PUSH -> "Overhead push"
        Slot.DIP -> "Dip"
        Slot.H_PULL -> "Row"
        Slot.V_PULL -> "Pull"
        Slot.SQUAT -> "Squat"
        Slot.HINGE -> "Hinge"
        Slot.CORE -> "Core"
        Slot.CORE_LATERAL -> "Side core"
        Slot.SKILL -> "Skill"
        Slot.BACK -> "Back"
        Slot.PLYO -> "Jumps"
        Slot.GRIP -> "Grip"
        Slot.RUN -> "Run"
        Slot.SPRINT -> "Sprint"
        Slot.SWIM -> "Swim"
        Slot.MARTIAL -> "Martial arts"
        Slot.ACRO -> "Acrobatics"
        Slot.WARMUP -> "Warm-up"
    }

    /** The kind of move, as a word on its page. */
    fun slotOf(f: Family) = when (f) {
        Family.PUSH -> "Push"
        Family.PULL -> "Pull"
        Family.LEGS -> "Legs"
        Family.CORE -> "Core"
        Family.BACK -> "Back"
        Family.GRIP -> "Grip"
        Family.RUN -> "Run"
        Family.SWIM -> "Swim"
        Family.MARTIAL -> "Martial arts"
        Family.ACRO -> "Acrobatics"
        Family.WARMUP -> "Warm-up"
    }

    fun goal(g: Goal) = when (g) {
        Goal.STRENGTH -> "Get stronger" to "Fewer, harder reps"
        Goal.MUSCLE -> "Build muscle" to "More reps, more volume"
        Goal.GENERAL -> "Get fit overall" to "A bit of everything"
        Goal.SKILLS -> "Learn skills" to "Handstands, levers, flips"
        Goal.ENDURANCE -> "Last longer" to "High reps, running, swimming"
    }

    fun experience(e: Experience) = when (e) {
        Experience.NEW -> "Brand new" to "Haven't trained, or not in years"
        Experience.SOME -> "A little" to "On and off, a few months"
        Experience.REGULAR -> "Regularly" to "A year or so, most weeks"
        Experience.EXPERIENCED -> "A lot" to "Years of consistent training"
    }

    /** Single gear choices; the pull-up bar and rings come in types (feature/you/EquipmentPicks). */
    val pickableEquipment = listOf(
        Equip.TABLE, Equip.CHAIR_BENCH, Equip.PARALLEL_BARS, Equip.BANDS,
        Equip.STEP_BOX, Equip.BACKPACK, Equip.AB_WHEEL, Equip.JUMP_ROPE, Equip.POOL, Equip.BAG, Equip.ROPE,
        Equip.CLIMB_WALL, Equip.SLACKLINE,
    )

    /** Gear for display: a fixed bar or gymnastic rings already say they're a bar or rings. */
    fun gear(items: Collection<Equip>): List<String> = items
        .filterNot { it == Equip.PULLUP_BAR && Equip.FIXED_BAR in items }
        .filterNot { it == Equip.RINGS_STRAPS && Equip.GYM_RINGS in items }
        .map { if (it == Equip.PULLUP_BAR) "Doorway bar" else if (it == Equip.RINGS_STRAPS) "Suspension straps" else equip(it) }

    fun equip(e: Equip) = when (e) {
        Equip.NONE -> "Nothing"
        Equip.WALL -> "A wall"
        Equip.FLOOR_SMOOTH -> "Smooth floor"
        Equip.TABLE -> "Sturdy table"
        Equip.CHAIR_BENCH -> "Chairs or a bench"
        Equip.STEP_BOX -> "Step or box"
        Equip.PULLUP_BAR -> "Pull-up bar"
        Equip.RINGS_STRAPS -> "Rings or straps"
        Equip.PARALLEL_BARS -> "Dip bars"
        Equip.BANDS -> "Resistance bands"
        Equip.AB_WHEEL -> "Ab wheel"
        Equip.BACKPACK -> "Backpack (for weight)"
        Equip.JUMP_ROPE -> "Jump rope"
        Equip.POOL -> "A pool"
        Equip.BAG -> "Punching bag"
        Equip.ROPE -> "Climbing rope"
        Equip.CLIMB_WALL -> "Climbing wall"
        Equip.SLACKLINE -> "Slackline"
        Equip.FIXED_BAR -> "Fixed or park bar"
        Equip.GYM_RINGS -> "Gymnastic rings"
    }

    fun limitation(l: Limitation) = when (l) {
        Limitation.WRIST -> "Wrists"
        Limitation.SHOULDER -> "Shoulders"
        Limitation.ELBOW -> "Elbows"
        Limitation.LOW_BACK -> "Lower back"
        Limitation.KNEE -> "Knees"
        Limitation.IMPACT -> "No jumping or impact"
    }

    val pickableTracks = listOf(Track.RUN, Track.SPRINT, Track.SWIM, Track.MARTIAL, Track.ACRO, Track.GRIP)

    fun track(t: Track) = when (t) {
        Track.STRENGTH -> "Strength" to "Always on"
        Track.RUN -> "Running" to "Couch to marathon"
        Track.SPRINT -> "Sprinting" to "Drills to race speed"
        Track.SWIM -> "Swimming" to "First lengths to open water"
        Track.MARTIAL -> "Martial arts" to "Stances, kicks, rounds"
        Track.ACRO -> "Balance & acrobatics" to "Rolls, cartwheels, flips"
        Track.GRIP -> "Grip" to "Hangs and holds"
    }

    fun stat(s: Stat) = s.label

    fun tier(t: Tier) = t.name.lowercase()
}
