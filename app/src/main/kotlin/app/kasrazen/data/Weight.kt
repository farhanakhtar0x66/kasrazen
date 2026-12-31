package app.kasrazen.data

import kotlinx.serialization.Serializable
import kotlin.math.exp

/** One weigh-in: an epoch day and kilograms. */
@Serializable
data class WeighIn(val day: Long, val kg: Float)

/** Weigh-ins in order, one a day: a later one on the same day replaces the first. */
fun List<WeighIn>.with(day: Long, kg: Float): List<WeighIn> = (filter { it.day != day } + WeighIn(day, kg)).sortedBy { it.day }

/**
 * The weight behind the daily ups and downs, which are mostly water: each weigh-in pulls the line towards itself, more
 * so after a longer gap. One value for each weigh-in.
 */
fun List<WeighIn>.trend(): List<Float> {
    var at = firstOrNull()?.kg ?: return emptyList()
    return mapIndexed { i, w ->
        if (i > 0) at += (w.kg - at) * (1 - exp(-(w.day - this[i - 1].day) / 7f)).coerceAtLeast(.1f)
        at
    }
}

/** How much the trend moved over the last [days] or since the first weigh-in, and over how many days. Null under a week. */
fun List<WeighIn>.change(days: Int = 28): Pair<Float, Int>? {
    val last = lastOrNull() ?: return null
    val from = indexOfFirst { it.day >= last.day - days }
    val span = (last.day - this[from].day).toInt()
    if (span < 7) return null
    val line = trend()
    return line.last() - line[from] to span
}

/** Everything that goes by weight, moved to [kg]: the log, the athlete and the food targets. */
fun Saved.weighed(day: Long, kg: Float): Saved = copy(
    weights = weights.with(day, kg),
    profile = profile?.let { if (it.body.weightKg == null) it else it.copy(body = it.body.copy(weightKg = kg)) },
    fuel = if (fuel.weightKg == null) fuel else fuel.copy(weightKg = kg),
)
