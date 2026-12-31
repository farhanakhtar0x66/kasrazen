package app.kasrazen.feature.run

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One place on the run. [gap] marks the first one after a pause: the way there wasn't run. */
data class Fix(val lat: Double, val lon: Double, val gap: Boolean = false)

/**
 * Adds up a run from GPS fixes, leaving out what GPS gets wrong: vague fixes, jumps nobody could run, and the jitter
 * of standing still. Immutable, so the screen can draw it while the next fix comes in.
 */
data class Track(
    val fixes: List<Fix> = emptyList(),
    val metres: Double = 0.0,
    /** Seconds on the clock when each kilometre was finished. */
    val splits: List<Int> = emptyList(),
    private val lastAt: Long = 0,
    private val broken: Boolean = false,
) {
    /** [atMs] is any steady clock. [seconds] is the run's own clock, for the splits. */
    fun plus(lat: Double, lon: Double, accuracy: Float, atMs: Long, seconds: Int): Track {
        if (accuracy > 25f) return this
        val last = fixes.lastOrNull()
        if (last == null || broken) return copy(fixes = fixes + Fix(lat, lon, gap = last != null), lastAt = atMs, broken = false)
        val step = distance(last.lat, last.lon, lat, lon)
        val dt = (atMs - lastAt) / 1000.0
        // Under the noise of the fix itself: wait until it adds up to a real move.
        if (step < maxOf(4.0, accuracy * .4)) return this
        if (dt <= 0 || step / dt > MAX_SPEED) return this
        val total = metres + step
        return copy(fixes = fixes + Fix(lat, lon), metres = total, lastAt = atMs,
            splits = if ((total / 1000).toInt() > (metres / 1000).toInt()) splits + seconds else splits)
    }

    /** A lap counted by hand. */
    fun lap(length: Int, seconds: Int): Track {
        val total = metres + length
        return copy(metres = total, splits = splits + List((total / 1000).toInt() - (metres / 1000).toInt()) { seconds })
    }

    /** The next fix starts a new piece of the route. */
    fun paused() = copy(broken = fixes.isNotEmpty())

    companion object {
        /** Metres a second. Faster than anyone runs a kilometre, so it's a GPS jump. */
        const val MAX_SPEED = 9.0

        fun distance(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
            val r = PI / 180
            val h = sin((bLat - aLat) * r / 2).pow(2) + cos(aLat * r) * cos(bLat * r) * sin((bLon - aLon) * r / 2).pow(2)
            return 2 * 6_371_000 * asin(min(1.0, sqrt(h)))
        }

        /** Seconds per kilometre, once there's enough to say. */
        fun pace(metres: Double, seconds: Int): Int? = if (metres < 60 || seconds < 20) null else (seconds / metres * 1000).toInt().takeIf { it < 3600 }
    }
}

/** The plan as a line of runs with walks between them, and where a clock stands on it. */
class Intervals(val runs: List<Int>, val walk: Int) {
    data class At(val index: Int, val walking: Boolean, val left: Int, val ranSeconds: Int, val over: Boolean)

    val runSeconds = runs.sum()

    fun at(seconds: Int): At {
        var t = seconds; var ran = 0
        runs.forEachIndexed { i, r ->
            if (t < r) return At(i, false, r - t, ran + t, false)
            t -= r; ran += r
            if (i < runs.lastIndex && walk > 0) { if (t < walk) return At(i, true, walk - t, ran, false); t -= walk }
        }
        return At(runs.lastIndex, false, 0, ran, true)
    }

    /** How long each run lasted when it stopped at [seconds]. A last one cut under half isn't counted, unless it's all there is. */
    fun done(seconds: Int): List<Int> {
        val a = at(seconds)
        if (a.over) return runs
        val part = if (a.walking) emptyList() else listOf(runs[a.index] - a.left)
        val whole = runs.take(if (a.walking) a.index + 1 else a.index)
        return whole + part.filter { it * 2 >= runs[a.index] || (whole.isEmpty() && it > 0) }
    }
}
