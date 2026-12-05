package app.kasrazen.engine

import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Virtual athletes train for 24 weeks. Each has a hidden "true level" per slot that grows
 * when trained; the engine only sees logged reps and effort, exactly like the real app.
 */
class SimulationTest {
    private val cat = Fixture.catalog

    class Athlete(
        val start: Map<Slot, Float>,
        val rate: Map<Slot, Float>,
        val skipChance: Double = 0.05,
        /** Slot -> (fromDay, toDay) during which its true level is frozen. */
        val frozen: Map<Slot, IntRange> = emptyMap(),
        seed: Int = 7,
    ) {
        val level = start.toMutableMap()
        val rnd = Random(seed)
        fun lvl(s: Slot) = level[s] ?: 3f

        /** Max reps/seconds for an exercise at [exLevel]: about 8 reps at equal level, ±5 per level. */
        fun max(slot: Slot, exLevel: Float, metric: Metric): Int {
            val reps = (8 + 5 * (lvl(slot) - exLevel) + rnd.nextInt(-1, 2)).coerceIn(0f, 40f)
            return when (metric) {
                Metric.HOLD, Metric.HOLD_PER_SIDE -> (reps * 3.5f).roundToInt()
                else -> reps.roundToInt()
            }
        }

        /** Gains scale with the square root of sets done (dose-response) and slow as the athlete nears elite. */
        fun train(slot: Slot, day: Int, sets: Int) {
            if (frozen[slot]?.contains(day) == true) return
            level[slot] = lvl(slot) + (rate[slot] ?: 0.05f) * kotlin.math.sqrt(sets / 3f) * (1f - lvl(slot) / 20f)
        }
    }

    data class Run(val k: Kasrazen, val states: List<Pair<Int, ProgramState>>, val changes: List<Pair<Int, ChangeKind>>, val focusDays: Map<Slot, Int>, val plannedSets: Map<Slot, Int>, val violations: List<String>)

    private fun simulate(profile: Profile, a: Athlete, weeks: Int = 24, disc: Map<Slot, DisciplineStart> = emptyMap(), cat: app.kasrazen.engine.model.Catalog = this.cat): Run {
        val k = Kasrazen(cat, profile)
        val placed = k.testSlots().mapNotNull { slot ->
            val t = k.placementTest(slot) ?: return@mapNotNull null
            var next: app.kasrazen.engine.model.Exercise? = t.current
            while (next != null) next = t.record(a.max(slot, next.level, next.metric))
            t.result()
        }
        var st = k.createProgram(placed, disc)
        val trainDays = when (profile.daysPerWeek) { 2 -> setOf(0, 3); 3 -> setOf(0, 2, 4); 4 -> setOf(0, 1, 3, 4); else -> setOf(0, 1, 2, 3, 4, 5) }
        val states = mutableListOf(0 to st)
        val changes = mutableListOf<Pair<Int, ChangeKind>>()
        val focusDays = mutableMapOf<Slot, Int>()
        val planned = mutableMapOf<Slot, Int>()
        val violations = mutableListOf<String>()

        for (day in 0 until weeks * 7) {
            if (day % 7 !in trainDays || a.rnd.nextDouble() < a.skipChance) continue
            val plan = k.nextSession(st, day)
            if (plan.estMinutes > profile.minutesPerSession) violations += "day $day: ${plan.estMinutes} min > budget"
            if (plan.items.size > profile.maxExercises) violations += "day $day: ${plan.items.size} exercises"
            k.balance(st, day).focus.forEach { focusDays.merge(it.slot, 1, Int::plus) }
            val results = plan.items.map { item ->
                val ex = cat.ex(item.exerciseId)
                if (!ex.equipment.all { profile.has(it) }) violations += "day $day: ${ex.id} needs ${ex.equipment}"
                if (ex.contraindications.any { it in profile.limitations }) violations += "day $day: ${ex.id} is contraindicated"
                if (!ex.prerequisites.all { it in st.achieved }) violations += "day $day: ${ex.id} prescribed before ${ex.prerequisites}"
                planned.merge(item.slot, item.sets, Int::plus)
                val m = a.max(item.slot, ex.level, ex.metric)
                val sets = item.targets.mapIndexed { i, t ->
                    when (ex.metric) {
                        Metric.SKILL_ATTEMPTS -> SetResult(if (a.lvl(item.slot) >= ex.level) 5 else (5 + (a.lvl(item.slot) - ex.level) * 2).roundToInt().coerceIn(0, 5))
                        Metric.DISTANCE_TIME, Metric.ROUNDS -> SetResult(if (a.lvl(item.slot) >= ex.level - 1) t else (t * 0.8).roundToInt())
                        else -> {
                            val cap = max(0, m - i) // fatigue across sets
                            val done = minOf(t, cap)
                            SetResult(done, when { cap - t >= 3 -> Effort.EASY; cap >= t -> Effort.SOLID; else -> Effort.MAX })
                        }
                    }
                }
                a.train(item.slot, day, item.sets)
                ExerciseResult(item.slot, item.exerciseId, sets)
            }
            val o = k.log(st, SessionLog(day, results))
            st = o.state
            o.changes.forEach { changes += day to it.kind }
            states += day to st
        }
        return Run(k, states, changes, focusDays, planned, violations)
    }

    private fun Run.index(slot: Slot, atDay: Int): Float {
        val s = states.last { it.first <= atDay }.second.slots.getValue(slot)
        return k.progressIndex(s)
    }

    private val strong = Profile(goal = Goal.GENERAL, experience = Experience.SOME, equipment = Fixture.fullGym, daysPerWeek = 3, minutesPerSession = 45)
    private val all = listOf(Slot.H_PUSH, Slot.V_PULL, Slot.H_PULL, Slot.SQUAT, Slot.HINGE, Slot.CORE, Slot.DIP)

    @Test fun `balanced athlete progresses everywhere within budget`() {
        val r = simulate(strong, Athlete(all.associateWith { 4f }, all.associateWith { 0.06f }))
        assertTrue(r.violations.isEmpty(), r.violations.take(5).toString())
        all.forEach { s -> assertTrue(r.index(s, 168) > r.index(s, 1) + 1f, "$s: ${r.index(s, 1)} -> ${r.index(s, 168)}") }
        assertTrue(r.changes.count { it.second == ChangeKind.ADVANCE } >= 5)
        // RPG layer: XP accrues, level rises, rank follows real strength and never drops below start.
        val first = r.states.first().second; val last = r.states.last().second
        val s0 = r.k.status(first, 0); val s1 = r.k.status(last, 168)
        assertTrue(last.xp > 0 && s1.level > s0.level, "level ${s0.level} -> ${s1.level}, xp ${last.xp}")
        assertTrue(s1.rank >= s0.rank && s1.index > s0.index, "rank ${s0.rank}/${s0.index} -> ${s1.rank}/${s1.index}")
        assertTrue(s1.questsCleared == r.states.size - 1)
        assertTrue(s1.stats.keys.containsAll(listOf(app.kasrazen.engine.rpg.Stat.STR, app.kasrazen.engine.rpg.Stat.POW, app.kasrazen.engine.rpg.Stat.DIS)))
        if (System.getenv("KZ_DEBUG") != null) println("RPG: $s0\n  -> $s1")
    }

    @Test fun `xp levels follow the curve`() {
        val rpg = app.kasrazen.engine.rpg.Rpg
        assertEquals(1 to 0L, rpg.levelOf(0))
        assertEquals(2 to 0L, rpg.levelOf(75))
        assertEquals(2 to 119L, rpg.levelOf(194))
        assertEquals(3 to 0L, rpg.levelOf(195))
        assertEquals(app.kasrazen.engine.rpg.Rank.C, app.kasrazen.engine.rpg.Rank.of(7.9f))
    }

    @Test fun `weak legs get detected and get extra work`() {
        val start = all.associateWith { 6f } + mapOf(Slot.SQUAT to 2f, Slot.HINGE to 2f)
        val r = simulate(strong, Athlete(start, all.associateWith { 0.06f }))
        assertTrue(r.violations.isEmpty(), r.violations.take(5).toString())
        val legFocus = (r.focusDays[Slot.SQUAT] ?: 0) + (r.focusDays[Slot.HINGE] ?: 0)
        assertTrue(legFocus >= 5, "focus days: ${r.focusDays}")
        val legSets = (r.plannedSets[Slot.SQUAT] ?: 0) + (r.plannedSets[Slot.HINGE] ?: 0)
        val pushSets = (r.plannedSets[Slot.H_PUSH] ?: 0) + (r.plannedSets[Slot.DIP] ?: 0)
        assertTrue(legSets > pushSets, "legs $legSets vs push $pushSets")
        val gapBefore = r.index(Slot.H_PUSH, 1) - r.index(Slot.SQUAT, 1)
        val gapAfter = r.index(Slot.H_PUSH, 168) - r.index(Slot.SQUAT, 168)
        assertTrue(gapAfter < gapBefore, "gap $gapBefore -> $gapAfter")
    }

    @Test fun `a frozen slot triggers the plateau protocol while others keep moving`() {
        val a = Athlete(all.associateWith { 4f }, all.associateWith { 0.06f }, frozen = mapOf(Slot.V_PULL to 0..120))
        val r = simulate(strong, a)
        val vpullKinds = r.changes.map { it.second }
        if (System.getenv("KZ_DEBUG") != null) {
            println("FROZEN start ${r.states.first().second.slots[Slot.V_PULL]?.exerciseId} end ${r.states.last().second.slots[Slot.V_PULL]?.exerciseId}")
            println("FROZEN kinds ${vpullKinds.groupingBy { it }.eachCount()}")
            r.states.filter { it.first % 14 == 0 || it.first < 30 }.forEach { (d, st) -> val v = st.slots.getValue(Slot.V_PULL); println("FROZEN d$d ${v.exerciseId} ${v.phase} ${v.targets} best=${v.bestTotal} since=${v.sessionsSinceBest} step=${v.plateauStep} standIn=${v.standInId}") }
        }
        assertTrue(ChangeKind.DELOAD in vpullKinds, "no deload in $vpullKinds")
        assertTrue(ChangeKind.VARIATION in vpullKinds || ChangeKind.REGRESS in vpullKinds)
        listOf(Slot.H_PUSH, Slot.SQUAT, Slot.HINGE).forEach { s ->
            assertTrue(r.index(s, 120) > r.index(s, 1) + 1f, "$s stalled along with V_PULL")
        }
    }

    @Test fun `a frequent skipper still progresses and is never overloaded`() {
        val r = simulate(strong.copy(daysPerWeek = 4), Athlete(all.associateWith { 4f }, all.associateWith { 0.06f }, skipChance = 0.45, seed = 3))
        assertTrue(r.violations.isEmpty(), r.violations.take(5).toString())
        assertTrue(r.changes.any { it.second == ChangeKind.DETRAINED } || r.states.size < 60)
        assertTrue(all.count { r.index(it, 168) > r.index(it, 1) } >= 5)
    }

    @Test fun `no equipment and wrist injury stay safe for 24 weeks`() {
        val p = Profile(goal = Goal.MUSCLE, experience = Experience.NEW, equipment = emptySet(), limitations = setOf(Limitation.WRIST), daysPerWeek = 3, minutesPerSession = 30, maxExercises = 4)
        val r = simulate(p, Athlete(all.associateWith { 2f }, all.associateWith { 0.07f }))
        assertTrue(r.violations.isEmpty(), r.violations.take(5).toString())
    }

    @Test fun `short sessions use supersets and respect the budget`() {
        val p = strong.copy(minutesPerSession = 20, maxExercises = 6)
        val r = simulate(p, Athlete(all.associateWith { 4f }, all.associateWith { 0.06f }), weeks = 4)
        assertTrue(r.violations.isEmpty(), r.violations.take(5).toString())
        val plan = r.k.nextSession(r.states.last().second, 30)
        assertTrue(plan.items.size >= 3, "only ${plan.items.size} items in 20 min")
        assertTrue(plan.items.any { it.supersetWith != null }, "no supersets in a tight session: ${plan.items.map { "${it.slot}:${it.exerciseId} ${it.sets}x${it.targets} ${it.estSec}s" }} total ${plan.estMinutes}")
    }

    @Test fun `disciplines run alongside strength with prerequisites enforced`() {
        val p = strong.copy(tracks = setOf(Track.STRENGTH, Track.RUN, Track.ACRO, Track.MARTIAL), daysPerWeek = 5, minutesPerSession = 60, maxExercises = 7)
        val levels = all.associateWith { 4f } + mapOf(Slot.ACRO to 1f, Slot.RUN to 2f, Slot.MARTIAL to 2f)
        val r = simulate(p, Athlete(levels, levels.mapValues { 0.08f }), disc = mapOf(Slot.RUN to DisciplineStart(0, 60, 480)))
        assertTrue(r.violations.isEmpty(), r.violations.take(5).toString())
        assertTrue((r.plannedSets[Slot.RUN] ?: 0) > 0 && (r.plannedSets[Slot.ACRO] ?: 0) > 0 && (r.plannedSets[Slot.MARTIAL] ?: 0) > 0, r.plannedSets.toString())
        val acro = r.states.last().second.slots.getValue(Slot.ACRO).exerciseId
        assertTrue(acro != "learning_to_fall", "acro never moved on")
    }

    // ---- The shipped catalog (app/src/main/assets/catalog.json) ----

    private val real by lazy {
        app.kasrazen.engine.model.Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText())
    }

    @Test fun `shipped catalog parses with no problems`() {
        assertTrue(real.exercises.size > 400, "only ${real.exercises.size} exercises")
        assertTrue(real.problems().isEmpty(), real.problems().take(10).toString())
    }

    @Test fun `shipped catalog trains every athlete type safely`() {
        val levels = all.associateWith { 4f } + mapOf(Slot.ACRO to 1f, Slot.RUN to 2f, Slot.MARTIAL to 2f)
        val gym = strong.copy(tracks = setOf(Track.STRENGTH, Track.RUN, Track.ACRO, Track.MARTIAL), daysPerWeek = 5, minutesPerSession = 60, maxExercises = 7)
        val home = Profile(goal = Goal.MUSCLE, experience = Experience.NEW, equipment = emptySet(), limitations = setOf(Limitation.WRIST, Limitation.KNEE), daysPerWeek = 3, minutesPerSession = 30, maxExercises = 4)
        for ((name, p) in listOf("gym" to gym, "home" to home)) {
            val r = simulate(p, Athlete(levels, levels.mapValues { 0.07f }), disc = mapOf(Slot.RUN to DisciplineStart(0, 60, 480)), cat = real)
            assertTrue(r.violations.isEmpty(), "$name: ${r.violations.take(5)}")
            val moved = all.count { r.index(it, 168) > r.index(it, 1) + 0.5f }
            if (System.getenv("KZ_DEBUG") != null) {
                val first = r.states.first().second; val last = r.states.last().second
                all.forEach { s -> println("$name $s ${first.slots[s]?.exerciseId} -> ${last.slots[s]?.exerciseId} idx ${r.index(s, 1)} -> ${r.index(s, 168)} sets ${r.plannedSets[s]}") }
            }
            val end = r.states.last().second.slots
            val stuck = all.filter { r.index(it, 168) <= r.index(it, 1) + 0.5f && end[it]?.chainComplete != true }
            assertTrue(stuck.isEmpty(), "$name: $stuck stalled without reaching the top of what this setup allows")
            assertTrue(moved >= if (name == "gym") 7 else 5, "$name: only $moved slots progressed")
        }
    }

    @Test fun `sprinter-swimmer climbs both ladders with warm-ups and drills`() {
        val p = strong.copy(tracks = setOf(Track.STRENGTH, Track.SPRINT, Track.SWIM), equipment = Fixture.fullGym + Equip.POOL, daysPerWeek = 5, minutesPerSession = 75, maxExercises = 6)
        val levels = all.associateWith { 4f } + mapOf(Slot.SPRINT to 3f, Slot.SWIM to 3f, Slot.PLYO to 3f)
        val r = simulate(p, Athlete(levels, levels.mapValues { 0.12f }), cat = real)
        assertTrue(r.violations.isEmpty(), r.violations.take(5).toString())
        val first = r.states.first().second.slots; val last = r.states.last().second.slots
        for (s in listOf(Slot.SPRINT, Slot.SWIM)) {
            val a = real.ex(first.getValue(s).exerciseId); val b = real.ex(last.getValue(s).exerciseId)
            assertTrue(b.level > a.level + 1f, "$s stuck: ${a.id} -> ${b.id}")
        }
        // A sprint day carries its own warm-up and level-matched drills, and sprints come as one set of reps.
        val k = r.k
        val st = r.states.last().second
        val plan = k.prescribe(st, Slot.SPRINT, 200)!!
        assertEquals(1, plan.sets)
        val day = k.nextSession(st.copy(slots = st.slots.mapValues { (slot, v) -> if (slot == Slot.SPRINT) v.copy(lastDay = null) else v.copy(lastDay = 199) }), 200)
        assertTrue(day.items.any { it.slot == Slot.SPRINT }, "no sprint planned")
        assertTrue("easy_jog_warmup" in day.warmup && day.warmup.any { real.ex(it).chainId == "sprint_drills" }, day.warmup.toString())
    }
}
