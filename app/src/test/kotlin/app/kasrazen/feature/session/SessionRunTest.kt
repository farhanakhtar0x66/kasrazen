package app.kasrazen.feature.session

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.schedule.Planned
import app.kasrazen.engine.schedule.SessionPlan
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionRunTest {
    private val catalog = Catalog.parse(File("src/main/assets/catalog.json").readText())
    private fun item(slot: Slot, id: String, sets: Int = 3) = Planned(slot, id, Metric.REPS, sets, List(sets) { 6 }, restSec = 90, estSec = 300)
    private val plan = SessionPlan(0, listOf("squat_sky_reach", "wrist_prep"), listOf(item(Slot.H_PUSH, "incline_pushup"), item(Slot.SQUAT, "full_squat")), 20, emptyList())

    private var now = 1_000_000L
    private var saved: SessionDraft? = null
    /** Each process starts its own monotonic clock; only the wall clock carries over. */
    private fun run(from: SessionDraft? = null, boot: Long = 0) =
        SessionRun(plan, catalog, Profile(), from, elapsed = { now - boot }, wall = { now }) { saved = it }

    /** Through JSON, as the app stores it. */
    private fun restarted(): SessionRun {
        val text = Json.encodeToString(SessionDraft.serializer(), saved!!)
        return run(Json.decodeFromString(SessionDraft.serializer(), text), boot = now - 5_000)
    }

    @Test fun setsStayWithTheExerciseTheyWereDoneOn() {
        val r = run(); r.warmupDone()
        r.log(SetResult(6)); r.endRest()
        r.swap("wall_pushup", listOf(10, 10, 10))
        assertEquals(10, r.target)
        r.log(SetResult(10)); r.endRest()
        r.log(SetResult(9))
        val results = r.results()
        assertEquals(listOf("incline_pushup", "wall_pushup"), results.map { it.exerciseId })
        assertEquals(listOf(listOf(6), listOf(10, 9)), results.map { x -> x.sets.map { it.done } })
        assertTrue(results.all { it.slot == Slot.H_PUSH })
    }

    @Test fun undoPutsTheExerciseBack() {
        val r = run(); r.warmupDone()
        val undo = r.swap("wall_pushup", listOf(10, 10, 10))
        undo()
        assertEquals("incline_pushup", r.exercise.id)
        assertEquals(6, r.target)
        assertEquals("incline_pushup", saved!!.items[0].exerciseId)
    }

    @Test fun aKilledAppPicksUpAtTheSameSetAndRest() {
        val r = run(); r.warmupDone()
        r.log(SetResult(6, pain = true))
        now += 30_000
        val back = restarted()
        assertEquals(SessionRun.Phase.REST, back.phase)
        assertEquals(1, back.step.set)
        assertEquals(60_000, back.restEnd - 5_000)
        assertEquals(listOf(SetResult(6, pain = true)), back.results().single().sets)
        now += 61_000
        assertEquals(SessionRun.Phase.WORK, restarted().phase)
    }

    @Test fun warmUpAndSkipsSurviveToo() {
        val r = run(); r.warmNext()
        assertEquals(1, restarted().warmIndex)
        r.warmNext(); r.skipExercise()
        val back = restarted()
        assertEquals("full_squat", back.exercise.id)
        assertTrue(back.isSkipped(0))
        assertNull(back.next?.takeIf { it.item == 0 })
    }

    @Test fun timeAwayIsNotCountedAsTraining() {
        val r = run(); now += 10 * 60_000; r.warmupDone()
        now += 60 * 60_000
        val back = restarted()
        now += 2 * 60_000
        assertEquals(12, back.minutes())
    }

    @Test fun aDraftFromAnotherCatalogIsRefused() {
        run().warmupDone()
        assertTrue(saved!!.fits(catalog))
        assertFalse(saved!!.copy(items = saved!!.items.map { it.copy(exerciseId = "gone") }).fits(catalog))
        assertFalse(saved!!.copy(index = 99).fits(catalog))
    }

    @Test fun aSetCanBeTakenBackDuringTheRest() {
        val r = run(); r.warmupDone()
        r.log(SetResult(6)); r.endRest()
        r.log(SetResult(3))
        assertTrue(r.canUndo)
        r.undo()
        assertEquals(SessionRun.Phase.WORK, r.phase)
        assertEquals(1, r.step.set)
        assertEquals(1, r.setsDone(0))
        assertFalse(r.canUndo)
        r.log(SetResult(7))
        assertEquals(listOf(6, 7), r.results().single().sets.map { it.done })
    }
}
