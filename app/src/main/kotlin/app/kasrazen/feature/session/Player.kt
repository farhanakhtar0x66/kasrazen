package app.kasrazen.feature.session

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.Slot
import app.kasrazen.feature.figure.AthleteLoop
import app.kasrazen.feature.figure.FigureDemo
import app.kasrazen.feature.figure.StudioTop
import app.kasrazen.feature.run.RunPlayer
import app.kasrazen.feel.feel
import app.kasrazen.feel.voice
import app.kasrazen.figure.Demos
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.KeyCap
import app.kasrazen.ui.kit.LightBars
import app.kasrazen.ui.kit.Notices
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.video.ExerciseVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The workout, one set at a time. The athlete on top shows the move; below is the one thing to do now. */
@Composable
fun Player(model: AppModel, run: SessionRun) {
    var stopping by remember { mutableStateOf(false) }
    var howTo by remember { mutableStateOf(false) }
    var overview by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    BackHandler { stopping = true }
    LightBars()
    // The phone lies on the floor through holds and rests: don't let it lock.
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }

    if (run.phase == SessionRun.Phase.DONE) {
        LaunchedEffect(run) { model.finishSession(run) }
        return
    }
    val warming = run.phase == SessionRun.Phase.WARMUP
    // A run on its own has its own screen: one clock for all of it, and a route.
    if (!warming && run.items.size == 1 && run.items[0].slot == Slot.RUN) { RunPlayer(model, run); return }
    val ex = if (warming) run.ex(run.warmup[run.warmIndex]) ?: run.exercise else run.exercise

    BoxWithConstraints(Modifier.fillMaxSize().background(Kz.colors.paper)) {
        val stage = stageHeight(maxHeight)
        // One view for the whole workout, so the athlete doesn't blink between sets.
        // The athlete stands under the bar, on a ground that starts in the same colour the studio does.
        Box(Modifier.fillMaxWidth().height(stage + 32.dp).background(StudioTop)) {
            key(ex.id) { AthleteLoop(ex, playing = !howTo && !stopping, Modifier.fillMaxSize().statusBarsPadding().padding(top = 52.dp)) }
            // Clear of the sheet that overlaps the picture.
            VoiceSwitch(model, Modifier.align(Alignment.BottomEnd).padding(end = Kz.s2, bottom = 36.dp))
            StageBar(run, warming, onStop = { stopping = true }, onOverview = { overview = true }, onHow = { howTo = true })
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(maxHeight - stage)
                .background(Kz.colors.paper, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).navigationBarsPadding(),
        ) {
            AnimatedContent(
                targetState = run.phase to (if (warming) run.warmIndex else run.index),
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(100))
                },
                label = "player",
            ) { (phase, _) ->
                when (phase) {
                    SessionRun.Phase.WARMUP -> Warmup(run)
                    SessionRun.Phase.WORK -> Work(run, onHurt = { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar("Noted. This move gets easier next time.") } }, onCantDo = {
                        val swap = model.cantDoHere(run)
                        scope.launch {
                            if (swap == null) snack.showSnackbar("Nothing else fits here. Skip it for now.")
                            else if (snack.showSnackbar("Swapped to ${swap.name}${if (swap.harder) ", a step harder" else ""}.",
                                    "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) swap.undo()
                        }
                    })
                    SessionRun.Phase.REST -> Rest(run)
                    SessionRun.Phase.DONE -> Unit
                }
            }
        }
        Notices(snack, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp))
        Sheet(howTo, { howTo = false }) { HowTo(run, ex) }
        Sheet(overview, { overview = false }) { Overview(run) }
        Sheet(stopping, { stopping = false }) {
            val ring = run.draft().ring
            Txt("Stop here?", Kz.type.headline)
            Gap(Kz.s1)
            Txt(when {
                ring.done == 0 -> "Nothing is logged yet."
                ring.goalMet -> "Goal met, a little room left."
                else -> (ring.goal - ring.done).let { "$it more ${if (it == 1) "set" else "sets"} to today's goal. You can go on later today." }
            }, Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s5)
            KeyButton("Keep going", { stopping = false }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 60.dp)
            Gap(Kz.s2)
            if (ring.done > 0) {
                KeyButton("Save and stop", { stopping = false; run.endEarly() }, Modifier.fillMaxWidth(), height = 60.dp)
                Gap(Kz.s5)
                // Deleting is the one that can't be taken back, so it's the one to hold.
                HoldButton(if (run.continued) "Hold to delete what you just did" else "Hold to delete this workout", { stopping = false; model.abandonSession() }, Modifier.fillMaxWidth(), accent = Kz.colors.danger, height = 56.dp)
            } else KeyButton("Leave", { stopping = false; model.abandonSession() }, Modifier.fillMaxWidth(), height = 60.dp)
        }
    }
}

/** The spoken coach, on or off, on navy. */
@Composable
internal fun VoiceSwitch(model: AppModel, modifier: Modifier = Modifier) {
    val v = voice
    val on = model.saved.voiceCoach
    val ctx = LocalContext.current
    LaunchedEffect(v?.failures) {
        if (v?.available == false && model.saved.voiceCoach) {
            model.setVoiceCoach(false)
            android.widget.Toast.makeText(ctx, "No voice on this phone. Install Speech Services by Google.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    IconAction(if (on) Ico.SPEAK else Ico.MUTE, if (on) "Voice is on. Turn it off" else "Voice is off. Turn it on", { model.setVoiceCoach(!on) }, modifier, tint = Color.White)
}

/** Over the athlete: how far along, the way out, and how to do the move. */
@Composable
private fun StageBar(run: SessionRun, warming: Boolean, onStop: () -> Unit, onOverview: () -> Unit, onHow: () -> Unit) {
    val white = Color.White
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Kz.s4)) {
        Gap(Kz.s2)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val parts = if (warming) run.warmup.indices.map { 1 to if (it < run.warmIndex) 1f else 0f }
                else run.order.map { i -> run.items[i].sets to if (run.isSkipped(i)) 1f else run.setsDone(i).toFloat() / run.items[i].sets.coerceAtLeast(1) }
            parts.forEach { (weight, done) ->
                Box(Modifier.weight(weight.toFloat().coerceAtLeast(1f)).height(6.dp).background(white.copy(alpha = .22f), RoundedCornerShape(50))) {
                    Box(Modifier.fillMaxWidth(done.coerceIn(0f, 1f)).height(6.dp).background(white, RoundedCornerShape(50)))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { IconAction(Ico.CLOSE, "Stop the workout", onStop, Modifier.padding(start = 0.dp), tint = white) }
            TextAction(if (warming) "Warm-up ${run.warmIndex + 1} of ${run.warmup.size}" else "Move ${run.exerciseNumber} of ${run.order.size}", onOverview, color = white)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { TextAction("How to", onHow, color = white) }
        }
    }
}

/** How much of the screen the athlete gets: what's left once the controls have their room, up to 42%. Large text needs more of it. */
@Composable
internal fun stageHeight(screen: Dp): Dp {
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    return minOf(screen * .42f, screen - 470.dp * scale).coerceAtLeast(screen * .28f)
}

/** The lower half: what it is, one big number, and the controls, always in view under the thumb. The rest scrolls when it can't fit. */
@Composable
internal fun Panel(title: String, sub: String, note: String? = null, bottom: @Composable ColumnScope.() -> Unit, middle: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = Kz.s4).padding(bottom = Kz.s2)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(top = Kz.s5),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Txt(title, Kz.type.headline, Modifier.semantics { heading() }, align = TextAlign.Center, maxLines = 2)
                Txt(sub, Kz.type.body, color = Kz.colors.inkSoft, align = TextAlign.Center)
                if (note != null) Txt(note, Kz.type.body, color = Kz.colors.danger, align = TextAlign.Center)
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = Kz.s2), contentAlignment = Alignment.Center) { middle() }
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = bottom)
    }
}

/** The number the screen is about, with what it counts under it. */
@Composable
private fun Big(value: String, unit: String, says: String = "$value $unit") {
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = says }, horizontalAlignment = Alignment.CenterHorizontally) {
        Txt(value, Anek.number(if (value.length > 4) 72 else if (value.length > 3) 88 else 112), maxLines = 1)
        Txt(unit, Kz.type.bodyStrong)
    }
}

/** − number + : tap to fix the count before logging it. */
@Composable
private fun Count(value: Int, unit: String, step: Int, clocked: Boolean, onChange: (Int) -> Unit, small: Boolean = false, max: Int = 5000) {
    val f = feel
    @Composable fun Key(sign: String, says: String, enabled: Boolean, to: Int) = KeyCap({ f?.tick(.5f); onChange(to) }, Modifier.size(60.dp).semantics { contentDescription = says }, height = 60.dp, enabled = enabled, label = says, shape = RoundedCornerShape(22.dp)) {
        Txt(sign, Kz.type.headline)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Key("−", "Less", value > 0, (value - step).coerceAtLeast(0))
        if (small || clocked) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(if (clocked) clock(value) else "$value", Anek.number(if (small) 48 else if (value >= 600) 72 else 96), maxLines = 1)
                Txt(unit, Kz.type.bodyStrong)
            }
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Odometer(value, if (value > 999) Anek.number(72) else Kz.type.giant)
            Txt(unit, Kz.type.bodyStrong)
        }
        Key("+", "More", value < max, (value + step).coerceAtMost(max))
    }
}

/** One warm-up move: a count or a short clock, then the next one. */
@Composable
private fun Warmup(run: SessionRun) {
    val id = remember { run.warmup[run.warmIndex] }
    val ex = run.ex(id) ?: return
    val timed = SessionRun.timed(ex)
    val target = SessionRun.warmTarget(ex)
    val timer = rememberSetClock(id, ex)
    DriveClock(timer, target)
    Say("warm$id", ex.id, listOf("Warm-up. ${ex.name}. ${spoken(ex, target)}.") + Demos.script(ex))
    if (timer.state == SetClock.State.READY) { Box(Modifier.fillMaxSize().padding(horizontal = Kz.s4).padding(top = Kz.s5, bottom = 56.dp)) { GetReady(timer, ex) }; return }
    val counting = timed && timer.state != SetClock.State.IDLE
    val left = if (counting) (target - timer.elapsed).coerceAtLeast(0) else target
    Panel(ex.name, ex.cues.firstOrNull() ?: "Easy pace", bottom = {
        if (timed && !counting) KeyButton("Start", { timer.begin() }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.PLAY)
        else KeyButton("Done", { run.warmNext() }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.CHECK)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Quiet("Skip this one") { run.warmNext() }
            Quiet("Skip warm-up") { run.warmupDone() }
        }
    }) { Big(if (timed) clock(left) else "$left", if (timed) unitOf(ex, left) else SessionRun.unit(ex).replace(" / ", " each ")) }
}

@Composable
private fun Work(run: SessionRun, onHurt: () -> Unit, onCantDo: () -> Unit) {
    // Kept while this panel fades out, so it doesn't flash the next set's numbers.
    val index = remember { run.index }
    val step = remember { run.step }
    val ex = if (run.index == index) run.exercise else remember { run.exercise }
    val item = run.itemOf(step)
    val target = item.targets.getOrElse(step.set) { item.targets.lastOrNull() ?: 0 }
    val timed = SessionRun.timed(ex)
    val perSide = SessionRun.perSide(ex)
    val timer = rememberSetClock(index to ex.id, ex)
    DriveClock(timer, target)
    var done by remember(ex.id, target) { mutableIntStateOf(target) }
    var other by remember(ex.id, target) { mutableIntStateOf(target) }
    var split by remember { mutableStateOf(false) }
    var hurt by remember { mutableStateOf(false) }
    // A timed set someone already did, or did without the clock.
    var byHand by remember { mutableStateOf(false) }
    val f = feel
    Say("work$index", ex.id, if (step.set == 0) listOf("${ex.name}. ${item.sets} sets of ${spoken(ex, target)}.") + Demos.script(ex)
        else listOf("Set ${step.set + 1} of ${item.sets}. ${spoken(ex, target)}."))
    if (timer.state == SetClock.State.READY) { Box(Modifier.fillMaxSize().padding(horizontal = Kz.s4).padding(top = Kz.s5, bottom = 56.dp)) { GetReady(timer, ex) }; return }

    fun log(e: Effort) { if (run.index != index || run.phase != SessionRun.Phase.WORK) return; f?.confirm(); run.log(SetResult(done, e, hurt, if (perSide) (if (split) other else done) else null)) }
    val running = timer.state == SetClock.State.RUNNING
    val waiting = timed && timer.state == SetClock.State.IDLE && !byHand
    val easier = item.easierId?.let { run.ex(it) }
    val sub = "Set ${step.set + 1} of ${item.sets}" + when {
        easier != null -> ", then finish with ${easier.name}"
        step.partner -> run.steps.getOrNull(index + 1)?.let { ", then straight to ${run.exerciseOf(it).name}" }.orEmpty()
        else -> ""
    }
    Panel(ex.name, sub, note = ex.safety.takeIf { step.set == 0 }, bottom = {
        when {
            waiting -> {
                KeyButton("Start", { timer.begin() }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.PLAY)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Quiet("Already did it") { byHand = true }
                    Quiet("Can't do it here", onCantDo)
                    Quiet("Skip") { run.skipExercise() }
                }
            }
            running -> {
                KeyButton("Stop", { timer.stop(); done = timer.elapsed; other = done }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.STOP)
                Gap(48.dp)
            }
            else -> {
                Txt("Done? How was it?", Kz.type.bodyStrong)
                Gap(Kz.s2)
                Efforts(timed, ::log)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Quiet(if (hurt) "Hurt, noted" else "It hurt", on = hurt) { hurt = !hurt; if (hurt) onHurt() }
                    if (timed) Quiet("Redo") { timer.reset(); byHand = false; done = target; other = target }
                    else Quiet("Can't do it here", onCantDo)
                    Quiet("Skip") { run.skipExercise() }
                }
            }
        }
    }) {
        val unit = if (perSide) (if (timed) "each side" else "reps each side") else unitOf(ex, if (waiting || running) target else done)
        val by = when { timed -> 5; ex.metric == Metric.DISTANCE_TIME -> 25; else -> 1 }
        when {
            waiting -> Big(clock(target), unitOf(ex, target) + if (perSide) " each side" else "")
            running -> Big(clock(timer.elapsed), "of ${clock(target)}${if (target < 60) " s" else ""}", "${timer.elapsed} seconds")
            split -> Column(verticalArrangement = Arrangement.spacedBy(Kz.s1)) {
                Count(done, "left", by, timed, { done = it }, small = true)
                Count(other, "right", by, timed, { other = it }, small = true)
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Count(done, unit, by, timed, { done = it; other = it }, max = if (ex.metric == Metric.SKILL_ATTEMPTS) 5 else 5000)
                if (perSide) TextAction("Sides were different", { split = true }, color = Kz.colors.inkSoft)
            }
        }
    }
}

/** How hard it was, which is also what logs it. The words say what was left, so the answer means the same every time. */
@Composable
internal fun Efforts(timed: Boolean, onPick: (Effort) -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
    // Three across leaves no room for the second line at large text sizes. Screen readers still get it.
    val roomy = LocalDensity.current.fontScale <= 1.3f
    (if (timed) listOf(Triple(Effort.EASY, "Easy", "Lots left"), Triple(Effort.SOLID, "Solid", "A bit left"), Triple(Effort.MAX, "Max", "Nothing left"))
    else listOf(Triple(Effort.EASY, "Easy", "2 or more left"), Triple(Effort.SOLID, "Solid", "1 left"), Triple(Effort.MAX, "Max", "None left"))).forEach { (e, name, left) ->
        KeyCap({ onPick(e) }, Modifier.weight(1f), height = 68.dp, face = Kz.colors.primary, label = "Log this as $name, $left") {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(name, Kz.type.button, color = Color.White, maxLines = 1)
                if (roomy) Txt(left, Kz.type.label.copy(fontSize = Kz.type.label.fontSize * .93f), color = Color.White, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Rest(run: SessionRun) {
    val f = feel
    val v = voice
    val index = remember { run.index }
    val next = remember { run.step }
    val nextEx = run.exerciseOf(next)
    val nextItem = run.itemOf(next)
    val nextTarget = nextItem.targets.getOrElse(next.set) { 0 }
    val ring = remember { run.draft().ring }
    var left by remember { mutableIntStateOf(((run.restEnd - SystemClock.elapsedRealtime()) / 1000L).toInt().coerceAtLeast(0)) }
    Say("rest$index", "rest", listOf(
        if (next.set == 0) "Rest. Next up: ${nextEx.name}, ${spoken(nextEx, nextTarget)}." else "Rest. Next: set ${next.set + 1}, ${spoken(nextEx, nextTarget)}."))
    LaunchedEffect(run.restEnd) {
        while (run.phase == SessionRun.Phase.REST && run.index == index) {
            val ms = run.restEnd - SystemClock.elapsedRealtime()
            val s = ((ms + 999) / 1000L).toInt()
            if (s != left && s in 1..3) {
                f?.tick(0.8f)
                if (v != null && v.auto) v.say("count", listOf("$s"))
            }
            left = s.coerceAtLeast(0)
            if (ms <= 0) { f?.restDone(); run.endRest(); break }
            delay(100)
        }
    }
    val done = ring.done >= ring.goal && ring.mark != null
    Panel("Rest", if (done) "Goal met. The rest is extra." else "Breathe, shake it out", bottom = {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Kz.radius)).background(Kz.colors.key).padding(horizontal = Kz.s4, vertical = Kz.s3)) {
            Txt("Next: ${nextEx.name}", Kz.type.bodyStrong, maxLines = 1)
            Txt("Set ${next.set + 1} of ${nextItem.sets}, ${amount(nextEx, nextTarget)}", Kz.type.label, color = Kz.colors.inkSoft)
        }
        Gap(Kz.s3)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
            KeyButton("+15 s", { run.addRest(15) }, Modifier.weight(1f), height = 64.dp, description = "15 more seconds")
            KeyButton("Skip rest", { run.endRest() }, Modifier.weight(1f), accent = Kz.colors.primary, height = 64.dp)
        }
        Box(Modifier.heightIn(min = 48.dp)) { if (run.canUndo) Quiet("Undo last set") { run.undo() } }
    }) {
        val total = run.restTotal.coerceAtLeast(1)
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(progress = { (left / total.toFloat()).coerceIn(0f, 1f) }, Modifier.size(156.dp),
                color = Kz.colors.ink, strokeWidth = 8.dp, trackColor = Kz.colors.line, gapSize = 0.dp)
            Txt(clock(left), Anek.number(if (left >= 60) 48 else 64), Modifier.semantics { contentDescription = "$left seconds of rest left"; if (left == 10) liveRegion = LiveRegionMode.Polite }, maxLines = 1)
        }
    }
}

/** A quiet word under the main buttons. */
@Composable
internal fun Quiet(text: String, onClick: () -> Unit) = Quiet(text, false, onClick)

@Composable
internal fun Quiet(text: String, on: Boolean, onClick: () -> Unit) = TextAction(text, onClick, color = if (on) Kz.colors.danger else Kz.colors.inkSoft)

/** With the voice coach on, reads [lines] once when [key] comes up. */
@Composable
private fun Say(key: String, id: String, lines: List<String>) {
    val v = voice
    // Turning the voice on reads the current move straight away, so you hear that it works.
    LaunchedEffect(key, v?.auto) { if (v != null && v.auto) v.say(id, lines) }
}

/** Everything about the move: turn the athlete, read the cues, or watch a video. */
@Composable
private fun HowTo(run: SessionRun, ex: Exercise) {
    var video by rememberSaveable(ex.id) { mutableStateOf(false) }
    val clip = ex.video
    Txt(ex.name, Kz.type.headline)
    Gap(Kz.s3)
    if (video && clip != null) key(ex.id) { ExerciseVideo(clip) } else FigureDemo(ex, run.muscleNames)
    if (clip != null) { Gap(Kz.s2); KeyButton(if (video) "Back to the athlete" else "Watch a video", { video = !video }, Modifier.fillMaxWidth(), icon = if (video) null else Ico.VIDEO) }
    Gap(Kz.s2)
    Cues(ex)
}

/** Form cues in order. */
@Composable
internal fun Cues(ex: Exercise) {
    ex.cues.forEachIndexed { i, cue ->
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).background(Kz.colors.key, CircleShape), contentAlignment = Alignment.Center) { Txt("${i + 1}", Kz.type.label) }
            Txt(cue, Kz.type.body, Modifier.padding(start = Kz.s3).weight(1f))
        }
    }
    ex.safety?.let { Gap(Kz.s2); Txt(it, Kz.type.body, color = Kz.colors.danger) }
}

/** The whole workout at a glance. */
@Composable
private fun Overview(run: SessionRun) {
    Txt("This workout", Kz.type.headline)
    Gap(Kz.s2)
    run.order.forEachIndexed { n, i ->
        val plan = run.items[i]
        val logged = run.setsDone(i)
        if (n > 0) Rule()
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(run.ex(plan.exerciseId)?.name.orEmpty(), Kz.type.bodyStrong)
                if (run.phase != SessionRun.Phase.WARMUP && i == run.step.item) Txt("Now", Kz.type.label, color = Kz.colors.danger)
                else if (run.isSkipped(i)) Txt("Skipped", Kz.type.label, color = Kz.colors.inkSoft)
            }
            if (logged >= plan.sets) Icon(Ico.CHECK) else Txt("$logged of ${plan.sets}", Kz.type.body, color = Kz.colors.inkSoft)
        }
    }
}

/** What a number counts, in words that fit under it. */
private fun unitOf(e: Exercise, n: Int): String = when {
    SessionRun.timed(e) -> if (n >= 60) "min" else "seconds"
    e.metric == Metric.DISTANCE_TIME && e.family == Family.SWIM -> "metres"
    e.metric == Metric.SKILL_ATTEMPTS -> "clean out of 5"
    else -> "reps"
}

/** A target in a line of text: "12 reps", "20 s each side". */
private fun amount(e: Exercise, n: Int): String {
    val side = if (SessionRun.perSide(e)) " each side" else ""
    return if (SessionRun.timed(e)) "${clock(n)}${if (n < 60) " s" else " min"}$side" else "$n ${unitOf(e, n)}$side"
}

/** A target as the coach says it: "8 reps", "30 seconds each side". */
private fun spoken(e: Exercise, n: Int): String {
    val side = if (SessionRun.perSide(e)) " each side" else ""
    return when {
        SessionRun.timed(e) -> if (n >= 60 && n % 60 == 0) "${n / 60} minute${if (n == 60) "" else "s"}$side" else "$n seconds$side"
        e.metric == Metric.SKILL_ATTEMPTS -> "5 attempts"
        e.metric == Metric.DISTANCE_TIME -> "$n metres"
        else -> "$n reps$side"
    }
}
