package app.kasrazen.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.ui.theme.*
import kotlin.random.Random

val NightInk = Color(0xFF020814)
val Moonlight = Color(0xFFBDD9F3)
val Ice = Color(0xFF88E7FF)
private val Beam = Color(0xFF218CFF)

/** Stationary facets and points of light. Positions survive recomposition and scrolling. */
fun Modifier.vault(dark: Boolean) = drawWithCache {
    val w = size.width
    val h = size.height
    val bg = Brush.verticalGradient(if (dark) listOf(Color(0xFF030A19), Color(0xFF051529), NightInk)
        else listOf(Color(0xFFDEEEFC), Color(0xFFF6FBFF), Color(0xFFE5F2FF)))
    fun light(x: Float, y: Float, a: Float) = Brush.radialGradient(
        listOf(Beam.copy(alpha = a), Color.Transparent), Offset(w*x, h*y), w*.85f)
    val left = light(-.13f, .31f, if (dark) .20f else .10f)
    val right = light(1.15f, .66f, if (dark) .17f else .09f)
    val random = Random(170)
    val shards = List(18) { i ->
        val side = if (i % 2 == 0) 1f else -1f
        val start = if (side > 0) 0f else w
        val y = random.nextFloat()*h
        val x = start + side*w*(.035f+random.nextFloat()*.24f)
        val span = h*(.06f+random.nextFloat()*.24f)
        Path().apply {
            moveTo(start,y+span*.4f); lineTo(x,y-span*.65f)
            lineTo(start+(x-start)*.4f,y+span*.22f);lineTo(start,y+span);close()
        }
    }
    val dust = List(110) { Offset(random.nextFloat()*w, random.nextFloat()*h) }
    onDrawBehind {
        drawRect(bg); drawRect(left); drawRect(right)
        shards.forEachIndexed { i, shape -> drawPath(shape, Beam.copy(alpha = .018f + (i%3)*.013f)) }
        if (dark) dust.forEachIndexed { i, point ->
            val r = if (i%9 == 0) 1.dp.toPx() else .55.dp.toPx()
            drawCircle(Ice.copy(alpha = if (i%9 == 0) .64f else .27f), r, point)
            if (i%9 == 0) drawCircle(Beam.copy(alpha = .15f), r*3, point)
        }
    }
}

/** Drawn in dp. No bitmap frame, offscreen blur or fullscreen animation. */
fun Modifier.systemWindow(dark: Boolean, prominent: Boolean = false) = drawWithCache {
    val w = size.width
    val h = size.height
    val cut = minOf(13.dp.toPx(),w/6,h/6)
    val fine = .8.dp.toPx()
    fun outline(d: Float) = Path().apply {
        val r = cut + .44f*d
        moveTo(r,d);lineTo(w-r,d);lineTo(w-d,r);lineTo(w-d,h-r)
        lineTo(w-r,h-d);lineTo(r,h-d);lineTo(d,h-r);lineTo(d,r);close()
    }
    val frame = outline(1.dp.toPx())
    val inset = outline(4.dp.toPx())
    val corners = Path().apply {
        for (x in intArrayOf(1,-1)) for (y in intArrayOf(1,-1)) {
            fun px(t:Float) = if (x == 1) t else w-t
            fun py(t:Float) = if (y == 1) t else h-t
            val u = 1.dp.toPx()
            moveTo(px(cut*2.2f),py(u));lineTo(px(cut),py(u));lineTo(px(u),py(cut));lineTo(px(u),py(cut*1.85f))
        }
    }
    val color = if (dark) Ice else Color(0xFF1164A1)
    val panel = Brush.verticalGradient(if (dark) listOf(
        if (prominent) Color(0xEB0E3968) else Color(0xDF0B2849),
        Color(0xEE071A34), Color(0xE505152E), Color(0xEC092343))
        else listOf(Color(0xF9F9FCFF),Color(0xEFE7F3FF)))
    val rail = Brush.horizontalGradient(listOf(color.copy(.7f),color.copy(.25f),color.copy(.65f),color.copy(.25f),color.copy(.7f)))
    val glow = Brush.radialGradient(listOf(Beam.copy(if (dark) .24f else .06f),Color.Transparent), Offset(w*.52f,0f), w*.6f)
    onDrawBehind {
        drawPath(frame,panel)
        if (prominent) drawPath(frame,glow)
        if (dark) drawPath(frame,Beam.copy(.09f),style=Stroke(6.dp.toPx()))
        drawPath(frame,rail,style=Stroke(fine))
        drawPath(inset,color.copy(if (prominent) .26f else .12f),style=Stroke(.5.dp.toPx()))
        drawPath(corners,color.copy(.28f),style=Stroke(3.dp.toPx()))
        drawPath(corners,if (dark) Color(0xFFD3F8FF) else color,style=Stroke(1.15.dp.toPx()))
    }
}

@Composable
fun SystemWindow(modifier: Modifier = Modifier, prominent: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().systemWindow(Kz.colors.isDark,prominent).padding(18.dp), content = content)
}

@Composable
fun SealTitle(title: String, modifier: Modifier = Modifier, size: Int = 20) {
    val color = Kz.colors.arc
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun Bridge(reverse: Boolean) {
            Canvas(Modifier.weight(1f).height(14.dp)) {
                val w = this.size.width
                val d = 4.dp.toPx()
                val edge = if (reverse) d else w-d
                drawLine(Brush.horizontalGradient(if (reverse) listOf(color,Color.Transparent) else listOf(Color.Transparent,color)),
                    Offset(0f,center.y),Offset(w,center.y),.8.dp.toPx())
                drawPath(Path().apply {
                    moveTo(edge,center.y-d);lineTo(edge+d,center.y);lineTo(edge,center.y+d);lineTo(edge-d,center.y);close()
                },color)
            }
        }
        Bridge(false)
        Txt(title.uppercase(), inscription(size), Modifier.padding(horizontal = 12.dp), align = TextAlign.Center)
        Bridge(true)
    }
}

/** Entrance for a new system message. Reduced motion shows the final state immediately. */
@Composable
fun Reveal(content: @Composable () -> Unit) {
    val reduced = Kz.reduceMotion
    val amount = remember(reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) { if (!reduced) amount.animateTo(1f,tween(340)) }
    Box(Modifier.graphicsLayer {
        alpha = amount.value
        scaleY = .86f + .14f * amount.value
        translationY = (1-amount.value)*10.dp.toPx()
    }) { content() }
}
