package app.kasrazen.engine.model

import kotlinx.serialization.Serializable

@Serializable
enum class Effort { EASY, SOLID, MAX }

@Serializable
enum class Phase {
    /** First session on an exercise: the real numbers overwrite the guesses. */
    CALIBRATE,
    BUILD,
    /** Mixed sets: harder reps first, the set is finished with the easier exercise. */
    TRANSITION,
    /** One lighter session to break a plateau. */
    DELOAD,
    /** A sideways swap at the same level for a few sessions. */
    VARIATION,
    /** One step back with high reps, then build back up. */
    REGRESS,
}

@Serializable
data class SetResult(
    /** Reps, seconds, metres, clean landings… For per-side metrics: the first side. */
    val done: Int,
    val effort: Effort = Effort.SOLID,
    val pain: Boolean = false,
    /** Per-side metrics: the other side. */
    val doneOther: Int? = null,
) {
    val effective: Int get() = if (doneOther == null) done else minOf(done, doneOther)
}

@Serializable
data class ExerciseResult(
    val slot: Slot,
    val exerciseId: String,
    val sets: List<SetResult>,
)

@Serializable
data class SessionLog(
    /** Days since the program started. */
    val day: Int,
    val results: List<ExerciseResult>,
    /** The calendar day, so history keeps its dates when a new program starts counting from zero. */
    val epochDay: Long? = null,
    /** Distance covered, when a run was measured. */
    val metres: Int? = null,
)

@Serializable
data class ProgressPoint(val day: Int, val index: Float)

/** Per-slot progression state. Every field is plain data so it can be stored as JSON. */
@Serializable
data class SlotState(
    val slot: Slot,
    val chainId: String,
    /** The exercise the slot is building toward (the "home" exercise). */
    val exerciseId: String,
    val targets: List<Int>,
    val lo: Int,
    val hi: Int,
    val phase: Phase = Phase.CALIBRATE,
    /** TRANSITION: the easier exercise that finishes each set. */
    val easierId: String? = null,
    /** VARIATION / REGRESS: the exercise actually trained instead of [exerciseId]. */
    val standInId: String? = null,
    val standInSessionsLeft: Int = 0,
    val standInTargets: List<Int> = emptyList(),
    val missStreak: Int = 0,
    val easyStreak: Int = 0,
    val hitStreak: Int = 0,
    val bestTotal: Int = 0,
    val sessionsSinceBest: Int = 0,
    /** 0 none yet, 1 deload done, 2 variation done, 3 regress done. */
    val plateauStep: Int = 0,
    val painCount: Int = 0,
    val advanceReady: Boolean = false,
    val chainComplete: Boolean = false,
    /** DISTANCE_TIME: longest continuous bout and total volume (seconds or metres). */
    val capacity: Int = 0,
    val volume: Int = 0,
    /** SKILL_ATTEMPTS: consecutive sessions with >= 80% clean. */
    val skillStreak: Int = 0,
    /** Per-side metrics: the weaker side gets an extra set. */
    val asymmetry: Boolean = false,
    val lastDay: Int? = null,
    val history: List<ProgressPoint> = emptyList(),
) {
    /** The exercise trained today. */
    val activeId: String get() = standInId ?: exerciseId
}

@Serializable
data class TrainingRecord(val day: Int, val slot: Slot, val exerciseId: String, val sets: Int)

@Serializable
data class ProgramState(
    val slots: Map<Slot, SlotState>,
    val achieved: Set<String> = emptySet(),
    val records: List<TrainingRecord> = emptyList(),
    val benchmarks: List<BenchmarkResult> = emptyList(),
    /** Experience points from training (level), separate from rank (strength). */
    val xp: Long = 0,
    /** Days on which a session (quest) was completed. */
    val questDays: List<Int> = emptyList(),
    /** Slots turned off in settings, kept as they were so turning them back on picks up where they left off. */
    val parked: Map<Slot, SlotState> = emptyMap(),
) {
    fun withSlot(s: SlotState) = copy(slots = slots + (s.slot to s))
}

@Serializable
enum class ChangeKind {
    CALIBRATED, TARGET_UP, TARGET_REPEAT, TARGET_DOWN, ADVANCE, ADVANCE_READY, TRANSITION, LOCKED,
    DELOAD, VARIATION, REGRESS, RETURN, DETRAINED, PAIN, ASYMMETRY, CHAIN_COMPLETE, FOCUS, SETUP,
}

/** A human-readable explanation of what the engine changed and why. */
@Serializable
data class Change(val slot: Slot, val kind: ChangeKind, val message: String)
