package app.kasrazen.engine.assess

import app.kasrazen.engine.Eligibility
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.progress.Ranges
import kotlinx.serialization.Serializable

/** Result of a placement test: the step the user starts on and their best effort there. */
@Serializable
data class Placed(val slot: Slot, val chainId: String, val exerciseId: String, val max: Int)

/**
 * Ladder search along one chain. Start at a sensible step for the user's experience;
 * an easy result (>= 1.5 × top of range) climbs (max 2 hops), a result under the bottom steps down.
 */
class LadderSearch internal constructor(
    val slot: Slot,
    val chainId: String,
    private val ladder: List<Exercise>,
    private var pos: Int,
    private val profile: Profile,
) {
    private val results = sortedMapOf<Int, Int>()
    private var ups = 0
    var finished = false
        private set

    val current: Exercise get() = ladder[pos]

    /** Record the max for [current]; returns the next exercise to test, or null when placement is done. */
    fun record(max: Int): Exercise? {
        results[pos] = max
        val r = Ranges.range(current, profile)
        val next = when {
            max >= r.hi * 1.5 && ups < 2 && pos + 1 < ladder.size && (pos + 1) !in results -> { ups++; pos + 1 }
            max < r.lo && pos > 0 && (pos - 1) !in results -> pos - 1
            else -> null
        }
        if (next == null) { finished = true; return null }
        pos = next
        return current
    }

    fun result(): Placed {
        val okIdx = results.entries.filter { it.value >= Ranges.range(ladder[it.key], profile).lo }.maxByOrNull { it.key }
        val (idx, max) = okIdx?.let { it.key to it.value } ?: results.entries.minBy { it.key }.let { it.key to it.value }
        return Placed(slot, chainId, ladder[idx].id, max)
    }
}

class Placement(private val catalog: Catalog, private val profile: Profile) {
    private val elig = Eligibility(catalog, profile)

    /** The first chain in a slot that the user can do at least one step of (catalog order = preference). */
    /** The slot's chain with the most steps this user can do as written (no stand-ins); catalog order breaks ties. */
    fun chainFor(slot: Slot): String? =
        catalog.chainsBySlot[slot].orEmpty()
            .filter { elig.ladder(it.id).isNotEmpty() }
            .maxByOrNull { c -> c.steps.count { id -> elig.canDo(catalog.ex(id)) } }?.id

    fun start(slot: Slot, chainId: String? = chainFor(slot)): LadderSearch? {
        val cid = chainId ?: return null
        val ladder = ladder(cid)
        if (ladder.isEmpty()) return null
        // Never open a test above what the experience level makes plausible (a chain's first milestone
        // can be elite, e.g. the Nordic curl). Start at the hardest milestone under that cap.
        val cap = when (profile.experience) {
            Experience.NEW -> 2.5f
            Experience.SOME -> 4.5f
            Experience.REGULAR -> 7f
            Experience.EXPERIENCED -> 10f
        }
        val underCap = ladder.indices.filter { ladder[it].level <= cap }
        val milestone = underCap.lastOrNull { ladder[it].milestone }
            ?: underCap.lastOrNull()
            ?: 0
        val start = (if (profile.experience == Experience.NEW) milestone - 1 else milestone).coerceIn(0, ladder.lastIndex)
        // Body-based guess (sex, age, body fat, limb length): start nearer the likely level.
        // The ladder search still climbs or drops from here on the user's real numbers.
        val offset = profile.personal.levelOffset[slot] ?: 0f
        val adjusted = if (offset < 0f) {
            val target = ladder[start].level + offset
            ladder.indexOfLast { it.level <= target }.coerceAtLeast(0).coerceAtMost(start)
        } else start
        return LadderSearch(slot, cid, ladder, adjusted, profile)
    }

    private fun ladder(chainId: String) = elig.ladder(chainId).map { it.second }
}
