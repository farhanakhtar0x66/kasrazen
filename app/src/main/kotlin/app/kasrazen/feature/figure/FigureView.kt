package app.kasrazen.feature.figure

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.model.Exercise
import app.kasrazen.feel.voice
import app.kasrazen.figure.Ball
import app.kasrazen.figure.Camera
import app.kasrazen.figure.Demos
import app.kasrazen.figure.Fit
import app.kasrazen.figure.Line
import app.kasrazen.figure.Poly
import app.kasrazen.figure.Scene
import app.kasrazen.figure.Seg
import app.kasrazen.figure.Tone
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlin.math.roundToInt

/**
 * The 3D demonstration: a jointed figure doing the move on a loop, the working muscles in the
 * exercise's colour, and a caption that follows along ("Lower, 2 s"). Drag to turn it, tap to
 * pause, double-tap to reset the view. The speaker reads the form out loud.
 */
@Composable
fun FigureDemo(ex: Exercise, modifier: Modifier = Modifier, extra: (@Composable () -> Unit)? = null) {
    val demo = remember(ex.id) { Demos.of(ex) }
    val m = demo.motion
    val accent = Kz.colors.accent(ex.family)
    val v = voice
    var yaw by remember(ex.id) { mutableFloatStateOf(m.view) }
    var paused by remember(ex.id) { mutableStateOf(false) }
    var t by remember(ex.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(ex.id, paused) {
        if (paused) return@LaunchedEffect
        var last = -1L
        while (true) withFrameNanos { now ->
            if (last > 0) t += (now - last) / 1e9f
            last = now
        }
    }
    DisposableEffect(ex.id) { onDispose { if (v?.speaking == ex.id) v.stop() } }
    // The camera box is worked out per 15° of turn, so it stays steady while the move plays.
    val yawStep = (yaw / 15f).roundToInt() * 15f
    val fit = remember(ex.id, yawStep) { Fit.of(m, Camera(yawStep, m.tilt)) }
    val colors = Kz.colors
    val shape = RoundedCornerShape(Kz.radius)
    val palette = Tone.entries.associateWith { toneColor(it, accent) }

    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(colors.key, shape).border(1.dp, colors.ink.copy(alpha = 0.1f), shape).clipToBounds(),
        ) {
            Canvas(
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = m.fadeAt(t) }
                    .pointerInput(ex.id) { detectDragGestures { c, d -> c.consume(); yaw = (yaw - d.x * 0.35f) } }
                    .pointerInput(ex.id) { detectTapGestures(onTap = { paused = !paused }, onDoubleTap = { yaw = m.view; paused = false }) }
                    .semantics { contentDescription = "3D demonstration of ${ex.name}. Drag to turn it, tap to pause." },
            ) {
                val cam = Camera(yaw, m.tilt)
                val prims = Scene.draw(m.poseAt(t), m.props, cam, fit, size.width, size.height, demo.work)
                draw(prims, colors.ink, palette, colors.discipline)
            }
            Row(Modifier.align(Alignment.TopEnd)) {
                extra?.invoke()
                if (v != null && v.available) IconAction(Ico.SPEAK, if (v.speaking == ex.id) "Stop reading" else "Read the form out loud",
                    { v.toggle(ex.id, Demos.script(ex)) }, tint = if (v.speaking == ex.id) accent.let { lerp(it, colors.ink, 0.35f) } else colors.ink)
            }
            if (paused) Label("Paused", modifier = Modifier.align(Alignment.TopStart).padding(Kz.s3))
        }
        // The caption for the part of the move that's playing, and where it is in the loop.
        Row(Modifier.fillMaxWidth().padding(top = Kz.s2), verticalAlignment = Alignment.CenterVertically) {
            Txt(m.sayAt(t).ifEmpty { m.keys.firstOrNull { it.say.isNotEmpty() }?.say ?: "" }, Kz.type.bodyStrong, Modifier.weight(1f), maxLines = 1)
            val idx = if (m.switching(t)) -1 else m.keyAt(t)
            val captions = m.keys.count { it.say.isNotEmpty() }
            if (captions in 2..6) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                m.keys.forEachIndexed { i, k ->
                    if (k.say.isNotEmpty()) Box(Modifier.size(width = if (i == idx) 14.dp else 6.dp, height = 6.dp)
                        .background(if (i == idx) accent else colors.ink.copy(alpha = 0.2f), RoundedCornerShape(50)))
                }
            }
        }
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
        Tone.WATER -> c.discipline.copy(alpha = 0.35f)
        Tone.STRAP -> c.inkSoft
    }
}

/** Resolves theme colours once per frame, then paints back to front with an ink outline round every part. */
private fun DrawScope.draw(prims: List<app.kasrazen.figure.Prim>, ink: Color, palette: Map<Tone, Color>, water: Color, thin: Boolean = false) {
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

/** A still of the move's opening pose: the exercise's icon in lists. */
@Composable
fun FigureStill(ex: Exercise, modifier: Modifier = Modifier) {
    val demo = remember(ex.id) { Demos.of(ex) }
    val m = demo.motion
    val cam = remember(ex.id) { Camera(m.view, m.tilt) }
    val fit = remember(ex.id) { Fit.of(m, cam) }
    val pose = remember(ex.id) { m.keys.first().pose }
    val colors = Kz.colors
    val palette = Tone.entries.associateWith { toneColor(it, Kz.colors.accent(ex.family)) }
    val shape = RoundedCornerShape(Kz.radius)
    Canvas(modifier.background(colors.key, shape).border(1.dp, colors.ink.copy(alpha = 0.1f), shape).clipToBounds()) {
        draw(Scene.draw(pose, m.props, cam, fit, size.width, size.height, demo.work), colors.ink, palette, colors.discipline, thin = true)
    }
}
