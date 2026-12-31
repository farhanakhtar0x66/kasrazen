package app.kasrazen.feature.fuel

import app.kasrazen.fuel.CloudError
import app.kasrazen.fuel.OilLevel
import app.kasrazen.fuel.Fat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.data.fuel.FoodDb
import app.kasrazen.data.fuel.Meal
import app.kasrazen.feel.feel
import app.kasrazen.fuel.Addon
import app.kasrazen.fuel.Food
import app.kasrazen.fuel.Item
import app.kasrazen.fuel.Nutrients
import app.kasrazen.fuel.Source
import app.kasrazen.fuel.Trust
import app.kasrazen.fuel.scaled
import app.kasrazen.ui.kit.Chip
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.KeyCap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class Step { SEARCH, CONFIRM, SCAN }

/**
 * Logging, start to finish: find or scan foods into a plate, check it on one screen, log it.
 * Back walks one step back (confirm → search), then closes.
 */
@Composable
fun LogFlow(model: AppModel, start: LogStart, onClose: () -> Unit) {
    val plate = remember { mutableStateListOf<Item>().apply { if (start is LogStart.Plate) addAll(start.items) } }
    var title by remember { mutableStateOf((start as? LogStart.Plate)?.title) }
    var notice by remember { mutableStateOf<String?>(null) }
    var fromPhoto by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(when (start) { LogStart.Scan -> Step.SCAN; is LogStart.Plate -> Step.CONFIRM; else -> Step.SEARCH }) }
    val back = { if (step != Step.CONFIRM && plate.isNotEmpty()) step = Step.CONFIRM else onClose() }
    BackHandler { back() }
    fun add(items: List<Item>, name: String? = null) {
        if (plate.isEmpty() && name != null) title = name else if (plate.isNotEmpty()) title = null
        plate += items
        step = Step.CONFIRM
    }
    Box(Modifier.fillMaxSize().background(Kz.colors.paper)) {
        when (step) {
            Step.SEARCH -> SearchStep(model, plate.size, back, onScan = { step = Step.SCAN }, onAdd = ::add)
            Step.SCAN -> Scan(model, onClose = back,
                onFood = { f -> add(listOf(Item(f, f.mainPortion.grams, source = Source.BARCODE, trust = Trust.EXACT, portionLabel = f.mainPortion.label))) },
                onPlate = { items, name, missed ->
                    fromPhoto = true
                    notice = when {
                        items.isEmpty() && missed.isEmpty() -> "Couldn't tell. Say what it is below."
                        missed.isNotEmpty() -> "Not in the food list: ${missed.joinToString()}"
                        else -> null
                    }
                    add(items, name)
                })
            Step.CONFIRM -> ConfirmStep(model, plate, title, notice, fromPhoto, onAddMore = { notice = null; step = Step.SEARCH }, onClose = onClose)
        }
    }
}

// ---------------------------------------------------------------- Search

@Composable
private fun SearchStep(model: AppModel, onPlate: Int, onBack: () -> Unit, onScan: () -> Unit, onAdd: (List<Item>, String?) -> Unit) {
    val fm = model.fuel
    var q by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<FoodDb.Found?>(null) }
    var quick by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(q) {
        if (q.isBlank()) { found = null; return@LaunchedEffect }
        delay(120)
        found = fm.search(q)
    }
    fun one(f: Food, src: Source = Source.SEARCH) = Item(f, f.mainPortion.grams, source = src, trust = Trust.EXACT, portionLabel = f.mainPortion.label)

    Page(topInset = false, band = { TopBand(if (onPlate > 0) "Add another" else "Add food", onBack) }, bottom = {
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
            Row(Modifier.weight(1f).height(60.dp).background(Kz.colors.key, RoundedCornerShape(50)).padding(start = Kz.s5, end = Kz.s1), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ico.SEARCH, tint = Kz.colors.inkSoft)
                Box(Modifier.weight(1f).padding(start = Kz.s3), contentAlignment = Alignment.CenterStart) {
                    if (q.isEmpty()) Txt("Rajma chawal, 2 roti", Kz.type.body, color = Kz.colors.inkSoft, maxLines = 1)
                    BasicTextField(q, { q = it.take(60) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search food" },
                        textStyle = Kz.type.body.copy(color = Kz.colors.ink), cursorBrush = SolidColor(Kz.colors.primary), singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None))
                }
                if (q.isNotEmpty()) IconAction(Ico.CLOSE, "Clear", { q = "" })
            }
            if (q.isEmpty()) KeyButton("", onScan, Modifier.size(width = 76.dp, height = 60.dp), accent = Kz.colors.primary, height = 60.dp, icon = Ico.CAMERA, description = "Photograph a plate, or scan a barcode or label")
        }
    }) {
        val f = found
        if (q.isBlank() || f == null) {
            if (fm.meals.isNotEmpty()) {
                Heading("Your plates")
                fm.meals.take(6).forEach { m ->
                    ResultRow(m.title, "${m.items.size} items", null, Modifier.clickable { scope.launch { onAdd(fm.itemsOf(m), m.title) } })
                }
            }
            if (fm.frequent.isNotEmpty()) {
                Heading("Often")
                fm.frequent.forEach { (id, name) ->
                    ResultRow(name, null, null, Modifier.clickable { scope.launch { fm.food(id)?.let { onAdd(listOf(one(it)), null) } } })
                }
            }
            TextAction("Add something by its numbers", { quick = true }, flush = true)
            return@Page
        }
        if (f.plate.size >= 2) {
            Gap(Kz.s3)
            val items = f.plate.map { one(it) }
            KeyCap({ onAdd(items, null) }, Modifier.fillMaxWidth(), height = 76.dp, face = Kz.colors.band, label = "Use this plate") {
                Row(Modifier.fillMaxWidth().padding(horizontal = Kz.s4), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label("Plate", "${Nutrients.sum(items.map { it.nutrients }).kcal.roundToInt()} kcal", color = Kz.colors.onBand)
                        Txt(f.plate.joinToString(" + ") { FuelModel.short(it.name) }, Kz.type.bodyStrong, color = Kz.colors.onBand, maxLines = 1)
                    }
                    Icon(Ico.NEXT, tint = Kz.colors.onBand)
                }
            }
        }
        Gap(Kz.s2)
        if (f.results.isEmpty()) {
            Txt("No match for \"$q\".", Kz.type.body, color = Kz.colors.inkSoft)
            TextAction("Add it by its numbers", { quick = true }, flush = true)
        }
        f.results.forEach { r ->
            when (r) {
                is FoodDb.Result.One -> {
                    val p = r.food.mainPortion
                    ResultRow(r.food.name, "${p.label} · ${r.food.per100.forGrams(p.grams).kcal.roundToInt()} kcal", r.food.brand ?: packName(r.food.pack).takeIf { it != "Indian" },
                        Modifier.clickable { onAdd(listOf(one(r.food)), null) })
                }
                is FoodDb.Result.Combo -> ResultRow(r.name, "Plate · ${r.items.size} items · ${Nutrients.sum(r.items.map { it.nutrients }).kcal.roundToInt()} kcal", null,
                    Modifier.clickable { onAdd(r.items, r.name) })
            }
        }
    }
    QuickAdd(model, quick, { quick = false }) { item -> quick = false; onAdd(listOf(item), null) }
}

@Composable
private fun ResultRow(title: String, sub: String?, tag: String?, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(title, Kz.type.bodyStrong, maxLines = 2)
                if (sub != null) Label(sub)
            }
            if (tag != null) Txt(tag, Kz.type.label, color = Kz.colors.inkSoft)
        }
        Rule()
    }
}

private fun packName(p: String) = when (p) {
    "core_in", "indb" -> "Indian"
    "off_in" -> "Packet"
    "mine" -> "Yours"
    else -> ""
}

// ---------------------------------------------------------------- Confirm

@Composable
private fun ConfirmStep(model: AppModel, plate: MutableList<Item>, title: String?, notice: String?, fromPhoto: Boolean, onAddMore: () -> Unit, onClose: () -> Unit) {
    val fm = model.fuel
    var meal by remember { mutableStateOf(Meal.at()) }
    // A photo's plate: what the reader said (to learn from the user's changes), how oily it was, the user's words.
    val read = remember { plate.toList() }
    var oil by remember { mutableStateOf(Fat.guess(plate.map { it.hiddenFat })) }
    var words by remember { mutableStateOf("") }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var fixNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val withOil = Fat.apply(plate, oil)
    val total = Nutrients.sum(withOil.map { it.nutrients })
    val f = feel
    fun swap(items: List<Item>) { plate.clear(); plate.addAll(items) }

    /** The user's words first fix the plate from the database; whatever they name that isn't found goes to Gemini. */
    fun fix() {
        val text = words.trim().takeIf { it.isNotEmpty() } ?: return
        busy = true; fixNote = null
        scope.launch {
            try {
                said = listOfNotNull(said, text).joinToString("; ")
                val r = fm.applyWords(text, plate.toList())
                swap(r.items)
                if (r.unknown.isNotEmpty()) {
                    if (fm.keys.ready) {
                        val g = fm.askGemini(plate.toList(), correction = text)
                        if (g.items.isNotEmpty()) swap(g.items)
                        fixNote = g.unmatched.takeIf { it.isNotEmpty() }?.let { "Not in the food list: ${it.joinToString()}" }
                    } else fixNote = "Not found: ${r.unknown.joinToString()}"
                }
                words = ""
                f?.tick(0.5f)
            } catch (e: CloudError) { fixNote = e.message } finally { busy = false }
        }
    }

    fun secondOpinion() {
        busy = true; fixNote = null
        scope.launch {
            try {
                val g = fm.askGemini(plate.toList(), correction = words.trim().ifEmpty { null })
                if (g.items.isNotEmpty()) { swap(g.items); oil = Fat.guess(g.items.map { it.hiddenFat }) } else fixNote = "Gemini didn't see any food."
                f?.tick(0.5f)
            } catch (e: CloudError) { fixNote = e.message } finally { busy = false }
        }
    }
    Page(hideBottomWhileTyping = true, topInset = false, band = {
        TopBand(title ?: when (plate.size) { 0 -> "Your plate"; 1 -> FuelModel.short(plate[0].food.name); else -> "${plate.size} foods" }, onClose)
    }, bottom = {
        if (plate.size > 1) Txt(macroLine(total), Kz.type.label, Modifier.fillMaxWidth(), color = Kz.colors.inkSoft, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
            Meal.entries.forEach { m -> Box(Modifier.clickable { f?.tick(0.3f); meal = m }) { Chip(m.title, accent = if (m == meal) Kz.colors.band else null) } }
        }
        KeyButton("Add ${total.kcal.roundToInt()} kcal", {
            if (fromPhoto) fm.learn(read, plate.toList(), said)
            fm.log(withOil, meal, title); f?.restDone(); onClose()
        }, Modifier.fillMaxWidth(),
            accent = Kz.colors.primary, height = 60.dp, enabled = plate.isNotEmpty())
    }) {
        if (fromPhoto) {
            Txt("Is this right?", Kz.type.title)
            // The phone names the main dish only; Gemini reads the whole plate.
            Txt(if (fm.readBy == FuelModel.Reader.GEMINI) "Read by Gemini. Check the amounts." else "Your phone spots the main dish. Add the rest and check the amounts.", Kz.type.body, color = Kz.colors.inkSoft)
            fm.readNote?.let { Gap(Kz.s1); Txt(it, Kz.type.body, color = Kz.colors.danger) }
            Gap(Kz.s3)
        }
        notice?.let { Txt(it, Kz.type.body, color = Kz.colors.danger); Gap(Kz.s3) }
        plate.forEachIndexed { i, item ->
            ItemCard(withOil.getOrElse(i) { item }, onChange = { plate[i] = it.copy(addons = it.addons.filterNot { a -> a.label.startsWith("Oil: ") }) },
                onRemove = { plate.removeAt(i) })
            Gap(Kz.s3)
        }
        KeyButton("Add another food", onAddMore, Modifier.fillMaxWidth(), icon = Ico.PLUS)
        if (plate.any { Fat.cooked(it.food) }) {
            Gap(Kz.s2)
            Heading("Cooking oil")
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                OilLevel.entries.forEach { lv -> Box(Modifier.clickable { f?.tick(0.3f); oil = lv }) { Chip(lv.label, accent = if (lv == oil) Kz.colors.band else null) } }
            }
        }
        if (fromPhoto) {
            Gap(Kz.s2)
            Heading("Something wrong?")
            Field("Say it in words, like: rajma not dal, 2 roti", words, { words = it }, number = false, max = 200)
            Gap(Kz.s2)
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                KeyButton(if (busy) "Fixing…" else "Fix it", ::fix, Modifier.weight(1f), height = 48.dp, enabled = !busy && words.isNotBlank())
                if (fm.keys.enabled) KeyButton("Ask Gemini", ::secondOpinion, Modifier.weight(1f), height = 48.dp, enabled = !busy)
            }
            fixNote?.let { Gap(Kz.s2); Txt(it, Kz.type.body, color = Kz.colors.danger) }
        }
    }
}

/** One food on the plate: amount keys, a gram slider, named portions and the hidden-fat chips. Everything updates live. */
@Composable
private fun ItemCard(item: Item, onChange: (Item) -> Unit, onRemove: () -> Unit) {
    val n = item.nutrients
    val main = item.food.mainPortion
    val shape = RoundedCornerShape(Kz.radius)
    val f = feel
    // The four amount keys cover most plates; exact grams, named portions and extras open from the grams.
    var more by remember(item.food.id) { mutableStateOf(item.addons.isNotEmpty()) }
    Column(Modifier.fillMaxWidth().background(Kz.colors.key, shape).padding(Kz.s4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                // Only the case worth flagging gets a tag: no database match, so the numbers are an estimate.
                Txt(FuelModel.short(item.food.name), Kz.type.bodyStrong, maxLines = 2)
                if (item.trust == Trust.GUESS) Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Estimate, not in the database")
                }
            }
            IconAction(Ico.DELETE, "Remove ${item.food.name}", onRemove, tint = Kz.colors.inkSoft)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Txt("${n.kcal.roundToInt()}", Kz.type.headline)
            Txt(" kcal", Kz.type.label, Modifier.padding(bottom = 6.dp), color = Kz.colors.inkSoft)
            Box(Modifier.weight(1f))
            Row(
                Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = if (more) "Fewer options" else "Exact amount and extras") { f?.tick(0.3f); more = !more }
                    .padding(start = Kz.s3, top = Kz.s1, bottom = Kz.s1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("${item.grams.roundToInt()} g", Kz.type.title)
                Icon(Ico.PEN, Modifier.padding(start = Kz.s2), tint = if (more) Kz.colors.ink else Kz.colors.inkSoft, size = 18.dp)
            }
        }
        Txt(macroLine(n), Kz.type.label, color = Kz.colors.inkSoft, maxLines = 1)
        Gap(Kz.s3)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
            listOf(0.5, 1.0, 1.5, 2.0).forEach { k ->
                val on = kotlin.math.abs(item.grams - main.grams * k) < 0.5
                KeyCap({ f?.tick(0.4f); onChange(item.scaled(k).copy(portionLabel = main.label)) }, Modifier.weight(1f), height = 44.dp,
                    face = if (on) Kz.colors.band else Kz.colors.paper, label = "${k}× ${main.label}") {
                    Txt(if (k == 1.0) "1×" else "${k}×".replace(".0", ""), Kz.type.bodyStrong, color = if (on) Kz.colors.onBand else Kz.colors.ink)
                }
            }
        }
        Gap(Kz.s1)
        Label("1× = ${main.label}")
        if (!more) return@Column
        Gap(Kz.s3)
        GramSlider(item.grams, max = maxOf(main.grams * 3, 300.0)) { g -> onChange(item.copy(grams = g)) }
        if (item.food.portions.size > 1) {
            Gap(Kz.s3)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                item.food.portions.forEach { p ->
                    Box(Modifier.clickable { f?.tick(0.3f); onChange(item.copy(grams = p.grams, portionLabel = p.label)) }) {
                        Chip("${p.label} · ${p.grams.roundToInt()} g", accent = if (kotlin.math.abs(item.grams - p.grams) < 0.5) Kz.colors.band else null)
                    }
                }
            }
        }
        if (item.likelyHiddenFat) {
            Gap(Kz.s3)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                // Oil is the plate-wide Cooking oil pills; these are the extras added on top.
                (Addon.ALL - Addon.OIL).forEach { a ->
                    val count = item.addons.count { it == a }
                    Box(Modifier.pointerInput(item) {
                        detectTapGestures(onTap = { f?.tick(0.4f); onChange(item.copy(addons = item.addons + a)) },
                            onLongPress = { if (count > 0) onChange(item.copy(addons = item.addons - a)) })
                    }) {
                        Chip(if (count > 1) "${a.label} ×$count (+${(a.add.kcal * count).roundToInt()})" else "${a.label} (+${a.add.kcal.roundToInt()})",
                            accent = if (count > 0) Kz.colors.band else null)
                    }
                }
            }
            if (item.addons.isNotEmpty()) TextAction("Clear extras", { onChange(item.copy(addons = emptyList())) })
        }
    }
}

/** Drag or tap along the track to set grams, in 5 g steps. */
@Composable
private fun GramSlider(grams: Double, max: Double, onChange: (Double) -> Unit) {
    var width by remember { mutableStateOf(1) }
    val f = feel
    val frac = (grams / max).toFloat().coerceIn(0f, 1f)
    fun at(x: Float) = ((x / width).coerceIn(0f, 1f) * max / 5).roundToInt().coerceAtLeast(1) * 5.0
    val density = LocalDensity.current
    Box(
        Modifier.fillMaxWidth().height(36.dp).onSizeChanged { width = it.width }
            .semantics { contentDescription = "Amount ${grams.roundToInt()} grams" }
            .pointerInput(max) { detectTapGestures { onChange(at(it.x)) } }
            .pointerInput(max) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val g = at(change.position.x)
                    if (g != grams) { f?.tick(0.15f); onChange(g) }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(Kz.colors.ink.copy(alpha = 0.12f), RoundedCornerShape(50)))
        Box(Modifier.fillMaxWidth(frac).height(6.dp).background(Kz.colors.ink, RoundedCornerShape(50)))
        val knob = with(density) { (frac * width).toDp() - 12.dp }
        Box(Modifier.offset(x = knob.coerceAtLeast(0.dp)).size(24.dp).background(Kz.colors.paper, CircleShape).border(2.dp, Kz.colors.ink, CircleShape))
    }
}

// ---------------------------------------------------------------- Quick add

@Composable
private fun QuickAdd(model: AppModel, visible: Boolean, onDismiss: () -> Unit, onDone: (Item) -> Unit) {
    val scope = rememberCoroutineScope()
    Sheet(visible, onDismiss) {
        var name by remember { mutableStateOf("") }
        var kcal by remember { mutableStateOf("") }
        var p by remember { mutableStateOf("") }
        var c by remember { mutableStateOf("") }
        var fat by remember { mutableStateOf("") }
        Txt("What did you eat?", Kz.type.headline)
        Gap(Kz.s3)
        Field("Name", name, { name = it }, number = false, max = 80)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            Field("kcal", kcal, { kcal = it }, Modifier.weight(1f))
            Field("Protein g", p, { p = it }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            Field("Carbs g", c, { c = it }, Modifier.weight(1f))
            Field("Fat g", fat, { fat = it }, Modifier.weight(1f))
        }
        Gap(Kz.s4)
        val k = kcal.toDoubleOrNull()
        val pd = p.toDoubleOrNull() ?: 0.0; val cd = c.toDoubleOrNull() ?: 0.0; val fd = fat.toDoubleOrNull() ?: 0.0
        val energy = k ?: (4 * pd + 4 * cd + 9 * fd)
        KeyButton("Add ${energy.roundToInt()} kcal", {
            scope.launch {
                val food = model.fuel.makeFood(name.ifBlank { "Quick add" }, Nutrients(energy, pd, cd, fd), 100.0, null)
                onDone(Item(food, 100.0, source = Source.QUICK, trust = Trust.EXACT, portionLabel = "1 serving"))
            }
        }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, enabled = energy > 0)
    }
}

/** A labelled box to type in. */
@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = true, max: Int = 40) {
    Column(modifier.padding(vertical = Kz.s2)) {
        Txt(label, Kz.type.label, color = Kz.colors.inkSoft)
        Gap(Kz.s1)
        BasicTextField(value, { v -> onChange(if (number) v.filter { it.isDigit() || it == '.' }.take(6) else v.take(max)) },
            Modifier.fillMaxWidth().semantics { contentDescription = label },
            textStyle = Kz.type.bodyStrong.copy(color = Kz.colors.ink), cursorBrush = SolidColor(Kz.colors.primary), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
                capitalization = if (number) KeyboardCapitalization.None else KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Box(Modifier.background(Kz.colors.key, RoundedCornerShape(16.dp)).padding(horizontal = Kz.s4).height(52.dp), contentAlignment = Alignment.CenterStart) { inner() }
            })
    }
}
