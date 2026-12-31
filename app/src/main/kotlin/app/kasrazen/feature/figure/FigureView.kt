package app.kasrazen.feature.figure

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.kasrazen.ui.kit.Chip
import app.kasrazen.R
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Sex
import app.kasrazen.feel.voice
import app.kasrazen.figure.Ball
import app.kasrazen.figure.Camera
import app.kasrazen.figure.Demos
import app.kasrazen.figure.Fit
import app.kasrazen.figure.Line
import app.kasrazen.figure.Motion
import app.kasrazen.figure.Physique
import app.kasrazen.figure.Poly
import app.kasrazen.figure.Prim
import app.kasrazen.figure.Scene
import app.kasrazen.figure.Seg
import app.kasrazen.figure.StudioReady
import app.kasrazen.figure.Tone
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlin.math.roundToInt

/** The user's body details, which shape the live athlete. Empty when they gave none: the athlete as sculpted. */
val LocalBody = staticCompositionLocalOf { Body() }

/** The studio's backdrop, as AthleteRenderer draws it. Shown until the athlete is ready and while a demo fades to start over. */
internal val StudioTop = Color(0xFF122540)
internal val studioBackdrop = Brush.verticalGradient(
    0f to StudioTop, 0.56f to Color(0xFF132946), 0.8f to Color(0xFF1F3E60), 1f to Color(0xFF2F557B),
)

/** Runs [time] round a loop. A 120 Hz screen gets every other picture: the eye can't tell, and the phone stays cool. */
private suspend fun play(time: MutableFloatState, period: Float) {
    var last = -1L
    while (true) withFrameNanos { now ->
        if (last > 0 && now - last < 9_500_000L) return@withFrameNanos
        if (last > 0) time.floatValue = (time.floatValue + (now - last).coerceAtMost(100_000_000L) / 1e9f) % period
        last = now
    }
}

/** The athlete standing, shaped by [body]. Drag to turn. */
@Composable
fun AthletePreview(body: Body, modifier: Modifier = Modifier) {
    val m = Demos.standing
    val who = remember(body) { Physique.of(body) }
    var yaw by remember { mutableFloatStateOf(m.view) }
    var failed by remember { mutableStateOf(false) }
    if (failed) return
    val yawStep = (yaw / 15f).roundToInt() * 15f
    val fit = remember(yawStep) { Fit.of(m, Camera(yawStep, m.tilt)) }
    val time = remember { mutableFloatStateOf(0f) }
    val still = Kz.reduceMotion
    LaunchedEffect(still) {
        if (!still) play(time, m.period)
    }
    AndroidView(
        factory = { StudioView(it) { failed = true } },
        modifier = modifier.clip(RoundedCornerShape(Kz.radius)).background(studioBackdrop)
            .pointerInput(Unit) { detectHorizontalDragGestures { c, dx -> c.consume(); yaw -= dx * 0.35f } }
            .semantics { contentDescription = "Your athlete. Drag to turn." },
        onRelease = { it.dispose() },
        update = { it.show(StudioFrame(m, time.floatValue, yaw, fit, who)) },
    )
}

/**
 * [ex] on a loop with nothing to tap, for the card on Home. Fills its space. The drawing stops while not [playing].
 * Phones that can't draw the athlete get the still.
 */
@Composable
fun AthleteLoop(ex: Exercise, playing: Boolean, modifier: Modifier = Modifier) {
    var failed by remember { mutableStateOf(false) }
    if (failed || ex.id !in StudioReady) { FigureStill(ex, modifier); return }
    val you = LocalBody.current
    val who = remember(you) { Physique.of(you) }
    val m = remember(ex.id) { Demos.of(ex).motion }
    val fit = remember(ex.id) { Fit.of(m, Camera(m.view, m.tilt)) }
    val time = remember(ex.id) { mutableFloatStateOf(0f) }
    val run = playing && !Kz.reduceMotion
    LaunchedEffect(ex.id, run) {
        if (run) play(time, m.period)
    }
    Box(modifier.background(studioBackdrop)) {
        AndroidView(
            factory = { StudioView(it) { failed = true } },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = m.fadeAt(time.floatValue) },
            onRelease = { it.dispose() },
            update = { it.show(StudioFrame(m, time.floatValue, m.view, fit, who)) },
        )
    }
}

private enum class DemoView { FORM, TURN, ATLAS, DIAGRAM }

private val squatViews = listOf(
    "Front" to R.drawable.squat_front,
    "Side" to R.drawable.squat_side,
    "Back" to R.drawable.squat_back,
    "Rectus femoris" to R.drawable.squat_rectus,
    "Vastus lateralis" to R.drawable.squat_lateralis,
    "Vastus medialis" to R.drawable.squat_medialis,
    "Vastus intermedius" to R.drawable.squat_intermedius,
    "Gluteus maximus" to R.drawable.squat_gluteus,
    "Biceps femoris · long head" to R.drawable.squat_long_head,
    "Biceps femoris · short head" to R.drawable.squat_short_head,
    "Semitendinosus" to R.drawable.squat_semitendinosus,
    "Semimembranosus" to R.drawable.squat_semimembranosus,
)

/** A bundled exercise film or the rotatable diagram. Only Full Squat has an anatomy atlas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FigureDemo(ex: Exercise, muscleNames: Map<String, String>, modifier: Modifier = Modifier, extra: (@Composable () -> Unit)? = null) {
    val demo = remember(ex.id) { Demos.of(ex) }
    val m = demo.motion
    val accent = Kz.colors.primary
    val v = voice
    var yaw by remember(ex.id) { mutableFloatStateOf(m.view) }
    val reduced = Kz.reduceMotion
    var paused by rememberSaveable(ex.id, reduced) { mutableStateOf(reduced) }
    // Exact-ID match only. A related movement must never inherit this squat's muscle map.
    val film = RenderedMove[ex.id]
    val mapped = film == RenderedMove.SQUAT
    val you = LocalBody.current
    var female by rememberSaveable(you.sex) { mutableStateOf(you.sex == Sex.FEMALE) }
    val who = remember(you, female) { Physique.of(you, female) }
    var studioFailed by remember(ex.id) { mutableStateOf(false) }
    // The films are for phones that cannot draw the live athlete.
    val own = ex.id in StudioReady && !studioFailed
    val move = film.takeUnless { own }
    var view by rememberSaveable(ex.id) { mutableStateOf(DemoView.FORM) }
    val source = if (mapped && female) R.raw.full_squat_alternate else move?.clip
    var failed by remember(ex.id) { mutableStateOf(false) }
    val anatomy = mapped && view == DemoView.ATLAS
    val rotate = mapped && !own && view == DemoView.TURN
    val useDiagram = view == DemoView.DIAGRAM
    var plate by remember(ex.id) { mutableStateOf(squatViews.first()) }
    val showClip = move != null && !anatomy && !rotate && !failed && !useDiagram
    val diagram = !anatomy && !rotate && !showClip
    val studio = !studioFailed && ex.id in StudioReady
    val live = move == null && !anatomy
    // Read only while drawing. Reading it here would rebuild the whole demo on every frame.
    val time = remember(ex.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(ex.id, paused, diagram) {
        if (paused || !diagram) return@LaunchedEffect
        play(time, m.period)
    }
    DisposableEffect(ex.id) { onDispose { if (v?.speaking == ex.id) v.stop() } }
    // The camera box is worked out per 15° of turn, so it stays steady while the move plays.
    val yawStep = (yaw / 15f).roundToInt() * 15f
    val fit = remember(ex.id, yawStep) { Fit.of(m, Camera(yawStep, m.tilt)) }
    val colors = Kz.colors
    val shape = RoundedCornerShape(Kz.radius)
    val palette = Tone.entries.associateWith { toneColor(it, accent) }
    val groups = remember(ex.muscles) { ex.muscles.entries.partition { it.value >= 1f } }
    val read: @Composable () -> Unit = {
        if (v != null && v.available) IconAction(Ico.SPEAK, if (v.speaking == ex.id) "Stop reading" else "Read the form out loud",
            { v.toggle(ex.id, Demos.script(ex)) }, tint = if (v.speaking == ex.id) accent.let { lerp(it, colors.ink, 0.35f) } else colors.ink)
    }
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(if (diagram) 4f / 3f else film?.ratio ?: 1f)
                .clip(shape).background(colors.key),
        ) {
            if (anatomy) {
                Image(painterResource(plate.second), "Full squat muscle targets · ${plate.first}",
                    Modifier.fillMaxSize().background(Brush.verticalGradient(
                        listOf(Color(0xFF102139), Color(0xFF132844), Color(0xFF295077)),
                    )))
            } else if (rotate) {
                SquatTurn(female)
            } else if (showClip && source != null) {
                key(source) {
                    var firstFrame by remember { mutableStateOf(false) }
                    AndroidView(
                        factory = { FormClip(it, source, move.previewMs, { firstFrame = true }) { failed = true } },
                        modifier = Modifier.fillMaxSize(),
                        onRelease = { it.release() },
                        update = { it.setPaused(paused) },
                    )
                    if (!firstFrame) {
                        val still = if (mapped && female) R.drawable.squat_depth_alternate else move.still
                        Image(painterResource(still), null, Modifier.fillMaxSize())
                    }
                }
                Box(Modifier.fillMaxSize()
                    .clickable(role = Role.Button, onClickLabel = if (paused) "Play demo" else "Pause demo") { paused = !paused }
                    .semantics { contentDescription = "${ex.name} demonstration" })
            } else {
                val interaction = Modifier.fillMaxSize()
                    .graphicsLayer { alpha = m.fadeAt(time.floatValue) }
                    .pointerInput(ex.id) { detectHorizontalDragGestures { c, dx -> c.consume(); yaw -= dx * 0.35f } }
                    .pointerInput(ex.id) { detectTapGestures(onTap = { paused = !paused }, onDoubleTap = { yaw = m.view; paused = false }) }
                    .semantics { contentDescription = "3D demonstration of ${ex.name}. Drag to turn it, tap to pause." }
                if (studio) {
                    Box(Modifier.fillMaxSize().background(studioBackdrop))
                    AndroidView(
                        factory = { StudioView(it) { studioFailed = true } },
                        modifier = interaction,
                        onRelease = { it.dispose() },
                        update = { it.show(StudioFrame(m, time.floatValue, yaw, fit, who)) },
                    )
                } else Canvas(interaction) {
                    val cam = Camera(yaw, m.tilt)
                    val prims = Scene.draw(m.poseAt(time.floatValue), m.props, cam, fit, size.width, size.height, demo.work)
                    draw(prims, colors.ink, palette, colors.water)
                }
            }
            if (!live) Row(Modifier.align(Alignment.TopEnd).padding(Kz.s2).background(colors.key, RoundedCornerShape(50))) { extra?.invoke(); read() }
            if (paused && !live && !anatomy && !rotate) Label("Paused", modifier = Modifier.align(Alignment.TopStart).background(colors.key, shape).padding(Kz.s3))
        }
        if (move != null || anatomy) {
            if (anatomy) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    var expanded by remember { mutableStateOf(false) }
                    Box(Modifier.weight(1f)) {
                        TextAction("${plate.first} ▾", { expanded = true })
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            squatViews.forEach { view ->
                                DropdownMenuItem(
                                    text = { Txt(view.first, Kz.type.body) },
                                    onClick = { plate = view; expanded = false },
                                )
                            }
                        }
                    }
                    TextAction("Show form", { view = DemoView.FORM })
                }
            } else FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (rotate) TextAction("Show form", { view = DemoView.FORM })
                else TextAction(if (paused) "Play" else "Pause", { paused = !paused })
                if (mapped) {
                    TextAction("Muscles", { view = DemoView.ATLAS })
                    if (!rotate) TextAction("Rotate", { view = DemoView.TURN })
                    TextAction(if (female) "Male" else "Female", { female = !female; failed = false })
                } else if (!failed) {
                    TextAction(if (useDiagram) "3D demo" else "Rotate diagram", {
                        view = if (useDiagram) DemoView.FORM else DemoView.DIAGRAM
                    })
                }
            }
        }
        if (live && (mapped || studio && you.sex == Sex.UNSPECIFIED)) Row(horizontalArrangement = Arrangement.spacedBy(Kz.s4)) {
            if (mapped) TextAction("Muscles", { view = DemoView.ATLAS }, flush = true)
            if (studio && you.sex == Sex.UNSPECIFIED) TextAction(if (female) "Show a man" else "Show a woman", { female = !female }, flush = true)
        }
        if (rotate || useDiagram) Label("Drag sideways to rotate", color = colors.inkSoft)
        if (diagram) Row(Modifier.fillMaxWidth().padding(top = Kz.s1), verticalAlignment = Alignment.CenterVertically) {
            Caption(m, time, accent, Modifier.weight(1f))
            // Under the picture, so they never cover the athlete.
            if (live) {
                extra?.invoke()
                IconAction(Ico.TURN, "Turn it", { yaw += 45f })
                IconAction(if (paused) Ico.PLAY else Ico.PAUSE, if (paused) "Play" else "Pause", { paused = !paused })
                read()
            }
        }
        if (ex.muscles.isNotEmpty() && !anatomy) Muscles(groups.first.map { muscleNames[it.key] ?: it.key }, groups.second.map { muscleNames[it.key] ?: it.key })
        if (ex.muscles.isNotEmpty() && anatomy) {
            Column(Modifier.padding(top = Kz.s2), verticalArrangement = Arrangement.spacedBy(Kz.s1)) {
                MuscleRow("Primary", groups.first, muscleNames, if (anatomy) Color(0xFFFFCC00) else null)
                MuscleRow("Support", groups.second, muscleNames, if (anatomy) Color(0xFF2F6FD6) else null)
                if (anatomy) {
                    Txt("Choose a view or isolate one muscle. Colors show training targets.", Kz.type.label, color = colors.inkSoft)
                    Txt("Adapted from BodyParts3D, © The Database Center for Life Science licensed under CC Attribution 4.0 International",
                        Kz.type.label, color = colors.inkSoft)
                }
            }
        }
    }
}

/** The words for the part of the move that is playing, and where it is in the loop. */
@Composable
private fun Caption(m: Motion, time: FloatState, accent: Color, modifier: Modifier = Modifier) {
    val first = remember(m) { m.keys.firstOrNull { it.say.isNotEmpty() }?.say.orEmpty() }
    val say by remember(m, time) { derivedStateOf { m.sayAt(time.floatValue).ifEmpty { first } } }
    val playing by remember(m, time) { derivedStateOf { if (m.switching(time.floatValue)) -1 else m.keyAt(time.floatValue) } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(say, Kz.type.bodyStrong, maxLines = 1)
        if (m.keys.count { it.say.isNotEmpty() } in 2..6) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            m.keys.forEachIndexed { i, k ->
                if (k.say.isNotEmpty()) Box(Modifier.size(width = if (i == playing) 14.dp else 6.dp, height = 6.dp)
                    .background(if (i == playing) accent else Kz.colors.ink.copy(alpha = 0.2f), RoundedCornerShape(50)))
            }
        }
    }
}

/** What it works: the main muscles filled in, the helpers quiet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Muscles(main: List<String>, helpers: List<String>) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = Kz.s3).clearAndSetSemantics {
            contentDescription = "Works ${main.joinToString()}" + if (helpers.isEmpty()) "" else ", helped by ${helpers.joinToString()}"
        },
        horizontalArrangement = Arrangement.spacedBy(Kz.s2), verticalArrangement = Arrangement.spacedBy(Kz.s2),
    ) {
        main.forEach { Chip(it, accent = Kz.colors.band) }
        helpers.forEach { Chip(it) }
    }
}

/** Only load the 8 × 4 contact sheet while inspecting the bottom pose. */
@Composable
private fun SquatTurn(female: Boolean) {
    val sheet = ImageBitmap.imageResource(if (female) R.drawable.squat_turn_alternate else R.drawable.squat_turn)
    val tile = IntSize(sheet.width / 8, sheet.height / 4)
    var turn by remember { mutableFloatStateOf(0f) }
    Canvas(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dx ->
                    change.consume()
                    turn = (turn + dx * 32f / size.width) % 32f
                }
            }
            .clickable(role = Role.Button, onClickLabel = "Turn 45 degrees") { turn = (turn + 4) % 32f }
            .semantics { contentDescription = "Full squat at depth. Drag to turn." },
    ) {
        val index = turn.roundToInt().mod(32)
        drawImage(
            sheet,
            srcOffset = IntOffset(index % 8 * tile.width, index / 8 * tile.height),
            srcSize = tile,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
    }
}

@Composable
private fun MuscleRow(
    role: String,
    muscles: List<Map.Entry<String, Float>>,
    names: Map<String, String>,
    color: Color?,
) {
    if (muscles.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Kz.s2),
    ) {
        if (color != null) Box(Modifier.size(10.dp).background(color, RoundedCornerShape(50)))
        Txt(role, Kz.type.label)
        Txt(remember(muscles, names) { muscles.joinToString { names[it.key] ?: it.key } },
            Kz.type.label, Modifier.weight(1f), color = Kz.colors.inkSoft)
    }
}

@Composable
private fun toneColor(t: Tone, accent: Color): Color {
    val c = Kz.colors
    return when (t) {
        Tone.BODY, Tone.HEAD -> c.key
        Tone.BODY_FAR -> lerp(c.key, c.ink, 0.16f)
        Tone.WORK -> accent
        Tone.WORK_FAR -> lerp(accent, Color.Black, 0.2f)
        Tone.ASSIST -> lerp(c.key, accent, 0.45f)
        Tone.ASSIST_FAR -> lerp(lerp(c.key, accent, 0.45f), c.ink, 0.16f)
        Tone.PROP -> c.inkSoft
        Tone.PROP_SIDE -> c.ink.copy(alpha = 0.16f)
        Tone.FLOOR -> c.ink.copy(alpha = 0.04f)
        Tone.FLOOR_LINE -> c.ink.copy(alpha = 0.07f)
        Tone.SHADOW -> c.ink.copy(alpha = 0.09f)
        Tone.WATER -> c.water.copy(alpha = 0.35f)
        Tone.STRAP -> c.inkSoft
    }
}

/** Resolves theme colours once per frame, then paints back to front with an ink outline round every part. */
private fun DrawScope.draw(prims: List<Prim>, ink: Color, palette: Map<Tone, Color>, water: Color, thin: Boolean = false) {
    val outline = (if (thin) 0.8.dp else 1.4.dp).toPx()
    for (p in prims) when (p) {
        is Seg -> {
            val a = Offset(p.ax, p.ay); val b = Offset(p.bx, p.by)
            drawLine(ink, a, b, p.r * 2 + outline * 2, StrokeCap.Round)
            val fill = palette.getValue(p.tone).let { if (p.wet) lerp(it, water, 0.4f) else it }
            drawLine(fill, a, b, p.r * 2, StrokeCap.Round)
        }
        is Ball -> {
            drawCircle(ink, p.r + outline, Offset(p.x, p.y))
            drawCircle(palette.getValue(p.tone).let { if (p.wet) lerp(it, water, 0.4f) else it }, p.r, Offset(p.x, p.y))
        }
        is Poly -> drawPath(Path().apply { moveTo(p.xs[0], p.ys[0]); for (i in 1 until p.xs.size) lineTo(p.xs[i], p.ys[i]); close() }, palette.getValue(p.tone))
        is Line -> drawLine(palette.getValue(p.tone), Offset(p.ax, p.ay), Offset(p.bx, p.by), p.w.coerceAtLeast(1.5f), StrokeCap.Round)
    }
}

/** The user's own athlete in the move's opening pose. */
@Composable
private fun AthleteStill(ex: Exercise, you: Body, modifier: Modifier, onFailure: () -> Unit) {
    val resources = LocalContext.current.resources
    val who = remember(you) { Physique.of(you) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(Kz.radius)).background(studioBackdrop)) {
        val key = StudioStills.Key(ex.id, who, constraints.maxWidth, constraints.maxHeight)
        var picture by remember(key) { mutableStateOf(StudioStills.ready(key)) }
        LaunchedEffect(key) {
            if (picture != null) return@LaunchedEffect
            val m = Demos.of(ex).motion
            picture = StudioStills.draw(key, StudioFrame(m, 0f, m.view, Fit.of(m, Camera(m.view, m.tilt)), who), resources)
            if (picture == null) onFailure()
        }
        picture?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

/** A still of the move's opening pose: the exercise's icon in lists. */
@Composable
fun FigureStill(ex: Exercise, modifier: Modifier = Modifier) {
    val move = RenderedMove[ex.id]
    val you = LocalBody.current
    var plain by remember(ex.id) { mutableStateOf(false) }
    if (ex.id in StudioReady && !plain) {
        AthleteStill(ex, you, modifier) { plain = true }
        return
    }
    if (move != null) {
        Image(painterResource(move.still), null, modifier.clip(RoundedCornerShape(Kz.radius)).background(Color(0xFF0C2239)))
        return
    }
    val demo = remember(ex.id) { Demos.of(ex) }
    val m = demo.motion
    val cam = remember(ex.id) { Camera(m.view, m.tilt) }
    val fit = remember(ex.id) { Fit.of(m, cam) }
    val pose = remember(ex.id) { m.keys.first().pose }
    val colors = Kz.colors
    val palette = Tone.entries.associateWith { toneColor(it, Kz.colors.primary) }
    val shape = RoundedCornerShape(Kz.radius)
    Canvas(modifier.background(colors.key, shape).clipToBounds()) {
        draw(Scene.draw(pose, m.props, cam, fit, size.width, size.height, demo.work), colors.ink, palette, colors.water, thin = true)
    }
}
