package app.kasrazen.figure

import app.kasrazen.engine.model.Exercise

/** Corrected demos, looked up before [Variants]. One file for each group of exercises. */
internal object Fixes {
    fun of(e: Exercise): Motion? = one(same[e.id]?.let { e.copy(id = it) } ?: e)

    private fun one(e: Exercise): Motion? = Fixes01.of(e) ?: Fixes02.of(e) ?: Fixes03.of(e) ?: Fixes04.of(e) ?: Fixes05.of(e) ?: Fixes06.of(e) ?: Fixes07.of(e) ?: Fixes08.of(e) ?: Fixes09.of(e) ?: Fixes10.of(e)

    /** Exercises that are the same movement as another: they show its demo. */
    private val same = mapOf(
        "easy_jog_warmup" to "jogging", "run_5k" to "run_3k", "run_10k" to "run_3k", "half_marathon" to "run_3k", "marathon" to "run_3k",
        "sparring" to "shadow_boxing", "tournament" to "shadow_boxing", "mountain_climbing" to "gym_climbing", "natural_one_leg_press" to "pistol_squat",
        "strict_bar_muscle_up" to "muscle_up", "strides" to "build_up_runs", "accel_40" to "accel_30", "flying_30" to "flying_20",
        "speed_endurance_60" to "flying_20", "speed_endurance_100" to "flying_20", "special_endurance_150" to "flying_20", "special_endurance_250" to "flying_20",
        "split_runs" to "flying_20", "race_model_100" to "crouch_start_30", "single_leg_bounds" to "single_leg_hops", "push_glide" to "push_glide_drill", "wall_hspu" to "wall_headstand_pushup",
    )

    /** The demo as it was, to build on. */
    fun was(e: Exercise): Motion = Variants.base(e) ?: Demos.chain(e)
}

/** The same motion with every pose changed by [f]. */
internal fun Motion.tweak(props: List<Prop> = this.props, steps: List<String> = this.steps, view: Float = this.view, tilt: Float = this.tilt, sides: Boolean = alternate, f: Pose.() -> Pose = { this }) =
    Motion(keys.map { it.copy(pose = it.pose.f()) }, props, steps, view, tilt, sides)
