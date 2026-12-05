package app.kasrazen.engine.progress

import app.kasrazen.engine.Eligibility
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Phase
import app.kasrazen.engine.model.SlotState

/**
 * A continuous strength measure that compares across chains:
 * P = level(current) + f × (level(next) − level(current)), f = position inside the target range.
 */
object ProgressIndex {
    fun of(s: SlotState, catalog: Catalog, elig: Eligibility): Float {
        val home = catalog.ex(s.exerciseId)
        if (s.phase == Phase.TRANSITION && s.easierId != null) {
            val easier = catalog.exercises[s.easierId] ?: return home.level
            val share = (s.targets.average().toFloat() / s.lo).coerceIn(0f, 1f)
            return easier.level + share * (home.level - easier.level)
        }
        val next = elig.nextStep(s.chainId, s.exerciseId)
        val span = s.hi - s.lo
        val f = if (span <= 0 || s.targets.isEmpty()) 0f
        else ((s.targets.average().toFloat() - s.lo) / span).coerceIn(0f, 1f)
        val nextLevel = next?.level ?: (home.level + 1f)
        return home.level + f * (nextLevel - home.level)
    }
}
