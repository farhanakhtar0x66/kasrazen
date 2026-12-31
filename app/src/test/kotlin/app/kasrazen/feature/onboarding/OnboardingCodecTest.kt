package app.kasrazen.feature.onboarding

import app.kasrazen.data.Reminder
import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.assess.Placed
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.CatalogData
import app.kasrazen.engine.model.Chain
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.MuscleGroup
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingCodecTest {
    private val catalog: Catalog by lazy {
        val push = mapOf("chest" to 1f)
        val legs = mapOf("quads" to 1f)
        val core = mapOf("abs" to 1f)
        val exercises = listOf(
            Exercise(id = "wall_pushup", name = "Wall push-up", family = Family.PUSH, chainId = "hpush", step = 0, level = 1f, metric = Metric.REPS, muscles = push),
            Exercise(id = "incline_pushup", name = "Incline push-up", family = Family.PUSH, chainId = "hpush", step = 1, level = 2.5f, metric = Metric.REPS, muscles = push),
            Exercise(id = "pushup", name = "Push-up", family = Family.PUSH, chainId = "hpush", step = 2, level = 4f, metric = Metric.REPS, muscles = push, milestone = true),
            Exercise(id = "squat", name = "Squat", family = Family.LEGS, chainId = "squat", step = 0, level = 2f, metric = Metric.REPS, muscles = legs),
            Exercise(id = "split_squat", name = "Split squat", family = Family.LEGS, chainId = "squat", step = 1, level = 4f, metric = Metric.REPS_PER_SIDE, muscles = legs),
            Exercise(id = "plank", name = "Plank", family = Family.CORE, chainId = "core", step = 0, level = 1f, metric = Metric.HOLD, muscles = core),
            Exercise(id = "jogging", name = "Jogging", family = Family.RUN, chainId = "run", step = 0, level = 2f, metric = Metric.DISTANCE_TIME, muscles = legs, goal = 1200),
            Exercise(id = "run_5k", name = "5K", family = Family.RUN, chainId = "run", step = 1, level = 5f, metric = Metric.DISTANCE_TIME, muscles = legs, goal = 1800),
        )
        val chains = listOf(
            Chain("hpush", Family.PUSH, "Push", listOf("wall_pushup", "incline_pushup", "pushup"), Slot.H_PUSH),
            Chain("squat", Family.LEGS, "Squat", listOf("squat", "split_squat"), Slot.SQUAT),
            Chain("core", Family.CORE, "Core", listOf("plank"), Slot.CORE),
            Chain("run", Family.RUN, "Run", listOf("jogging", "run_5k"), Slot.RUN),
        )
        Catalog(
            CatalogData(
                muscles = listOf("chest", "quads", "abs").map { MuscleGroup(it, it.replaceFirstChar(Char::uppercase)) },
                chains = chains,
                exercises = exercises,
            ),
        )
    }

    @Test fun `round trip preserves onboarding draft and placement state`() {
        val original = OnboardingSnapshot(
            step = OnboardingStep.TESTS,
            name = "Aarav",
            goal = Goal.STRENGTH,
            experience = Experience.SOME,
            equipment = listOf(Equip.TABLE),
            bodyOn = true,
            age = 22,
            sex = Sex.MALE,
            height = 175,
            weight = 68,
            limitations = listOf(Limitation.WRIST),
            tracks = listOf(Track.RUN),
            days = 4,
            minutes = 30,
            maxExercises = 5,
            reminder = Reminder(on = true, days = setOf(1, 2, 4, 5), minute = 19 * 60),
            reminderTouched = true,
            shareOn = false,
            testIndex = 1,
            placed = listOf(Placed(Slot.H_PUSH, "hpush", "incline_pushup", 8)),
            currentPickId = "split_squat",
            disciplineIndex = 0,
            disciplinePicks = mapOf(Slot.RUN to 1),
        )
        val decoded = OnboardingCodec.decode(OnboardingCodec.encode(original))
        assertEquals(original, decoded)
    }

    @Test fun `recover at placement reconstructs engine and preserves pick without blank state`() {
        val snap = OnboardingSnapshot(
            step = OnboardingStep.TESTS,
            name = "Priya",
            goal = Goal.GENERAL,
            experience = Experience.NEW,
            testIndex = 1,
            placed = listOf(Placed(Slot.H_PUSH, "hpush", "wall_pushup", 8)),
            currentPickId = "squat",
        )
        val recovered = OnboardingCodec.recover(snap, catalog, shareConfigured = false)
        assertEquals(OnboardingStep.TESTS, recovered.snapshot.step)
        assertEquals(1, recovered.snapshot.testIndex)
        assertEquals("squat", recovered.snapshot.currentPickId)
        assertEquals(1, recovered.snapshot.placed.size)
        assertTrue(recovered.testSlots.isNotEmpty())
        assertNull(recovered.program)
        assertEquals("Priya", recovered.engine.profile.name)
    }

    @Test fun `recover past last placement step advances to disciplines or path and builds program`() {
        val strengthOnly = OnboardingSnapshot(
            step = OnboardingStep.TESTS,
            testIndex = 99,
            placed = listOf(Placed(Slot.H_PUSH, "hpush", "incline_pushup", 8)),
        )
        val r1 = OnboardingCodec.recover(strengthOnly, catalog, shareConfigured = false)
        assertEquals(OnboardingStep.PATH, r1.snapshot.step)
        assertNotNull(r1.program)
        assertEquals("incline_pushup", r1.program.slots[Slot.H_PUSH]?.exerciseId)

        val withRun = strengthOnly.copy(tracks = listOf(Track.RUN))
        val r2 = OnboardingCodec.recover(withRun, catalog, shareConfigured = false)
        assertEquals(OnboardingStep.DISCIPLINES, r2.snapshot.step)
        assertEquals(listOf(Slot.RUN), r2.disciplineSlots)
        assertNull(r2.program)
    }

    @Test fun `recover at path rebuilds program deterministically from saved picks`() {
        val snap = OnboardingSnapshot(
            step = OnboardingStep.PATH,
            name = "Rohan",
            tracks = listOf(Track.RUN),
            placed = listOf(Placed(Slot.H_PUSH, "hpush", "pushup", 6)),
            disciplinePicks = mapOf(Slot.RUN to 1),
        )
        val recovered = OnboardingCodec.recover(snap, catalog, shareConfigured = false)
        val expected = Kasrazen(catalog, snap.profile()).createProgram(
            snap.placed,
            mapOf(Slot.RUN to app.kasrazen.engine.DisciplineStart(1)),
        )
        assertEquals(OnboardingStep.PATH, recovered.snapshot.step)
        assertEquals(expected, recovered.program)
    }

    @Test fun `recover sanitizes corrupt version unknown ids and unavailable share step`() {
        assertEquals(OnboardingSnapshot(), OnboardingCodec.decode("{not json"))
        assertEquals(OnboardingSnapshot(), OnboardingCodec.decode("""{"version":99,"step":"TESTS"}"""))

        val dirty = OnboardingSnapshot(
            step = OnboardingStep.SHARE,
            name = "A".repeat(40),
            age = 3,
            height = 500,
            weight = 10,
            days = 9,
            minutes = 17,
            maxExercises = 99,
            placed = listOf(
                Placed(Slot.H_PUSH, "hpush", "missing_id", 5),
                Placed(Slot.H_PUSH, "hpush", "wall_pushup", 4),
                Placed(Slot.H_PUSH, "hpush", "incline_pushup", 6),
            ),
            currentPickId = "ghost_exercise",
            disciplinePicks = mapOf(Slot.H_PUSH to 2, Slot.RUN to -1),
        )
        val recovered = OnboardingCodec.recover(dirty, catalog, shareConfigured = false)
        val s = recovered.snapshot
        assertEquals(OnboardingStep.PHOTOS, s.step)
        assertEquals(24, s.name.length)
        assertEquals(10, s.age)
        assertEquals(220, s.height)
        assertEquals(30, s.weight)
        assertEquals(6, s.days)
        assertEquals(45, s.minutes)
        assertEquals(10, s.maxExercises)
        assertEquals(1, s.placed.size)
        assertEquals("incline_pushup", s.placed.first().exerciseId)
        assertNull(s.currentPickId)
        assertEquals(mapOf(Slot.RUN to 0), s.disciplinePicks)
    }

    private fun walk(start: OnboardingSnapshot): List<OnboardingStep> = generateSequence(start) { s ->
        if (s.step == OnboardingStep.PATH) null else s.copy(step = s.after(shareConfigured = true))
    }.map { it.step }.toList()

    @Test fun `every question comes up once, in order`() {
        val some = OnboardingSnapshot(experience = Experience.SOME, tracks = listOf(Track.RUN))
        assertEquals(some.flow(true), walk(some))
        assertTrue(OnboardingStep.BODY in walk(some) && OnboardingStep.TRACKS in walk(some))
        // Someone brand new isn't quizzed on moves they've never tried.
        assertTrue(OnboardingStep.TESTS !in walk(OnboardingSnapshot(experience = Experience.NEW)))
        assertTrue(OnboardingStep.SHARE !in some.flow(false))
    }

    @Test fun `back walks the same way and keeps every answer`() {
        val push = Placed(Slot.H_PUSH, "hpush", "incline_pushup", 8)
        val legs = Placed(Slot.SQUAT, "squat", "squat", 9)
        var s = OnboardingSnapshot(step = OnboardingStep.TESTS, experience = Experience.SOME, goal = Goal.MUSCLE, testIndex = 2, placed = listOf(push, legs), currentPickId = "plank")
        s = s.back(shareConfigured = false, disciplines = 0)
        assertEquals(Triple(OnboardingStep.TESTS, 1, "squat"), Triple(s.step, s.testIndex, s.currentPickId))
        s = s.back(false, 0)
        assertEquals(Triple(OnboardingStep.TESTS, 0, "incline_pushup"), Triple(s.step, s.testIndex, s.currentPickId))
        s = s.back(false, 0)
        assertEquals(OnboardingStep.TRACKS, s.step)
        assertEquals(Goal.MUSCLE, s.goal)
        // From the finished plan, back opens the last movement with its pick.
        val end = s.copy(step = OnboardingStep.PATH, placed = listOf(push, legs), testIndex = 2).back(false, 0)
        assertEquals(Triple(OnboardingStep.TESTS, 1, "squat"), Triple(end.step, end.testIndex, end.currentPickId))
    }

    @Test fun `a draft left on a question that's gone moves on`() =
        assertEquals(OnboardingStep.SHARE, OnboardingSnapshot(step = OnboardingStep.PHOTOS).after(shareConfigured = true))
}
