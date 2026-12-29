package app.kasrazen.engine

import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.SlotState
import app.kasrazen.engine.model.Track
import app.kasrazen.engine.rpg.Rank
import app.kasrazen.engine.rpg.Rpg
import app.kasrazen.engine.rpg.Stat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RpgProgressTest {
    private val cat = Fixture.catalog

    @Test fun `rank goal excludes grip and picks lowest strength slot`() {
        val profile = Profile(
            experience = Experience.SOME,
            equipment = Fixture.fullGym,
            tracks = setOf(Track.STRENGTH, Track.GRIP),
        )
        val k = Kasrazen(cat, profile)
        val program = k.createProgram(emptyList())
        val custom = program.copy(
            slots = mapOf(
                Slot.H_PUSH to SlotState(Slot.H_PUSH, "hpush", "pushup", listOf(5, 5, 5), 5, 10),
                Slot.SQUAT to SlotState(Slot.SQUAT, "squat", "assisted_squat", listOf(5, 5, 5), 5, 10),
                Slot.GRIP to SlotState(Slot.GRIP, "core", "plank", listOf(5, 5, 5), 5, 10),
            ),
        )
        val goal = k.rankGoal(custom)
        assertNotNull(goal)
        assertEquals(Rank.E, goal.current)
        assertEquals(Rank.D, goal.next)
        assertEquals(2, goal.slotCount)
        assertEquals(Slot.SQUAT, goal.lowestSlot)
        assertEquals(2.5f, goal.currentIndex, 0.01f)
        assertEquals(0.5f, goal.gap, 0.01f)
        val status = k.status(custom, 0)
        assertEquals(0.5f, status.nextRankGap ?: -1f, 0.01f)
    }

    @Test fun `rank goal is null at top rank S`() {
        val k = Kasrazen(cat, Profile(equipment = Fixture.fullGym))
        val program = k.createProgram(emptyList()).copy(
            slots = mapOf(
                Slot.V_PULL to SlotState(Slot.V_PULL, "vpull", "one_arm_pullup", listOf(5, 5, 5), 5, 10),
            ),
        )
        assertNull(k.rankGoal(program))
        assertNull(k.status(program, 0).nextRankGap)
    }

    @Test fun `slots for stat maps contributing slots and discipline window counts 28 days`() {
        val profile = Profile(daysPerWeek = 3, equipment = Fixture.fullGym, tracks = setOf(Track.STRENGTH, Track.RUN))
        val k = Kasrazen(cat, profile)
        val program = k.createProgram(emptyList()).copy(
            questDays = listOf(0, 10, 20, 29, 30),
        )
        val upper = Rpg.slotsForStat(program, Stat.STR)
        assertTrue(upper.isNotEmpty())
        assertTrue(upper.all { it.slot in Stat.STR.slots })
        assertTrue(Rpg.slotsForStat(program, Stat.DIS).isEmpty())

        val win = k.disciplineWindow(program, day = 30)
        // Window is days 3..30 inclusive -> 10, 20, 29, 30 (day 0 is outside).
        assertEquals(4, win.done)
        assertEquals(12, win.planned)
        assertEquals(28, win.days)
    }

    @Test fun `xp level rises from sessions independently of strength rank`() {
        val profile = Profile(experience = Experience.NEW, equipment = emptySet())
        val k = Kasrazen(cat, profile)
        val start = k.createProgram(emptyList())
        val before = k.status(start, 0)
        assertEquals(1, before.level)
        assertEquals(0L, before.xpInto)
        assertEquals(0f, before.xpProgress)

        val log = SessionLog(
            day = 1,
            results = listOf(
                ExerciseResult(
                    Slot.H_PUSH,
                    start.slots.getValue(Slot.H_PUSH).activeId,
                    List(3) { SetResult(done = 5) },
                ),
            ),
        )
        val out = k.log(start, log)
        val after = k.status(out.state, 1)
        assertTrue(after.level > before.level, "Expected level up: ${before.level} -> ${after.level}")
        assertEquals(before.rank, after.rank)
        assertEquals(after.xpNeed - after.xpInto, after.xpToNext)
        assertTrue(after.xpProgress in 0f..1f)
    }
}
