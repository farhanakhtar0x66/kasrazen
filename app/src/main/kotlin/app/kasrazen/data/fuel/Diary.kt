package app.kasrazen.data.fuel

import android.content.Context
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import androidx.sqlite.execSQL
import app.kasrazen.fuel.Addon
import app.kasrazen.fuel.Food
import app.kasrazen.fuel.Item
import app.kasrazen.fuel.Memory
import app.kasrazen.fuel.Nutrients
import app.kasrazen.fuel.Portion
import app.kasrazen.fuel.Source
import app.kasrazen.fuel.Trust
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalTime

@Serializable
enum class Meal(val title: String) {
    BREAKFAST("Breakfast"), LUNCH("Lunch"), SNACK("Snacks"), DINNER("Dinner");

    companion object {
        fun at(t: LocalTime = LocalTime.now()): Meal = when (t.hour) {
            in 4..10 -> BREAKFAST; in 11..15 -> LUNCH; in 16..18 -> SNACK; else -> DINNER
        }
    }
}

/** One logged line. Values are frozen when logged, so a later database update never rewrites history. */
@Serializable
data class Entry(
    val id: Long, val day: Long, val at: Long, val meal: Meal,
    val foodId: Long?, val name: String, val grams: Double, val n: Nutrients,
    val source: Source, val trust: Trust, val group: Long,
    val addons: List<Addon> = emptyList(), val portion: String? = null,
)

/** A food the user made (scanned label, quick add), as stored. */
@Serializable
data class CustomFood(val id: Long, val name: String, val per100: Nutrients, val servingG: Double?, val barcode: String?, val createdAt: Long)

/** The whole food log, for the backup file. */
@Serializable
data class FuelDump(val entries: List<Entry>, val meals: List<SavedMeal>, val foods: List<CustomFood>)

/** A saved plate, offered back with one tap. */
@Serializable
data class SavedMeal(val id: Long, val title: String, val items: List<MemItem>, val uses: Int, val lastAt: Long) {
    val signature get() = Memory.signature(items.map { it.food })
}

@Serializable
data class MemItem(val food: Long, val name: String, val grams: Double, val addons: List<Addon> = emptyList(), val portion: String? = null)

/**
 * The user's food log (diary.db): entries, saved plates, and foods they made (scanned labels, quick adds).
 * It lives apart from foods.db so a database update can never touch it, and it goes into backups.
 */
class Diary private constructor(private val conn: SQLiteConnection) {
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val json = Json { ignoreUnknownKeys = true }
    private val addonList = ListSerializer(Addon.serializer())
    private val memList = ListSerializer(MemItem.serializer())

    init {
        conn.execSQL("""CREATE TABLE IF NOT EXISTS entry (
            id INTEGER PRIMARY KEY, day INTEGER NOT NULL, at INTEGER NOT NULL, meal TEXT NOT NULL,
            food INTEGER, name TEXT NOT NULL, grams REAL NOT NULL,
            kcal REAL NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL, fiber REAL NOT NULL,
            source TEXT NOT NULL, trust TEXT NOT NULL, grp INTEGER NOT NULL, addons TEXT, portion TEXT)""")
        conn.execSQL("CREATE INDEX IF NOT EXISTS entry_day ON entry(day)")
        conn.execSQL("""CREATE TABLE IF NOT EXISTS memory (
            id INTEGER PRIMARY KEY, title TEXT NOT NULL, items TEXT NOT NULL, sig TEXT NOT NULL, uses INTEGER NOT NULL, last_at INTEGER NOT NULL)""")
        conn.execSQL("""CREATE TABLE IF NOT EXISTS custom_food (
            id INTEGER PRIMARY KEY, name TEXT NOT NULL, kcal REAL NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL,
            fiber REAL NOT NULL, serving_g REAL, barcode TEXT, created_at INTEGER NOT NULL)""")
        conn.execSQL("CREATE INDEX IF NOT EXISTS custom_barcode ON custom_food(barcode)")
        // What the photo reader said and what the user changed it to. Used on this phone to stop repeating a mistake
        // (see [learned]), and exported by the user (opt-in) to retrain the recognizer.
        conn.execSQL("""CREATE TABLE IF NOT EXISTS correction (
            id INTEGER PRIMARY KEY, at INTEGER NOT NULL, photo TEXT, said TEXT, right_food INTEGER, right_name TEXT,
            words TEXT, reader TEXT NOT NULL)""")
        // Every plate Gemini read: the phone's own guess, Gemini's answer and what the user finally logged (gold).
        // Teacher labels for retraining the recognizer on real home food, and the phone-vs-Gemini agreement shown in You.
        conn.execSQL("""CREATE TABLE IF NOT EXISTS reading (
            id INTEGER PRIMARY KEY, at INTEGER NOT NULL, photo TEXT, phone TEXT NOT NULL, gemini TEXT, logged TEXT, agree REAL)""")
    }

    /** Records one plate read by both; returns its id (so the logged plate can be added when the user logs it). */
    suspend fun reading(photo: String?, phone: String, gemini: String?, agree: Double?): Long = withContext(io) {
        exec("INSERT INTO reading (at, photo, phone, gemini, agree) VALUES (?, ?, ?, ?, ?)") {
            bindLong(1, System.currentTimeMillis())
            photo?.let { bindText(2, it) } ?: bindNull(2)
            bindText(3, phone)
            gemini?.let { bindText(4, it) } ?: bindNull(4)
            agree?.let { bindDouble(5, it) } ?: bindNull(5)
        }
        lastId()
    }

    suspend fun logged(readingId: Long, logged: String) = withContext(io) {
        exec("UPDATE reading SET logged = ? WHERE id = ?") { bindText(1, logged); bindLong(2, readingId) }
    }

    /** Plates both read, how many they agreed on fully, and the average overlap (0–1). */
    data class Agreement(val plates: Int, val exact: Int, val overlap: Double)

    suspend fun agreement(): Agreement = withContext(io) {
        var a = Agreement(0, 0, 0.0)
        query("SELECT COUNT(*), SUM(CASE WHEN agree >= 0.999 THEN 1 ELSE 0 END), AVG(agree) FROM reading WHERE gemini IS NOT NULL") {
            a = Agreement(it.getLong(0).toInt(), if (it.isNull(1)) 0 else it.getLong(1).toInt(), if (it.isNull(2)) 0.0 else it.getDouble(2))
        }
        a
    }

    @Serializable
    data class Read(val at: Long, val photo: String?, val phone: String, val gemini: String?, val logged: String?, val agree: Double?)

    suspend fun readings(): List<Read> = withContext(io) {
        buildList {
            query("SELECT at, photo, phone, gemini, logged, agree FROM reading ORDER BY at") {
                add(Read(it.getLong(0), it.textOrNull(1), it.getText(2), it.textOrNull(3), it.textOrNull(4), if (it.isNull(5)) null else it.getDouble(5)))
            }
        }
    }

    /** Photos kept for retraining: all but the newest [keep] are let go (their rows stay, without the photo). */
    suspend fun oldPhotos(keep: Int): List<String> = withContext(io) {
        val all = buildList { query("SELECT photo FROM reading WHERE photo IS NOT NULL ORDER BY at DESC") { add(it.getText(0)) } }
        all.drop(keep).also { old -> old.forEach { p -> exec("UPDATE reading SET photo = NULL WHERE photo = ?") { bindText(1, p) } } }
    }

    /** One fix: the reader [said] a food (null when it missed one), the user made it [rightName] (null when removed). */
    suspend fun correct(photo: String?, said: String?, rightFood: Long?, rightName: String?, words: String?, reader: String) = withContext(io) {
        exec("INSERT INTO correction (at, photo, said, right_food, right_name, words, reader) VALUES (?, ?, ?, ?, ?, ?, ?)") {
            bindLong(1, System.currentTimeMillis())
            photo?.let { bindText(2, it) } ?: bindNull(2)
            said?.let { bindText(3, it) } ?: bindNull(3)
            rightFood?.let { bindLong(4, it) } ?: bindNull(4)
            rightName?.let { bindText(5, it) } ?: bindNull(5)
            words?.let { bindText(6, it) } ?: bindNull(6)
            bindText(7, reader)
        }
    }

    /**
     * Mistakes the recognizer keeps making on this phone: a food it named that the user changed to the same thing at
     * least twice, and in at least two of three fixes of that food. said → the foods (and grams) it became.
     */
    suspend fun learned(): Map<String, List<Pair<String, Double>>> = withContext(io) {
        // The user's own fixes count 2; Gemini overruling the phone counts 1. Two fixes, or four Gemini plates, or a
        // mix, and at least two thirds of that food's weight agreeing, make a rule.
        val counts = HashMap<String, HashMap<String, Int>>()
        query("SELECT said, right_name, reader FROM correction WHERE reader IN ('recognizer', 'teacher') AND said IS NOT NULL AND right_name IS NOT NULL") {
            counts.getOrPut(it.getText(0)) { HashMap() }.merge(it.getText(1), if (it.getText(2) == "teacher") 1 else 2, Int::plus)
        }
        counts.mapNotNull { (said, to) ->
            val (best, n) = to.maxBy { it.value }
            if (n < 4 || n * 3 < to.values.sum() * 2) return@mapNotNull null
            // "Rajma (kidney bean curry)|150;Rice, plain (boiled chawal)|200" (older rows: a bare name)
            val foods = best.split(';').mapNotNull { part ->
                val name = part.substringBeforeLast('|', part).trim()
                val g = part.substringAfterLast('|', "").toDoubleOrNull() ?: 0.0
                (name to g).takeIf { name.isNotEmpty() && name != said && g > 0 }
            }
            if (foods.isEmpty()) null else said to foods
        }.toMap()
    }

    @Serializable
    data class Fix(val at: Long, val photo: String?, val said: String?, val rightFood: Long?, val rightName: String?, val words: String?, val reader: String)

    suspend fun corrections(): List<Fix> = withContext(io) {
        buildList {
            query("SELECT at, photo, said, right_food, right_name, words, reader FROM correction ORDER BY at") {
                add(Fix(it.getLong(0), it.textOrNull(1), it.textOrNull(2), if (it.isNull(3)) null else it.getLong(3), it.textOrNull(4), it.textOrNull(5), it.getText(6)))
            }
        }
    }

    private fun SQLiteStatement.textOrNull(i: Int) = if (isNull(i)) null else getText(i)

    suspend fun day(day: Long): List<Entry> = withContext(io) { entries("WHERE day = ? ORDER BY at", day) }

    /** Logs a plate; returns the entries. Items logged together share a group (one photo, one combo). */
    suspend fun log(items: List<Item>, meal: Meal, day: Long, at: Long = System.currentTimeMillis()): List<Entry> = withContext(io) {
        val group = at
        items.map { it ->
            val n = it.nutrients
            conn.prepare("INSERT INTO entry (day, at, meal, food, name, grams, kcal, protein, carbs, fat, fiber, source, trust, grp, addons, portion) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { st ->
                st.bindLong(1, day); st.bindLong(2, at); st.bindText(3, meal.name)
                st.bindLong(4, it.food.id); st.bindText(5, it.food.name); st.bindDouble(6, it.grams)
                st.bindDouble(7, n.kcal); st.bindDouble(8, n.protein); st.bindDouble(9, n.carbs); st.bindDouble(10, n.fat); st.bindDouble(11, n.fiber)
                st.bindText(12, it.source.name); st.bindText(13, it.trust.name); st.bindLong(14, group)
                st.bindText(15, json.encodeToString(addonList, it.addons))
                if (it.portionLabel != null) st.bindText(16, it.portionLabel!!) else st.bindNull(16)
                st.step()
            }
            Entry(lastId(), day, at, meal, it.food.id, it.food.name, it.grams, n, it.source, it.trust, group, it.addons, it.portionLabel)
        }
    }

    /** Changes how much of a logged food there was. The food's values scale; its extras (a spoon of ghee) stay as they were. */
    suspend fun resize(e: Entry, grams: Double) = withContext(io) {
        val extra = Nutrients.sum(e.addons.map { it.add })
        val n = (e.n + extra * -1.0) * (grams / e.grams) + extra
        exec("UPDATE entry SET grams = ?, kcal = ?, protein = ?, carbs = ?, fat = ?, fiber = ? WHERE id = ?") {
            bindDouble(1, grams); bindDouble(2, n.kcal); bindDouble(3, n.protein); bindDouble(4, n.carbs); bindDouble(5, n.fat); bindDouble(6, n.fiber); bindLong(7, e.id)
        }
    }

    /** Puts back lines that were removed or changed, exactly as they were. */
    suspend fun putBack(entries: List<Entry>) = withContext(io) {
        entries.forEach { e ->
            exec("INSERT OR REPLACE INTO entry (id, day, at, meal, food, name, grams, kcal, protein, carbs, fat, fiber, source, trust, grp, addons, portion) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)") {
                bindLong(1, e.id); bindLong(2, e.day); bindLong(3, e.at); bindText(4, e.meal.name)
                e.foodId?.let { bindLong(5, it) } ?: bindNull(5)
                bindText(6, e.name); bindDouble(7, e.grams); bindDouble(8, e.n.kcal); bindDouble(9, e.n.protein); bindDouble(10, e.n.carbs)
                bindDouble(11, e.n.fat); bindDouble(12, e.n.fiber); bindText(13, e.source.name); bindText(14, e.trust.name); bindLong(15, e.group)
                bindText(16, json.encodeToString(addonList, e.addons)); e.portion?.let { bindText(17, it) } ?: bindNull(17)
            }
        }
    }

    suspend fun delete(id: Long) = withContext(io) { exec("DELETE FROM entry WHERE id = ?") { bindLong(1, id) } }

    /** Energy and macros per day for [from]..[to], for the trend chart. */
    suspend fun totals(from: Long, to: Long): Map<Long, Nutrients> = withContext(io) {
        buildMap {
            query("SELECT day, sum(kcal), sum(protein), sum(carbs), sum(fat), sum(fiber) FROM entry WHERE day BETWEEN ? AND ? GROUP BY day", { bindLong(1, from); bindLong(2, to) }) {
                put(it.getLong(0), Nutrients(it.getDouble(1), it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5)))
            }
        }
    }

    /** Foods logged most over the last month, most recent first among equals. */
    suspend fun frequent(limit: Int = 12): List<Pair<Long, String>> = withContext(io) {
        val since = System.currentTimeMillis() - 30L * 86_400_000
        buildList {
            query("SELECT food, name, count(*) c, max(at) m FROM entry WHERE at > ? AND food IS NOT NULL GROUP BY food ORDER BY c DESC, m DESC LIMIT $limit", { bindLong(1, since) }) {
                add(it.getLong(0) to it.getText(1))
            }
        }
    }

    // ---- Saved plates ----

    suspend fun meals(): List<SavedMeal> = withContext(io) {
        buildList {
            query("SELECT id, title, items, uses, last_at FROM memory ORDER BY last_at DESC LIMIT 50") {
                add(SavedMeal(it.getLong(0), it.getText(1), json.decodeFromString(memList, it.getText(2)), it.getLong(3).toInt(), it.getLong(4)))
            }
        }
    }

    /** Saves (or refreshes) the plate. The same set of foods is one memory, updated to the latest amounts. */
    suspend fun remember(title: String, items: List<Item>) = withContext(io) {
        val mem = items.map { MemItem(it.food.id, it.food.name, it.grams, it.addons, it.portionLabel) }
        val sig = Memory.signature(mem.map { it.food })
        var id: Long? = null
        query("SELECT id FROM memory WHERE sig = ?", { bindText(1, sig) }) { id = it.getLong(0) }
        val now = System.currentTimeMillis()
        if (id != null) exec("UPDATE memory SET items = ?, uses = uses + 1, last_at = ?, title = ? WHERE id = ?") {
            bindText(1, json.encodeToString(memList, mem)); bindLong(2, now); bindText(3, title); bindLong(4, id!!)
        } else exec("INSERT INTO memory (title, items, sig, uses, last_at) VALUES (?,?,?,1,?)") {
            bindText(1, title); bindText(2, json.encodeToString(memList, mem)); bindText(3, sig); bindLong(4, now)
        }
    }

    suspend fun forget(id: Long) = withContext(io) { exec("DELETE FROM memory WHERE id = ?") { bindLong(1, id) } }

    // ---- Foods the user made ----

    suspend fun custom(id: Long): Food? = withContext(io) { customWhere("WHERE id = ?") { bindLong(1, id - CUSTOM) } }

    suspend fun customBarcode(code: String): Food? = withContext(io) { customWhere("WHERE barcode = ? ORDER BY id DESC LIMIT 1") { bindText(1, code) } }

    suspend fun makeFood(name: String, per100: Nutrients, servingG: Double?, barcode: String?): Food = withContext(io) {
        exec("INSERT INTO custom_food (name, kcal, protein, carbs, fat, fiber, serving_g, barcode, created_at) VALUES (?,?,?,?,?,?,?,?,?)") {
            bindText(1, name); bindDouble(2, per100.kcal); bindDouble(3, per100.protein); bindDouble(4, per100.carbs); bindDouble(5, per100.fat); bindDouble(6, per100.fiber)
            if (servingG != null) bindDouble(7, servingG) else bindNull(7)
            if (barcode != null) bindText(8, barcode) else bindNull(8)
            bindLong(9, System.currentTimeMillis())
        }
        customWhere("WHERE id = ?") { bindLong(1, lastId()) }!!
    }

    private fun customWhere(where: String, bind: SQLiteStatement.() -> Unit): Food? {
        var f: Food? = null
        query("SELECT id, name, kcal, protein, carbs, fat, fiber, serving_g FROM custom_food $where", bind) {
            val serving = if (it.isNull(7)) null else it.getDouble(7)
            f = Food(CUSTOM + it.getLong(0), it.getText(1), Nutrients(it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5), it.getDouble(6)),
                portions = listOfNotNull(serving?.let { s -> Portion("1 serving", s, true) }, Portion("100 g", 100.0, serving == null)),
                kind = "packaged", pack = "mine", quality = 1, rank = 50.0)
        }
        return f
    }

    // ---- Backup ----

    suspend fun dump(): FuelDump = withContext(io) {
        val foods = buildList {
            query("SELECT id, name, kcal, protein, carbs, fat, fiber, serving_g, barcode, created_at FROM custom_food ORDER BY id") {
                add(CustomFood(it.getLong(0), it.getText(1), Nutrients(it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5), it.getDouble(6)),
                    if (it.isNull(7)) null else it.getDouble(7), if (it.isNull(8)) null else it.getText(8), it.getLong(9)))
            }
        }
        val meals = buildList {
            query("SELECT id, title, items, uses, last_at FROM memory ORDER BY id") {
                add(SavedMeal(it.getLong(0), it.getText(1), json.decodeFromString(memList, it.getText(2)), it.getLong(3).toInt(), it.getLong(4)))
            }
        }
        FuelDump(entries("ORDER BY id"), meals, foods)
    }

    /** Replaces the whole log with [d], in one transaction. */
    suspend fun restore(d: FuelDump) = withContext(io) {
        conn.execSQL("BEGIN")
        try {
            conn.execSQL("DELETE FROM entry"); conn.execSQL("DELETE FROM memory"); conn.execSQL("DELETE FROM custom_food")
            for (f in d.foods) exec("INSERT INTO custom_food (id, name, kcal, protein, carbs, fat, fiber, serving_g, barcode, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)") {
                bindLong(1, f.id); bindText(2, f.name); bindDouble(3, f.per100.kcal); bindDouble(4, f.per100.protein); bindDouble(5, f.per100.carbs)
                bindDouble(6, f.per100.fat); bindDouble(7, f.per100.fiber)
                if (f.servingG != null) bindDouble(8, f.servingG) else bindNull(8)
                if (f.barcode != null) bindText(9, f.barcode) else bindNull(9)
                bindLong(10, f.createdAt)
            }
            for (m in d.meals) exec("INSERT INTO memory (id, title, items, sig, uses, last_at) VALUES (?,?,?,?,?,?)") {
                bindLong(1, m.id); bindText(2, m.title); bindText(3, json.encodeToString(memList, m.items)); bindText(4, m.signature); bindLong(5, m.uses.toLong()); bindLong(6, m.lastAt)
            }
            for (e in d.entries) exec("INSERT INTO entry (id, day, at, meal, food, name, grams, kcal, protein, carbs, fat, fiber, source, trust, grp, addons, portion) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)") {
                bindLong(1, e.id); bindLong(2, e.day); bindLong(3, e.at); bindText(4, e.meal.name)
                if (e.foodId != null) bindLong(5, e.foodId) else bindNull(5)
                bindText(6, e.name); bindDouble(7, e.grams); bindDouble(8, e.n.kcal); bindDouble(9, e.n.protein); bindDouble(10, e.n.carbs); bindDouble(11, e.n.fat); bindDouble(12, e.n.fiber)
                bindText(13, e.source.name); bindText(14, e.trust.name); bindLong(15, e.group); bindText(16, json.encodeToString(addonList, e.addons))
                if (e.portion != null) bindText(17, e.portion) else bindNull(17)
            }
            conn.execSQL("COMMIT")
        } catch (t: Throwable) {
            conn.execSQL("ROLLBACK"); throw t
        }
    }

    // ---- Export ----

    suspend fun all(): List<Entry> = withContext(io) { entries("ORDER BY at") }

    suspend fun csv(): String {
        val rows = all()
        return buildString {
            appendLine("date,time,meal,food,grams,kcal,protein_g,carbs_g,fat_g,fiber_g,extras,source,trust")
            val z = java.time.ZoneId.systemDefault()
            for (e in rows) {
                val t = java.time.Instant.ofEpochMilli(e.at).atZone(z)
                appendLine(listOf(java.time.LocalDate.ofEpochDay(e.day), t.toLocalTime().withNano(0), e.meal.title, q(e.name), "%.0f".format(e.grams),
                    "%.0f".format(e.n.kcal), "%.1f".format(e.n.protein), "%.1f".format(e.n.carbs), "%.1f".format(e.n.fat), "%.1f".format(e.n.fiber),
                    q(e.addons.joinToString("; ") { it.label }), e.source.name.lowercase(), e.trust.name.lowercase()).joinToString(","))
            }
        }
    }

    private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    private fun entries(where: String, vararg args: Long): List<Entry> = buildList {
        query("SELECT id, day, at, meal, food, name, grams, kcal, protein, carbs, fat, fiber, source, trust, grp, addons, portion FROM entry $where", { args.forEachIndexed { i, a -> bindLong(i + 1, a) } }) {
            add(Entry(it.getLong(0), it.getLong(1), it.getLong(2), Meal.valueOf(it.getText(3)), if (it.isNull(4)) null else it.getLong(4), it.getText(5), it.getDouble(6),
                Nutrients(it.getDouble(7), it.getDouble(8), it.getDouble(9), it.getDouble(10), it.getDouble(11)),
                Source.valueOf(it.getText(12)), Trust.valueOf(it.getText(13)), it.getLong(14),
                if (it.isNull(15)) emptyList() else json.decodeFromString(addonList, it.getText(15)), if (it.isNull(16)) null else it.getText(16)))
        }
    }

    private fun lastId(): Long { var id = 0L; query("SELECT last_insert_rowid()") { id = it.getLong(0) }; return id }

    private inline fun exec(sql: String, bind: SQLiteStatement.() -> Unit) { conn.prepare(sql).use { it.bind(); it.step() } }

    private inline fun query(sql: String, bind: SQLiteStatement.() -> Unit = {}, row: (SQLiteStatement) -> Unit) {
        conn.prepare(sql).use { st -> st.bind(); while (st.step()) row(st) }
    }

    companion object {
        /** Ids of the user's own foods start here, clear of foods.db ids. */
        const val CUSTOM = 1_000_000_000L

        fun open(context: Context): Diary {
            val dir = File(context.filesDir, "fuel").apply { mkdirs() }
            return Diary(BundledSQLiteDriver().open(File(dir, "diary.db").path, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE))
        }
    }
}
