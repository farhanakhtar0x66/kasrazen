package app.kasrazen.feature.fuel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.data.fuel.Entry
import app.kasrazen.data.fuel.Meal
import app.kasrazen.fuel.DayTargets
import app.kasrazen.fuel.Nutrients
import app.kasrazen.fuel.Trust
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.KeyCap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Moonlight
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.SectionTitle
import app.kasrazen.ui.kit.SealTitle
import app.kasrazen.ui.kit.systemWindow
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.kit.rankField
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.ui.theme.poster
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** How the logging flow opens: typing, the camera, or a plate that's already filled in. */
sealed interface LogStart {
    data object Search : LogStart
    data object Scan : LogStart
    class Plate(val items: List<app.kasrazen.fuel.Item>, val title: String?) : LogStart
}

/** Macro colours, borrowed from the family accents so the app keeps one palette. */
object MacroColors {
    val protein @Composable get() = Kz.colors.legs
    val carbs @Composable get() = Kz.colors.push
    val fat @Composable get() = Kz.colors.pull
    val fiber @Composable get() = Kz.colors.core
}

@Composable
fun FuelPage(model: AppModel, onLog: (LogStart) -> Unit) {
    val fm = model.fuel
    val t = fm.targets()
    val eaten = fm.eaten
    val scope = rememberCoroutineScope()
    var targetsOpen by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Entry?>(null) }

    Box {
        Page(topInset = false, band = {
            TopBand("Fuel", below = if (t == null) "Today’s food log" else if (t.training) "Training day" else "Rest day") {
                TextAction(if (t == null) "Set targets" else "Targets", { targetsOpen = true }, color = Kz.colors.arc)
            }
        }, bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                KeyButton("Scan", { onLog(LogStart.Scan) }, Modifier.weight(1.2f), icon = Ico.SCAN, height = 58.dp, description = "Photograph a plate, or scan a barcode or nutrition label")
                KeyButton("Log food", { onLog(LogStart.Search) }, Modifier.weight(1.8f), accent = Kz.colors.band, height = 58.dp, icon = Ico.PLUS)
            }
        }) {
            if (t == null) {
                Totals(eaten)
            } else Dashboard(eaten, t, fm.targets(training = true)?.kcal?.minus(t.kcal)?.takeIf { !t.training })

            fm.suggestion()?.let { m ->
                Gap(Kz.s5)
                KeyCap({ scope.launch { onLog(LogStart.Plate(fm.itemsOf(m), m.title)) } }, Modifier.fillMaxWidth(), height = 72.dp, label = "Same as last time: ${m.title}") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Kz.s4), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Label("Same as last time?")
                            Txt(m.title, Kz.type.bodyStrong, maxLines = 1)
                        }
                        Txt("↻", Kz.type.title)
                    }
                }
            }

            Meal.entries.forEach { meal ->
                val rows = fm.today.filter { it.meal == meal }
                if (rows.isEmpty()) return@forEach
                Gap(Kz.s5)
                Row(verticalAlignment = Alignment.Bottom) {
                    Txt(meal.title, Kz.type.title, Modifier.weight(1f))
                    Txt("${rows.sumOf { it.n.kcal }.roundToInt()} kcal", Kz.type.mono, color = Kz.colors.inkSoft)
                }
                Gap(Kz.s2)
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(Kz.radius)
                Column(Modifier.fillMaxWidth().clip(shape).background(Kz.colors.key)) {
                    rows.forEachIndexed { i, e ->
                        if (i > 0) Box(Modifier.fillMaxWidth().padding(start = Kz.s4).height(1.dp).background(Kz.colors.line))
                        Row(Modifier.fillMaxWidth().clickable { picked = e }.padding(horizontal = Kz.s4, vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                            TrustDot(e.trust)
                            Column(Modifier.weight(1f).padding(start = Kz.s2)) {
                                Txt(e.name, Kz.type.bodyStrong, maxLines = 1)
                                Label(amountOf(e), e.addons.joinToString(" ") { it.label })
                            }
                            Txt("${e.n.kcal.roundToInt()}", Kz.type.mono)
                        }
                    }
                }
            }
            if (fm.ready && fm.today.isEmpty()) {
                Gap(Kz.s5)
                QuickFoods(model) { items -> onLog(LogStart.Plate(items, null)) }
            }
            Gap(Kz.s6)
            Week(fm.week, t, fm.day)
        }
        TargetsSheet(model, targetsOpen) { targetsOpen = false }
        Sheet(picked != null, { picked = null }) {
            picked?.let { e ->
                Label(e.meal.title, amountOf(e))
                Txt(e.name, Kz.type.headline)
                Gap(Kz.s2)
                Txt(macroLine(e.n), Kz.type.mono)
                Gap(Kz.s5)
                HoldButton("Hold to remove", { fm.delete(e); picked = null }, accent = Kz.colors.danger)
            }
        }
    }
}

/** The day at a glance: energy left as the big number, then a bar each for the macros. */
@Composable
private fun Dashboard(eaten: Nutrients, t: DayTargets, trainingBonus: Int?) {
    val left = t.kcal - eaten.kcal.roundToInt()
    val c = Kz.colors
    // One sign for the day: what's left, at gate scale, with the four macros under it.
    Column(Modifier.fillMaxWidth().systemWindow(c.isDark, true).padding(18.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Odometer(kotlin.math.abs(left), Kz.type.display.copy(fontSize = Kz.type.display.fontSize * 1.4f), color = c.ink)
            Txt(if (left >= 0) "kcal left today" else "kcal over today", Kz.type.title, Modifier.padding(start = Kz.s2, bottom = Kz.s1), color = if (left >= 0) c.inkSoft else c.danger)
        }
        Gap(Kz.s2)
        DarkBar(eaten.kcal.toFloat() / t.kcal, if (left >= 0) c.band else c.danger)
        if (trainingBonus != null && trainingBonus > 0) {
            Gap(Kz.s2)
            Txt("+$trainingBonus kcal on training days", Kz.type.label, color = c.inkSoft)
        }
        Gap(Kz.s4)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s4)) {
            Macro("Protein", eaten.protein, t.protein, MacroColors.protein, Modifier.weight(1f))
            Macro("Carbs", eaten.carbs, t.carbs, MacroColors.carbs, Modifier.weight(1f))
        }
        Gap(Kz.s3)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s4)) {
            Macro("Fat", eaten.fat, t.fat, MacroColors.fat, Modifier.weight(1f))
            Macro("Fiber", eaten.fiber, t.fiber, MacroColors.fiber, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DarkBar(progress: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(Kz.colors.line, androidx.compose.foundation.shape.RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(8.dp).background(color, androidx.compose.foundation.shape.RoundedCornerShape(50)))
    }
}

@Composable
private fun Macro(name: String, got: Double, aim: Int, color: Color, modifier: Modifier) {
    val c = Kz.colors
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Txt(name, Kz.type.label, Modifier.weight(1f), color = c.inkSoft)
            Txt("${got.roundToInt()}", Kz.type.mono, color = c.ink)
            Txt(" / $aim g", Kz.type.label, color = c.inkSoft)
        }
        Gap(Kz.s1)
        DarkBar(got.toFloat() / aim.coerceAtLeast(1), color)
    }
}

/** Without targets: just what's been eaten. */
@Composable
private fun Totals(n: Nutrients) {
    Column(Modifier.fillMaxWidth().rankField().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(n.kcal.roundToInt().toString(), poster(56), Modifier.padding(end = 10.dp), color = Kz.colors.band)
            Txt("kcal logged", Kz.type.bodyStrong, color = Color.White)
        }
        Gap(16.dp)
        val macros = listOf("Protein" to n.protein, "Carbs" to n.carbs, "Fat" to n.fat, "Fiber" to n.fiber)
        val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
        macros.chunked(if (large) 2 else 4).forEach { group ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                group.forEach { (name, grams) ->
                    Column(Modifier.weight(1f)) {
                        Txt(name, Kz.type.label, color = Moonlight)
                        Txt("${grams.roundToInt()} g", Kz.type.mono, color = Color.White)
                    }
                }
            }
        }
    }
}

/** Last seven days: a bar per day against the target line; workout days get a dot. */
@Composable
private fun Week(week: Map<Long, Nutrients>, t: DayTargets?, today: Long) {
    if (week.isEmpty()) return
    val ink = Kz.colors.ink
    val soft = Kz.colors.inkSoft
    val accent = Kz.colors.primary
    Label("This week", "kcal")
    Gap(Kz.s2)
    val max = maxOf(week.values.maxOf { it.kcal }, (t?.kcal ?: 0).toDouble() * 1.15, 500.0)
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val w = size.width / 7
        for (i in 0..6) {
            val d = today - 6 + i
            val v = week[d]?.kcal ?: 0.0
            val h = (v / max * size.height).toFloat()
            drawRoundRect(if (d == today) accent else ink.copy(alpha = 0.75f), Offset(i * w + w * 0.22f, size.height - h), Size(w * 0.56f, h), CornerRadius(6f))
        }
        t?.let {
            val y = (size.height - it.kcal / max * size.height).toFloat()
            drawLine(soft, Offset(0f, y), Offset(size.width, y), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        for (i in 0..6) {
            val d = LocalDate.ofEpochDay(today - 6 + i)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Txt(d.dayOfWeek.name.take(1), Kz.type.label, color = Kz.colors.inkSoft) }
        }
    }
}

@Composable
fun TrustDot(t: Trust, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).background(trustColor(t), CircleShape))
}

@Composable
fun trustColor(t: Trust): Color = when (t) {
    Trust.EXACT -> Kz.colors.core
    Trust.GROUNDED -> Kz.colors.legs
    Trust.GUESS -> Kz.colors.pull
}

fun macroLine(n: Nutrients) = "P ${n.protein.f1()}  ·  C ${n.carbs.f1()}  ·  F ${n.fat.f1()}  ·  Fib ${n.fiber.f1()}"

private fun Double.f1() = if (this >= 10) roundToInt().toString() else "%.1f".format(this)

private fun amountOf(e: Entry): String = "${e.grams.roundToInt()} g"

/** The everyday foods of an Indian home, by their exact foods.db rows: one tap each on an empty day. */
private val STAPLES = listOf(
    "Roti" to "Roti / chapati (plain, no ghee)",
    "Dal" to "Dal tadka (toor / arhar)",
    "Rice" to "Rice, plain (boiled chawal)",
    "Dahi" to "Dahi (curd, whole milk)",
    "Egg" to "Egg, boiled",
    "Paneer" to "Paneer",
    "Soya chunks" to "Soya chunks (dry)",
)

/** The empty day's shortcut: the staples, one tap each, straight to the plate at their usual portion. */
@Composable
private fun QuickFoods(model: AppModel, onPick: (List<app.kasrazen.fuel.Item>) -> Unit) {
    val fm = model.fuel
    val scope = rememberCoroutineScope()
    fun pick(name: String) = scope.launch {
        fm.named(name)?.let { f ->
            onPick(listOf(app.kasrazen.fuel.Item(f, f.mainPortion.grams, source = app.kasrazen.fuel.Source.SEARCH,
                trust = Trust.EXACT, portionLabel = f.mainPortion.label)))
        }
    }
    SealTitle("Quick add", size = 17)
    Gap(10.dp)
    Column(Modifier.fillMaxWidth().systemWindow(Kz.colors.isDark).padding(6.dp)) {
        STAPLES.chunked(2).forEachIndexed { index, row ->
            if (index > 0) Rule(Modifier.padding(horizontal = 14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                row.forEachIndexed { i, (label, name) ->
                    if (i == 1) Box(Modifier.width(1.dp).height(22.dp).background(Kz.colors.line))
                    Row(Modifier.weight(1f).clickable(onClickLabel = "Add $label") { pick(name) }
                        .padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(label, Kz.type.bodyStrong, Modifier.weight(1f))
                        Icon(Ico.PLUS, tint = Kz.colors.arc, size = 20.dp)
                    }
                }
            }
        }
    }
}
