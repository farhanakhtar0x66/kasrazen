package app.kasrazen.feature.onboarding

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kasrazen.AppModel
import app.kasrazen.data.Reminder
import app.kasrazen.engine.DisciplineStart
import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.feature.fuel.Field
import app.kasrazen.feature.you.EquipmentPicks
import app.kasrazen.feature.you.ReminderPicker
import app.kasrazen.feature.you.SHARE_FACTS
import app.kasrazen.feel.feel
import app.kasrazen.fuel.Cloud
import app.kasrazen.fuel.CloudError
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.kit.Crest
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Moonlight
import app.kasrazen.ui.kit.NightInk
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.PickList
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.*
import app.kasrazen.ui.theme.inscription
import app.kasrazen.ui.theme.KasrazenTheme
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.ui.theme.poster
import kotlinx.coroutines.launch

private val OnboardingSaver = Saver<OnboardingSnapshot, String>(
    save = { OnboardingCodec.encode(it) },
    restore = { OnboardingCodec.decode(it) },
)

private fun <T> List<T>.toggled(x: T): List<T> = if (x in this) this - x else this + x

@Composable
fun Onboarding(model: AppModel, onCover: (Boolean) -> Unit) {
    var rawSnapshot by rememberSaveable(stateSaver = OnboardingSaver) { mutableStateOf(OnboardingSnapshot()) }
    val recovered = remember(rawSnapshot, model.catalog, model.share.configured) {
        OnboardingCodec.recover(rawSnapshot, model.catalog, model.share.configured)
    }
    val snap = recovered.snapshot
    androidx.compose.runtime.SideEffect { onCover(snap.step == OnboardingStep.INTRO) }
    LaunchedEffect(snap) {
        if (snap != rawSnapshot) rawSnapshot = snap
    }
    val f = feel

    fun update(transform: (OnboardingSnapshot) -> OnboardingSnapshot) {
        rawSnapshot = transform(rawSnapshot)
    }
    fun go(to: OnboardingStep, transform: (OnboardingSnapshot) -> OnboardingSnapshot = { it }) {
        f?.tick(0.5f)
        update { transform(it).copy(step = to) }
    }
    fun back() {
        val prev = OnboardingStep.entries.getOrNull(snap.step.ordinal - 1) ?: return
        // Tests and paths are re-run from the start rather than half-undone.
        val target = when {
            prev == OnboardingStep.TESTS || prev == OnboardingStep.DISCIPLINES -> OnboardingStep.SCHEDULE
            prev == OnboardingStep.SHARE && !model.share.configured -> OnboardingStep.PHOTOS
            else -> prev
        }
        update {
            if (target < OnboardingStep.TESTS) {
                it.copy(step = target, testIndex = 0, placed = emptyList(), currentPickId = null, disciplineIndex = 0)
            } else {
                it.copy(step = target)
            }
        }
    }
    BackHandler(enabled = snap.step != OnboardingStep.INTRO) { back() }
    fun startTests() {
        go(OnboardingStep.TESTS) {
            it.copy(testIndex = 0, placed = emptyList(), currentPickId = null, disciplineIndex = 0)
        }
    }

    AnimatedContent(
        targetState = snap.step,
        transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(260)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(220)) { -it / 5 * dir } + fadeOut(tween(160)))
        },
        label = "onboarding",
    ) { step ->
        when (step) {
            OnboardingStep.INTRO -> Intro { go(OnboardingStep.NAME) }
            OnboardingStep.NAME -> Ask(step, "Choose your player name", next = { go(OnboardingStep.GOAL) }, nextEnabled = snap.name.isNotBlank()) {
                NameField(snap.name, { v -> update { it.copy(name = v.take(24)) } }) { if (snap.name.isNotBlank()) go(OnboardingStep.GOAL) }
            }
            OnboardingStep.GOAL -> Ask(step, "What do you want most?", next = { go(OnboardingStep.EXPERIENCE) }, nextEnabled = snap.goal != null) {
                Goal.entries.forEach { g ->
                    val (t, s) = Words.goal(g)
                    Choice(t, snap.goal == g, { update { it.copy(goal = g) } }, sub = s)
                }
            }
            OnboardingStep.EXPERIENCE -> Ask(step, "How much have you trained?", next = { go(OnboardingStep.EQUIPMENT) }, nextEnabled = snap.experience != null) {
                Experience.entries.forEach { e ->
                    val (t, s) = Words.experience(e)
                    Choice(t, snap.experience == e, { update { it.copy(experience = e) } }, sub = s)
                }
            }
            OnboardingStep.EQUIPMENT -> Ask(step, "What do you have?", sub = "A floor and a wall are enough.", next = { go(OnboardingStep.BODY) }) {
                EquipmentPicks(snap.equipment) { selection ->
                    update { it.copy(equipment = selection) }
                }
            }
            OnboardingStep.BODY -> Ask(step, "About your body", sub = "Optional.",
                next = { go(OnboardingStep.LIMITS) }, nextText = if (snap.bodyOn) "Next" else "Skip") {
                BodyForm(snap, ::update)
            }
            OnboardingStep.LIMITS -> Ask(step, "Anything that hurts?", sub = "We skip moves that load these. Not medical advice.", next = { go(OnboardingStep.TRACKS) }) {
                PickList(Limitation.entries, snap.limitations) { l ->
                    Choice(Words.limitation(l), l in snap.limitations, { update { it.copy(limitations = it.limitations.toggled(l)) } }, accent = Kz.colors.danger)
                }
            }
            OnboardingStep.TRACKS -> Ask(step, "Train anything else?", sub = "Strength is always in.", next = { go(OnboardingStep.SCHEDULE) }) {
                PickList(Words.pickableTracks, snap.tracks) { t ->
                    val (title, s) = Words.track(t)
                    Choice(title, t in snap.tracks, { update { it.copy(tracks = it.tracks.toggled(t)) } }, sub = s)
                }
            }
            OnboardingStep.SCHEDULE -> Ask(step, "Your week", next = {
                go(OnboardingStep.REMINDERS) {
                    if (!it.reminderTouched) it.copy(reminder = it.reminder.copy(days = Reminder.daysFor(it.days))) else it
                }
            }) {
                Label("Days per week")
                Stepper(snap.days, { v -> update { it.copy(days = v) } }, range = 2..6, unit = "days")
                Gap(Kz.s4)
                Label("Minutes per session")
                Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                    OnboardingSnapshot.ALLOWED_MINUTES.forEach { m ->
                        KeyButton("$m", { update { it.copy(minutes = m) } }, Modifier.weight(1f), accent = if (snap.minutes == m) Kz.colors.band else null, description = "$m minutes")
                    }
                }
                Gap(Kz.s4)
                Label("Most exercises per session")
                Stepper(snap.maxExercises, { v -> update { it.copy(maxExercises = v) } }, range = 3..10)
            }
            OnboardingStep.REMINDERS -> Ask(step, "Want a nudge?", next = { go(OnboardingStep.PHOTOS) }, nextText = if (snap.reminder.on) "Next" else "Skip") {
                ReminderPicker(snap.reminder) { r -> update { it.copy(reminder = r, reminderTouched = true) } }
            }
            OnboardingStep.PHOTOS -> KeyStep(model) { if (model.share.configured) go(OnboardingStep.SHARE) else startTests() }
            // Opt-in: "Don't share" is picked until the user picks otherwise.
            OnboardingStep.SHARE -> Ask(step, "Help improve Kasrazen?", sub = "Kasrazen is in beta. Change this any time in Player.",
                next = { model.share.on = snap.shareOn; startTests() }) {
                Choice("Share anonymously", snap.shareOn, { update { it.copy(shareOn = true) } })
                Choice("Don't share", !snap.shareOn, { update { it.copy(shareOn = false) } })
                Txt(SHARE_FACTS, Kz.type.body, color = Kz.colors.inkSoft)
            }
            OnboardingStep.TESTS -> PickStep(
                engine = recovered.engine,
                slots = recovered.testSlots,
                index = snap.testIndex,
                currentPickId = snap.currentPickId,
                onPick = { id -> update { it.copy(currentPickId = id) } },
                onAdvance = { slot, exerciseId ->
                    val nextPlaced = snap.placed.filterNot { it.slot == slot } + listOfNotNull(recovered.engine.placeByPick(slot, exerciseId))
                    val nextIndex = snap.testIndex + 1
                    if (nextIndex >= recovered.testSlots.size) {
                        val nextStep = if (recovered.disciplineSlots.isEmpty()) OnboardingStep.PATH else OnboardingStep.DISCIPLINES
                        go(nextStep) { it.copy(placed = nextPlaced, testIndex = nextIndex, currentPickId = null, disciplineIndex = 0) }
                    } else {
                        update { it.copy(placed = nextPlaced, testIndex = nextIndex, currentPickId = null) }
                    }
                },
                onSkipEmpty = {
                    val nextStep = if (recovered.disciplineSlots.isEmpty()) OnboardingStep.PATH else OnboardingStep.DISCIPLINES
                    go(nextStep) { it.copy(currentPickId = null, disciplineIndex = 0) }
                },
            )
            OnboardingStep.DISCIPLINES -> DisciplineStep(
                engine = recovered.engine,
                slots = recovered.disciplineSlots,
                index = snap.disciplineIndex,
                picks = snap.disciplinePicks,
                onPick = { slot, idx -> update { it.copy(disciplinePicks = it.disciplinePicks + (slot to idx)) } },
                onNext = {
                    if (snap.disciplineIndex + 1 >= recovered.disciplineSlots.size) {
                        go(OnboardingStep.PATH)
                    } else {
                        update { it.copy(disciplineIndex = it.disciplineIndex + 1) }
                    }
                },
                onSkipEmpty = { go(OnboardingStep.PATH) },
            )
            OnboardingStep.PATH -> {
                val p = recovered.program ?: recovered.engine.createProgram(
                    snap.placed,
                    snap.disciplinePicks.mapValues { DisciplineStart(it.value) },
                )
                PathStep(model, recovered.engine, p, snap.name.trim()) {
                    model.finishOnboarding(recovered.engine.profile, p, snap.reminder)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- screens

@Composable
private fun Intro(onStart: () -> Unit) {
    KasrazenTheme(dark = true) {
        BoxWithConstraints(Modifier.fillMaxSize().vault(true).statusBarsPadding().navigationBarsPadding()) {
            val height = maxHeight
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height)
                .padding(horizontal = 22.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("KASRAZEN", inscription(15, .32f), color = Moonlight)
                Spacer(Modifier.weight(1f))
                Gap(40.dp)
                Reveal {
                    Column(Modifier.widthIn(max = 460.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        NoticeMark(Modifier.size(86.dp))
                        Gap(18.dp)
                        SystemWindow(prominent = true) {
                            Gap(10.dp)
                            SealTitle("Notification", size = 19)
                            Gap(28.dp)
                            Txt("You’ve been invited to become a Player.", Kz.type.title.copy(fontSize = 23.sp, lineHeight = 31.sp),
                                Modifier.fillMaxWidth(), align = TextAlign.Center)
                            Gap(16.dp)
                            Txt("Your first quest will match your strength, equipment and time.", Kz.type.body,
                                Modifier.fillMaxWidth().padding(horizontal = 4.dp), align = TextAlign.Center, color = Moonlight)
                            Gap(30.dp)
                            KeyButton("Accept invitation", onStart, Modifier.fillMaxWidth(), accent = Kz.colors.band)
                            Gap(10.dp)
                        }
                    }
                }
                Gap(20.dp)
                Txt("Player setup takes about 3 minutes", Kz.type.label, color = Kz.colors.inkSoft)
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Frame for one question: progress, title, optional line, answers, a Next key at the bottom. */
@Composable
private fun Ask(
    q: OnboardingStep,
    title: String,
    sub: String? = null,
    next: () -> Unit,
    nextEnabled: Boolean = true,
    nextText: String = "Next",
    content: @Composable () -> Unit,
) = Page(bottom = { KeyButton(nextText, next, Modifier.fillMaxWidth(), accent = Kz.colors.primary, enabled = nextEnabled, icon = if (nextText == "Next") Ico.NEXT else null) }) {
    val n = OnboardingStep.entries.size - 2
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(Ico.BACK, "Previous question", { back?.onBackPressed() })
        Bar(q.ordinal / n.toFloat(), Modifier.weight(1f).padding(start = Kz.s2), height = 5.dp, color = Kz.colors.arc)
        Label("${q.ordinal} of $n", modifier = Modifier.padding(start = Kz.s3))
    }
    Gap(22.dp)
    SealTitle("Player setup", size = 17)
    Gap(24.dp)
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
            modifier = Modifier.fillMaxWidth().systemWindow(Kz.colors.isDark).padding(20.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Txt("Player name", Kz.type.headline, color = Kz.colors.inkSoft)
                    inner()
                }
            },
        )
    }
}

@Composable
private fun BodyForm(d: OnboardingSnapshot, update: ((OnboardingSnapshot) -> OnboardingSnapshot) -> Unit) {
    Choice("Use my body details", d.bodyOn, { update { it.copy(bodyOn = !it.bodyOn) } })
    if (!d.bodyOn) return
    Gap(Kz.s2)
    Label("Sex")
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
        listOf(Sex.FEMALE to "Female", Sex.MALE to "Male", Sex.UNSPECIFIED to "Skip").forEach { (s, t) ->
            Box(Modifier.weight(1f)) { Choice(t, d.sex == s, { update { it.copy(sex = s) } }) }
        }
    }
    Label("Age")
    Stepper(d.age, { v -> update { it.copy(age = v) } }, range = 10..95, unit = "yrs", width = 150.dp)
    Label("Height")
    Stepper(d.height, { v -> update { it.copy(height = v, weight = it.weight.coerceIn(Body.weights(v))) } }, range = 120..220, unit = "cm", width = 150.dp)
    Label("Weight")
    Stepper(d.weight, { v -> update { it.copy(weight = v) } }, range = Body.weights(d.height), unit = "kg", width = 150.dp)
}

/**
 * Placement by a tap: for each movement, five steps of its ladder with their figures, and the user taps the hardest
 * they can do for about five clean reps (or a 20-second hold). No max sets in onboarding: the first week's sessions
 * correct the start from what's actually logged. The engine's experience-based start is picked to begin with.
 */
@Composable
private fun PickStep(
    engine: Kasrazen,
    slots: List<Slot>,
    index: Int,
    currentPickId: String?,
    onPick: (String) -> Unit,
    onAdvance: (Slot, String) -> Unit,
    onSkipEmpty: () -> Unit,
) {
    val slot = slots.getOrNull(index) ?: run { LaunchedEffect(Unit) { onSkipEmpty() }; return }
    val ladder = remember(engine, slot) { engine.disciplineLadder(slot) }
    if (ladder.isEmpty()) { LaunchedEffect(slot) { onSkipEmpty() }; return }
    // Denser at the easy end, where beginners actually are: steps at 0, 10, 22, 40 and 65 % of the ladder.
    val options = remember(ladder) { listOf(0f, 0.10f, 0.22f, 0.40f, 0.65f).map { (it * ladder.lastIndex).toInt() }.distinct() }
    val start = remember(engine, slot) { engine.suggestedStart(slot)?.id }
    val chosen = remember(options, ladder, currentPickId, start) {
        val savedIdx = currentPickId?.let { id -> options.firstOrNull { ladder[it].id == id } }
        savedIdx ?: options.minByOrNull { kotlin.math.abs(it - ladder.indexOfFirst { e -> e.id == start }.coerceAtLeast(0)) } ?: 0
    }
    val c = Kz.colors
    Page(bottom = {
        KeyButton("Next", {
            onAdvance(slot, ladder[chosen].id)
        }, Modifier.fillMaxWidth(), accent = c.primary, icon = Ico.NEXT)
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Bar((index + 1) / slots.size.toFloat(), Modifier.weight(1f), height = 4.dp, color = c.band)
            Label("${index + 1} of ${slots.size}", modifier = Modifier.padding(start = Kz.s3))
        }
        Gap(Kz.s5)
        Txt("${Words.slot(slot)}: what can you do?", Kz.type.headline)
        Gap(Kz.s1)
        Txt("Tap the hardest one you can do 5 clean reps of, or hold for 20 seconds.", Kz.type.body, color = c.inkSoft)
        Gap(Kz.s4)
        Column(verticalArrangement = Arrangement.spacedBy(Kz.s2)) {
            options.forEach { idx ->
                val ex = ladder[idx]
                val on = idx == chosen
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(Kz.radius)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(if (on) c.band else c.key)
                        .clickable(role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(ex.id) }
                        .padding(Kz.s3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.kasrazen.feature.figure.FigureStill(ex, Modifier.size(56.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(Kz.signRadius)).background(if (on) c.key.copy(alpha = 0.6f) else c.paper))
                    Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
                        Txt(ex.name, Kz.type.bodyStrong, color = if (on) c.onBand else c.ink, maxLines = 2)
                        Txt(if (idx == 0) "Start here" else "Step ${idx + 1} of ${ladder.size}", Kz.type.label, color = if (on) c.onBand.copy(alpha = 0.7f) else c.inkSoft)
                    }
                    if (on) Icon(Ico.CHECK, tint = c.onBand)
                }
            }
        }
        Gap(Kz.s3)
        Txt("Not sure? Pick lower. The plan moves you up after your first sessions.", Kz.type.label, color = c.inkSoft)
    }
}

@Composable
private fun DisciplineStep(
    engine: Kasrazen,
    slots: List<Slot>,
    index: Int,
    picks: Map<Slot, Int>,
    onPick: (Slot, Int) -> Unit,
    onNext: () -> Unit,
    onSkipEmpty: () -> Unit,
) {
    val slot = slots.getOrNull(index) ?: run { LaunchedEffect(Unit) { onSkipEmpty() }; return }
    val ladder = remember(engine, slot) { engine.disciplineLadder(slot) }
    if (ladder.isEmpty()) { LaunchedEffect(slot) { onNext() }; return }
    // Five evenly spaced steps are enough to place someone; the engine adjusts from there.
    val options = remember(ladder) { (0..4).map { (it * ladder.lastIndex) / 4 }.distinct() }
    val chosen = picks[slot]?.coerceIn(0, ladder.lastIndex) ?: 0
    Page(bottom = {
        KeyButton("Next", onNext, Modifier.fillMaxWidth(), accent = Kz.colors.primary, icon = Ico.NEXT)
    }) {
        Label("Path ${index + 1}/${slots.size}", Words.slot(slot))
        Gap(Kz.s6)
        Txt("${Words.slot(slot)}: where are you at?", Kz.type.headline)
        Gap(Kz.s2)
        Txt("The hardest you can do today", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s5)
        Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) {
            options.forEachIndexed { n, idx ->
                Choice(ladder[idx].name, chosen == idx, { onPick(slot, idx) }, sub = if (n == 0) "Start here" else "Step ${idx + 1} of ${ladder.size}")
            }
        }
    }
}

@Composable
private fun PathStep(model: AppModel, engine: Kasrazen, program: ProgramState, name: String, onBegin: () -> Unit) {
    val status = remember(program) { engine.status(program, 0) }
    var explain by remember { mutableStateOf(false) }
    Box {
        Page(bottom = { KeyButton("Open daily quest", onBegin, Modifier.fillMaxWidth(), accent = Kz.colors.band, icon = Ico.NEXT) }) {
            val c = Kz.colors
            SealTitle("Rank assigned")
            Gap(Kz.s4)
            app.kasrazen.ui.kit.PlayerCard(name, status, true) { explain = true }
            Gap(Kz.s3)
            Txt("Harder moves raise your rank. Logged sets earn XP toward your next level.", Kz.type.body, color = c.inkSoft)
            Gap(Kz.s4)
            Column(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(Kz.radius)).background(c.key)) {
                program.slots.values.sortedBy { it.slot.ordinal }.forEachIndexed { i, s ->
                    val ex = model.catalog.ex(s.exerciseId)
                    if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 80.dp).height(1.dp).background(c.line))
                    Row(Modifier.fillMaxWidth().padding(horizontal = Kz.s4, vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                        app.kasrazen.feature.figure.FigureStill(ex, Modifier.size(48.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(Kz.signRadius)).background(c.paper))
                        Column(Modifier.weight(1f).padding(start = Kz.s3)) {
                            Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                            Row(verticalAlignment = Alignment.CenterVertically) { FamilyMark(ex.family); Label(Words.slot(s.slot), Words.tier(ex.tier)) }
                        }
                    }
                }
            }
            val notes = engine.personalNotes()
            if (notes.isNotEmpty()) {
                Gap(Kz.s5)
                Label("Tweaked for you")
                Gap(Kz.s2)
                notes.forEach { Txt("— $it", Kz.type.body, color = Kz.colors.inkSoft); Gap(Kz.s1) }
            }
        }
        app.kasrazen.feature.path.RankSheet(explain, status, engine.rankGoal(program), isEstimate = true) { explain = false }
    }
}

/**
 * The user's own Gemini key, right at the start: get one (AI Studio opens), paste it, and Save tests it with Google
 * before moving on. Skip keeps the phone's own recognizer; the key can be added later in Player.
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
    Ask(OnboardingStep.PHOTOS, "Read plates with Gemini?", sub = "Optional. Without a key, the phone reads plates itself.",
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
