package app.kasrazen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.kasrazen.data.AppContainer
import app.kasrazen.data.Pick
import app.kasrazen.data.Reminder
import app.kasrazen.data.Reminders
import app.kasrazen.data.Saved
import app.kasrazen.data.TodayWork
import app.kasrazen.data.edited
import app.kasrazen.data.filed
import app.kasrazen.data.weighed
import app.kasrazen.engine.DisciplineStart
import app.kasrazen.engine.model.Change
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.rpg.Status
import app.kasrazen.engine.schedule.Readiness
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.feature.session.SessionDraft
import app.kasrazen.feature.session.SessionRun
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/** Which screen is up. The whole app is one of these at a time. */
sealed interface Ui {
    data object Loading : Ui
    data object Onboarding : Ui
    data object Home : Ui
    class Session(val run: SessionRun) : Ui
    class Summary(
        val outcome: Kasrazen.LogOutcome,
        val before: Status,
        val after: Status,
        val plan: SessionPlan,
        val minutes: Int,
        val results: List<ExerciseResult> = emptyList(),
        /** The route and splits of a measured run. */
        val track: app.kasrazen.feature.run.Track? = null,
        val runSeconds: Int = 0,
    ) : Ui
}

/** One model for the app: loads, holds and saves the user's state, and moves between screens. */
class AppModel(private val c: AppContainer) : ViewModel() {
    /** The run being run, shared with the service that measures it. */
    var live: app.kasrazen.feature.run.LiveRun?
        get() = c.run
        set(value) { c.run = value }

    /** Opt-in anonymous beta sharing. */
    val share get() = c.share
    var ui by mutableStateOf<Ui>(Ui.Loading)
        private set
    var saved by mutableStateOf(Saved())
        private set
    lateinit var catalog: Catalog
        private set
    var dark by mutableStateOf<Boolean?>(null)
        private set

    private var engineCache: Pair<Profile, Kasrazen>? = null

    val engine: Kasrazen
        get() {
            val p = saved.profile ?: Profile()
            engineCache?.let { (cp, k) -> if (cp == p) return k }
            return Kasrazen(catalog, p).also { engineCache = p to it }
        }

    val program: ProgramState get() = saved.program!!

    init {
        viewModelScope.launch {
            catalog = c.catalog.await()
            saved = c.store.settle(c.store.load())
            dark = saved.dark
            applyFeel()
            ui = if (saved.onboarded && saved.program != null) resumed() ?: Ui.Home else Ui.Onboarding
        }
    }

    /** Day index the engine works in: days since the program started. */
    fun today(): Int = (LocalDate.now().toEpochDay() - saved.startEpochDay).toInt().coerceAtLeast(0)

    fun epochOf(day: Int): Long = saved.startEpochDay + day

    /** Engine for a profile that is still being built (onboarding). */
    fun engineFor(p: Profile) = Kasrazen(catalog, p)

    fun finishOnboarding(profile: Profile, program: ProgramState, reminder: Reminder = saved.reminder) {
        saved = saved.copy(profile = profile, program = program, onboarded = true, startEpochDay = LocalDate.now().toEpochDay(), reminder = reminder, gearTypes = 1)
            .following(profile.body.weightKg, saved.profile?.body?.weightKg)
        persist()
        Reminders.schedule(c.app, saved)
        ui = Ui.Home
    }

    fun status(): Status = engine.status(program, today())

    /** What the button on Home starts: the run or swim picked for today, else the planned workout. */
    fun nextPlan(): SessionPlan = pick?.let(::planFor) ?: planned()

    /** The workout the engine would choose, whatever the user picked. */
    fun planned(): SessionPlan = engine.nextSession(program, today(), readiness)

    /** A run or a swim alone. Null for a rest, or when the user can't do it. */
    fun planFor(p: Pick): SessionPlan? = when (p) {
        Pick.RUN -> engine.only(program, Slot.RUN, today(), readiness)
        Pick.SWIM -> engine.only(program, Slot.SWIM, today(), readiness)
        Pick.REST -> null
    }

    /** Today's choice, until it's done or the day ends. */
    val pick: Pick? get() = saved.pick.takeIf { saved.pickDay == LocalDate.now().toEpochDay() }

    /** Glasses of water today. */
    val water: Int get() = if (saved.waterDay == LocalDate.now().toEpochDay()) saved.water else 0

    fun setWater(n: Int) { saved = saved.copy(water = n.coerceIn(0, 40), waterDay = LocalDate.now().toEpochDay()); persist() }

    fun choose(p: Pick?) { saved = saved.copy(pick = p, pickDay = LocalDate.now().toEpochDay()); persist() }

    /** How the user feels today. Back to OK every morning. */
    val readiness: Readiness get() = if (saved.readinessDay == LocalDate.now().toEpochDay()) saved.readiness else Readiness.OK

    fun setReadiness(r: Readiness) { saved = saved.copy(readiness = r, readinessDay = LocalDate.now().toEpochDay()); persist() }

    /** Today's workout once some of it is done. */
    val todayWork: TodayWork? get() = saved.today?.takeIf { it.epochDay == LocalDate.now().toEpochDay() && it.draft.fits(catalog) }

    /** Goes on with today's workout if sets are left, else starts the next one. */
    fun startSession() {
        val open = todayWork?.takeIf { it.base != null }?.draft?.reopened()
        ui = Ui.Session(if (open != null) newRun(open.plan, open) else newRun(nextPlan()))
    }

    private fun newRun(plan: SessionPlan, from: SessionDraft? = null) =
        SessionRun(plan, catalog, engine.profile, from) { saved = saved.copy(session = it); persist() }

    /**
     * The workout the app was closed in the middle of, at the same set. One left for longer than [RESUME_HOURS] is
     * over: what was logged counts for the day it was done.
     */
    private fun resumed(): Ui? {
        val draft = saved.session ?: return null
        val open = System.currentTimeMillis() - draft.savedAt < RESUME_HOURS * 3_600_000L
        if (!draft.fits(catalog)) { saved = saved.copy(session = null); persist(); return null }
        if (open && draft.phase != SessionRun.Phase.DONE) return Ui.Session(newRun(draft.plan, draft))
        record(draft, draft.savedAt)
        return null
    }

    /** Applies a finished workout to the program and saves both in one write, with the draft gone. Null when nothing was logged. */
    private fun record(draft: SessionDraft, at: Long): Kasrazen.LogOutcome? {
        val date = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val (next, outcome) = saved.filed(engine, draft, at, date) ?: run { saved = saved.copy(session = null); persist(); return null }
        saved = next.copy(pick = null)
        val s = saved
        viewModelScope.launch {
            saveLock.withLock { c.store.save(s); c.store.settle(s) }
            saved = saved.copy(unfiled = null, replaces = null)
        }
        return outcome
    }

    fun finishSession(run: SessionRun) {
        val results = run.results()
        val day = today()
        // Going on with today's workout: the summary covers all of it, so it compares with before the first part.
        val before = engine.status(saved.today?.base?.takeIf { run.continued } ?: program, day)
        val outcome = record(run.draft(), System.currentTimeMillis())
        if (outcome == null) { ui = Ui.Home; return }
        val after = engine.status(outcome.state, day)
        if (!run.continued) c.share.event("session", mapOf("exercises" to results.size, "sets" to results.sumOf { it.sets.size }, "minutes" to run.minutes(),
            "rank_up" to (after.rank != before.rank)))
        val ran = live
        live = null
        ui = Ui.Summary(outcome, before, after, run.plan, run.minutes(), results, ran?.track?.takeIf { it.metres >= 50 }, ran?.seconds ?: 0)
    }

    fun abandonSession() { live = null; saved = saved.copy(session = null); persist(); ui = Ui.Home }

    /**
     * When the next quest opens: at least [RECOVERY_HOURS] after the last session and not before
     * the next calendar day, so nobody trains the same muscles twice in one go. Null = open now.
     */
    fun unlockAt(now: Long = System.currentTimeMillis()): Long? = unlockAt(saved, now)

    /** Skips the rest lock for this once. The user has been told; their call. */
    fun trainAnyway() = startSession()

    // ------------------------------------------------------------ settings & manual changes

    /**
     * Applies a changed setup (gear, sore spots, paths, goal, body, name) to the running program
     * without starting over. Returns what moved, in plain words.
     */
    fun applySetup(p: Profile, starts: Map<Slot, DisciplineStart>): List<Change> {
        val k = Kasrazen(catalog, p)
        val changes = k.reconcile(program, starts).second
        val before = saved.profile?.body?.weightKg
        saved = saved.edited { k.reconcile(it, starts).first }.copy(profile = p).following(p.body.weightKg, before)
        persist()
        return changes
    }

    /**
     * "Can't do it here": the exercise on screen doesn't fit this user's setup (a doorway bar, low ceiling). It's left
     * out of the plan from now on, the plan refits that slot to the nearest doable step, and the session swaps to it.
     * Null when nothing else fits (the user can still skip).
     */
    fun cantDoHere(run: SessionRun): Swap? {
        val ex = run.exercise
        val slot = run.item.slot
        val p = engine.profile.copy(excluded = engine.profile.excluded + ex.id)
        val k = Kasrazen(catalog, p)
        val to = k.swapFor(ex.id) ?: return null
        val old = saved
        saved = saved.edited { k.setExercise(it, slot, to.id) }.copy(profile = p)
        val back = run.swap(to.id, program.slots[slot]?.targets.orEmpty())
        return Swap(to.name, harder = to.level > ex.level) {
            saved = saved.copy(profile = old.profile, program = old.program, today = old.today)
            back()
        }
    }

    /** What [cantDoHere] did, and how to take it back. */
    class Swap(val name: String, val harder: Boolean, val undo: () -> Unit)

    /** Lets an exercise left out with [cantDoHere] back into the plan. */
    fun allowAgain(id: String) = updateProfile(engine.profile.copy(excluded = engine.profile.excluded - id))

    fun setVoiceCoach(on: Boolean) {
        saved = saved.copy(voiceCoach = on)
        c.voice.auto = on
        if (!on) c.voice.stop()
        persist()
    }

    fun setRestLock(on: Boolean) { saved = saved.copy(restLock = on); persist() }

    fun setReminder(r: Reminder) {
        saved = saved.copy(reminder = r)
        persist()
        Reminders.schedule(c.app, saved)
    }

    fun home() { ui = Ui.Home }

    /** Saves new settings. The plan picks them up from the next session on. */
    fun updateProfile(p: Profile) {
        saved = saved.copy(profile = p)
        persist()
    }

    fun setFeel(haptics: Boolean = saved.haptics, sound: Boolean = saved.sound) {
        saved = saved.copy(haptics = haptics, sound = sound)
        applyFeel()
        persist()
    }

    private fun applyFeel() { c.feel.hapticsOn = saved.haptics; c.feel.soundOn = saved.sound; c.voice.auto = saved.voiceCoach }

    /** Swaps a slot's exercise (pick from the path, step up or down). */
    fun changeProgram(f: (Kasrazen, ProgramState) -> ProgramState) {
        saved = saved.edited { f(engine, it) }
        persist()
    }

    suspend fun sessions(): List<SessionLog> = c.store.sessions()

    suspend fun exportAll(): String = saveLock.withLock { c.store.exportAll(fuel.dump()) }

    /** Replaces everything with a backup. Returns false (and changes nothing) if the file isn't one. */
    suspend fun importAll(text: String): Boolean {
        val b = saveLock.withLock { runCatching { c.store.importAll(text) }.getOrNull() }
        val ok = b != null
        if (b != null) {
            b.fuel?.let { fuel.restore(it) }
            saved = c.store.load()
            dark = saved.dark
            applyFeel()
            ui = Ui.Home
        }
        return ok
    }

    /** Theme: null follows the phone, true is dark, false is light. */
    fun setTheme(value: Boolean?) {
        dark = value
        saved = saved.copy(dark = value)
        persist()
    }

    /** Wipes the program and goes back to onboarding. History keeps its dates, and app settings and Fuel targets stay. */
    fun startOver() {
        val start = saved.startEpochDay
        saved = saved.copy(profile = null, program = null, onboarded = false, startEpochDay = 0, lastSessionAt = 0, reminder = Reminder(), session = null, today = null, readinessDay = 0, pick = null)
        val s = saved
        viewModelScope.launch { saveLock.withLock { c.store.dateHistory(start); c.store.save(s) } }
        Reminders.schedule(c.app, s)
        ui = Ui.Onboarding
    }

    private val saveLock = Mutex()
    /** Nutrition: food search, the day's log and targets. Its databases open in the background. */
    val fuel = app.kasrazen.feature.fuel.FuelModel(c.app, viewModelScope, this, c)

    fun setFuel(f: app.kasrazen.data.FuelSettings) { val before = fuel.body()?.weightKg?.toFloat(); saved = saved.copy(fuel = f).following(f.weightKg, before); persist() }

    fun weighIn(kg: Float) { saved = saved.weighed(LocalDate.now().toEpochDay(), kg); persist() }

    fun removeWeighIn(day: Long) {
        val left = saved.weights.filter { it.day != day }
        // Taking out the newest puts the one before it back in use.
        saved = saved.copy(weights = left).let { s -> left.lastOrNull()?.let { s.weighed(it.day, it.kg) } ?: s }
        persist()
    }

    /** A weight typed in somewhere else counts as a weigh-in when it is a new one. */
    private fun Saved.following(kg: Float?, before: Float?) = if (kg == null || kg == before) this else weighed(LocalDate.now().toEpochDay(), kg)

    /** True once a session was saved today: the day's fuel targets switch to training-day numbers. */
    fun trainedToday(): Boolean {
        val last = saved.lastSessionAt
        return last > 0 && java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
    }

    private fun persist() { val s = saved; viewModelScope.launch { saveLock.withLock { c.store.save(s) } } }

    companion object {
        const val RECOVERY_HOURS = 14
        /** A workout interrupted for longer than this isn't resumed. */
        const val RESUME_HOURS = 4

        /**
         * When the next quest opens: at least [RECOVERY_HOURS] after the last session and not before
         * the next calendar day. Null = open now (or the rest lock is off).
         */
        fun unlockAt(saved: Saved, now: Long = System.currentTimeMillis()): Long? {
            val last = saved.lastSessionAt
            if (last <= 0 || !saved.restLock) return null
            val zone = java.time.ZoneId.systemDefault()
            val nextDay = java.time.Instant.ofEpochMilli(last).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val at = maxOf(last + RECOVERY_HOURS * 3_600_000L, nextDay)
            return at.takeIf { it > now }
        }
    }

    class Factory(private val c: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AppModel(c) as T
    }
}
