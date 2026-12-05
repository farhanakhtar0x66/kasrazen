package app.kasrazen.engine

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.Slot

/** Decides which exercises a user can actually do, substituting alternatives for missing equipment. */
class Eligibility(private val catalog: Catalog, private val profile: Profile) {

    fun canDo(e: Exercise): Boolean {
        if (e.id in profile.excluded || !e.equipment.all { profile.has(it) }) return false
        if (e.contraindications.any { it in profile.limitations }) return false
        val me = profile.personal
        if (me.noWeighted && Equip.BACKPACK in e.equipment) return false
        // Soft impact protection: running itself stays (it starts as run/walk); jumps and sprints wait.
        if (me.softImpact && Limitation.IMPACT in e.contraindications && catalog.slotOf(e) != Slot.RUN) return false
        return true
    }

    /** The exercise itself, or the first doable alternative at the same level, or null. */
    fun resolve(id: String): Exercise? {
        val e = catalog.exercises[id] ?: return null
        if (canDo(e)) return e
        return e.alternatives.asSequence().mapNotNull { catalog.exercises[it] }.firstOrNull { canDo(it) }
    }

    fun prerequisitesMet(e: Exercise, achieved: Set<String>): Boolean = e.prerequisites.all { it in achieved }

    /** Steps of a chain as the user would do them (alternatives substituted, impossible steps dropped). */
    fun ladder(chainId: String): List<Pair<Int, Exercise>> {
        val out = mutableListOf<Pair<Int, Exercise>>()
        catalog.chain(chainId).steps.forEachIndexed { i, id ->
            val e = resolve(id) ?: return@forEachIndexed
            // A substitute much easier than the step it replaces would make "next" a step backwards.
            if (e.id != id && e.level < catalog.ex(id).level - 1f) return@forEachIndexed
            if (out.none { it.second.id == e.id }) out += i to e
        }
        return out
    }

    /** Index in [Catalog.chain] steps of the step that [exerciseId] stands for (direct or as an alternative). */
    fun stepIndex(chainId: String, exerciseId: String): Int {
        val steps = catalog.chain(chainId).steps
        steps.indexOf(exerciseId).let { if (it >= 0) return it }
        return steps.indexOfFirst { exerciseId in catalog.ex(it).alternatives }
    }

    fun nextStep(chainId: String, exerciseId: String): Exercise? {
        val idx = stepIndex(chainId, exerciseId)
        return ladder(chainId).firstOrNull { it.first > idx }?.second
    }

    fun previousStep(chainId: String, exerciseId: String): Exercise? {
        val idx = stepIndex(chainId, exerciseId)
        return ladder(chainId).lastOrNull { it.first < idx }?.second
    }

    /**
     * When a chain runs out for this user's setup, the nearest harder step they can do in another
     * chain of the same slot (e.g. bad knees: squat ladder ends → split-squat ladder), so the slot
     * keeps progressing instead of capping. Jumps of more than 2.5 levels are not offered.
     */
    fun nextInSlot(e: Exercise, currentChain: String, achieved: Set<String>): Pair<String, Exercise>? {
        val slot = catalog.slotOf(e)
        return catalog.chainsBySlot[slot].orEmpty()
            .filter { it.id != currentChain }
            .flatMap { c -> ladder(c.id).map { c.id to it.second } }
            .filter { (_, x) -> x.level > e.level && x.level - e.level <= 2.5f && prerequisitesMet(x, achieved) }
            .minByOrNull { it.second.level }
    }

    /** A same-level sideways swap: listed alternatives first, then another chain in the same slot. */
    fun variationFor(e: Exercise): Exercise? {
        e.alternatives.mapNotNull { catalog.exercises[it] }
            .firstOrNull { canDo(it) && kotlin.math.abs(it.level - e.level) <= 1.5f }?.let { return it }
        val slot = catalog.slotOf(e)
        return catalog.chainsBySlot[slot].orEmpty()
            .filter { it.id != e.chainId }
            .flatMap { c -> c.steps.mapNotNull { resolve(it) } }
            .filter { kotlin.math.abs(it.level - e.level) <= 1.5f }
            .minByOrNull { kotlin.math.abs(it.level - e.level) }
    }
}
