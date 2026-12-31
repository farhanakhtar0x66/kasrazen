package app.kasrazen.feature.fuel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.data.fuel.Entry
import app.kasrazen.feel.feel
import app.kasrazen.fuel.DayTargets
import app.kasrazen.fuel.Food
import app.kasrazen.fuel.Item
import app.kasrazen.fuel.Nutrients
import app.kasrazen.fuel.Trust
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Notices
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** How the logging flow opens: typing, the camera, or a plate that's already filled in. */
sealed interface LogStart {
    data object Search : LogStart
    data object Scan : LogStart
    class Plate(val items: List<Item>, val title: String?) : LogStart
}

/** Today's food: what's left, the macros, and a list where one tap adds a roti. Search and the camera sit under the thumb. */
@Composable
fun FuelPage(model: AppModel, onBack: () -> Unit, onLog: (LogStart) -> Unit) {
    val fm = model.fuel
    val t = fm.targets()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var targetsOpen by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<List<Entry>>(emptyList()) }
    fun undoable(says: String, act: () -> Unit) {
        val before = fm.today
        act()
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            if (snack.showSnackbar(says, "Undo") == SnackbarResult.ActionPerformed) fm.backTo(before)
        }
    }

    Box {
        Page(topInset = false, band = {
            TopBand("Food", onBack) { TextAction(if (t == null) "Set targets" else "Targets", { targetsOpen = true }, Modifier.padding(end = Kz.s2), flush = true) }
        }, bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                // Looks like the field it opens: the search page takes over with the keyboard up.
                Row(
                    Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(50)).background(Kz.colors.key)
                        .clickable(role = Role.Button, onClickLabel = "Search food") { onLog(LogStart.Search) }.padding(horizontal = Kz.s5),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Ico.SEARCH, tint = Kz.colors.inkSoft)
                    Txt("Search food", Kz.type.body, Modifier.padding(start = Kz.s3), color = Kz.colors.inkSoft)
                }
                KeyButton("", { onLog(LogStart.Scan) }, Modifier.size(width = 76.dp, height = 60.dp), accent = Kz.colors.primary, height = 60.dp, icon = Ico.CAMERA,
                    description = "Photograph a plate, or scan a barcode or label")
            }
        }) {
            Left(fm.eaten, t) { targetsOpen = true }
            Gap(Kz.s4)
            Macros(fm.eaten, t)
            Gap(Kz.s2)

            // One row per food, however many times it was logged.
            val eaten = fm.today.groupBy { it.foodId ?: it.name }.values.toList()
            if (eaten.isNotEmpty()) Heading("Eaten today")
            eaten.forEachIndexed { i, lines ->
                if (i > 0) Rule()
                val food = lines.first().foodId?.let { fm.foods[it] }
                val name = FuelModel.short(lines.first().name)
                FoodRow(name, amount(lines, food), lines.any { it.trust == Trust.GUESS }, onClick = { picked = lines }) {
                    PlusMinus(count(lines, food), name,
                        onLess = { undoable("One $name less") { fm.less(lines, food) } },
                        onMore = food?.let { f -> { undoable("Added $name, ${kcal(f)} kcal") { fm.more(f) } } })
                }
            }

            Heading(if (eaten.isEmpty()) "Add with one tap" else "Your usuals")
            fm.suggestion()?.let { m ->
                FoodRow(m.title, "Same as last time", false, onClick = { scope.launch { onLog(LogStart.Plate(fm.itemsOf(m), m.title)) } }) { Plus("Add ${m.title}") { scope.launch { onLog(LogStart.Plate(fm.itemsOf(m), m.title)) } } }
                Rule()
            }
            fm.suggestions.forEachIndexed { i, f ->
                if (i > 0) Rule()
                val name = FuelModel.short(f.name)
                val add = { undoable("Added $name, ${kcal(f)} kcal") { fm.more(f) } }
                FoodRow(name, "${portion(f)}, ${kcal(f)} kcal", false, onClick = add) { Plus("Add $name", add) }
            }

            Heading("Water")
            FoodRow(if (model.water == 1) "1 glass" else "${model.water} glasses", "%.2f L".format(model.water * .25f), false, onClick = null) {
                PlusMinus(model.water.toString(), "water", onLess = { model.setWater(model.water - 1) }, onMore = { model.setWater(model.water + 1) })
            }
            if (fm.week.size >= 2) { Gap(Kz.s2); Week(fm.week, t, fm.day) }
        }
        Notices(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp))
        TargetsSheet(model, targetsOpen) { targetsOpen = false }
        Sheet(picked.isNotEmpty(), { picked = emptyList() }) {
            val lines = picked.ifEmpty { return@Sheet }
            Txt(lines.first().name, Kz.type.headline)
            Txt(lines.joinToString(", ") { "${it.meal.title.lowercase()} ${it.grams.roundToInt()} g" }.replaceFirstChar(Char::uppercase), Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s4)
            val n = Nutrients.sum(lines.map { it.n })
            Row(Modifier.fillMaxWidth()) {
                listOf("kcal" to "${n.kcal.roundToInt()}", "protein" to "${g(n.protein)} g", "carbs" to "${g(n.carbs)} g", "fat" to "${g(n.fat)} g").forEach { (k, v) ->
                    Column(Modifier.weight(1f)) { Txt(v, Kz.type.title); Txt(k, Kz.type.label, color = Kz.colors.inkSoft) }
                }
            }
            if (lines.any { it.trust == Trust.GUESS }) { Gap(Kz.s3); Txt("An estimate: this food isn't in the database.", Kz.type.body, color = Kz.colors.inkSoft) }
            Gap(Kz.s5)
            HoldButton("Hold to remove", { lines.forEach { fm.delete(it) }; picked = emptyList() }, Modifier.fillMaxWidth(), accent = Kz.colors.danger)
        }
    }
}

private val grouped = NumberFormat.getIntegerInstance(Locale.forLanguageTag("en-IN"))
private fun kcal(f: Food) = f.per100.forGrams(f.mainPortion.grams).kcal.roundToInt()

/** "1 katori (150 g)" → "1 katori". Weights stay when they are the portion. */
private fun portion(f: Food) = f.mainPortion.label.substringBefore(" (").ifBlank { f.mainPortion.label }

/** How many main portions these lines add up to: "2", "1.5". */
private fun count(lines: List<Entry>, food: Food?): String {
    val one = food?.mainPortion?.grams ?: return "${lines.size}"
    val k = (lines.sumOf { it.grams } / one * 2).roundToInt() / 2.0
    return if (k < .5) "<½" else if (k == k.toInt().toDouble()) "${k.toInt()}" else "$k"
}

private fun amount(lines: List<Entry>, food: Food?): String {
    val grams = lines.sumOf { it.grams }
    val how = food?.let { Item(it, grams, portionLabel = it.mainPortion.label).amountText().substringBefore(" (") } ?: "${grams.roundToInt()} g"
    return "$how, ${lines.sumOf { it.n.kcal }.roundToInt()} kcal"
}

/** What's left today, over an arc that fills as you eat. */
@Composable
private fun Left(eaten: Nutrients, t: DayTargets?, onTargets: () -> Unit) {
    val c = Kz.colors
    val left = (t?.kcal ?: 0) - eaten.kcal.roundToInt()
    val part = if (t == null) 0f else (eaten.kcal / t.kcal).toFloat().coerceIn(0f, 1f)
    val says = if (t == null) "${eaten.kcal.roundToInt()} kcal eaten" else if (left >= 0) "$left kcal left of ${t.kcal}" else "${-left} kcal over ${t.kcal}"
    Box(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = says }, contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.widthIn(max = 300.dp).fillMaxWidth(.8f).aspectRatio(1.9f)) {
            val w = 16.dp.toPx()
            val box = Size(size.width - w, size.width - w); val at = Offset(w / 2, w / 2)
            drawArc(c.line, 180f, 180f, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
            if (part > 0f) drawArc(if (left < 0 && t != null) c.danger else c.ink, 180f, 180f * part, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(grouped.format(if (t == null) eaten.kcal.roundToInt() else abs(left)), Anek.number(48), maxLines = 1)
            Txt(if (t == null) "kcal eaten" else if (left >= 0) "kcal left" else "kcal over", Kz.type.bodyStrong)
        }
    }
    if (t == null) { Gap(Kz.s3); KeyButton("Set your targets", onTargets, Modifier.fillMaxWidth()) }
    else if (t.training) { Gap(Kz.s1); Txt("A little more today, because you trained", Kz.type.label, Modifier.fillMaxWidth(), color = c.inkSoft, align = androidx.compose.ui.text.style.TextAlign.Center) }
}

@Composable
private fun Macros(n: Nutrients, t: DayTargets?) {
    val c = Kz.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s4)) {
        listOf(Triple("Protein", n.protein to t?.protein, c.protein), Triple("Carbs", n.carbs to t?.carbs, c.carbs),
            Triple("Fat", n.fat to t?.fat, c.fat), Triple("Fibre", n.fiber to t?.fiber, c.fiber)).forEach { (name, v, color) ->
            Column(Modifier.weight(1f)) {
                Txt(name, Anek.label, maxLines = 1)
                Gap(6.dp)
                Bar(if (v.second == null) 0f else (v.first / v.second!!.coerceAtLeast(1)).toFloat(), color = color, height = 8.dp)
                Gap(Kz.s1)
                Txt("${v.first.roundToInt()}${v.second?.let { " / $it" } ?: ""} g", Kz.type.label.copy(fontSize = Anek.label.fontSize), color = c.inkSoft, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FoodRow(name: String, sub: String, estimate: Boolean, onClick: (() -> Unit)?, end: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 68.dp).padding(vertical = Kz.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Kz.s3)) {
            Txt(name, Kz.type.bodyStrong, maxLines = 1)
            Txt(if (estimate) "$sub, estimate" else sub, Kz.type.label, color = Kz.colors.inkSoft, maxLines = 1)
        }
        end()
    }
}

@Composable
private fun Plus(says: String, onClick: () -> Unit) =
    Box(Modifier.background(Kz.colors.key, RoundedCornerShape(16.dp))) { IconAction(Ico.PLUS, says, onClick) }

@Composable
private fun PlusMinus(value: String, what: String, onLess: () -> Unit, onMore: (() -> Unit)?) {
    val f = feel
    Row(Modifier.background(Kz.colors.key, RoundedCornerShape(16.dp)), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Ico.MINUS, "Less $what", { f?.tick(.4f); onLess() }, tint = if (value == "0") Kz.colors.faint else Kz.colors.ink)
        Txt(value, Kz.type.mono, Modifier.widthIn(min = 24.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
        if (onMore != null) IconAction(Ico.PLUS, "More $what", { f?.tick(.6f); onMore() }) else Gap(48.dp)
    }
}

/** Seven days of eating as bars, with the target as a dashed line. */
@Composable
private fun Week(week: Map<Long, Nutrients>, t: DayTargets?, today: Long) {
    val c = Kz.colors
    val max = maxOf(week.values.maxOf { it.kcal }, (t?.kcal ?: 0) * 1.1, 500.0)
    val logged = week.values.filter { it.kcal > 0 }
    Heading("This week") { Txt("${grouped.format((logged.sumOf { it.kcal } / logged.size.coerceAtLeast(1)).roundToInt())} kcal a day", Kz.type.label, color = c.inkSoft) }
    Canvas(Modifier.fillMaxWidth().height(104.dp).semantics { contentDescription = "Calories for the last seven days" }) {
        val w = size.width / 7
        for (i in 0..6) {
            val d = today - 6 + i
            val h = ((week[d]?.kcal ?: 0.0) / max * size.height).toFloat().coerceAtLeast(4.dp.toPx())
            drawRoundRect(if (week[d] == null) c.line else if (d == today) c.ink else c.keyEdge, Offset(i * w + w * .2f, size.height - h), Size(w * .6f, h), CornerRadius(6.dp.toPx()))
        }
        t?.let {
            val y = (size.height - it.kcal / max * size.height).toFloat()
            drawLine(c.inkSoft, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = Kz.s1)) {
        for (i in 0..6) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Txt(LocalDate.ofEpochDay(today - 6 + i).dayOfWeek.getDisplayName(TextStyle.SHORT, LocalLocale.current.platformLocale), Kz.type.label.copy(fontSize = Anek.label.fontSize), color = if (i == 6) c.ink else c.inkSoft, maxLines = 1)
        }
    }
}

private fun g(x: Double) = if (x >= 10) x.roundToInt().toString() else "%.1f".format(x)

fun macroLine(n: Nutrients) = "${g(n.protein)} g protein, ${g(n.carbs)} g carbs, ${g(n.fat)} g fat"
