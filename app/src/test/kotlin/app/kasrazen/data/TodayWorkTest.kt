package app.kasrazen.data

import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.SetResult
import app.kasrazen.feature.session.SessionDraft
import app.kasrazen.feature.session.SessionRun
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Stopping at the goal and going on later the same day. */
class TodayWorkTest {
    private val catalog = Catalog.parse(File("src/main/assets/catalog.json").readText())
    private val profile = Profile(warmup = false, supersets = false)
    private val k = Kasrazen(catalog, profile)
    private val day = 20_000L
    private val fresh = Saved(profile = profile, program = k.createProgram(emptyList()), onboarded = true, startEpochDay = day)
    private val plan = k.nextSession(fresh.program!!, 0)
    private var now = 1_000_000L

    private fun run(from: SessionDraft? = null) = SessionRun(from?.plan ?: plan, catalog, profile, from, elapsed = { now }, wall = { now })
    private fun SessionRun.sets(n: Int) = repeat(n) { log(SetResult(target, Effort.SOLID)); if (phase == SessionRun.Phase.REST) endRest() }
    private fun Saved.reloaded() = Json.decodeFromString(Saved.serializer(), Json.encodeToString(Saved.serializer(), this))
    private val total = plan.items.sumOf { it.sets }

    @Test fun goingOnGivesTheSameResultAsOneWorkout() {
        val whole = fresh.filed(k, run().apply { sets(total) }.draft(), now, day)!!.first

        val first = fresh.filed(k, run().apply { sets(total - 2); endEarly() }.draft(), now, day)!!.first.reloaded()
        val open = first.today!!
        assertNotNull(open.base)
        assertEquals(total - 2, open.draft.ring.done)
        assertEquals(2, open.draft.left.sum())

        val r = run(open.draft.reopened())
        assertTrue(r.continued)
        r.sets(2)
        assertEquals(SessionRun.Phase.DONE, r.phase)
        val both = first.filed(k, r.draft(), now, day)!!.first
        assertEquals(whole.program, both.program)
        assertTrue(both.today!!.draft.ring.full)
        assertNull(both.today!!.base)
        assertEquals(1, both.program!!.questDays.size)
    }

    @Test fun theHistoryKeepsOneEntryForTheDay() {
        val first = fresh.filed(k, run().apply { sets(3); endEarly() }.draft(), now, day)!!.first
        var log = emptyList<SessionLog>().filing(first.unfiled!!, first.replaces)
        val both = first.filed(k, run(first.today!!.draft.reopened()).apply { sets(2); endEarly() }.draft(), now, day)!!.first
        log = log.filing(both.unfiled!!, both.replaces)
        assertEquals(1, log.size)
        assertEquals(5, log.single().results.sumOf { it.sets.size })
        // A crash between the two writes files it again: still one.
        assertEquals(log, log.filing(both.unfiled!!, both.replaces))
        // Another workout is another entry.
        assertEquals(2, log.filing(log.single().copy(day = 1), null).size)
    }

    @Test fun goingOnPastMidnightCountsForTheDayItStarted() {
        val first = fresh.filed(k, run().apply { sets(3); endEarly() }.draft(), now, day)!!.first
        val both = first.filed(k, run(first.today!!.draft.reopened()).apply { sets(1); endEarly() }.draft(), now, day + 1)!!.first
        assertEquals(listOf(0), both.program!!.questDays)
        assertEquals(day, both.today!!.epochDay)
    }

    @Test fun skippedMovesLeaveNothingToGoOnWith() {
        val r = run()
        while (r.phase != SessionRun.Phase.DONE) if (r.step.item == 0) r.sets(1) else r.skipExercise()
        val t = fresh.filed(k, r.draft(), now, day)!!.first.today!!
        assertNull(t.base); assertFalse(t.draft.pending); assertFalse(t.draft.ring.full)
    }

    @Test fun aPlanChangeInBetweenIsKept() {
        val first = fresh.filed(k, run().apply { sets(1); endEarly() }.draft(), now, day)!!.first
        val slot = plan.items.last().slot
        val to = k.stepUp(first.program!!, slot).slots.getValue(slot).exerciseId
        val edited = first.edited { k.setExercise(it, slot, to) }
        val both = edited.filed(k, run(first.today!!.draft.reopened()).apply { endEarly() }.draft(), now, day)!!.first
        assertEquals(to, both.program!!.slots.getValue(slot).exerciseId)
    }

    @Test fun nothingLoggedFilesNothing() = assertNull(fresh.filed(k, run().apply { endEarly() }.draft(), now, day))
}
