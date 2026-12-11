package app.kasrazen.feature.session

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kasrazen.AppModel
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.SetResult
import app.kasrazen.feel.feel
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.kit.EffortFaces
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.SignBand
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.video.ExerciseVideo
import app.kasrazen.feature.figure.FigureDemo
import app.kasrazen.feel.voice
import app.kasrazen.figure.Demos
import kotlinx.coroutines.delay

/** The workout, one set at a time: what to do, the demo, the target; then log, rest, next. */
@Composable
fun Player(model: AppModel, run: SessionRun) {
    var confirmEnd by remember { mutableStateOf(false) }
    var showVideo by rememberSaveable { mutableStateOf(false) }
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    BackHandler { confirmEnd = true }

    if (run.phase == SessionRun.Phase.DONE) {
        LaunchedEffect(run) { model.finishSession(run) }
        return
    }

    Box {
        AnimatedContent(
            targetState = run.phase to (if (run.phase == SessionRun.Phase.WARMUP) run.warmIndex else run.index),
            transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.97f)) togetherWith fadeOut(tween(140)) },
            label = "player",
        ) { (phase, _) ->
            when (phase) {
                SessionRun.Phase.WARMUP -> Warmup(run, showVideo, { showVideo = it }) { confirmEnd = true }
                SessionRun.Phase.WORK -> Work(run, showVideo, { showVideo = it }, onCantDo = {
                    val to = model.cantDoHere(run)
                    scope.launch { snack.showSnackbar(if (to != null) "Swapped to $to. Left out from now on." else "Nothing else fits this slot. Skip it for now.") }
                }) { confirmEnd = true }
                SessionRun.Phase.REST -> Rest(run)
                SessionRun.Phase.DONE -> Unit
            }
        }
        androidx.compose.material3.SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp))
        Sheet(confirmEnd, { confirmEnd = false }) {
            Txt("Stop here?", Kz.type.headline)
            Gap(Kz.s5)
            HoldButton("Hold to finish here", { confirmEnd = false; run.endEarly() })
            Gap(Kz.s2)
            Row {
                TextAction("Keep going", { confirmEnd = false })
                Box(Modifier.weight(1f))
                TextAction("Throw it away", { confirmEnd = false; model.abandonSession() }, color = Kz.colors.danger)
            }
        }
    }
}

/** One warm-up move per page: demo, cues, and a rep target or a timer; then the next one. */
@Composable
private fun Warmup(run: SessionRun, showVideo: Boolean, setShowVideo: (Boolean) -> Unit, onEnd: () -> Unit) {
    val id = run.warmup[run.warmIndex]
    val ex = run.ex(id) ?: run.ex(run.warmup.first())!!
    val accent = Kz.colors.discipline
    val timed = SessionRun.timed(ex)
    val target = SessionRun.warmTarget(ex)
    val last = run.warmIndex == run.warmup.lastIndex
    val timer = rememberSetClock(id, ex)
    var finished by remember(id) { mutableStateOf(false) }
    DriveClock(timer, target) { finished = true }
    val nextText = if (last) "Done, let's go" else "Done"

    Box {
        Page(bottom = {
            when {
                timed && timer.state == SetClock.State.IDLE ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                        KeyButton("Skip", { run.warmNext(done = false) }, Modifier.width(110.dp), height = 64.dp, description = "Skip this one")
                        KeyButton("Start", { timer.begin() }, Modifier.weight(1f), accent = Kz.colors.primary, height = 64.dp, icon = Ico.PLAY)
                    }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                    KeyButton("Skip", { run.warmNext(done = false) }, Modifier.width(110.dp), height = 64.dp, description = "Skip this one")
                    KeyButton(nextText, { run.warmNext(done = true) }, Modifier.weight(1f), accent = Kz.colors.primary, height = 64.dp, icon = Ico.CHECK)
                }
            }
        }) {
            Header("Warm-up ${run.warmIndex + 1} of ${run.warmup.size}", "Skip warm-up", { run.warmupDone() }, onEnd)
            Segments(run.warmup.size, run.warmIndex, Kz.colors.band)
            Gap(Kz.s4)
            GateBand {
                val c = Kz.colors
                Txt(ex.name, Kz.type.headline, color = c.onBand)
                Label("Easy pace", if (SessionRun.perSide(ex)) "each side" else "", color = c.onBand.copy(alpha = 0.75f))
                Gap(Kz.s2)
                if (timed && timer.state != SetClock.State.IDLE) {
                    val left = (target - timer.elapsed).coerceAtLeast(0)
                    BigClock(left, Kz.type.giant, color = c.onBand)
                    if (finished) Label("That's it", color = c.onBand)
                } else Row(verticalAlignment = Alignment.Bottom) {
                    if (timed) BigClock(target, Kz.type.giant, color = c.onBand)
                    else {
                        Odometer(target, Kz.type.giant, color = c.onBand)
                        Label(SessionRun.unit(ex), modifier = Modifier.padding(start = Kz.s3, bottom = Kz.s4), color = c.onBand.copy(alpha = 0.75f))
                    }
                }
            }
            Gap(Kz.s4)
            Media(ex, showVideo, setShowVideo, "warm$id", listOf("Warm-up. ${ex.name}. ${spoken(ex, target)}.") + Demos.script(ex))
            Gap(Kz.s4)
            Cues(ex)
        }
        if (timer.state == SetClock.State.READY) GetReady(timer, ex)
    }
}

/** Progress through a short sequence: one bar per item, filled up to the current one. */
@Composable
private fun Segments(total: Int, current: Int, accent: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { i ->
            Box(Modifier.weight(1f).height(4.dp).background(
                when { i < current -> Kz.colors.ink; i == current -> accent; else -> Kz.colors.ink.copy(alpha = 0.12f) },
                RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun Work(run: SessionRun, showVideo: Boolean, setShowVideo: (Boolean) -> Unit, onCantDo: () -> Unit, onEnd: () -> Unit) {
    val ex = run.exercise
    val item = run.item
    val target = run.target
    val accent = Kz.colors.accent(ex.family)
    val timed = SessionRun.timed(ex)
    val f = feel
    var logOpen by remember(run.index) { mutableStateOf(false) }
    // Holds, rounds and run bouts: a lead-in to get into position, then a timer that counts up
    // and buzzes once at the target.
    val timer = rememberSetClock(run.index, ex)
    DriveClock(timer, target)
    val running = timer.state == SetClock.State.RUNNING
    val stopped = timer.state == SetClock.State.STOPPED

    Box {
        Page(bottom = {
            when {
                timed && timer.state == SetClock.State.IDLE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                        KeyButton("", { logOpen = true }, Modifier.width(72.dp), height = 64.dp, icon = Ico.PEN, description = "Log it without the timer")
                        KeyButton("Start", { timer.begin() }, Modifier.weight(1f), accent = Kz.colors.primary, height = 64.dp, icon = Ico.PLAY)
                    }
                }
                running -> KeyButton("Stop", { timer.stop(); logOpen = true }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.STOP)
                stopped -> Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                    KeyButton("", { timer.reset() }, Modifier.width(72.dp), height = 64.dp, icon = Ico.REDO, description = "Redo the timer")
                    KeyButton("Log ${clock(timer.elapsed)}", { logOpen = true }, Modifier.weight(1f), accent = Kz.colors.primary, height = 64.dp, icon = Ico.PEN)
                }
                else -> KeyButton("Done", { logOpen = true }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.CHECK)
            }
        }) {
            Header("Exercise ${run.exerciseNumber} of ${run.order.size}", "Skip", { run.skipExercise() }, onEnd)
            WorkoutBar(run, Kz.colors.band)
            Gap(Kz.s4)
            val set = run.step.set
            // The gate sign: the move and its number, readable from the floor.
            GateBand {
                val c = Kz.colors
                Txt(ex.name, Kz.type.headline, color = c.onBand, maxLines = 2)
                Gap(Kz.s2)
                Row(verticalAlignment = Alignment.Bottom) {
                    if (timed && (running || stopped)) {
                        BigClock(timer.elapsed, Kz.type.giant, color = c.onBand)
                        Column(Modifier.padding(start = Kz.s3, bottom = Kz.s4)) {
                            Label("Aim", clock(target), color = c.onBand.copy(alpha = 0.75f))
                        }
                    } else if (timed) BigClock(target, Kz.type.giant, color = c.onBand)
                    else {
                        Odometer(target, Kz.type.giant, color = c.onBand)
                        Label(SessionRun.unit(ex), modifier = Modifier.padding(start = Kz.s3, bottom = Kz.s5), color = c.onBand.copy(alpha = 0.75f))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FamilyMark(ex.family)
                    Label("Set ${set + 1} of ${item.sets}", Words.slot(item.slot), if (item.focus) "focus" else "", color = c.onBand.copy(alpha = 0.8f))
                }
                run.easier?.let { Txt("Then finish with ${it.name}", Kz.type.bodyStrong, color = c.onBand) }
                if (run.step.partner) run.next?.let { n -> Label("Then straight into", run.exerciseOf(n).name, color = c.onBand.copy(alpha = 0.8f)) }
            }
            Gap(Kz.s4)
            Media(ex, showVideo, setShowVideo, "work${run.index}",
                if (set == 0) listOf("${ex.name}. ${item.sets} sets of ${spoken(ex, target)}.") + Demos.script(ex)
                else listOf("Set ${set + 1} of ${item.sets}. ${spoken(ex, target)}."))
            Gap(Kz.s4)
            Cues(ex)
            Gap(Kz.s2)
            // Their setup can't take this move (a doorway bar, a low ceiling): swap it and leave it out from now on.
            TextAction("Can't do it here", onCantDo, color = Kz.colors.inkSoft)
        }
        LogSheet(run, ex, if (stopped && timer.elapsed > 0) timer.elapsed else target, logOpen, { logOpen = false })
        if (timer.state == SetClock.State.READY) GetReady(timer, ex)
    }
}

/**
 * The demo area. The 3D figure by default; the video is one tap away when the exercise has one.
 * With the voice coach on, the form is read out each time a new exercise comes up.
 */
@Composable
private fun Media(ex: Exercise, showVideo: Boolean, setShowVideo: (Boolean) -> Unit, sayKey: String, lines: List<String>) {
    val video = ex.video
    val v = voice
    LaunchedEffect(sayKey) { if (v != null && v.auto) v.say(ex.id, lines) }
    if (showVideo && video != null) Column {
        key(ex.id) { ExerciseVideo(video) }
        TextAction("Back to the 3D figure", { setShowVideo(false) })
    } else FigureDemo(ex, extra = { if (video != null) IconAction(Ico.VIDEO, "Watch a video instead", { setShowVideo(true) }) })
}

@Composable
private fun LogSheet(run: SessionRun, ex: Exercise, prefill: Int, open: Boolean, onClose: () -> Unit) {
    val perSide = SessionRun.perSide(ex)
    var done by remember(run.index, open) { mutableIntStateOf(prefill) }
    var other by remember(run.index, open) { mutableIntStateOf(prefill) }
    var effort by remember(run.index, open) { mutableStateOf<Effort?>(Effort.SOLID) }
    var pain by remember(run.index, open) { mutableStateOf(false) }
    val f = feel
    val hold = SessionRun.timed(ex)
    Sheet(open, onClose) {
        Txt("How did it go?", Kz.type.headline)
        Label("Set ${run.step.set + 1}", "target ${run.target}")
        Gap(Kz.s4)
        if (perSide) {
            Label("Left"); Stepper(done, { done = it }, range = 0..600, width = 130.dp, step = if (hold) 5 else 1)
            Gap(Kz.s2)
            Label("Right"); Stepper(other, { other = it }, range = 0..600, width = 130.dp, step = if (hold) 5 else 1)
        } else {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Stepper(done, { done = it }, range = 0..999, unit = SessionRun.unit(ex).substringBefore(" "), width = 150.dp)
            }
        }
        Gap(Kz.s4)
        Label("How hard was it?")
        Gap(Kz.s2)
        EffortFaces(effort, { effort = it })
        Gap(Kz.s3)
        // An on/off, so a Material checkbox: the whole row toggles.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Kz.radius)).background(if (pain) Kz.colors.danger.copy(alpha = 0.12f) else Kz.colors.key)
                .toggleable(pain, role = androidx.compose.ui.semantics.Role.Checkbox) { pain = !pain }.padding(horizontal = Kz.s4, vertical = Kz.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Txt("Something hurt", Kz.type.bodyStrong)
                Txt("Pain, not just effort", Kz.type.label, color = Kz.colors.inkSoft)
            }
            androidx.compose.material3.Checkbox(checked = pain, onCheckedChange = null,
                colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = Kz.colors.danger, uncheckedColor = Kz.colors.inkSoft))
        }
        Gap(Kz.s4)
        KeyButton("Save", {
            f?.confirm()
            onClose()
            run.log(SetResult(done, effort ?: Effort.SOLID, pain, if (perSide) other else null))
        }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.CHECK)
    }
}

@Composable
private fun Rest(run: SessionRun) {
    val f = feel
    val v = voice
    val next = run.step
    val nextEx = run.exerciseOf(next)
    val nextItem = run.itemOf(next)
    val nextTarget = nextItem.targets.getOrElse(next.set) { 0 }
    var left by remember(run.index) { mutableIntStateOf(((run.restEnd - SystemClock.elapsedRealtime()) / 1000L).toInt().coerceAtLeast(0)) }
    LaunchedEffect(run.index) {
        if (v != null && v.auto) v.say("rest", listOf(
            if (next.set == 0) "Rest. Next up: ${nextEx.name}, ${spoken(nextEx, nextTarget)}." else "Rest. Next: set ${next.set + 1}, ${spoken(nextEx, nextTarget)}."))
    }
    LaunchedEffect(run.index, run.restEnd) {
        while (true) {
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
    Page(bottom = {
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            KeyButton("+15 s", { run.addRest(15) }, Modifier.weight(1f), height = 64.dp, description = "15 more seconds")
            KeyButton("Skip rest", { run.endRest() }, Modifier.weight(1f), accent = Kz.colors.primary, height = 64.dp, icon = Ico.SKIP, description = "Skip the rest")
        }
    }) {
        val c = Kz.colors
        GateBand {
            BigClock(left, Kz.type.giant, color = c.onBand)
            Gap(Kz.s3)
            Box(Modifier.fillMaxWidth().height(8.dp).background(c.onBand.copy(alpha = 0.18f), RoundedCornerShape(50))) {
                Box(Modifier.fillMaxWidth((1f - left / run.restTotal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)).height(8.dp).background(c.onBand, RoundedCornerShape(50)))
            }
        }
        Gap(Kz.s4)
        SignBand(
            kicker = if (next.set == 0) "Up next · set 1 of ${nextItem.sets}" else "Same again · set ${next.set + 1} of ${nextItem.sets}",
            title = nextEx.name,
            number = "$nextTarget",
            unit = SessionRun.unit(nextEx),
            sign = { app.kasrazen.feature.figure.FigureStill(nextEx, Modifier.size(56.dp)) },
            quiet = true,
        )
        Gap(Kz.s3)
        // Watch the next move while resting, so you know what's coming before the clock runs out.
        FigureDemo(nextEx)
        Gap(Kz.s3)
        nextEx.cues.take(2).forEach { Txt(it, Kz.type.body, color = Kz.colors.inkSoft); Gap(Kz.s1) }
    }
}

/** The whole workout at a glance: one bar per exercise, filled by the sets done. */
@Composable
private fun WorkoutBar(run: SessionRun, accent: androidx.compose.ui.graphics.Color) {
    val c = Kz.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        run.order.forEach { i ->
            val sets = run.items[i].sets.coerceAtLeast(1)
            val done = (run.setsDone(i).toFloat() / sets).coerceIn(0f, 1f)
            val current = i == run.step.item
            Box(Modifier.weight(sets.toFloat()).height(6.dp).background(c.ink.copy(alpha = 0.12f), RoundedCornerShape(50))) {
                if (done > 0f) Box(Modifier.fillMaxWidth(done).height(6.dp).background(if (current) accent else c.ink, RoundedCornerShape(50)))
                else if (current) Box(Modifier.width(6.dp).height(6.dp).background(accent, RoundedCornerShape(50)))
            }
        }
    }
}

/** A target as the coach says it: "8 reps", "30 seconds each side". */
private fun spoken(e: Exercise, n: Int): String {
    val side = if (SessionRun.perSide(e)) " each side" else ""
    return when {
        SessionRun.timed(e) -> if (n >= 60 && n % 60 == 0) "${n / 60} minute${if (n == 60) "" else "s"}$side" else "$n seconds$side"
        e.metric == app.kasrazen.engine.model.Metric.SKILL_ATTEMPTS -> "5 attempts"
        e.metric == app.kasrazen.engine.model.Metric.DISTANCE_TIME -> "$n metres"
        else -> "$n reps$side"
    }
}

/** The player's top line: where you are, one way to skip, and the exit. */
@Composable
private fun Header(title: String, skip: String, onSkip: () -> Unit, onEnd: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(Ico.CLOSE, "End the session", onEnd)
        Txt(title, Kz.type.bodyStrong, Modifier.weight(1f).padding(start = Kz.s1), maxLines = 1)
        TextAction(skip, onSkip)
    }
    Gap(Kz.s2)
}

/** The sign-yellow band that carries the move and its number. */
@Composable
private fun GateBand(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Kz.radius)).background(Kz.colors.band).padding(Kz.s4), content = content)
}

/** Form cues as a short numbered list. */
@Composable
private fun Cues(ex: Exercise) {
    ex.cues.forEachIndexed { i, cue ->
        Row(Modifier.padding(vertical = Kz.s1)) {
            Box(Modifier.size(24.dp).background(Kz.colors.sign, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Txt("${i + 1}", Kz.type.label, color = Kz.colors.onSign)
            }
            Txt(cue, Kz.type.body, Modifier.padding(start = Kz.s3).weight(1f))
        }
    }
    ex.safety?.let { Gap(Kz.s2); Txt(it, Kz.type.body, color = Kz.colors.danger) }
}
