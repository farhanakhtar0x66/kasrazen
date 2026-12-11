package app.kasrazen.engine.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How an exercise is measured and therefore how it progresses. */
@Serializable
enum class Metric { REPS, REPS_PER_SIDE, HOLD, HOLD_PER_SIDE, DISTANCE_TIME, ROUNDS, SKILL_ATTEMPTS }

@Serializable
enum class Equip {
    NONE, WALL, FLOOR_SMOOTH, TABLE, CHAIR_BENCH, STEP_BOX, PULLUP_BAR, RINGS_STRAPS,
    PARALLEL_BARS, BANDS, AB_WHEEL, BACKPACK, JUMP_ROPE, POOL, BAG, ROPE, CLIMB_WALL, SLACKLINE,
    /** A bar with room around it (park, gym, wall- or ceiling-mounted): swings, levers, muscle-ups. A doorway bar is only [PULLUP_BAR]. */
    FIXED_BAR,
    /** Real gymnastic rings, steady enough for support work (dips, planche, handstands). Suspension straps are only [RINGS_STRAPS]. */
    GYM_RINGS;

    companion object {
        /** Things every user has: their body, a floor and a wall. */
        val ALWAYS: Set<Equip> = setOf(NONE, WALL, FLOOR_SMOOTH)
    }
}

@Serializable
enum class Limitation { WRIST, SHOULDER, ELBOW, LOW_BACK, KNEE, IMPACT }

@Serializable
enum class Tier { BEGINNER, INTERMEDIATE, ADVANCED, ELITE }

@Serializable
enum class Family { PUSH, PULL, CORE, LEGS, BACK, RUN, SWIM, MARTIAL, ACRO, GRIP, WARMUP }

/**
 * A program slot: one movement pattern or discipline. Each slot progresses on its own,
 * so a stall in one never blocks another.
 */
@Serializable
enum class Slot(val strength: Boolean, val minRestDays: Int) {
    H_PUSH(true, 2), V_PUSH(true, 2), DIP(true, 2),
    H_PULL(true, 2), V_PULL(true, 2),
    SQUAT(true, 2), HINGE(true, 2),
    CORE(true, 1), CORE_LATERAL(true, 1),
    SKILL(true, 1), BACK(true, 1), PLYO(true, 2), GRIP(true, 1),
    RUN(false, 1), SPRINT(false, 2), SWIM(false, 1), MARTIAL(false, 1), ACRO(false, 1),
    WARMUP(false, 0);

    companion object {
        val CORE_STRENGTH = listOf(H_PUSH, V_PULL, H_PULL, SQUAT, HINGE, CORE, DIP)

        /** Fallback when a chain does not name its slot. */
        fun defaultFor(family: Family): Slot = when (family) {
            Family.PUSH -> H_PUSH
            Family.PULL -> V_PULL
            Family.CORE -> CORE
            Family.LEGS -> SQUAT
            Family.BACK -> BACK
            Family.RUN -> RUN
            Family.SWIM -> SWIM
            Family.MARTIAL -> MARTIAL
            Family.ACRO -> ACRO
            Family.GRIP -> GRIP
            Family.WARMUP -> WARMUP
        }
    }
}

@Serializable
data class Video(val youtubeId: String, val startSec: Int = 0)

@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val family: Family,
    val chainId: String,
    val step: Int,
    /** Cross-chain difficulty, 1–20, calibrated from the spreadsheet rows. */
    val level: Float,
    val tier: Tier = Tier.BEGINNER,
    val milestone: Boolean = false,
    val metric: Metric = Metric.REPS,
    /** muscle group id -> 1.0 primary / 0.5 secondary */
    val muscles: Map<String, Float> = emptyMap(),
    val equipment: Set<Equip> = emptySet(),
    val alternatives: List<String> = emptyList(),
    val bridges: List<String> = emptyList(),
    val contraindications: Set<Limitation> = emptySet(),
    val prerequisites: List<String> = emptyList(),
    val cues: List<String> = emptyList(),
    val video: Video? = null,
    val animationId: String? = null,
    val safety: String? = null,
    /** DISTANCE_TIME only: continuous seconds (run) or metres (swim) that complete this step. */
    val goal: Int? = null,
    /** Catalog default target range (e.g. sprints 3–6 reps), used unless the user overrides it. */
    val range: RepRange? = null,
    /** Catalog default rest between sets, seconds. */
    val restSec: Int? = null,
    /** Seconds of work per rep, for time estimates (a 25 m sprint ≈ 25 s). */
    val repSec: Int? = null,
    /** Fixed number of sets (e.g. sprints and swim sets are one set of N reps). */
    val sets: Int? = null,
)

@Serializable
data class Chain(
    val id: String,
    val family: Family,
    val name: String,
    val steps: List<String>,
    val slot: Slot? = null,
    /** Warm-up / drill chain done before this discipline slot; steps are picked by the slot's level. */
    val warmupFor: Slot? = null,
) {
    val resolvedSlot: Slot get() = slot ?: Slot.defaultFor(family)
}

@Serializable
data class MuscleGroup(val id: String, val name: String, val region: String = "", val side: String = "")

@Serializable
data class CatalogData(
    val version: Int = 1,
    val muscles: List<MuscleGroup> = emptyList(),
    val chains: List<Chain>,
    val exercises: List<Exercise>,
    val benchmarks: List<Benchmark> = emptyList(),
)

/** Indexed, read-only view of the exercise catalog. */
class Catalog(val data: CatalogData) {
    val exercises: Map<String, Exercise> = data.exercises.associateBy { it.id }
    val chains: Map<String, Chain> = data.chains.associateBy { it.id }
    val chainsBySlot: Map<Slot, List<Chain>> = data.chains.groupBy { it.resolvedSlot }

    fun ex(id: String): Exercise = exercises[id] ?: error("Unknown exercise '$id'")
    fun chain(id: String): Chain = chains[id] ?: error("Unknown chain '$id'")
    fun slotOf(exercise: Exercise): Slot = chains[exercise.chainId]?.resolvedSlot ?: Slot.defaultFor(exercise.family)

    /** Validation problems that would break the engine; empty when the catalog is usable. */
    fun problems(): List<String> = buildList {
        for (c in data.chains) {
            if (c.steps.isEmpty()) add("chain ${c.id} has no steps")
            if (c.steps.toSet().size != c.steps.size) add("chain ${c.id} repeats a step")
            c.steps.forEach { if (it !in exercises) add("chain ${c.id} references unknown exercise $it") }
        }
        for (e in data.exercises) {
            if (e.chainId !in chains) add("${e.id} references unknown chain ${e.chainId}")
            (e.alternatives + e.bridges + e.prerequisites).forEach {
                if (it !in exercises) add("${e.id} references unknown exercise $it")
            }
            if (e.family != Family.WARMUP && e.muscles.isEmpty()) add("${e.id} has no muscles")
        }
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
        fun parse(text: String): Catalog {
            val data = json.decodeFromString(CatalogData.serializer(), text)
            // The sheet lists "pull-up bar" or "rings" for whole families; some moves need the sturdier kind.
            return Catalog(data.copy(exercises = data.exercises.map { e -> e.copy(equipment = e.equipment + EquipFit.extra(e)) }))
        }
    }
}
