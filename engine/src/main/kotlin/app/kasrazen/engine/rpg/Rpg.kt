package app.kasrazen.engine.rpg

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Change
import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.SlotState
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * Rank comes from real strength (the mean progress index of the strength slots), so it cannot
 * be farmed. Level comes from XP, which rewards turning up. The two are shown side by side.
 */
@Serializable
enum class Rank(val minIndex: Float) {
    E(0f), D(3f), C(6f), B(9f), A(12f), S(15f);

    val next: Rank? get() = entries.getOrNull(ordinal + 1)

    companion object {
        fun of(index: Float): Rank = entries.last { index >= it.minIndex }
    }
}

@Serializable
enum class Stat(val label: String, val slots: Set<Slot>) {
    STR("Upper", setOf(Slot.H_PUSH, Slot.V_PUSH, Slot.DIP, Slot.H_PULL, Slot.V_PULL, Slot.GRIP)),
    POW("Legs", setOf(Slot.SQUAT, Slot.HINGE, Slot.BACK)),
    CORE("Core", setOf(Slot.CORE, Slot.CORE_LATERAL)),
    AGI("Agility", setOf(Slot.SPRINT, Slot.PLYO, Slot.ACRO, Slot.SKILL, Slot.MARTIAL)),
    END("Endurance", setOf(Slot.RUN, Slot.SWIM)),
    /** Consistency: sessions in the last 28 days against the plan. */
    DIS("Discipline", emptySet()),
}

data class XpPart(val label: String, val xp: Int)

data class XpGain(
    val parts: List<XpPart>,
    val levelBefore: Int,
    val levelAfter: Int,
    val rankBefore: Rank,
    val rankAfter: Rank,
) {
    val total: Int get() = parts.sumOf { it.xp }
    val levelUp: Boolean get() = levelAfter > levelBefore
    val rankUp: Boolean get() = rankAfter > rankBefore
}

data class RankGoal(
    val current: Rank,
    val next: Rank,
    val currentIndex: Float,
    val targetIndex: Float,
    val gap: Float,
    val slotCount: Int,
    val lowestSlot: Slot?,
)

data class DisciplineWindow(val done: Int, val planned: Int, val days: Int = 28)

data class Status(
    val level: Int,
    val xpInto: Long,
    val xpNeed: Long,
    val totalXp: Long,
    val rank: Rank,
    /** Strength index the rank is based on, and how far toward the next rank (0–1). */
    val index: Float,
    val rankProgress: Float,
    /** 0–999 per stat; absent stats (track not enabled) are left out. */
    val stats: Map<Stat, Int>,
    /** The hardest milestone reached so far, shown as the user's title. */
    val title: String?,
    val questsCleared: Int,
) {
    val xpProgress: Float get() = (xpInto.toFloat() / xpNeed.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val xpToNext: Long get() = (xpNeed - xpInto).coerceAtLeast(0L)
    val nextRankGap: Float? get() = rank.next?.let { (it.minIndex - index).coerceAtLeast(0f) }
}

object Rpg {
    const val QUEST_CLEAR = 50
    const val ADVANCE = 100
    const val MILESTONE = 300

    /** XP needed to go from [level] to level + 1. */
    fun need(level: Int): Long = 60L + 15L * level * level

    /** (level, xp into it) for a total. */
    fun levelOf(total: Long): Pair<Int, Long> {
        var l = 1; var left = total
        while (left >= need(l)) { left -= need(l); l++ }
        return l to left
    }

    fun setXp(level: Float): Int = (10f * (1f + level / 5f)).roundToInt()

    /** Strength slots that count toward rank (excluding grip, which has its own consistency track). */
    fun rankSlots(state: ProgramState): List<SlotState> =
        state.slots.values.filter { it.slot.strength && it.slot != Slot.GRIP }

    /** Mean progress index over the enabled strength slots. */
    fun strengthIndex(state: ProgramState, index: (SlotState) -> Float): Float {
        val s = rankSlots(state)
        return if (s.isEmpty()) 0f else s.map(index).average().toFloat()
    }

    /** How many strength slots stand higher than at the start of the 28-day window, and how many there are. */
    fun risen(state: ProgramState, day: Int): Pair<Int, Int> {
        val slots = rankSlots(state)
        val up = slots.count { s ->
            val h = s.history.filter { it.day in (day - 27)..day }
            h.size >= 2 && h.last().index > h.first().index
        }
        return up to slots.size
    }

    /** Exact gap to the next strength rank and the lowest-scoring slot contributing to it. */
    fun rankGoal(state: ProgramState, index: (SlotState) -> Float): RankGoal? {
        val s = rankSlots(state)
        if (s.isEmpty()) return null
        val scored = s.map { it.slot to index(it) }.sortedBy { it.first.ordinal }
        val idx = scored.map { it.second }.average().toFloat()
        val rank = Rank.of(idx)
        val next = rank.next ?: return null
        val lowest = scored.minByOrNull { it.second }?.first
        return RankGoal(
            current = rank,
            next = next,
            currentIndex = idx,
            targetIndex = next.minIndex,
            gap = (next.minIndex - idx).coerceAtLeast(0f),
            slotCount = scored.size,
            lowestSlot = lowest,
        )
    }

    /** Slots contributing to [stat], ordered consistently for display. */
    fun slotsForStat(state: ProgramState, stat: Stat): List<SlotState> =
        state.slots.values.filter { it.slot in stat.slots }.sortedBy { it.slot.ordinal }

    /** Sessions completed in the rolling 28-day window behind [Stat.DIS]. */
    fun disciplineWindow(profile: Profile, state: ProgramState, day: Int): DisciplineWindow {
        val planned = (profile.daysPerWeek * 4).coerceAtLeast(1)
        val done = state.questDays.count { it in (day - 27)..day }
        return DisciplineWindow(done = done, planned = planned)
    }

    fun gain(
        catalog: Catalog,
        before: ProgramState,
        after: ProgramState,
        session: SessionLog,
        changes: List<Change>,
        index: (SlotState) -> Float,
    ): XpGain {
        val parts = mutableListOf<XpPart>()
        var setXp = 0
        for (r in session.results) {
            val lv = catalog.exercises[r.exerciseId]?.level ?: 1f
            setXp += r.sets.count { it.done > 0 } * setXp(lv)
        }
        if (setXp > 0) parts += XpPart("Sets", setXp)
        if (session.results.any { r -> r.sets.any { it.done > 0 } }) parts += XpPart("Session done", QUEST_CLEAR)
        val advances = changes.count { it.kind == ChangeKind.ADVANCE }
        if (advances > 0) parts += XpPart("Step up ×$advances", advances * ADVANCE)
        val newMilestones = (after.achieved - before.achieved).count { catalog.exercises[it]?.milestone == true }
        if (newMilestones > 0) parts += XpPart("Milestone ×$newMilestones", newMilestones * MILESTONE)
        val total = parts.sumOf { it.xp }
        return XpGain(
            parts,
            levelBefore = levelOf(before.xp).first,
            levelAfter = levelOf(before.xp + total).first,
            rankBefore = Rank.of(strengthIndex(before, index)),
            rankAfter = Rank.of(strengthIndex(after, index)),
        )
    }

    fun status(catalog: Catalog, profile: Profile, state: ProgramState, day: Int, index: (SlotState) -> Float): Status {
        val (level, into) = levelOf(state.xp)
        val idx = strengthIndex(state, index)
        val rank = Rank.of(idx)
        val progress = rank.next?.let { ((idx - rank.minIndex) / (it.minIndex - rank.minIndex)).coerceIn(0f, 1f) } ?: 1f
        val stats = buildMap {
            for (st in Stat.entries) {
                if (st == Stat.DIS) continue
                val s = state.slots.values.filter { it.slot in st.slots }
                if (s.isEmpty()) continue
                put(st, (s.map(index).average() * 50).roundToInt().coerceIn(0, 999))
            }
            val dis = disciplineWindow(profile, state, day)
            put(Stat.DIS, (dis.done * 999 / dis.planned).coerceIn(0, 999))
        }
        // Title: hardest strength milestone; disciplines (a sprint drill, a swim length) only if there is none.
        val milestones = state.achieved.mapNotNull { catalog.exercises[it] }.filter { it.milestone }
        val title = (milestones.filter { catalog.slotOf(it).strength }.ifEmpty { milestones }).maxByOrNull { it.level }?.name
        return Status(level, into, need(level), state.xp, rank, idx, progress, stats, title, state.questDays.size)
    }
}
