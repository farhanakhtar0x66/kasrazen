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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.KeyCap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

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
        Page(topInset = false, bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                KeyButton("Scan", { onLog(LogStart.Scan) }, Modifier.weight(1f), height = 64.dp, description = "Photograph a plate, or scan a barcode or nutrition label")
                KeyButton("Log food", { onLog(LogStart.Search) }, Modifier.weight(2f), accent = Kz.colors.push, height = 64.dp, icon = Ico.PLUS)
            }
        }) {
            Gap(Kz.s3)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(if (t?.training == true) "Training day" else "Rest day", modifier = Modifier.weight(1f))
                TextAction("Targets", { targetsOpen = true })
            }
            if (t == null) {
                Gap(Kz.s3)
                KeyButton("Set targets", { targetsOpen = true }, Modifier.fillMaxWidth())
                Gap(Kz.s4)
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
                Label(meal.title, "${rows.sumOf { it.n.kcal }.roundToInt()} kcal")
                Gap(Kz.s1)
                Rule()
                rows.forEach { e ->
                    Row(Modifier.fillMaxWidth().clickable { picked = e }.padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                        TrustDot(e.trust)
                        Column(Modifier.weight(1f).padding(start = Kz.s2)) {
                            Txt(e.name, Kz.type.bodyStrong, maxLines = 1)
                            Label(amountOf(e), e.addons.joinToString(" ") { it.label })
                        }
                        Txt("${e.n.kcal.roundToInt()}", Kz.type.mono)
                    }
                    Rule()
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
    Gap(Kz.s2)
    Row(verticalAlignment = Alignment.Bottom) {
        Odometer(kotlin.math.abs(left), Kz.type.display.copy(fontSize = Kz.type.display.fontSize * 1.5f))
        Column(Modifier.padding(start = Kz.s2, bottom = Kz.s2)) {
            Label(if (left >= 0) "kcal left" else "kcal over", color = if (left >= 0) Kz.colors.inkSoft else Kz.colors.danger)
        }
    }
    Gap(Kz.s2)
    Bar(eaten.kcal.toFloat() / t.kcal, height = 8.dp, color = if (left >= 0) Kz.colors.ink else Kz.colors.danger)
    if (trainingBonus != null && trainingBonus > 0) {
        Gap(Kz.s2)
        Label("+$trainingBonus kcal on training days")
    }
    Gap(Kz.s4)
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        Macro("Protein", eaten.protein, t.protein, MacroColors.protein, Modifier.weight(1f))
        Macro("Carbs", eaten.carbs, t.carbs, MacroColors.carbs, Modifier.weight(1f))
    }
    Gap(Kz.s3)
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        Macro("Fat", eaten.fat, t.fat, MacroColors.fat, Modifier.weight(1f))
        Macro("Fiber", eaten.fiber, t.fiber, MacroColors.fiber, Modifier.weight(1f))
    }
}

@Composable
private fun Macro(name: String, got: Double, aim: Int, color: Color, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Label(name, modifier = Modifier.weight(1f))
            Txt("${got.roundToInt()}", Kz.type.title)
            Txt(" / $aim g", Kz.type.label, Modifier.padding(bottom = 3.dp), color = Kz.colors.inkSoft)
        }
        Gap(Kz.s1)
        Bar(got.toFloat() / aim.coerceAtLeast(1), color = color)
    }
}

/** Without targets: just what's been eaten. */
@Composable
private fun Totals(n: Nutrients) {
    Label("Today")
    Txt("${n.kcal.roundToInt()} kcal", Kz.type.headline)
    Txt(macroLine(n), Kz.type.mono, color = Kz.colors.inkSoft)
}

/** Last seven days: a bar per day against the target line; workout days get a dot. */
@Composable
private fun Week(week: Map<Long, Nutrients>, t: DayTargets?, today: Long) {
    if (week.isEmpty()) return
    val ink = Kz.colors.ink
    val soft = Kz.colors.inkSoft
    val accent = Kz.colors.push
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

/** Staples for a first log: what Indian home plates are made of. Your own usual foods replace them once you have some. */
private val STAPLES = listOf("Roti / chapati", "Dal", "Rice, cooked", "Dahi")

/**
 * The empty day's shortcut: four foods, one tap each, straight to the plate. Your most-logged foods
 * when there are any; otherwise roti, dal, rice and dahi.
 */
@Composable
private fun QuickFoods(model: AppModel, onPick: (List<app.kasrazen.fuel.Item>) -> Unit) {
    val fm = model.fuel
    val scope = rememberCoroutineScope()
    val mine = fm.frequent.take(4)
    val names = if (mine.size >= 2) mine.map { it.second } else STAPLES
    fun item(f: app.kasrazen.fuel.Food) = app.kasrazen.fuel.Item(f, f.mainPortion.grams, source = app.kasrazen.fuel.Source.SEARCH,
        trust = Trust.EXACT, portionLabel = f.mainPortion.label)
    fun pick(i: Int) = scope.launch {
        val food = if (mine.size >= 2) fm.food(mine[i].first)
        else fm.search(STAPLES[i]).results.filterIsInstance<app.kasrazen.data.fuel.FoodDb.Result.One>().firstOrNull()?.food
        food?.let { onPick(listOf(item(it))) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) {
        names.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                row.forEachIndexed { c, n ->
                    KeyButton(FuelModel.short(n), { pick(r * 2 + c) }, Modifier.weight(1f), height = 52.dp, icon = Ico.PLUS, description = "Add ${FuelModel.short(n)}")
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}
