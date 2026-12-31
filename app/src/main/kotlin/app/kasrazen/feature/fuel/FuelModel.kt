package app.kasrazen.feature.fuel

import android.graphics.Bitmap
import android.os.SystemClock
import app.kasrazen.data.fuel.ai.DeviceClass
import app.kasrazen.data.fuel.ai.DishNet
import app.kasrazen.fuel.Seen
import app.kasrazen.fuel.SeenItem
import app.kasrazen.data.fuel.ai.CloudKey
import app.kasrazen.data.fuel.ai.GeminiCloud
import app.kasrazen.data.fuel.ai.RouterEngine
import app.kasrazen.fuel.Ground
import app.kasrazen.fuel.CloudError
import app.kasrazen.fuel.Amount
import app.kasrazen.fuel.Correct
import app.kasrazen.fuel.Edit
import app.kasrazen.fuel.Plate
import app.kasrazen.fuel.Text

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
class FuelModel(private val ctx: Context, private val scope: CoroutineScope, private val host: AppModel, private val shared: app.kasrazen.data.AppContainer) {
    private val dbs = scope.async(Dispatchers.IO) { FoodDb.open(ctx) to Diary.open(ctx) }
    private suspend fun db() = dbs.await().first
    private suspend fun diary() = dbs.await().second

    var ready by mutableStateOf(false); private set
    var today by mutableStateOf<List<Entry>>(emptyList()); private set
    var week by mutableStateOf<Map<Long, Nutrients>>(emptyMap()); private set
    var meals by mutableStateOf<List<SavedMeal>>(emptyList()); private set
    var frequent by mutableStateOf<List<Pair<Long, String>>>(emptyList()); private set

    // ---- Photo logging ----
    val device by lazy { DeviceClass.of(ctx) }
    // Shared with the whole process (AppContainer), so a rebuilt screen never loads a second copy.
    val router: RouterEngine get() = shared.router
    val dishes: DishNet? get() = shared.dishes
    val keys: CloudKey get() = shared.cloudKey
    val gemini: GeminiCloud get() = shared.gemini

    enum class Reader { RECOGNIZER, GEMINI }

    /** The last plate read: its photo (for a second opinion or a correction), who read it, how long it took. */
    var lastPhoto: java.io.File? = null; private set
    var lastReadMs: Long = 0; private set
    var readBy: Reader = Reader.RECOGNIZER; private set
    /** Why Gemini wasn't used or failed, for one line on the confirm screen; null when all went as planned. */
    var readNote: String? = null; private set
    /** The recognizer's best rows for the last photo: passed to Gemini as hints. */
    private var lastGuesses: List<String> = emptyList()

    /** The plate record (phone guess vs Gemini) for the last photo, so its logged plate can be added at log time. */
    private var lastReading: Long? = null
    /** The last photo's two readings ("name|grams"), kept for an opted-in user's shared training plate. */
    private var lastPhone: List<String> = emptyList()
    private var lastGemini: List<String>? = null
    private val share get() = shared.share

    /**
     * Photo → foods → database rows × grams.
     *
     * With Gemini on (the user's key) and online, Gemini reads every plate; the recognizer's own guess shows at once
     * while Gemini answers, and both are recorded ([recordReading]) as a training label for the recognizer. Offline,
     * without a key, or if Gemini fails, the recognizer reads (about 0.1 s), with this phone's learned fixes applied.
     */
    suspend fun readPlate(photo: java.io.File, bitmap: Bitmap, hint: String? = null, onItems: (List<SeenItem>) -> Unit = {}): FoodDb.Grounded {
        val t0 = SystemClock.elapsedRealtime()
        lastPhoto = photo; readNote = null; lastReading = null; lastGemini = null
        val r = dishes?.let { d -> runCatching { d.read(bitmap, keys.dishware) }.onFailure { android.util.Log.w("FuelModel", "recognizer failed", it) }.getOrNull() }
        val learned = diary().learned()
        // A food this phone's user (or Gemini, repeatedly) fixed the same way becomes what it was fixed to (rice and all).
        val mine = r?.items.orEmpty().flatMap { s ->
            learned[s.term]?.map { (name, g) -> s.copy(term = name, displayName = Plate.display(name), grams = g, confidence = 0.9) } ?: listOf(s)
        }.distinctBy { it.term }
        lastGuesses = (mine.map { it.term } + r?.scores.orEmpty().mapNotNull { (key, _) -> dishes?.meta?.classes?.firstOrNull { it.key == key }?.row }).distinct().take(5)
        val phone = Seen(mine.joinToString(" + ") { it.displayName }, mine)
        val sure = r?.sure == true || (mine != r?.items && mine.isNotEmpty())

        if (gemini.ready) {
            if (mine.isNotEmpty()) onItems(mine)   // the phone's guess, on screen while Gemini answers
            try {
                val g = db().ground(gemini.read(photo, lastGuesses, hint))
                readBy = Reader.GEMINI
                lastReadMs = SystemClock.elapsedRealtime() - t0
                val p = db().ground(phone)
                lastPhone = rows(p.items); lastGemini = rows(g.items)
                recordReading(photo, p, g)
                return g
            } catch (e: CloudError) {
                readNote = e.message   // falls through to the phone's reading
            }
        }
        readBy = Reader.RECOGNIZER
        if (sure) onItems(mine)
        else if (mine.isNotEmpty() && readNote == null) readNote = "Not sure. Fix it below if wrong."
        lastReadMs = SystemClock.elapsedRealtime() - t0
        val p = db().ground(phone)
        lastPhone = rows(p.items)
        share.event("plate_read", mapOf("reader" to "phone", "ms" to lastReadMs, "items" to p.items.size, "sure" to sure,
            "gemini_failed" to (gemini.ready && readNote != null)))
        return p
    }

    private fun fix(items: List<Item>) = items.joinToString(";") { "${it.food.name}|${it.grams.toInt()}" }
    private fun rows(items: List<Item>) = items.map { "${it.food.name}|${it.grams.toInt()}" }

    /**
     * Keeps one plate both readers saw: the phone's guess, Gemini's answer, a copy of the photo (newest [KEEP_PHOTOS]
     * only) and how much they agreed (shared foods ÷ all foods named). When the phone named one food and Gemini didn't
     * see it, that disagreement also counts toward a learned fix ([Diary.learned]), weighted below the user's own.
     */
    private suspend fun recordReading(photo: java.io.File, phone: FoodDb.Grounded, g: FoodDb.Grounded) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val d = diary()
        val dir = java.io.File(ctx.filesDir, "fuel/readings").apply { mkdirs() }
        val kept = photo.takeIf { it.exists() }?.let { src -> dir.resolve("${System.currentTimeMillis()}.jpg").also { src.copyTo(it, overwrite = true) }.name }
        val a = phone.items.map { it.food.name }.toSet()
        val b = g.items.map { it.food.name }.toSet()
        val agree = if (a.isEmpty() && b.isEmpty()) 1.0 else (a intersect b).size.toDouble() / (a union b).size
        lastReading = d.reading(kept, fix(phone.items), fix(g.items), agree)
        share.event("plate_read", mapOf("reader" to "gemini", "ms" to lastReadMs, "items" to g.items.size, "phone_items" to phone.items.size,
            "agree" to Math.round(agree * 100) / 100.0))
        if (a.size == 1 && b.isNotEmpty() && a.first() !in b) d.correct(kept, a.first(), g.items[0].food.id, fix(g.items), null, "teacher")
        d.oldPhotos(KEEP_PHOTOS).forEach { dir.resolve(it).delete() }
        android.util.Log.i("FuelModel", "phone ${a} vs gemini ${b}: agree %.2f".format(agree))
    }

    /**
     * Gemini's reading of the last photo: a second opinion, or the plate fixed to match what the user wrote. Throws
     * [CloudError] with words for the screen.
     */
    suspend fun askGemini(current: List<Item>, correction: String? = null): FoodDb.Grounded {
        val photo = lastPhoto ?: throw CloudError("Photo gone. Take it again.")
        if (!keys.enabled) throw CloudError("Turn on Gemini in Settings.")
        val t0 = SystemClock.elapsedRealtime()
        val seen = gemini.read(photo, lastGuesses, current = current.map { "${it.food.name} ${it.grams.toInt()} g" }, correction = correction)
        readBy = Reader.GEMINI; readNote = null
        lastReadMs = SystemClock.elapsedRealtime() - t0
        return db().ground(seen)
    }

    /** The plate after the user's words, and the names in them nothing matched (left for Gemini or search). */
    data class Fixed(val items: List<Item>, val unknown: List<String>)

    /** Applies "it's rajma not dal, 2 rotis, add curd" to the plate on screen, using the food database only. */
    suspend fun applyWords(text: String, plate: List<Item>): Fixed {
        val items = plate.toMutableList()
        val unknown = mutableListOf<String>()
        val katori = keys.dishware.katoriMl
        /**
         * The food (or whole plate, as its parts) the user named. Only a result sharing a whole word with what they
         * typed counts: a typo like "cur" must not become "Rajma (kidney bean curry)".
         */
        suspend fun find(name: String): List<Item>? {
            val db = db()
            val results = db.search(name, limit = 8).results
            // "curd" means Dahi (curd → dahi in the database's synonyms), not Curd rice: a name that starts with the
            // typed words wins; otherwise the first result sharing a whole word with them.
            val want = Text.words(name, db.synonyms)
            val hit = results.firstOrNull { want.isNotEmpty() && Text.words(it.title, db.synonyms).take(want.size) == want }
                ?: results.firstOrNull { Correct.match(name, listOf(it.title)) != null } ?: return null
            return when (hit) {
                is FoodDb.Result.One -> listOf(Item(hit.food, hit.food.mainPortion.grams, source = Source.PHOTO, trust = Trust.EXACT))
                is FoodDb.Result.Combo -> hit.items.map { it.copy(source = Source.PHOTO, trust = Trust.EXACT) }
            }
        }
        fun idx(name: String) = Correct.match(name, items.map { it.food.name })
        fun sized(found: List<Item>, a: Amount?, keep: Double?): List<Item> = when {
            found.size != 1 -> found                       // a whole plate keeps its usual portions
            a != null -> listOfNotNull(Correct.grams(a, found[0].food, katori)?.let { found[0].copy(grams = it) } ?: found[0])
            keep != null -> listOf(found[0].copy(grams = keep))
            else -> found
        }
        val edits = Correct.parse(text, items.map { it.food.name })
        android.util.Log.i("FuelModel", "words '$text' → $edits")
        for (e in edits) when (e) {
            is Edit.Remove -> idx(e.name)?.let { items.removeAt(it) } ?: unknown.add(e.name)
            is Edit.Replace -> {
                val found = find(e.new) ?: run { unknown += e.new; null } ?: continue
                val i = idx(e.old)
                val add = sized(found, e.amount, i?.let { items[it].grams })
                if (i != null) items.removeAt(i)
                // Already on the plate (a learned fix may have put it there): kept once, not added again.
                val fresh = add.filter { a -> items.none { it.food.id == a.food.id } }
                if (i != null) items.addAll(i.coerceAtMost(items.size), fresh) else items += fresh
            }
            is Edit.Add -> {
                val found = find(e.name) ?: run { unknown += e.name; null } ?: continue
                items += sized(found, e.amount, null)
            }
            is Edit.SetAmount -> idx(e.name)?.let { i -> Correct.grams(e.amount, items[i].food, katori)?.let { g -> items[i] = items[i].copy(grams = g) } }
                ?: unknown.add(e.name)
        }
        android.util.Log.i("FuelModel", "plate now ${items.map { it.food.name }}, unknown $unknown")
        return Fixed(items, unknown)
    }

    /**
     * Remembers how the user changed a photo's plate before logging it: each food the reader named that was swapped
     * for another, removed or added. The photo is kept with the fixes (private storage) for an opt-in export.
     */
    fun learn(read: List<Item>, logged: List<Item>, words: String?) = scope.launch(Dispatchers.IO) {
        lastReading?.let { diary().logged(it, fix(logged)) }   // what the user actually ate: the best label of all
        // Opted-in users share the plate too: photo, both readings, what they logged and what they said.
        share.plate(lastPhoto, lastPhone, lastGemini, rows(logged), words, if (readBy == Reader.GEMINI) "gemini" else "phone")
        val before = read.map { it.food.name }
        val after = logged.map { it.food.name }
        val removed = before.filter { it !in after }
        val added = logged.filter { it.food.name !in before }
        if (removed.isEmpty() && added.isEmpty()) return@launch
        val kept = lastPhoto?.takeIf { it.exists() }?.let { src ->
            java.io.File(ctx.filesDir, "fuel/corrections").apply { mkdirs() }.resolve("${System.currentTimeMillis()}.jpg").also { src.copyTo(it, overwrite = true) }.name
        }
        val reader = if (readBy == Reader.GEMINI) "gemini" else "recognizer"
        val d = diary()
        if (removed.size == 1 && added.isNotEmpty()) {
            // "rajma chawal, not pulao": one food became a plate's worth (rajma + rice), remembered together.
            d.correct(kept, removed[0], added[0].food.id, fix(added), words, reader)
        } else {
            removed.forEachIndexed { i, said -> val to = added.getOrNull(i); d.correct(kept, said, to?.food?.id, to?.let { fix(listOf(it)) }, words, reader) }
            added.drop(removed.size).forEach { d.correct(kept, null, it.food.id, fix(listOf(it)), words, reader) }
        }
    }

    /** Every fix and its photo, zipped, for the user to send for retraining (they choose where it goes). */
    suspend fun exportCorrections(out: java.io.OutputStream): Int = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val fixes = diary().corrections()
        val reads = diary().readings()
        val json = kotlinx.serialization.json.Json
        java.util.zip.ZipOutputStream(out).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("corrections.json"))
            z.write(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Diary.Fix.serializer()), fixes).toByteArray())
            z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("readings.json"))
            z.write(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Diary.Read.serializer()), reads).toByteArray())
            z.closeEntry()
            val dirs = listOf("fuel/corrections", "fuel/readings").map { java.io.File(ctx.filesDir, it) }
            (fixes.mapNotNull { it.photo } + reads.mapNotNull { it.photo }).distinct().forEach { name ->
                val f = dirs.map { it.resolve(name) }.firstOrNull { it.exists() } ?: return@forEach
                z.putNextEntry(java.util.zip.ZipEntry("photos/$name")); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
        fixes.count { it.reader != "teacher" } + reads.size
    }

    /** The user's own fixes (not Gemini's). */
    suspend fun correctionCount(): Int = diary().corrections().count { it.reader != "teacher" }

    /** How often the phone's own guess matched Gemini, for You → Photo reading. */
    suspend fun agreement(): Diary.Agreement = diary().agreement()

    /** Sends one small blank photo to Gemini to check the key works. Throws [CloudError] with words for the screen. */
    suspend fun testCloud() {
        val f = java.io.File(ctx.cacheDir, "keytest.jpg")
        if (!f.exists()) f.outputStream().use { o ->
            Bitmap.createBitmap(64, 64, Bitmap.Config.RGB_565).apply { eraseColor(android.graphics.Color.WHITE) }.compress(Bitmap.CompressFormat.JPEG, 80, o)
        }
        gemini.read(f, emptyList())
    }

    val day: Long get() = LocalDate.now().toEpochDay()
    val eaten: Nutrients get() = Nutrients.sum(today.map { it.n })

    init { refresh() }

    fun refresh() = scope.launch {
        val d = diary()
        today = d.day(day)
        week = d.totals(day - 6, day)
        meals = d.meals()
        frequent = d.frequent()
        foods = (today.mapNotNull { it.foodId } + frequent.map { it.first }).distinct().mapNotNull { id -> food(id)?.let { id to it } }.toMap() + foods.filterKeys { it !in frequent.map { f -> f.first } }
        if (usuals.isEmpty()) usuals = STAPLES.mapNotNull { named(it) }
        ready = true
    }

    /** The database rows behind today's lines and the usual foods, for their portions. */
    var foods by mutableStateOf<Map<Long, Food>>(emptyMap()); private set
    /** The everyday foods of an Indian home, for a list that's useful before anything is logged. */
    private var usuals by mutableStateOf<List<Food>>(emptyList())

    /** What this person logs most, then the everyday foods. Leaves out what's already eaten today. */
    val suggestions: List<Food> get() {
        val eaten = today.mapNotNull { it.foodId }.toSet()
        return (frequent.mapNotNull { foods[it.first] } + usuals).distinctBy { it.id }.filter { it.id !in eaten }.take(10)
    }

    /** One more main portion of [f]. */
    fun more(f: Food) = scope.launch {
        diary().log(listOf(Item(f, f.mainPortion.grams, source = Source.SEARCH, trust = Trust.EXACT, portionLabel = f.mainPortion.label)), Meal.at(), day)
        refresh()
    }

    /** One main portion less of a food logged today, taken from its latest line; the last one goes. */
    fun less(lines: List<Entry>, f: Food?) = scope.launch {
        val e = lines.maxByOrNull { it.at } ?: return@launch
        val one = f?.mainPortion?.grams ?: e.grams
        if (e.grams - one > 1.0) diary().resize(e, e.grams - one) else diary().delete(e.id)
        refresh()
    }

    /** Puts today's list back to [before]. */
    fun backTo(before: List<Entry>) = scope.launch {
        val keep = before.map { it.id }.toSet()
        diary().day(day).filter { it.id !in keep }.forEach { diary().delete(it.id) }
        diary().putBack(before)
        refresh()
    }

    suspend fun search(q: String) = db().search(q)

    suspend fun named(name: String): Food? = db().named(name)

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
        val w = f.weightKg ?: b?.weightKg ?: host.saved.weights.lastOrNull()?.kg ?: return null
        val h = f.heightCm ?: b?.heightCm ?: return null
        val a = f.age ?: b?.age ?: return null
        val male = f.male ?: when (b?.sex) { Sex.MALE -> true; Sex.FEMALE -> false; else -> null }
        return Targets.Body(w.toDouble(), h.toDouble(), a, male)
    }

    fun targets(training: Boolean = host.trainedToday()): DayTargets? =
        body()?.let { Targets.day(it, aim(), host.saved.profile?.daysPerWeek ?: 3, training) }

    companion object {
        /** Plate photos kept for retraining (~80 KB each): the newest 400, about 30 MB. */
        const val KEEP_PHOTOS = 400

        /** Exact foods.db rows. */
        private val STAPLES = listOf("Roti / chapati (plain, no ghee)", "Dal tadka (toor / arhar)", "Rice, plain (boiled chawal)",
            "Dahi (curd, whole milk)", "Egg, boiled", "Paneer", "Soya chunks (dry)")

        /** "Rajma (kidney bean curry)" → "Rajma"; "Rice, plain (boiled chawal)" → "Rice". */
        fun short(name: String) = name.substringBefore(" (").substringBefore(" / ").substringBefore(",").trim()
    }
}
