package app.kasrazen.feature.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.data.Reminder
import app.kasrazen.data.Reminders
import app.kasrazen.engine.DisciplineStart
import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.feature.figure.AthleteLoop
import app.kasrazen.feature.figure.AthletePreview
import app.kasrazen.feature.figure.FigureStill
import app.kasrazen.feature.figure.LocalBody
import app.kasrazen.feature.session.targetsText
import app.kasrazen.feature.you.EquipmentPicks
import app.kasrazen.feature.you.SHARE_FACTS
import app.kasrazen.feature.you.Toggle
import app.kasrazen.feel.feel
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.LightBars
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.NumberSlider
import app.kasrazen.ui.kit.OnCardSoft
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.PickList
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Segmented
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look
import app.kasrazen.ui.theme.Txt

private val OnboardingSaver = Saver<OnboardingSnapshot, String>(
    save = { OnboardingCodec.encode(it) },
    restore = { OnboardingCodec.decode(it) },
)

private fun <T> List<T>.toggled(x: T): List<T> = if (x in this) this - x else this + x

/** The first minute: a few questions, each on its own page, then the plan they make. */
@Composable
fun Onboarding(model: AppModel) {
    var rawSnapshot by rememberSaveable(stateSaver = OnboardingSaver) { mutableStateOf(OnboardingSnapshot()) }
    val recovered = remember(rawSnapshot, model.catalog, model.share.configured) {
        OnboardingCodec.recover(rawSnapshot, model.catalog, model.share.configured)
    }
    val snap = recovered.snapshot
    LaunchedEffect(snap) {
        if (snap != rawSnapshot) rawSnapshot = snap
    }
    val f = feel
    val still = Kz.reduceMotion

    fun update(transform: (OnboardingSnapshot) -> OnboardingSnapshot) { rawSnapshot = transform(rawSnapshot) }
    /** To the next question after [change] is applied, since an answer can add or drop one. */
    fun next(change: (OnboardingSnapshot) -> OnboardingSnapshot = { it }) {
        f?.tick(0.5f)
        update { old ->
            val s = change(old)
            val to = s.after(model.share.configured)
            val fresh = if (to == OnboardingStep.TESTS) s.copy(testIndex = 0, placed = emptyList(), currentPickId = null) else s
            // Someone new starts on the engine's easy step for every movement.
            val placed = if (s.experience == Experience.NEW && to >= OnboardingStep.TESTS) model.engineFor(s.profile()).let { k -> k.testSlots().mapNotNull { slot -> k.suggestedStart(slot)?.let { k.placeByPick(slot, it.id) } } } else fresh.placed
            fresh.copy(step = to, placed = placed, disciplineIndex = 0)
        }
    }
    BackHandler(enabled = snap.step != OnboardingStep.INTRO) { update { snap.back(model.share.configured, recovered.disciplineSlots.size) } }
    val flow = snap.flow(model.share.configured)
    fun progress(step: OnboardingStep) = flow.indexOf(step).coerceAtLeast(0) / (flow.size - 1f)

    // The pictures show the body just described.
    CompositionLocalProvider(LocalBody provides snap.profile().body) {
    AnimatedContent(
        targetState = snap.step,
        transitionSpec = {
            val dir = if (flow.indexOf(targetState) > flow.indexOf(initialState)) 1 else -1
            if (still) EnterTransition.None togetherWith ExitTransition.None
            else (slideInHorizontally(tween(260)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(220)) { -it / 5 * dir } + fadeOut(tween(160)))
        },
        label = "onboarding",
    ) { step ->
        when (step) {
            OnboardingStep.INTRO -> Intro(model) { next() }
            OnboardingStep.GOAL -> Ask(progress(step), "What do you want most?", next = { next() }, nextEnabled = snap.goal != null) {
                Goal.entries.forEach { g ->
                    val (t, s) = Words.goal(g)
                    Choice(t, snap.goal == g, { update { it.copy(goal = g) } }, sub = s)
                }
            }
            OnboardingStep.EXPERIENCE -> Ask(progress(step), "How much have you trained?", next = { next() }, nextEnabled = snap.experience != null) {
                Experience.entries.forEach { e ->
                    val (t, s) = Words.experience(e)
                    Choice(t, snap.experience == e, { update { it.copy(experience = e) } }, sub = s)
                }
            }
            OnboardingStep.EQUIPMENT -> Ask(progress(step), "What do you have?", sub = "A floor and a wall are enough.", next = { next() }) {
                EquipmentPicks(snap.equipment) { selection -> update { it.copy(equipment = selection) } }
            }
            OnboardingStep.LIMITS -> Ask(progress(step), "Does anything hurt?", sub = "Moves that load it stay out of your plan.", next = { next() }, nextText = if (snap.limitations.isEmpty()) "Nothing hurts" else "Next") {
                PickList(Limitation.entries, snap.limitations) { l ->
                    Choice(Words.limitation(l), l in snap.limitations, { update { it.copy(limitations = it.limitations.toggled(l)) } })
                }
            }
            OnboardingStep.BODY -> Ask(progress(step), "Your body", sub = "It shapes your athlete, a safe start and your food targets.",
                next = { next { it.copy(bodyOn = true) } }, skip = { next { it.copy(bodyOn = false) } }) { BodyForm(snap, ::update) }
            OnboardingStep.SCHEDULE -> Ask(progress(step), "Your week", next = {
                next { it.copy(reminder = it.reminder.copy(days = Reminder.daysFor(it.days))) }
            }) { Schedule(snap, ::update) }
            OnboardingStep.TRACKS -> Ask(progress(step), "Train anything else?", sub = "Strength is always in. You can add these later.", next = { next() }, nextText = if (snap.tracks.isEmpty()) "Just strength" else "Next") {
                PickList(Words.pickableTracks, snap.tracks) { t ->
                    val (title, s) = Words.track(t)
                    Choice(title, t in snap.tracks, { update { it.copy(tracks = it.tracks.toggled(t)) } }, sub = s)
                }
            }
            // Opt-in: "Don't share" is picked until the user picks otherwise.
            OnboardingStep.SHARE -> Ask(progress(step), "Help improve Kasrazen?", sub = "You can change this any time in Settings.",
                next = { model.share.on = snap.shareOn; next() }) {
                Choice("Don't share", !snap.shareOn, { update { it.copy(shareOn = false) } })
                Choice("Share anonymously", snap.shareOn, { update { it.copy(shareOn = true) } })
                Txt(SHARE_FACTS, Kz.type.body, color = Kz.colors.inkSoft)
            }
            OnboardingStep.TESTS -> PickStep(
                engine = recovered.engine,
                slots = recovered.testSlots,
                index = snap.testIndex,
                progress = progress(step),
                currentPickId = snap.currentPickId,
                onPick = { id -> update { it.copy(currentPickId = id) } },
                onAdvance = { slot, exerciseId ->
                    val placed = snap.placed.filterNot { it.slot == slot } + listOfNotNull(recovered.engine.placeByPick(slot, exerciseId))
                    if (snap.testIndex + 1 >= recovered.testSlots.size) next { it.copy(placed = placed, testIndex = snap.testIndex + 1, currentPickId = null) }
                    else update { it.copy(placed = placed, testIndex = snap.testIndex + 1, currentPickId = null) }
                },
                onSkipEmpty = { next { it.copy(currentPickId = null) } },
            )
            OnboardingStep.DISCIPLINES -> DisciplineStep(
                engine = recovered.engine,
                slots = recovered.disciplineSlots,
                index = snap.disciplineIndex,
                progress = progress(step),
                picks = snap.disciplinePicks,
                onPick = { slot, idx -> update { it.copy(disciplinePicks = it.disciplinePicks + (slot to idx)) } },
                onNext = {
                    if (snap.disciplineIndex + 1 >= recovered.disciplineSlots.size) next()
                    else update { it.copy(disciplineIndex = it.disciplineIndex + 1) }
                },
                onSkipEmpty = { next() },
            )
            OnboardingStep.PATH -> {
                val p = recovered.program ?: recovered.engine.createProgram(
                    snap.placed,
                    snap.disciplinePicks.mapValues { DisciplineStart(it.value) },
                )
                PlanStep(model, recovered.engine, p) { model.finishOnboarding(recovered.engine.profile, p, snap.reminder) }
            }
            // Asked in Settings now. A draft saved on one of these by an older version moves on.
            OnboardingStep.NAME, OnboardingStep.REMINDERS, OnboardingStep.PHOTOS -> LaunchedEffect(Unit) { next() }
        }
    }
    }
}

// ---------------------------------------------------------------- screens

/** The cover: the athlete at work, one promise, one button. */
@Composable
private fun Intro(model: AppModel, onStart: () -> Unit) {
    LightBars()
    val look = Look.current
    BoxWithConstraints(Modifier.fillMaxSize().background(look.card)) {
        val stage = maxHeight * .62f
        Box(Modifier.fillMaxWidth().height(stage)) {
            model.catalog.exercises["pushup"]?.let { AthleteLoop(it, playing = true, Modifier.fillMaxSize()) }
            Txt("Kasrazen", Anek.title, Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = Kz.s4), color = Color.White)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Txt("Get strong at home", Anek.title.copy(fontSize = Anek.title.fontSize * 1.4f, lineHeight = Anek.title.lineHeight * 1.35f), Modifier.semantics { heading() }, color = Color.White)
            Gap(Kz.s2)
            Txt("A plan that fits your body, your room and your day. It changes with every set you log.", Kz.type.body, color = OnCardSoft)
            Gap(Kz.s5)
            KeyButton("Make my plan", onStart, Modifier.fillMaxWidth(), accent = look.red, height = 64.dp)
            Gap(Kz.s3)
            Txt("About a minute. Free, no account, no ads.", Kz.type.label, Modifier.fillMaxWidth(), color = OnCardSoft, align = TextAlign.Center)
        }
    }
}

/** Frame for one question: back, progress, the question, its answers, and Next under the thumb. */
@Composable
private fun Ask(
    progress: Float,
    title: String,
    sub: String? = null,
    next: () -> Unit,
    nextEnabled: Boolean = true,
    nextText: String = "Next",
    skip: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    Page(topInset = false, band = {
        Row(Modifier.fillMaxWidth().background(Kz.colors.paper).statusBarsPadding().height(64.dp).padding(start = Kz.s1, end = Kz.s4), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Ico.BACK, "Previous question", { back?.onBackPressed() })
            Bar(progress, Modifier.weight(1f).padding(start = Kz.s2))
            Box(Modifier.width(56.dp))
        }
    }, bottom = {
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
            if (skip != null) KeyButton("Skip", skip, Modifier.weight(1f), height = 60.dp)
            KeyButton(nextText, next, Modifier.weight(if (skip != null) 2f else 1f), accent = Kz.colors.primary, enabled = nextEnabled, height = 60.dp)
        }
    }) {
        Txt(title, Kz.type.headline, Modifier.semantics { heading() })
        if (sub != null) { Gap(Kz.s1); Txt(sub, Kz.type.body, color = Kz.colors.inkSoft) }
        Gap(Kz.s5)
        Column(verticalArrangement = Arrangement.spacedBy(Kz.s2)) { content() }
    }
}

/** Sex, age, height and weight, on the athlete they shape. */
@Composable
private fun BodyForm(d: OnboardingSnapshot, update: ((OnboardingSnapshot) -> OnboardingSnapshot) -> Unit) {
    AthletePreview(Body(age = d.age, sex = d.sex, heightCm = d.height.toFloat(), weightKg = d.weight.toFloat()), Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(28.dp)))
    Gap(Kz.s1)
    Segmented(listOf(Sex.FEMALE to "Female", Sex.MALE to "Male", Sex.UNSPECIFIED to "Not saying"), d.sex, { s -> update { it.copy(sex = s) } }, says = "Sex")
    NumberSlider("Age", d.age, 13..95, "years") { v -> update { it.copy(age = v) } }
    NumberSlider("Height", d.height, 120..220, "cm") { v -> update { it.copy(height = v, weight = it.weight.coerceIn(Body.weights(v))) } }
    NumberSlider("Weight", d.weight, Body.weights(d.height), "kg") { v -> update { it.copy(weight = v) } }
}

@Composable
private fun Schedule(snap: OnboardingSnapshot, update: ((OnboardingSnapshot) -> OnboardingSnapshot) -> Unit) {
    val ctx = LocalContext.current
    fun remind(on: Boolean) = update { it.copy(reminder = it.reminder.copy(on = on), reminderTouched = true) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { remind(it) }
    Txt("Days a week", Kz.type.bodyStrong)
    Segmented((2..6).map { it to "$it" }, snap.days, { v -> update { it.copy(days = v) } }, says = "Days a week")
    Gap(Kz.s3)
    Txt("Minutes a workout", Kz.type.bodyStrong)
    Segmented(OnboardingSnapshot.ALLOWED_MINUTES.map { it to "$it" }, snap.minutes, { v -> update { it.copy(minutes = v) } }, says = "Minutes a workout")
    Gap(Kz.s3)
    Toggle("Remind me on training days", snap.reminder.on, {
        if (snap.reminder.on) remind(false)
        else if (Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(ctx)) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        else remind(true)
    }, sub = "At 6 PM. Change the time in Settings.")
}

/**
 * Placement by a tap: for each movement, five steps of its ladder with their figures, and the user taps the hardest
 * they can do for about five clean reps (or a 20-second hold). No max sets in onboarding: the first week's workouts
 * correct the start from what's actually logged. The engine's experience-based start is picked to begin with.
 */
@Composable
private fun PickStep(
    engine: Kasrazen,
    slots: List<Slot>,
    index: Int,
    progress: Float,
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
    Ask(progress, "${Words.slot(slot)}: what can you do?", sub = "The hardest one you can do 5 of, or hold for 20 seconds. Not sure? Pick lower. ${index + 1} of ${slots.size}.", next = { onAdvance(slot, ladder[chosen].id) }) {
        options.forEach { idx ->
            val ex = ladder[idx]
            val on = idx == chosen
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (on) c.band else c.key)
                    .clickable(role = Role.RadioButton) { onPick(ex.id) }.semantics { selected = on }.padding(Kz.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FigureStill(ex, Modifier.size(88.dp))
                Txt(ex.name, Kz.type.bodyStrong, Modifier.weight(1f).padding(horizontal = Kz.s4), color = if (on) c.onBand else c.ink, maxLines = 2)
                if (on) Icon(Ico.CHECK, Modifier.padding(end = Kz.s2), tint = c.onBand)
            }
        }
    }
}

@Composable
private fun DisciplineStep(
    engine: Kasrazen,
    slots: List<Slot>,
    index: Int,
    progress: Float,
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
    Ask(progress, "${Words.slot(slot)}: where are you at?", sub = "Pick the hardest you can do today.", next = onNext) {
        Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) {
            options.forEachIndexed { n, idx ->
                Choice(ladder[idx].name, chosen == idx, { onPick(slot, idx) }, sub = if (n == 0) "The very start" else "Step ${idx + 1} of ${ladder.size}")
            }
        }
    }
}

/** What the answers made: every move the plan starts on, and what was changed for this person. */
@Composable
private fun PlanStep(model: AppModel, engine: Kasrazen, program: ProgramState, onBegin: () -> Unit) {
    val c = Kz.colors
    val notes = remember(engine) { engine.personalNotes() }
    Page(bottom = { KeyButton("Start", onBegin, Modifier.fillMaxWidth(), accent = c.primary, height = 60.dp) }) {
        Gap(Kz.s4)
        Txt("Your plan is ready", Kz.type.headline, Modifier.semantics { heading() })
        Gap(Kz.s1)
        Txt("These are starting points. Your first workout corrects them.", Kz.type.body, color = c.inkSoft)
        Gap(Kz.s3)
        program.slots.values.sortedBy { it.slot.ordinal }.forEachIndexed { i, s ->
            val ex = model.catalog.ex(s.exerciseId)
            if (i > 0) Rule()
            Row(Modifier.fillMaxWidth().padding(vertical = Kz.s2), verticalAlignment = Alignment.CenterVertically) {
                FigureStill(ex, Modifier.size(64.dp))
                Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
                    Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                    Txt(Words.slot(s.slot), Kz.type.label, color = c.inkSoft)
                }
                Txt(targetsText(ex, s.targets), Kz.type.mono)
            }
        }
        if (notes.isNotEmpty()) {
            Heading("Changed for you")
            notes.forEach { Txt(it, Kz.type.body, Modifier.padding(bottom = Kz.s2), color = c.inkSoft) }
        }
    }
}
