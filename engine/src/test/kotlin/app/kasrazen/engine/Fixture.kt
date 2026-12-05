package app.kasrazen.engine

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.CatalogData
import app.kasrazen.engine.model.Chain
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Equip.*
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.MuscleGroup
import app.kasrazen.engine.model.Slot

/** A small but realistic catalog for engine tests, independent of the real catalog.json. */
object Fixture {
    private val exercises = mutableListOf<Exercise>()
    private val chains = mutableListOf<Chain>()

    private fun chain(id: String, family: Family, slot: Slot, vararg steps: Exercise) {
        steps.forEachIndexed { i, e -> exercises += e.copy(chainId = id, step = i, family = family) }
        chains += Chain(id, family, id, steps.map { it.id }, slot)
    }

    private fun ex(
        id: String, level: Float, muscles: Map<String, Float>, metric: Metric = Metric.REPS, equip: Set<Equip> = emptySet(),
        alts: List<String> = emptyList(), contra: Set<Limitation> = emptySet(), prereq: List<String> = emptyList(),
        milestone: Boolean = false, goal: Int? = null,
    ) = Exercise(id, id.replace('_', ' '), family = Family.PUSH, chainId = "", step = 0, level = level, metric = metric,
        muscles = muscles, equipment = equip, alternatives = alts, contraindications = contra, prerequisites = prereq,
        milestone = milestone, goal = goal)

    private val PUSH = mapOf("chest" to 1f, "triceps" to 0.5f, "deltoids" to 0.5f)
    private val PULL = mapOf("lats" to 1f, "biceps" to 0.5f)
    private val ROW = mapOf("lats" to 1f, "biceps" to 0.5f, "traps" to 0.5f)
    private val LEGS = mapOf("quads" to 1f, "glutes" to 0.5f)
    private val HINGE = mapOf("hamstrings" to 1f, "glutes" to 1f, "erectors" to 0.5f)
    private val CORE = mapOf("abs" to 1f)
    private val DIP = mapOf("triceps" to 1f, "chest" to 0.5f, "deltoids" to 0.5f)

    val catalog: Catalog by lazy {
        chain("hpush", Family.PUSH, Slot.H_PUSH,
            ex("wall_pushup", 1f, PUSH),
            ex("incline_pushup", 2.5f, PUSH),
            ex("pushup", 4f, PUSH, contra = setOf(Limitation.WRIST), alts = listOf("knuckle_pushup"), milestone = true),
            ex("diamond_pushup", 6f, PUSH, contra = setOf(Limitation.WRIST), alts = listOf("knuckle_diamond")),
            ex("archer_pushup", 8.5f, PUSH, contra = setOf(Limitation.WRIST)),
            ex("one_arm_pushup", 12f, PUSH, milestone = true, contra = setOf(Limitation.WRIST)))
        chain("hpush_knuckle", Family.PUSH, Slot.H_PUSH, ex("knuckle_pushup", 4f, PUSH), ex("knuckle_diamond", 6f, PUSH))
        chain("vpull", Family.PULL, Slot.V_PULL,
            ex("scap_pull", 3f, PULL, equip = setOf(PULLUP_BAR), alts = listOf("towel_door_row")),
            ex("pullup_negative", 5f, PULL, equip = setOf(PULLUP_BAR), alts = listOf("band_pulldown")),
            ex("pullup", 7f, PULL, equip = setOf(PULLUP_BAR), milestone = true),
            ex("chest_to_bar", 9f, PULL, equip = setOf(PULLUP_BAR)),
            ex("archer_pullup", 11f, PULL, equip = setOf(PULLUP_BAR)),
            ex("one_arm_pullup", 16f, PULL, equip = setOf(PULLUP_BAR), milestone = true))
        chain("vpull_home", Family.PULL, Slot.V_PULL, ex("towel_door_row", 3f, PULL), ex("band_pulldown", 5f, PULL, equip = setOf(BANDS)))
        chain("hpull", Family.PULL, Slot.H_PULL,
            ex("incline_row", 3f, ROW, equip = setOf(TABLE), alts = listOf("towel_door_row")),
            ex("row", 5f, ROW, equip = setOf(TABLE), milestone = true),
            ex("wide_row", 6f, ROW, equip = setOf(TABLE)),
            ex("archer_row", 8.5f, ROW, equip = setOf(TABLE)),
            ex("one_arm_row", 12f, ROW, equip = setOf(TABLE), milestone = true))
        chain("squat", Family.LEGS, Slot.SQUAT,
            ex("assisted_squat", 1f, LEGS),
            ex("squat", 3f, LEGS, milestone = true),
            ex("split_squat", 5f, LEGS, metric = Metric.REPS_PER_SIDE),
            ex("bulgarian_split_squat", 7f, LEGS, metric = Metric.REPS_PER_SIDE, equip = setOf(CHAIR_BENCH), alts = listOf("deep_step_up")),
            ex("shrimp_squat", 9.5f, LEGS, metric = Metric.REPS_PER_SIDE, contra = setOf(Limitation.KNEE)),
            ex("pistol_squat", 12f, LEGS, metric = Metric.REPS_PER_SIDE, contra = setOf(Limitation.KNEE), milestone = true))
        chain("step_up", Family.LEGS, Slot.SQUAT, ex("deep_step_up", 7f, LEGS, metric = Metric.REPS_PER_SIDE))
        chain("hinge", Family.LEGS, Slot.HINGE,
            ex("glute_bridge", 1f, HINGE),
            ex("single_leg_bridge", 4f, HINGE, metric = Metric.REPS_PER_SIDE),
            ex("hip_thrust", 6f, HINGE, equip = setOf(CHAIR_BENCH), alts = listOf("single_leg_bridge")),
            ex("nordic_negative", 9f, HINGE),
            ex("nordic_curl", 14f, HINGE, milestone = true))
        chain("core", Family.CORE, Slot.CORE,
            ex("plank", 1f, CORE, metric = Metric.HOLD),
            ex("hollow_hold", 4f, CORE, metric = Metric.HOLD, milestone = true),
            ex("tuck_l_sit", 6f, CORE, metric = Metric.HOLD, equip = setOf(PARALLEL_BARS), alts = listOf("floor_tuck_l_sit"), contra = setOf(Limitation.WRIST)),
            ex("l_sit", 9f, CORE, metric = Metric.HOLD, equip = setOf(PARALLEL_BARS), contra = setOf(Limitation.WRIST), milestone = true),
            ex("dragon_flag", 13f, CORE, equip = setOf(CHAIR_BENCH)))
        chain("core_floor", Family.CORE, Slot.CORE, ex("floor_tuck_l_sit", 6f, CORE, metric = Metric.HOLD))
        chain("dip", Family.PUSH, Slot.DIP,
            ex("bench_dip", 3f, DIP, equip = setOf(CHAIR_BENCH), contra = setOf(Limitation.SHOULDER)),
            ex("dip_negative", 5f, DIP, equip = setOf(PARALLEL_BARS), alts = listOf("chair_dip")),
            ex("dip", 7f, DIP, equip = setOf(PARALLEL_BARS), milestone = true),
            ex("ring_dip", 10f, DIP, equip = setOf(RINGS_STRAPS)))
        chain("dip_chairs", Family.PUSH, Slot.DIP, ex("chair_dip", 5f, DIP, equip = setOf(CHAIR_BENCH)))
        chain("run", Family.RUN, Slot.RUN,
            ex("jogging", 2f, LEGS, metric = Metric.DISTANCE_TIME, goal = 1200, contra = setOf(Limitation.IMPACT)),
            ex("run_5k", 5f, LEGS, metric = Metric.DISTANCE_TIME, goal = 1800, contra = setOf(Limitation.IMPACT)),
            ex("run_10k", 8f, LEGS, metric = Metric.DISTANCE_TIME, goal = 3600, contra = setOf(Limitation.IMPACT)))
        chain("acro", Family.ACRO, Slot.ACRO,
            ex("learning_to_fall", 1f, CORE, metric = Metric.SKILL_ATTEMPTS),
            ex("forward_roll", 2f, CORE, metric = Metric.SKILL_ATTEMPTS, prereq = listOf("learning_to_fall")),
            ex("cartwheel", 4f, CORE, metric = Metric.SKILL_ATTEMPTS, prereq = listOf("forward_roll")),
            ex("handspring", 9f, CORE, metric = Metric.SKILL_ATTEMPTS, prereq = listOf("cartwheel", "pushup")),
            ex("front_flip", 12f, CORE, metric = Metric.SKILL_ATTEMPTS, prereq = listOf("handspring")))
        chain("martial", Family.MARTIAL, Slot.MARTIAL,
            ex("shadow_boxing", 2f, mapOf("deltoids" to 0.5f, "calves" to 0.5f), metric = Metric.ROUNDS),
            ex("boxing_bag", 4f, mapOf("deltoids" to 0.5f, "calves" to 0.5f), metric = Metric.ROUNDS, equip = setOf(BAG)))
        chain("warmup", Family.WARMUP, Slot.WARMUP,
            ex("band_dislocates", 0f, emptyMap()), ex("squat_sky_reach", 0f, emptyMap()), ex("wrist_prep", 0f, emptyMap()))
        Catalog(CatalogData(
            muscles = listOf("chest", "triceps", "deltoids", "biceps", "lats", "traps", "quads", "glutes", "hamstrings", "erectors", "abs", "calves")
                .map { MuscleGroup(it, it.replaceFirstChar { c -> c.uppercase() }) },
            chains = chains, exercises = exercises))
    }

    val fullGym = setOf(PULLUP_BAR, TABLE, CHAIR_BENCH, PARALLEL_BARS, RINGS_STRAPS, BANDS, BAG)
}
