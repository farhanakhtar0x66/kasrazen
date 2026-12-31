package app.kasrazen.feature.run

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.schedule.DayRing
import app.kasrazen.feature.figure.AthleteLoop
import app.kasrazen.feature.figure.StudioTop
import app.kasrazen.feature.session.Efforts
import app.kasrazen.feature.session.Panel
import app.kasrazen.feature.session.Quiet
import app.kasrazen.feature.session.SessionRun
import app.kasrazen.feature.session.VoiceSwitch
import app.kasrazen.feature.session.clock
import app.kasrazen.feature.session.stageHeight
import app.kasrazen.feel.feel
import app.kasrazen.feel.voice
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.LightBars
import app.kasrazen.ui.kit.Notices
import app.kasrazen.ui.kit.RingButton
import app.kasrazen.ui.kit.Segmented
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look
import app.kasrazen.ui.theme.Txt
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A run from the plan: runs and walks on one clock, with the route drawing itself above. Outside, GPS measures it and
 * keeps going with the screen off. On a ground or a treadmill, laps are counted by hand.
 */
@Composable
fun RunPlayer(model: AppModel, run: SessionRun) {
    val ctx = LocalContext.current
    val f = feel
    val v = voice
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val item = run.items[0]
    // What's left of the plan: a run stopped earlier today goes on from there.
    val doneBefore = remember { run.setsDone(0) }
    val plan = remember { Intervals(item.targets.drop(doneBefore).ifEmpty { item.targets }, if (item.sets > 1) item.restSec.takeIf { it > 0 } ?: 60 else 0) }
    var outside by rememberSaveable { mutableStateOf(true) }
    var lap by rememberSaveable { mutableIntStateOf(400) }
    var stopping by remember { mutableStateOf(false) }
    var ended by rememberSaveable { mutableStateOf(false) }
    val live = model.live
    LightBars()
    BackHandler { stopping = true }

    fun begin(out: Boolean) {
        model.live = LiveRun(plan, out, lap)
        run.warmupDone()
        if (out) RunService.start(ctx)
        f?.go()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        if (got[Manifest.permission.ACCESS_FINE_LOCATION] == true) begin(true)
        else { outside = false; scope.launch { snack.showSnackbar("Without precise location, count laps by hand instead.") } }
    }
    fun finish(e: Effort) {
        RunService.stop(ctx)
        val l = model.live ?: return
        run.metres = ((run.metres ?: 0) + l.track.metres.roundToInt()).takeIf { it >= 50 }
        plan.done(l.seconds).forEach { s -> if (run.phase != SessionRun.Phase.DONE) { run.log(SetResult(s, e)); if (run.phase == SessionRun.Phase.REST) run.endRest() } }
        if (run.phase != SessionRun.Phase.DONE) run.endEarly()
    }

    // Hand-counted laps need the screen; outside, the service keeps the run going in a pocket.
    val view = LocalView.current
    DisposableEffect(live, outside) { view.keepScreenOn = live != null && !live.outside; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(live) {
        val l = live ?: return@LaunchedEffect
        var was = l.at; var splits = l.track.splits.size; var beat = -1
        fun say(vararg s: String) { if (v != null && v.auto) v.say("run", s.toList()) }
        while (true) {
            l.tick()
            val a = l.at
            if (!l.paused) {
                if (a.over && !was.over) { f?.levelUp(); say("That's the whole run. Well done."); if (l.outside) RunService.stop(ctx) }
                else if (a.walking != was.walking || a.index != was.index) { if (a.walking) f?.restDone() else f?.go(); say(if (a.walking) "Walk for ${spoken(plan.walk)}." else "Run for ${spoken(plan.runs[a.index])}.") }
                else if (!a.over && a.left in 1..3 && a.left != beat) { beat = a.left; f?.beat() }
                if (l.track.splits.size > splits) { splits = l.track.splits.size; say("$splits kilometre${if (splits > 1) "s" else ""}.") }
            }
            was = a
            delay(200)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Kz.colors.paper)) {
        val stage = stageHeight(maxHeight)
        Box(Modifier.fillMaxWidth().height(stage + 32.dp).background(StudioTop)) {
            val inner = Modifier.fillMaxSize().statusBarsPadding().padding(top = 52.dp)
            if (live != null && live.track.fixes.size > 1) Route(live.track, inner.padding(start = 40.dp, end = 40.dp, top = 8.dp, bottom = 60.dp), live = true)
            else AthleteLoop(run.exercise, playing = !stopping && live?.paused != true, inner)
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Kz.s4).padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Ico.CLOSE, "Stop the run", { stopping = true }, tint = Color.White)
                Txt(when {
                    live == null || plan.runs.size < 2 -> ""
                    else -> "${live.at.index + 1} of ${plan.runs.size}"
                }, Kz.type.bodyStrong, Modifier.weight(1f), color = Color.White, align = TextAlign.Center)
                VoiceSwitch(model)
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(maxHeight - stage)
                .background(Kz.colors.paper, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).navigationBarsPadding(),
        ) {
            val ring = DayRing(0, plan.runSeconds)
            when {
                live == null -> Ready(plan, outside, { outside = it }, lap, { lap = it }, ring) {
                    if (!outside) begin(false) else if (RunService.allowed(ctx)) begin(true)
                    else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
                live.at.over || ended -> Panel(if (live.at.over) "That's all of it" else "Stopping here", "How was it?", bottom = {
                    Efforts(timed = true, ::finish)
                    Gap(Kz.s6)
                }) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Kz.s4)) {
                    val far = live.track.metres >= 50
                    Txt(if (far) km(live.track.metres) else clock(live.seconds), Kz.type.giant.copy(fontSize = Kz.type.giant.fontSize * .8f), maxLines = 1)
                    Txt(if (far) "km" else "minutes", Kz.type.bodyStrong)
                } }
                else -> Running(live, plan, ring, onPause = { live.pause(); f?.tick(.7f) }, onLap = { live.onLap(); f?.confirm() }, onFinish = { stopping = true })
            }
        }
        Notices(snack, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp))
        Sheet(stopping, { stopping = false }) {
            val ran = live != null && plan.done(live.seconds).isNotEmpty()
            Txt("Stop here?", Kz.type.headline)
            Gap(Kz.s1)
            Txt(if (ran) "What you've run is saved, and you can go on later today." else "Nothing is measured yet.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s5)
            KeyButton("Keep running".takeIf { live != null } ?: "Stay", { stopping = false }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 60.dp)
            Gap(Kz.s2)
            if (ran) KeyButton("Save and stop", { stopping = false; if (live?.paused == false) live.pause(); RunService.stop(ctx); ended = true }, Modifier.fillMaxWidth(), height = 60.dp)
            else KeyButton("Leave", { stopping = false; RunService.stop(ctx); model.abandonSession() }, Modifier.fillMaxWidth(), height = 60.dp)
        }
    }
}

private fun km(m: Double) = "%.2f".format(m / 1000)
private fun spoken(s: Int) = if (s % 60 == 0) "${s / 60} minute${if (s == 60) "" else "s"}" else if (s > 60) "${s / 60} minutes ${s % 60}" else "$s seconds"

/** Before the start: how long, how it's measured, and the ring button. */
@Composable
private fun Ready(plan: Intervals, outside: Boolean, onOutside: (Boolean) -> Unit, lap: Int, onLap: (Int) -> Unit, ring: DayRing, onStart: () -> Unit) {
    val total = plan.runSeconds + plan.walk * (plan.runs.size - 1)
    val how = if (plan.runs.size > 1) "Run ${clock(plan.runs[0])}${if (plan.runs[0] < 60) " s" else ""}, walk ${clock(plan.walk)}, ${plan.runs.size} times" else "One steady run. Slow enough to talk."
    Panel("Run", how, bottom = {
        Segmented(listOf(true to "Outside", false to "Laps"), outside, onOutside, says = "How to measure")
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (outside) Txt("GPS draws your route. It never leaves your phone.", Kz.type.label, Modifier.fillMaxWidth(), color = Kz.colors.inkSoft, align = TextAlign.Center)
            else {
                Txt("One lap", Kz.type.bodyStrong, Modifier.weight(1f))
                IconAction(Ico.MINUS, "Shorter lap", { onLap((lap - 50).coerceAtLeast(50)) })
                Txt("$lap m", Kz.type.mono, Modifier.widthIn(min = 64.dp), align = TextAlign.Center)
                IconAction(Ico.PLUS, "Longer lap", { onLap((lap + 50).coerceAtMost(5000)) })
            }
        }
        val min = (total + 59) / 60
        RingButton(0f, ring.mark, Ico.PLAY, "$min min", "Start the run, about $min minutes", onStart, onCard = false)
        Gap(Kz.s3)
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(Kz.s3), horizontalAlignment = Alignment.CenterHorizontally) {
            Strip(plan)
            Txt("${clock(plan.runSeconds)} running" + if (plan.runs.size > 1) ", ${clock(plan.walk * (plan.runs.size - 1))} walking" else "", Kz.type.bodyStrong)
        }
    }
}

/** The plan to scale: tall for running, low for walking. */
@Composable
private fun Strip(plan: Intervals) {
    val c = Kz.colors
    Canvas(Modifier.fillMaxWidth().height(72.dp)) {
        val gap = 3.dp.toPx(); val round = CornerRadius(6.dp.toPx())
        val parts = plan.runs.flatMapIndexed { i, r -> listOfNotNull(r to true, (plan.walk to false).takeIf { i < plan.runs.lastIndex && plan.walk > 0 }) }
        val unit = (size.width - gap * (parts.size - 1)) / parts.sumOf { it.first }.coerceAtLeast(1)
        var x = 0f
        parts.forEach { (s, run) ->
            val w = s * unit; val h = if (run) size.height else size.height * .3f
            drawRoundRect(if (run) c.ink else c.line, Offset(x, size.height - h), Size(w, h), round)
            x += w + gap
        }
    }
}

/** On the way: what to do now and for how long, then distance, pace and time, and one button to press without looking. */
@Composable
private fun Running(live: LiveRun, plan: Intervals, ring: DayRing, onPause: () -> Unit, onLap: () -> Unit, onFinish: () -> Unit) {
    val a = live.at
    val then = when {
        live.paused -> "Paused"
        a.walking -> "Then run ${clock(plan.runs[a.index + 1])}${if (plan.runs[a.index + 1] < 60) " s" else ""}"
        a.index < plan.runs.lastIndex -> "Then walk ${clock(plan.walk)}${if (plan.walk < 60) " s" else ""}"
        plan.runs.size > 1 -> "The last one"
        live.outside && live.track.fixes.isEmpty() -> "Finding GPS"
        else -> "Slow enough to talk"
    }
    Panel(if (a.walking) "Walk" else "Run", then, bottom = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val pace = Track.pace(live.track.metres, live.seconds)
            listOf("${km(live.track.metres)} km" to "Distance", (pace?.let { "${it / 60}:%02d".format(it % 60) } ?: "–") to "Per km", "%d:%02d".format(live.seconds / 60, live.seconds % 60) to "Time").forEach { (n, name) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Txt(n, Anek.number(22), maxLines = 1); Txt(name, Kz.type.label, color = Kz.colors.inkSoft) }
            }
        }
        Gap(Kz.s3)
        val done = a.ranSeconds / plan.runSeconds.toFloat().coerceAtLeast(1f)
        if (live.outside) RingButton(done, ring.mark, if (live.paused) Ico.PLAY else Ico.PAUSE, if (live.paused) "Go on" else "Pause", if (live.paused) "Go on running" else "Pause the run", onPause, onCard = false)
        else RingButton(done, ring.mark, Ico.PLUS, "Lap ${live.laps + 1}", "Lap ${live.laps + 1} done", onLap, onCard = false)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (live.outside) Arrangement.Center else Arrangement.SpaceBetween) {
            if (!live.outside) Quiet(if (live.paused) "Go on" else "Pause", onPause)
            Quiet("Finish", onFinish)
        }
    }) { Txt("%d:%02d".format(a.left / 60, a.left % 60), Kz.type.giant.copy(fontSize = Kz.type.giant.fontSize * .85f), maxLines = 1) }
}

/** The way that was run, fitted to its space. No map underneath, so nothing to download and nobody to tell. */
@Composable
fun Route(track: Track, modifier: Modifier = Modifier, live: Boolean = false) {
    val look = Look.current
    Canvas(modifier.semantics { contentDescription = "Your route, ${km(track.metres)} kilometres" }) {
        val f = track.fixes
        if (f.size < 2) return@Canvas
        // Flat enough for a run: a degree east shrinks with latitude.
        val k = cos(Math.toRadians(f[0].lat))
        val x0 = f.minOf { it.lon } * k; val x1 = f.maxOf { it.lon } * k; val y0 = f.minOf { it.lat }; val y1 = f.maxOf { it.lat }
        val scale = minOf(size.width / (x1 - x0).coerceAtLeast(1e-5), size.height / (y1 - y0).coerceAtLeast(1e-5))
        val dx = (size.width - (x1 - x0) * scale) / 2; val dy = (size.height - (y1 - y0) * scale) / 2
        fun at(p: Fix) = Offset((dx + (p.lon * k - x0) * scale).toFloat(), (size.height - dy - (p.lat - y0) * scale).toFloat())
        val path = Path()
        f.forEachIndexed { i, p -> val o = at(p); if (i == 0 || p.gap) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        drawPath(path, look.ringGoal, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color.White, 5.dp.toPx(), at(f.first()))
        if (live) { drawCircle(Color.White, 10.dp.toPx(), at(f.last())); drawCircle(look.red, 6.dp.toPx(), at(f.last())) }
    }
}
