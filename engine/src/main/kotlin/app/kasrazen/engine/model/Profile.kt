package app.kasrazen.engine.model

import app.kasrazen.engine.personal.Personal
import app.kasrazen.engine.personal.Personalize
import kotlinx.serialization.Serializable

@Serializable
enum class Goal { STRENGTH, MUSCLE, GENERAL, SKILLS, ENDURANCE }

@Serializable
enum class Experience { NEW, SOME, REGULAR, EXPERIENCED }

@Serializable
enum class Track { STRENGTH, RUN, SPRINT, SWIM, MARTIAL, ACRO, GRIP }

@Serializable
enum class Aggressiveness { CONSERVATIVE, STANDARD, AGGRESSIVE }

@Serializable
data class RepRange(val lo: Int, val hi: Int) {
    init { require(lo in 1..hi) { "bad range $lo..$hi" } }
}

/** Everything the user tells us, plus every knob they can turn. */
@Serializable
data class Profile(
    val name: String = "",
    val goal: Goal = Goal.GENERAL,
    val experience: Experience = Experience.NEW,
    val equipment: Set<Equip> = emptySet(),
    val limitations: Set<Limitation> = emptySet(),
    val tracks: Set<Track> = setOf(Track.STRENGTH),
    val daysPerWeek: Int = 3,
    val minutesPerSession: Int = 45,
    val maxExercises: Int = 6,
    val setsPerExercise: Int = 3,
    val aggressiveness: Aggressiveness = Aggressiveness.STANDARD,
    /** When false, the engine says "ready to move up" and waits for the user to confirm. */
    val autoAdvance: Boolean = true,
    val warmup: Boolean = true,
    /** Extra focus on lagging muscles. */
    val balanceFocus: Boolean = true,
    /** Pair antagonists as supersets when time is short. */
    val supersets: Boolean = true,
    /** Extra strength slots beyond the core set (e.g. SKILL, CORE_LATERAL, BACK, PLYO). */
    val extraSlots: Set<Slot> = emptySet(),
    /** Disabled strength slots (e.g. DIP when the user has nowhere to dip). */
    val disabledSlots: Set<Slot> = emptySet(),
    /** Discipline sessions per week, per track. */
    val trackSessionsPerWeek: Map<Track, Int> = emptyMap(),
    val restOverrides: Map<String, Int> = emptyMap(),
    val rangeOverrides: Map<String, RepRange> = emptyMap(),
    val excluded: Set<String> = emptySet(),
    val pinned: Set<String> = emptySet(),
    /** Age, sex, height, weight, body fat: all optional. */
    val body: Body = Body(),
    /** Let the body details adjust starting steps, rest and safety. */
    val bodyAdjust: Boolean = true,
) {
    /** Derived from [body]; not stored. */
    val personal: Personal by lazy { Personalize.of(this) }

    /**
     * Rings can be hung low (rows) or from a beam (hangs and levers), so they satisfy a table and a bar. A fixed bar is
     * also a bar and gymnastic rings are also rings; the reverse never holds (a doorway bar can't take a muscle-up).
     */
    fun has(equip: Equip): Boolean = equip in Equip.ALWAYS || equip in equipment || when (equip) {
        Equip.TABLE -> Equip.RINGS_STRAPS in equipment || Equip.GYM_RINGS in equipment
        Equip.PULLUP_BAR -> Equip.RINGS_STRAPS in equipment || Equip.GYM_RINGS in equipment || Equip.FIXED_BAR in equipment
        Equip.RINGS_STRAPS -> Equip.GYM_RINGS in equipment
        else -> false
    }

    fun enabledSlots(): List<Slot> = buildList {
        addAll(Slot.CORE_STRENGTH)
        addAll(extraSlots.filter { it.strength })
        if (Track.GRIP in tracks) add(Slot.GRIP)
        if (Track.RUN in tracks) add(Slot.RUN)
        if (Track.SPRINT in tracks) { add(Slot.SPRINT); add(Slot.PLYO) } // sprinters need plyometrics
        if (Track.SWIM in tracks) add(Slot.SWIM)
        if (Track.MARTIAL in tracks) add(Slot.MARTIAL)
        if (Track.ACRO in tracks) add(Slot.ACRO)
    }.distinct().filterNot { it in disabledSlots }

    fun sessionsPerWeek(slot: Slot): Int = when (slot) {
        Slot.RUN -> trackSessionsPerWeek[Track.RUN] ?: 2
        Slot.SPRINT -> trackSessionsPerWeek[Track.SPRINT] ?: 2
        Slot.SWIM -> trackSessionsPerWeek[Track.SWIM] ?: 2
        Slot.MARTIAL -> trackSessionsPerWeek[Track.MARTIAL] ?: 2
        Slot.ACRO -> trackSessionsPerWeek[Track.ACRO] ?: 2
        Slot.GRIP -> trackSessionsPerWeek[Track.GRIP] ?: 2
        else -> daysPerWeek
    }
}
