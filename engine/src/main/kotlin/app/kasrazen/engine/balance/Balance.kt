package app.kasrazen.engine.balance

import app.kasrazen.engine.Eligibility
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.SlotState
import app.kasrazen.engine.progress.ProgressIndex
import kotlinx.serialization.Serializable

@Serializable
data class MuscleScore(val muscle: String, val index: Float, val slopePerWeek: Float?, val gap: Float, val stalled: Boolean, val lagging: Boolean)

@Serializable
data class Focus(val slot: Slot, val muscle: String, val extraSets: Int, val reason: String)

@Serializable
data class BalanceReport(val muscles: List<MuscleScore>, val slotIndex: Map<Slot, Float>, val focus: List<Focus>)

/**
 * Finds lagging muscles and turns them into focus slots. Strong slots are never held back:
 * the response is only ever extra priority and volume for the weak ones.
 */
class Balance(private val catalog: Catalog, private val profile: Profile) {
    private val elig = Eligibility(catalog, profile)

    fun report(state: ProgramState, day: Int): BalanceReport {
        val strength = state.slots.values.filter { it.slot.strength }
        val p = strength.associate { it.slot to ProgressIndex.of(it, catalog, elig) }
        val slope = strength.associate { it.slot to slope(it, day) }

        val muscleIds = strength.flatMap { catalog.ex(it.exerciseId).muscles.keys }.toSortedSet()
        val raw = muscleIds.map { m ->
            var w = 0f; var sum = 0f; var sw = 0f; var ssum = 0f
            for (s in strength) {
                val weight = catalog.ex(s.exerciseId).muscles[m] ?: continue
                w += weight; sum += weight * p.getValue(s.slot)
                slope[s.slot]?.let { sw += weight; ssum += weight * it }
            }
            Triple(m, sum / w, if (sw > 0) ssum / sw else null)
        }
        val median = raw.map { it.second }.median()
        val slopes = raw.mapNotNull { it.third }
        val medianSlope = if (slopes.size >= 3) slopes.median() else null
        val scores = raw.map { (m, idx, sl) ->
            val gap = median - idx
            val stalled = sl != null && medianSlope != null && medianSlope > 0f && sl < 0.25f * medianSlope
            MuscleScore(m, idx, sl?.times(7f), gap, stalled, gap >= 1f || stalled)
        }
        val focus = if (profile.balanceFocus) focus(scores, strength, p) else emptyList()
        return BalanceReport(scores.sortedByDescending { it.gap }, p, focus)
    }

    private fun focus(scores: List<MuscleScore>, strength: List<SlotState>, p: Map<Slot, Float>): List<Focus> {
        val out = mutableListOf<Focus>()
        for (m in scores.filter { it.lagging }.sortedByDescending { if (it.stalled) it.gap + 1f else it.gap }) {
            if (out.size >= 2) break
            val slot = strength
                .filter { (catalog.ex(it.exerciseId).muscles[m.muscle] ?: 0f) > 0f && it.slot !in out.map { f -> f.slot } }
                .maxWithOrNull(compareBy<SlotState> { catalog.ex(it.exerciseId).muscles[m.muscle] ?: 0f }.thenByDescending { p.getValue(it.slot) })
                ?: continue
            val extra = if (m.gap > 2f || m.stalled) 2 else 1
            // Shown on Path as one short line: what lags, what's done about it.
            val why = if (m.stalled) "stalled" else "behind"
            out += Focus(slot.slot, m.muscle, extra, "${muscleName(m.muscle)} $why: ${catalog.ex(slot.activeId).name} first, +$extra set${if (extra > 1) "s" else ""}")
        }
        // Push:pull balance, for shoulder health.
        fun pair(push: List<Slot>, pull: Slot) {
            if (out.size >= 2) return
            val pu = push.mapNotNull { p[it] }.maxOrNull() ?: return
            val pl = p[pull] ?: return
            if (pu - pl > 2f && out.none { it.slot == pull }) {
                out += Focus(pull, "pull", 1, "Your pulling is %.1f levels behind your pushing. Extra pulling keeps shoulders healthy.".format(pu - pl))
            }
        }
        pair(listOf(Slot.H_PUSH), Slot.H_PULL)
        pair(listOf(Slot.V_PUSH, Slot.DIP), Slot.V_PULL)
        return out
    }

    /** Progress-index change per day over the last 4 weeks; null until there are 4 weeks of history. */
    private fun slope(s: SlotState, day: Int): Float? {
        val h = s.history
        if (h.size < 2) return null
        val old = h.lastOrNull { it.day <= day - 28 } ?: return null
        val now = h.last()
        val days = (now.day - old.day).coerceAtLeast(1)
        return (now.index - old.index) / days
    }

    private fun muscleName(id: String) =
        catalog.data.muscles.firstOrNull { it.id == id }?.name ?: id.replace('_', ' ').replaceFirstChar { it.uppercase() }

    private fun List<Float>.median(): Float {
        if (isEmpty()) return 0f
        val s = sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f
    }
}
