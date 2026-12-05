package app.kasrazen.feature.fuel

import app.kasrazen.data.fuel.ai.CnnRouter
import app.kasrazen.data.fuel.ai.DeviceClass
import app.kasrazen.data.fuel.ai.GemmaVision
import app.kasrazen.data.fuel.ai.KitRouter
import app.kasrazen.data.fuel.ai.ModelStore
import app.kasrazen.data.fuel.ai.RouterEngine
import app.kasrazen.fuel.Ground
import app.kasrazen.fuel.ScaleHint

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kasrazen.AppModel
import app.kasrazen.data.fuel.Diary
import app.kasrazen.data.fuel.Entry
import app.kasrazen.data.fuel.FoodDb
import app.kasrazen.data.fuel.Meal
import app.kasrazen.data.fuel.SavedMeal
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Sex
import app.kasrazen.fuel.Aim
import app.kasrazen.fuel.DayTargets
import app.kasrazen.fuel.Food
import app.kasrazen.fuel.Item
import app.kasrazen.fuel.Memory
import app.kasrazen.fuel.Nutrients
import app.kasrazen.fuel.Source
import app.kasrazen.fuel.Targets
import app.kasrazen.fuel.Trust
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Everything the Fuel tab shows and does. Owned by [AppModel]; the databases open off the main thread. */
class FuelModel(private val ctx: Context, private val scope: CoroutineScope, private val host: AppModel) {
    private val dbs = scope.async(Dispatchers.IO) { FoodDb.open(ctx) to Diary.open(ctx) }
    private suspend fun db() = dbs.await().first
    private suspend fun diary() = dbs.await().second

    var ready by mutableStateOf(false); private set
    var today by mutableStateOf<List<Entry>>(emptyList()); private set
    var week by mutableStateOf<Map<Long, Nutrients>>(emptyMap()); private set
    var meals by mutableStateOf<List<SavedMeal>>(emptyList()); private set
    var frequent by mutableStateOf<List<Pair<Long, String>>>(emptyList()); private set

    // ---- Photo logging (milestone 2) ----
    /** RAM class decides Lite Mode: under ~4 GB the camera does barcode and label only. */
    val device by lazy { DeviceClass.of(ctx) }
    val models by lazy { ModelStore(ctx, scope) }
    val vision by lazy { GemmaVision(ctx, { (models.state.value as? ModelStore.State.Ready)?.file }, scope) }
    /** The trained classifier when the app ships one (assets/router/), else the ML Kit heuristics. */
    val router: RouterEngine by lazy { CnnRouter.open(ctx) ?: KitRouter() }

    /** Photo → what's on it (vision model) → database rows × grams. */
    suspend fun readPlate(photo: java.io.File, hint: ScaleHint, onItems: (List<app.kasrazen.fuel.SeenItem>) -> Unit = {}): FoodDb.Grounded =
        db().ground(vision.analyze(photo, hint, onItems))

    val day: Long get() = LocalDate.now().toEpochDay()
    val eaten: Nutrients get() = Nutrients.sum(today.map { it.n })

    init { refresh() }

    fun refresh() = scope.launch {
        val d = diary()
        today = d.day(day)
        week = d.totals(day - 6, day)
        meals = d.meals()
        frequent = d.frequent()
        ready = true
    }

    suspend fun search(q: String) = db().search(q)

    suspend fun food(id: Long): Food? = if (id >= Diary.CUSTOM) diary().custom(id) else db().get(id)

    /** Packaged food by barcode: the shipped Open Food Facts pack first, then foods the user saved from a label. */
    suspend fun barcode(code: String): Food? = db().barcode(code) ?: diary().customBarcode(code)

    suspend fun makeFood(name: String, per100: Nutrients, servingG: Double?, barcode: String?) = diary().makeFood(name, per100, servingG, barcode)

    /** Logs a plate. Plates of two or more foods are remembered for one-tap repeats. */
    fun log(items: List<Item>, meal: Meal, title: String?) = scope.launch {
        if (items.isEmpty()) return@launch
        val d = diary()
        // A food that exists only as the model's numbers becomes the user's own food, so repeats and memory work.
        val kept = items.map { if (it.food.pack == Ground.AI_PACK) it.copy(food = d.makeFood(it.food.name, it.food.per100, null, null)) else it }
        d.log(kept, meal, day)
        if (kept.size >= 2 || title != null) d.remember(title ?: kept.joinToString(" + ") { short(it.food.name) }, kept)
        refresh()
    }

    fun delete(e: Entry) = scope.launch { diary().delete(e.id); refresh() }

    fun forget(m: SavedMeal) = scope.launch { diary().forget(m.id); refresh() }

    /** A remembered plate turned back into items (foods re-read so values are current). */
    suspend fun itemsOf(m: SavedMeal): List<Item> = m.items.mapNotNull { mi ->
        food(mi.food)?.let { Item(it, mi.grams, mi.addons, Source.MEMORY, Trust.EXACT, mi.portion) }
    }

    /** The most-used plate for this meal slot that isn't logged yet today: "Same as yesterday's …?" */
    fun suggestion(meal: Meal = Meal.at()): SavedMeal? {
        val loggedSigs = today.groupBy { it.group }.values.map { g -> Memory.signature(g.mapNotNull { it.foodId }) }.toSet()
        return meals.filter { it.signature !in loggedSigs }.maxByOrNull { it.uses * 2 + if (System.currentTimeMillis() - it.lastAt < 36 * 3_600_000L) 3 else 0 }
            ?.takeIf { it.uses >= 1 && meal == Meal.at() }
    }

    suspend fun csv(): String = diary().csv()

    suspend fun dump() = diary().dump()

    suspend fun restore(d: app.kasrazen.data.fuel.FuelDump) { diary().restore(d); refresh().join() }

    // ---- Targets ----

    fun aim(): Aim = host.saved.fuel.aim ?: when (host.saved.profile?.goal) { Goal.MUSCLE -> Aim.LEAN_GAIN; else -> Aim.MAINTAIN }

    /** Body numbers from the Fuel sheet, else from the workout profile. Null until weight, height and age are known. */
    fun body(): Targets.Body? {
        val f = host.saved.fuel
        val b = host.saved.profile?.body
        val w = f.weightKg ?: b?.weightKg ?: return null
        val h = f.heightCm ?: b?.heightCm ?: return null
        val a = f.age ?: b?.age ?: return null
        val male = f.male ?: when (b?.sex) { Sex.MALE -> true; Sex.FEMALE -> false; else -> null }
        return Targets.Body(w.toDouble(), h.toDouble(), a, male)
    }

    fun targets(training: Boolean = host.trainedToday()): DayTargets? =
        body()?.let { Targets.day(it, aim(), host.saved.profile?.daysPerWeek ?: 3, training) }

    companion object {
        /** "Rajma (kidney bean curry)" → "Rajma"; "Rice, plain (boiled chawal)" → "Rice". */
        fun short(name: String) = name.substringBefore(" (").substringBefore(",").trim()
    }
}
