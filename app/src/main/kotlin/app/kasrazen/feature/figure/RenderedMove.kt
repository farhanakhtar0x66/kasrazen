package app.kasrazen.feature.figure

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import app.kasrazen.R

/** Match an exact catalog ID. Easier and harder variants require their own motion. */
internal enum class RenderedMove(
    val exerciseId: String,
    @RawRes val clip: Int,
    @DrawableRes val still: Int,
    val ratio: Float,
    val previewMs: Long,
) {
    WALL("wall_pushup", R.raw.wall_pushup_form, R.drawable.wall_pushup_demo, 640f / 576, 1650),
    INCLINE("incline_pushup", R.raw.incline_pushup_form, R.drawable.incline_pushup_demo, 640f / 576, 1650),
    PUSHUP("pushup", R.raw.pushup_form, R.drawable.pushup_demo, 640f / 416, 1650),
    ROW("vertical_row", R.raw.vertical_row_form, R.drawable.vertical_row_demo, 1f, 1500),
    SCAPULAR("scapular_pull", R.raw.scapular_pull_form, R.drawable.scapular_pull_demo, 576f / 640, 1500),
    HANG("dead_hang", R.raw.dead_hang_form, R.drawable.dead_hang_demo, 576f / 640, 0),
    ASSISTED("assisted_squat", R.raw.assisted_squat_form, R.drawable.assisted_squat_demo, 1f, 1850),
    SQUAT("full_squat", R.raw.full_squat_form, R.drawable.squat_depth, 1f, 1850),
    HINGE("one_leg_deadlift", R.raw.one_leg_deadlift_form, R.drawable.one_leg_deadlift_demo, 1f, 1750),
    PLANK("plank", R.raw.plank_form, R.drawable.plank_demo, 640f / 416, 0);

    companion object {
        private val catalog = entries.associateBy { it.exerciseId }
        operator fun get(id: String): RenderedMove? = catalog[id]
    }
}
