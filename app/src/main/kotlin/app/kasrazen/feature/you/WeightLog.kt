package app.kasrazen.feature.you

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.data.WeighIn
import app.kasrazen.data.change
import app.kasrazen.data.trend
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.NumberSlider
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** The trend in words. States the change and leaves judging it to the reader. */
internal fun trendLine(log: List<WeighIn>, locale: Locale): String {
    val (kg, days) = log.change() ?: return if (log.isEmpty()) "Weigh in to see your trend." else "Weigh in once a week to see your trend."
    val over = if (days >= 14) "${(days / 7f).roundToInt()} weeks" else "$days days"
    return if (abs(kg) < .15f) "Steady for $over" else "${"%.1f".format(locale, abs(kg))} kg ${if (kg < 0) "down" else "up"} in $over"
}

/** Your weight: the newest, which way it is going, and the last three months. */
@Composable
fun Weight(model: AppModel, onWeigh: () -> Unit) {
    val c = Kz.colors
    val log = model.saved.weights
    val locale = LocalLocale.current.platformLocale
    val now = log.lastOrNull()?.kg ?: model.fuel.body()?.weightKg?.toFloat()
    Heading("Weight") { TextAction("Weigh in", onWeigh, flush = true) }
    if (now != null) Txt("${"%.1f".format(locale, now)} kg", Kz.type.title)
    Txt(trendLine(log, locale), Kz.type.label, color = c.inkSoft)
    if (log.size >= 2 && log.last().day > log.first().day) { Gap(Kz.s3); Chart(log) }
}

@Composable
private fun Chart(log: List<WeighIn>) {
    val c = Kz.colors
    val locale = LocalLocale.current.platformLocale
    val from = maxOf(log.first().day, log.last().day - 90)
    // One long ago still gives the line its start.
    val shown = log.indices.filter { log[it].day >= from }.let { if (it.size < 2) listOf(log.lastIndex - 1, log.lastIndex) else it }
    val line = remember(log) { log.trend() }
    val all = shown.flatMap { listOf(log[it].kg, line[it]) }
    val mid = (all.min() + all.max()) / 2; val half = maxOf((all.max() - all.min()) / 2, 1f) * 1.15f
    val first = log[shown.first()].day; val span = (log.last().day - first).coerceAtLeast(1)
    val date = DateTimeFormatter.ofPattern("d MMM", locale)
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Chart of ${shown.size} weigh-ins, ${trendLine(log, locale)}" }) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.height(132.dp).padding(end = Kz.s3), verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
                for (kg in listOf(mid + half, mid, mid - half)) Txt("%.1f".format(locale, kg), Kz.type.label, color = c.inkSoft)
            }
            Canvas(Modifier.weight(1f).height(132.dp)) {
                val top = 8.dp.toPx(); val room = size.height - 2 * top; val side = 6.dp.toPx()
                fun x(i: Int) = side + (size.width - 2 * side) * (log[i].day - first) / span
                fun y(kg: Float) = top + room * (mid + half - kg) / (2 * half)
                for (k in 0..2) { val h = top + room * k / 2; drawLine(c.line, Offset(0f, h), Offset(size.width, h), 1.dp.toPx()) }
                for (i in shown) drawCircle(c.faint, 3.dp.toPx(), Offset(x(i), y(log[i].kg)))
                val path = Path().apply { shown.forEachIndexed { n, i -> if (n == 0) moveTo(x(i), y(line[i])) else lineTo(x(i), y(line[i])) } }
                drawPath(path, c.ink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(c.ink, 6.dp.toPx(), Offset(x(log.lastIndex), y(line.last())))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Kz.s1), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
            Txt(LocalDate.ofEpochDay(first).format(date), Kz.type.label, color = c.inkSoft)
            Txt(LocalDate.ofEpochDay(log.last().day).format(date), Kz.type.label, color = c.inkSoft)
        }
    }
}

@Composable
fun WeighSheet(model: AppModel, visible: Boolean, onClose: () -> Unit) {
    Sheet(visible, onClose) {
        if (!visible) return@Sheet
        val locale = LocalLocale.current.platformLocale
        val log = model.saved.weights
        val was = remember { log.lastOrNull()?.kg ?: model.fuel.body()?.weightKg?.toFloat() }
        // In tenths of a kilogram. Near the last one, so a drag is fine enough; the first time, anything.
        val start = remember { ((was ?: 70f) * 10).roundToInt() }
        var tenths by remember { mutableIntStateOf(start) }
        var older by remember { mutableStateOf(false) }
        val range = if (was == null) 300..2000 else (start - 100).coerceAtLeast(300)..(start + 100).coerceAtMost(2000)
        Txt(if (older) "Weigh-ins" else "Weigh in", Kz.type.headline)
        Gap(Kz.s3)
        if (older) {
            log.takeLast(8).asReversed().forEachIndexed { i, w ->
                if (i > 0) Rule()
                val day = LocalDate.ofEpochDay(w.day).format(DateTimeFormatter.ofPattern("d MMMM", locale))
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(day, Kz.type.body, Modifier.weight(1f))
                    Txt("${"%.1f".format(locale, w.kg)} kg", Kz.type.bodyStrong)
                    IconAction(Ico.CLOSE, "Remove $day", { model.removeWeighIn(w.day) })
                }
            }
            Gap(Kz.s3)
            KeyButton("Done", onClose, Modifier.fillMaxWidth())
        } else {
            NumberSlider("Today", tenths, range, "kg", show = { "%.1f".format(locale, it / 10f) }) { tenths = it }
            val athlete = model.saved.profile?.body?.weightKg != null; val food = model.fuel.targets() != null
            if (athlete || food) {
                Gap(Kz.s2)
                Txt("Your ${listOfNotNull("athlete".takeIf { athlete }, "food targets".takeIf { food }).joinToString(" and ")} will follow.", Kz.type.label, color = Kz.colors.inkSoft)
            }
            Gap(Kz.s4)
            KeyButton("Save", { model.weighIn(tenths / 10f); onClose() }, Modifier.fillMaxWidth(), accent = Kz.colors.primary)
            if (log.isNotEmpty()) TextAction("Earlier weigh-ins", { older = true })
        }
    }
}
