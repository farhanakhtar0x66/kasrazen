package app.kasrazen.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.kasrazen.AppModel
import app.kasrazen.data.Reminder
import app.kasrazen.feature.you.ReminderPicker
import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.DisciplineStart
import app.kasrazen.engine.assess.LadderSearch
import app.kasrazen.engine.assess.Placed
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import app.kasrazen.engine.progress.Ranges
import app.kasrazen.feature.session.SessionRun
import app.kasrazen.feel.feel
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.PickList
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.video.ExerciseVideo
import app.kasrazen.feature.figure.FigureDemo
import app.kasrazen.ui.kit.IconAction
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import app.kasrazen.feature.fuel.Field
import app.kasrazen.feature.you.SHARE_FACTS
import app.kasrazen.fuel.Cloud
import app.kasrazen.fuel.CloudError
import kotlinx.coroutines.launch

/** Everything the questions collect, before it becomes a [Profile]. */
private class Draft {
    var name by mutableStateOf("")
    var goal by mutableStateOf<Goal?>(null)
    var experience by mutableStateOf<Experience?>(null)
    val equipment = mutableStateListOf<Equip>()
    var bodyOn by mutableStateOf(false)
    var age by mutableIntStateOf(25)
    var sex by mutableStateOf(Sex.UNSPECIFIED)
    var height by mutableIntStateOf(170)
    var weight by mutableIntStateOf(70)
    val limitations = mutableStateListOf<Limitation>()
    val tracks = mutableStateListOf<Track>()
    var days by mutableIntStateOf(3)
    var minutes by mutableIntStateOf(45)
    var maxExercises by mutableIntStateOf(6)

    fun profile() = Profile(
        name = name.trim(),
        goal = goal ?: Goal.GENERAL,
        experience = experience ?: Experience.NEW,
        equipment = equipment.toSet(),
        limitations = limitations.toSet(),
        tracks = setOf(Track.STRENGTH) + tracks,
        daysPerWeek = days,
        minutesPerSession = minutes,
        maxExercises = maxExercises,
        body = if (bodyOn) Body(age = age, sex = sex, heightCm = height.toFloat(), weightKg = weight.toFloat()) else Body(),
    )
}

/** The ladder tests: one slot at a time, each a short search up or down its chain. */
private class Tests(val engine: Kasrazen) {
    val slots: List<Slot> = engine.testSlots()
    var i by mutableIntStateOf(0)
    var search by mutableStateOf<LadderSearch?>(slots.firstOrNull()?.let { engine.placementTest(it) })
    /** Shown after a retest: "easy, try harder" or "let's go easier". */
    var note by mutableStateOf<String?>(null)
    val placed = mutableStateListOf<Placed>()
    val done: Boolean get() = i >= slots.size

    fun record(value: Int) {
        val s = search ?: return
        val before = s.current
        val next = s.record(value)
        if (next != null) {
            note = if (next.level > before.level) "Easy. Try a harder one." else "Let's try an easier one."
            search = s // same object, new current
            bump++
            return
        }
        placed += s.result()
        note = null
        i++
        search = slots.getOrNull(i)?.let { engine.placementTest(it) }
        bump++
    }

    /** Forces recomposition after the search object mutates in place. */
    var bump by mutableIntStateOf(0)
}

private enum class Q { INTRO, NAME, GOAL, EXPERIENCE, EQUIPMENT, BODY, LIMITS, TRACKS, SCHEDULE, REMINDERS, PHOTOS, SHARE, TESTS, DISCIPLINES, PATH }

@Composable
fun Onboarding(model: AppModel) {
    val draft = remember { Draft() }
    var q by rememberSaveable { mutableStateOf(Q.INTRO) }
    var tests by remember { mutableStateOf<Tests?>(null) }
    val disciplines = remember { mutableStateMapOf<Slot, Int>() }
    var program by remember { mutableStateOf<ProgramState?>(null) }
    var reminder by remember { mutableStateOf(Reminder()) }
    var reminderTouched by remember { mutableStateOf(false) }
    var shareOn by rememberSaveable { mutableStateOf(false) }
    val f = feel

    fun go(to: Q) { f?.tick(0.5f); q = to }
    fun back() {
        val prev = Q.entries.getOrNull(q.ordinal - 1) ?: return
        // Tests and paths are re-run from the start rather than half-undone.
        q = when {
            prev == Q.TESTS || prev == Q.DISCIPLINES -> Q.SCHEDULE
            prev == Q.SHARE && !model.share.configured -> Q.PHOTOS
            else -> prev
        }
        if (q <= Q.TESTS) { program = null }
        if (q < Q.TESTS) tests = null
    }
    BackHandler(enabled = q != Q.INTRO) { back() }
    fun startTests() { tests = Tests(model.engineFor(draft.profile())); go(Q.TESTS) }

    AnimatedContent(
        targetState = q,
        transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(260)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(220)) { -it / 5 * dir } + fadeOut(tween(160)))
        },
        label = "onboarding",
    ) { step ->
        when (step) {
            Q.INTRO -> Intro { go(Q.NAME) }
            Q.NAME -> Ask(step, "What should we call you?", next = { go(Q.GOAL) }, nextEnabled = draft.name.isNotBlank()) {
                NameField(draft.name, { draft.name = it.take(24) }) { if (draft.name.isNotBlank()) go(Q.GOAL) }
            }
            Q.GOAL -> Ask(step, "What do you want most?", next = { go(Q.EXPERIENCE) }, nextEnabled = draft.goal != null) {
                Goal.entries.forEach { g ->
                    val (t, s) = Words.goal(g)
                    Choice(t, draft.goal == g, { draft.goal = g }, sub = s)
                }
            }
            Q.EXPERIENCE -> Ask(step, "How much have you trained?", next = { go(Q.EQUIPMENT) }, nextEnabled = draft.experience != null) {
                Experience.entries.forEach { e ->
                    val (t, s) = Words.experience(e)
                    Choice(t, draft.experience == e, { draft.experience = e }, sub = s)
                }
            }
            Q.EQUIPMENT -> Ask(step, "What do you have?", sub = "A floor and a wall are enough.", next = { go(Q.BODY) }) {
                PickList(Words.pickableEquipment, draft.equipment) { e ->
                    Choice(Words.equip(e), e in draft.equipment, { draft.equipment.toggle(e) })
                }
            }
            Q.BODY -> Ask(step, "About your body", sub = "Optional.",
                next = { go(Q.LIMITS) }, nextText = if (draft.bodyOn) "Next" else "Skip") {
                BodyForm(draft)
            }
            Q.LIMITS -> Ask(step, "Anything that hurts?", sub = "We skip moves that load these. Not medical advice.", next = { go(Q.TRACKS) }) {
                PickList(Limitation.entries, draft.limitations) { l -> Choice(Words.limitation(l), l in draft.limitations, { draft.limitations.toggle(l) }, accent = Kz.colors.danger) }
            }
            Q.TRACKS -> Ask(step, "Train anything else?", sub = "Strength is always in.", next = { go(Q.SCHEDULE) }) {
                PickList(Words.pickableTracks, draft.tracks) { t ->
                    val (title, s) = Words.track(t)
                    Choice(title, t in draft.tracks, { draft.tracks.toggle(t) }, sub = s, accent = Kz.colors.discipline)
                }
            }
            Q.SCHEDULE -> Ask(step, "Your week", next = {
                if (!reminderTouched) reminder = Reminder.daysFor(draft.days).let { reminder.copy(days = it) }
                go(Q.REMINDERS)
            }) {
                Label("Days per week")
                Stepper(draft.days, { draft.days = it }, range = 2..6, unit = "days")
                Gap(Kz.s4)
                Label("Minutes per session")
                Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                    listOf(20, 30, 45, 60).forEach { m ->
                        Box(Modifier.weight(1f)) { Choice("$m", draft.minutes == m, { draft.minutes = m }) }
                    }
                }
                Gap(Kz.s4)
                Label("Most exercises per session")
                Stepper(draft.maxExercises, { draft.maxExercises = it }, range = 3..10)
            }
            Q.REMINDERS -> Ask(step, "Want a nudge?", next = { go(Q.PHOTOS) }, nextText = if (reminder.on) "Next" else "Skip") {
                ReminderPicker(reminder) { reminder = it; reminderTouched = true }
            }
            Q.PHOTOS -> KeyStep(model) { if (model.share.configured) go(Q.SHARE) else startTests() }
            // Opt-in: "Don't share" is picked until the user picks otherwise.
            Q.SHARE -> Ask(step, "Help improve Kasrazen?", sub = "Kasrazen is in beta. Change this any time in You.",
                next = { model.share.on = shareOn; startTests() }) {
                Choice("Share anonymously", shareOn, { shareOn = true })
                Choice("Don't share", !shareOn, { shareOn = false })
                Txt(SHARE_FACTS, Kz.type.body, color = Kz.colors.inkSoft)
            }
            Q.TESTS -> tests?.let { t ->
                TestStep(t, model) {
                    if (disciplineSlots(draft).isEmpty()) {
                        program = t.engine.createProgram(t.placed.toList())
                        go(Q.PATH)
                    } else go(Q.DISCIPLINES)
                }
            }
            Q.DISCIPLINES -> tests?.let { t ->
                DisciplineStep(t.engine, disciplineSlots(draft), disciplines) {
                    program = t.engine.createProgram(t.placed.toList(), disciplines.mapValues { DisciplineStart(it.value) })
                    go(Q.PATH)
                }
            }
            Q.PATH -> {
                val t = tests; val p = program
                if (t != null && p != null) PathStep(model, t.engine, p, draft.name.trim()) { model.finishOnboarding(t.engine.profile, p, reminder) }
            }
        }
    }
}

private fun disciplineSlots(d: Draft) = d.profile().enabledSlots().filter { !it.strength }

private fun <T> MutableList<T>.toggle(x: T) { if (x in this) remove(x) else add(x) }

// ---------------------------------------------------------------- screens

@Composable
private fun Intro(onStart: () -> Unit) = Page(bottom = { HoldButton("Hold to begin", onStart, hint = "Hold") }) {
    Gap(Kz.s7)
    Txt("Kasrazen", Kz.type.display)
    Gap(Kz.s3)
    Txt("Train with what you have. Get a little better each time.", Kz.type.title, color = Kz.colors.inkSoft)
    Gap(Kz.s5)
    Label("About 3 minutes")
}

/** Frame for one question: progress, title, optional line, answers, a Next key at the bottom. */
@Composable
private fun Ask(
    q: Q,
    title: String,
    sub: String? = null,
    next: () -> Unit,
    nextEnabled: Boolean = true,
    nextText: String = "Next",
    content: @Composable () -> Unit,
) = Page(bottom = { KeyButton(nextText, next, Modifier.fillMaxWidth(), accent = Kz.colors.push, enabled = nextEnabled, icon = if (nextText == "Next") Ico.NEXT else null) }) {
    val n = Q.entries.size - 2
    Label("Step ${q.ordinal}/$n")
    Gap(Kz.s2)
    Bar(q.ordinal / n.toFloat(), height = 3.dp)
    Gap(Kz.s6)
    Txt(title, Kz.type.headline)
    if (sub != null) { Gap(Kz.s2); Txt(sub, Kz.type.body, color = Kz.colors.inkSoft) }
    Gap(Kz.s5)
    Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) { content() }
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    Column {
        BasicTextField(
            value, onChange,
            textStyle = Kz.type.display.copy(color = Kz.colors.ink),
            cursorBrush = SolidColor(Kz.colors.ink),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Txt("Name", Kz.type.display, color = Kz.colors.faint)
                    inner()
                }
            },
        )
        Gap(Kz.s2)
        Rule()
    }
}

@Composable
private fun BodyForm(d: Draft) {
    Choice("Use my body details", d.bodyOn, { d.bodyOn = !d.bodyOn })
    if (!d.bodyOn) return
    Gap(Kz.s2)
    Label("Sex")
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
        listOf(Sex.FEMALE to "Female", Sex.MALE to "Male", Sex.UNSPECIFIED to "Skip").forEach { (s, t) ->
            Box(Modifier.weight(1f)) { Choice(t, d.sex == s, { d.sex = s }) }
        }
    }
    Label("Age")
    Stepper(d.age, { d.age = it }, range = 10..95, unit = "yrs", width = 150.dp)
    Label("Height")
    Stepper(d.height, { d.height = it }, range = 120..220, unit = "cm", width = 150.dp)
    Label("Weight")
    Stepper(d.weight, { d.weight = it }, range = 30..200, unit = "kg", width = 150.dp)
}

@Composable
private fun TestStep(t: Tests, model: AppModel, onDone: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val tick = t.bump
    val s = t.search
    if (t.done || s == null) { LaunchedEffect(Unit) { onDone() }; return }
    val ex = s.current
    val profile = t.engine.profile
    val r = Ranges.range(ex, profile)
    var value by remember(ex.id, t.i) { mutableIntStateOf(r.lo) }
    var showVideo by remember(ex.id) { mutableStateOf(false) }
    val hold = ex.metric == Metric.HOLD || ex.metric == Metric.HOLD_PER_SIDE
    Page(bottom = {
        KeyButton("That's my max", { t.record(value) }, Modifier.fillMaxWidth(), accent = Kz.colors.push, icon = Ico.CHECK)
        TextAction(if (hold) "Can't hold it at all" else "Can't do one", { t.record(0) }, Modifier.align(Alignment.CenterHorizontally))
    }) {
        Label("Test ${t.i + 1}/${t.slots.size}", Words.slot(s.slot))
        Gap(Kz.s2)
        Bar((t.i) / t.slots.size.toFloat(), height = 3.dp, color = Kz.colors.accent(ex.family))
        Gap(Kz.s5)
        t.note?.let { Txt(it, Kz.type.bodyStrong, color = Kz.colors.inkSoft); Gap(Kz.s2) }
        Row(verticalAlignment = Alignment.CenterVertically) { FamilyMark(ex.family); Label(Words.tier(ex.tier)) }
        Txt(ex.name, Kz.type.headline)
        Gap(Kz.s2)
        Txt(if (hold) "Longest clean hold" else "Most clean reps in a row", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s4)
        ex.cues.take(3).forEach { Txt("— $it", Kz.type.body) }
        Gap(Kz.s2)
        if (showVideo) {
            var vid by remember(ex.id) { mutableStateOf(false) }
            if (vid && ex.video != null) { ExerciseVideo(ex.video!!); TextAction("Back to the 3D figure", { vid = false }) }
            else FigureDemo(ex, extra = { if (ex.video != null) IconAction(Ico.VIDEO, "Watch a video instead", { vid = true }) })
        } else TextAction("Show me how", { showVideo = true })
        Gap(Kz.s5)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Stepper(value, { value = it }, range = 0..300, unit = SessionRun.unit(ex), width = 150.dp, step = if (hold) 5 else 1)
        }
        Gap(Kz.s3)
        Txt("Not sure? Do a set and count.", Kz.type.label, color = Kz.colors.inkSoft, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun DisciplineStep(engine: Kasrazen, slots: List<Slot>, picks: MutableMap<Slot, Int>, onDone: () -> Unit) {
    var i by rememberSaveable { mutableIntStateOf(0) }
    val slot = slots.getOrNull(i) ?: run { LaunchedEffect(Unit) { onDone() }; return }
    val ladder = remember(slot) { engine.disciplineLadder(slot) }
    if (ladder.isEmpty()) { LaunchedEffect(slot) { i++ }; return }
    // Five evenly spaced steps are enough to place someone; the engine adjusts from there.
    val options = remember(ladder) { (0..4).map { (it * ladder.lastIndex) / 4 }.distinct() }
    val chosen = picks[slot] ?: 0
    Page(bottom = {
        KeyButton("Next", { if (i + 1 >= slots.size) onDone() else i++ }, Modifier.fillMaxWidth(), accent = Kz.colors.push, icon = Ico.NEXT)
    }) {
        Label("Path ${i + 1}/${slots.size}", Words.slot(slot))
        Gap(Kz.s6)
        Txt("${Words.slot(slot)}: where are you at?", Kz.type.headline)
        Gap(Kz.s2)
        Txt("The hardest you can do today", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s5)
        Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) {
            options.forEachIndexed { n, idx ->
                Choice(ladder[idx].name, chosen == idx, { picks[slot] = idx }, sub = if (n == 0) "Start here" else "Step ${idx + 1} of ${ladder.size}", accent = Kz.colors.discipline)
            }
        }
    }
}

@Composable
private fun PathStep(model: AppModel, engine: Kasrazen, program: ProgramState, name: String, onBegin: () -> Unit) {
    val status = remember(program) { engine.status(program, 0) }
    Page(bottom = { HoldButton("Hold to start", onBegin) }) {
        Gap(Kz.s5)
        Txt(if (name.isNotEmpty()) "Your start, $name" else "Your start", Kz.type.headline)
        Gap(Kz.s4)
        Row(verticalAlignment = Alignment.Bottom) {
            Txt(status.rank.name, Kz.type.giant.copy(fontSize = Kz.type.giant.fontSize * 0.6f))
            Column(Modifier.padding(start = Kz.s4, bottom = Kz.s3)) {
                Label("Starting rank")
            }
        }
        Gap(Kz.s5)
        Rule()
        program.slots.values.sortedBy { it.slot.ordinal }.forEach { s ->
            val ex = model.catalog.ex(s.exerciseId)
            Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                FamilyMark(ex.family)
                Column(Modifier.weight(1f)) {
                    Label(Words.slot(s.slot))
                    Txt(ex.name, Kz.type.bodyStrong)
                }
                Label(Words.tier(ex.tier))
            }
            Rule()
        }
        val notes = engine.personalNotes()
        if (notes.isNotEmpty()) {
            Gap(Kz.s5)
            Label("Tweaked for you")
            Gap(Kz.s2)
            notes.forEach { Txt("— $it", Kz.type.body, color = Kz.colors.inkSoft); Gap(Kz.s1) }
        }
    }
}

/**
 * The user's own Gemini key, right at the start: get one (AI Studio opens), paste it, and Save tests it with Google
 * before moving on. Skip keeps the phone's own recognizer; the key can be added later in You.
 */
@Composable
private fun KeyStep(model: AppModel, onDone: () -> Unit) {
    val keys = model.fuel.keys
    val ctx = LocalContext.current
    val clip = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    fun save() {
        Cloud.keyProblem(text)?.let { note = it; return }
        keys.set(text); keys.enabled = true; testing = true; note = null
        scope.launch {
            try { model.fuel.testCloud(); onDone() }
            catch (e: CloudError) {
                // A key that doesn't work isn't kept: the user fixes it here or skips.
                note = "${e.message} Pasted key: ${Cloud.cleanKey(text).length} characters."
                keys.clear(); keys.enabled = false
            } finally { testing = false }
        }
    }
    Ask(Q.PHOTOS, "Read plates with Gemini?", sub = "Optional. Without a key, the phone reads plates itself.",
        next = { if (text.isBlank()) onDone() else save() }, nextEnabled = !testing,
        nextText = when { testing -> "Testing…"; text.isBlank() -> "Skip"; else -> "Save key" }) {
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            KeyButton("Get a free key", {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, Modifier.weight(1f), height = 48.dp)
            KeyButton("Paste", { scope.launch { clip.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.let { text = it; note = null } } }, Modifier.weight(1f), height = 48.dp)
        }
        Field("API key", text, { text = it; note = null }, number = false, max = 300)
        note?.let { Txt(it, Kz.type.body, color = Kz.colors.danger) }
        Txt("Photos go to Google. Free keys let Google use them.", Kz.type.body, color = Kz.colors.inkSoft)
        if (text.isNotBlank() && !testing) TextAction("Skip for now", onDone)
    }
}
