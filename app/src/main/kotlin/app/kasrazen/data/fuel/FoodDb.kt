package app.kasrazen.data.fuel

import android.content.Context
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import app.kasrazen.fuel.Food
import app.kasrazen.fuel.Ground
import app.kasrazen.fuel.Seen
import app.kasrazen.fuel.SeenItem
import app.kasrazen.fuel.Item
import app.kasrazen.fuel.Nutrients
import app.kasrazen.fuel.Portion
import app.kasrazen.fuel.Search
import app.kasrazen.fuel.Source
import app.kasrazen.fuel.Text
import app.kasrazen.fuel.Trust
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The read-only food database (built by ml-pipeline/db/build_db.py, shipped in assets/fuel).
 * Copied to app storage the first time and whenever the shipped version changes. One connection,
 * used from one thread at a time.
 */
class FoodDb private constructor(private val conn: SQLiteConnection) {
    private val io = Dispatchers.IO.limitedParallelism(1)
    val synonyms: Map<String, String> = buildMap {
        putAll(SPELLINGS)
        query("SELECT word, canon FROM synonym") { put(it.getText(0), it.getText(1)) }
    }

    /** A search result: one food, or a whole plate people eat together (rajma chawal). */
    sealed interface Result {
        val title: String
        data class One(val food: Food) : Result { override val title get() = food.name }
        data class Combo(val id: Long, val name: String, val items: List<Item>) : Result { override val title get() = name }
    }

    /** What the search box shows: ranked results, and a plate when the words name several foods. */
    data class Found(val results: List<Result>, val plate: List<Food>)

    suspend fun search(q: String, limit: Int = 30): Found = withContext(io) {
        val and = Search.matchQuery(q, synonyms) ?: return@withContext Found(emptyList(), emptyList())
        val exact = hits("food_fts", and, 80)
        // Plate candidates per word, so one crowded word ("paneer") can't push another's staples ("dal tadka") out.
        val words = Text.words(q, synonyms).filter { it.length > 1 }.distinct()
        val loose = if (words.size > 1) words.flatMap { w -> hits("food_fts", "\"$w\"*", 40) } else emptyList()
        val hits = exact.ifEmpty { loose.distinctBy { it.id }.ifEmpty { fuzzy(q) } }
        val ranked = Search.rank(hits).take(limit)
        // Fuzzy (typo) scores are on another scale, so plates are built from real word matches only.
        val plate = Search.plate(q, synonyms, (exact + loose).distinctBy { it.id }).mapNotNull { food(it.id) }
        Found(ranked.mapNotNull { h -> if (h.isCombo) combo(-h.id) else food(h.id)?.let { Result.One(it) } }, plate)
    }

    /** What a photo turns into: matched items for the confirm sheet, plus the names nothing matched. */
    data class Grounded(val items: List<Item>, val unmatched: List<String>)

    /**
     * Snaps each food the vision model named to a database row; calories are always that row × the model's grams.
     * Every word matches → photo + database (blue). Most words match → blue. Otherwise the model's own per-100 g
     * numbers (amber). With none of those, the name is reported so the user can search it.
     */
    suspend fun ground(seen: Seen): Grounded = withContext(io) {
        val items = mutableListOf<Item>()
        val missed = mutableListOf<String>()
        for (s in seen.items) {
            // The recognizer and Gemini (given the menu) name rows exactly ("Dal tadka (toor / arhar)"), in any case
            // (Vision.clean lowercases): no search needed.
            exact(s)?.let { items += it; continue }
            // "curry", "gravy", "sabzi": the model didn't say which dish, so no row may pretend it did.
            // The model's own per-100 g numbers are unreliable (it once said 350 kcal for a curry), so a typical
            // home-style curry from the database stands in, still marked as an estimate for the user to correct.
            if (Text.words(s.term, synonyms).all { it in GENERIC }) {
                val stand = Search.rank(hits("food_fts", Search.wholeWords("vegetable curry", emptyMap())!!, 10)).firstOrNull()?.let { food(it.id) }
                (stand ?: Ground.fallbackFood(s))?.let { items += Ground.guess(it, s) } ?: run { missed += s.displayName }
                continue
            }
            val want = s.prep.takeIf { it != "other" }
            // Whole words only: the model's term is complete, and "roti*" would also find rotisserie chicken.
            val and = Search.wholeWords(s.term, synonyms)
            val termWords = Text.words(s.term, synonyms).toSet()
            // A plate row only when the model named the whole plate ("rajma chawal"), never for one of its parts ("rice").
            fun fits(h: Search.Hit) = !h.isCombo || comboName(-h.id)?.let { n -> Text.words(n, synonyms).filter { it !in FILLER }.all { it in termWords } } == true
            val ranked = and?.let { Search.rank(hits("food_fts", it, 40).filter(::fits), want) }.orEmpty()
            // The hand-written Indian list's row named exactly what the model said wins: plain "paneer" is Paneer,
            // not the better-scored Paneer butter masala that merely contains the word.
            var best = ranked.take(15).firstOrNull { h -> !h.isCombo && food(h.id)?.let { it.pack == CORE_PACK && Text.words(it.name, synonyms).toSet() == termWords } == true }
                ?: ranked.firstOrNull()
            if (best == null) {
                val words = Text.words(s.term, synonyms).filter { it.length > 1 }.distinct()
                val need = (words.size * 2 + 2) / 3
                if (words.size > 1) best = Search.rank(words.flatMap { w -> hits("food_fts", Search.wholeWords(w, emptyMap())!!, 30) }.distinctBy { it.id }.filter(::fits), want)
                    .firstOrNull { h -> h.terms.split(' ').toSet().let { t -> words.count { w -> Search.forms(w).any { it in t } } } >= need }
            }
            if (best == null) {
                // "basmati rice", "steamed white rice": drop the describing words and try the food itself.
                val core = Text.words(s.term, synonyms).filter { it.length > 1 && it !in DESCRIBING }.distinct()
                if (core.isNotEmpty() && core.size < Text.words(s.term, synonyms).size)
                    best = Search.rank(hits("food_fts", Search.wholeWords(core.joinToString(" "), emptyMap())!!, 40).filter(::fits), want).firstOrNull()
            }
            val b = best
            when {
                b != null && b.isCombo -> combo(-b.id)?.let { items += Ground.splitCombo(it.items, s.grams) }
                b != null -> food(b.id)?.let { items += Ground.grounded(it, s) }
                else -> Ground.fallbackFood(s)?.let { items += Ground.guess(it, s) } ?: run { missed += s.displayName }
            }
        }
        Grounded(items, missed)
    }

    /**
     * The food or plate named exactly [SeenItem.term], if there is one. A plate given 0 g keeps the database's own
     * portions (the recognizer can't weigh it); otherwise its grams are spread over its parts as usual.
     */
    private fun exact(s: SeenItem): List<Item>? {
        var id: Long? = null
        query("SELECT id FROM food WHERE name = ? COLLATE NOCASE ORDER BY rank DESC LIMIT 1", { bindText(1, s.term) }) { id = it.getLong(0) }
        id?.let { f -> return food(f)?.let { listOf(Ground.grounded(it, s)) } }
        var cid: Long? = null
        query("SELECT id FROM combo WHERE name = ? COLLATE NOCASE LIMIT 1", { bindText(1, s.term) }) { cid = it.getLong(0) }
        val c = cid?.let { combo(it) } ?: return null
        return if (s.grams > 0) Ground.splitCombo(c.items, s.grams)
        else c.items.map { it.copy(source = Source.PHOTO, trust = Trust.GROUNDED) }
    }

    /** Typos ("panner", "chiken"): any shared three-letter piece, ranked by how many are shared. */
    private fun fuzzy(q: String): List<Search.Hit> {
        val grams = Text.words(q, synonyms).filter { it.length >= 3 }.flatMap { w -> (0..w.length - 3).map { w.substring(it, it + 3) } }.distinct()
        if (grams.isEmpty()) return emptyList()
        return hits("food_tri", grams.joinToString(" OR ") { "\"$it\"" }, 60)
    }

    private fun hits(table: String, match: String, limit: Int): List<Search.Hit> {
        val raw = mutableListOf<Triple<Long, Double, String>>()
        // A query FTS5 can't parse means no match, never a crash in the middle of logging a meal.
        runCatching {
            query("SELECT rowid, bm25($table), terms FROM $table WHERE $table MATCH ? ORDER BY bm25($table) LIMIT $limit", { bindText(1, match) }) {
                raw += Triple(it.getLong(0), it.getDouble(1), it.getText(2))
            }
        }.onFailure { android.util.Log.w("FoodDb", "search '$match' failed", it); raw.clear() }
        val ids = raw.filter { it.first > 0 }.map { it.first }
        val meta = HashMap<Long, Triple<Double, Int, String?>>()
        if (ids.isNotEmpty()) query("SELECT id, rank, quality, prep FROM food WHERE id IN (${ids.joinToString(",")})") {
            meta[it.getLong(0)] = Triple(it.getDouble(1), it.getLong(2).toInt(), if (it.isNull(3)) null else it.getText(3))
        }
        return raw.mapNotNull { (id, b, terms) ->
            if (id < 0) Search.Hit(id, b, terms, 100.0, 2, isCombo = true)
            else meta[id]?.let { (rank, q, prep) -> Search.Hit(id, b, terms, rank, q, prep = prep) }
        }
    }

    suspend fun get(id: Long): Food? = withContext(io) { food(id) }

    /** The food with exactly this name (any case), the highest-ranked if names repeat. */
    suspend fun named(name: String): Food? = withContext(io) {
        var id: Long? = null
        query("SELECT id FROM food WHERE name = ? COLLATE NOCASE ORDER BY rank DESC LIMIT 1", { bindText(1, name) }) { id = it.getLong(0) }
        id?.let { food(it) }
    }

    suspend fun barcode(code: String): Food? = withContext(io) {
        var id: Long? = null
        query("SELECT food FROM barcode WHERE code = ?", { bindText(1, code) }) { id = it.getLong(0) }
        id?.let { food(it) }
    }

    private fun food(id: Long): Food? {
        var f: Food? = null
        query("SELECT id, name, kcal, protein, carbs, fat, fiber, kind, prep, pack, quality, rank FROM food WHERE id = ?", { bindLong(1, id) }) {
            f = Food(it.getLong(0), it.getText(1), Nutrients(it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5), if (it.isNull(6)) 0.0 else it.getDouble(6)),
                kind = it.getText(7), prep = if (it.isNull(8)) null else it.getText(8), pack = it.getText(9), quality = it.getLong(10).toInt(), rank = it.getDouble(11))
        }
        return f?.copy(portions = portions(id))
    }

    private fun portions(id: Long): List<Portion> = buildList {
        query("SELECT label, grams, main FROM portion WHERE food = ? ORDER BY rowid", { bindLong(1, id) }) { add(Portion(it.getText(0), it.getDouble(1), it.getLong(2) == 1L)) }
    }

    private fun comboName(id: Long): String? {
        var name: String? = null
        query("SELECT name FROM combo WHERE id = ?", { bindLong(1, id) }) { name = it.getText(0) }
        return name
    }

    private fun combo(id: Long): Result.Combo? {
        var name: String? = null
        query("SELECT name FROM combo WHERE id = ?", { bindLong(1, id) }) { name = it.getText(0) }
        val parts = mutableListOf<Triple<Long, Double, String>>()
        query("SELECT food, grams, label FROM combo_item WHERE combo = ? ORDER BY rowid", { bindLong(1, id) }) { parts += Triple(it.getLong(0), it.getDouble(1), it.getText(2)) }
        val items = parts.mapNotNull { (fid, g, label) -> food(fid)?.let { Item(it, g, source = Source.COMBO, trust = Trust.EXACT, portionLabel = label.takeIf { l -> it.portions.any { p -> p.label == l } }) } }
        return name?.let { Result.Combo(id, it, items) }
    }

    private inline fun query(sql: String, bind: SQLiteStatement.() -> Unit = {}, row: (SQLiteStatement) -> Unit) {
        conn.prepare(sql).use { st -> st.bind(); while (st.step()) row(st) }
    }

    fun close() = conn.close()

    companion object {
        private val FILLER = setOf("with", "and", "of", "plate", "thali")
        /** Pack name of ml-pipeline/db/indian_core.yaml, the hand-checked Indian staples. */
        private const val CORE_PACK = "core_in"
        /** Spellings the vision model uses that the database's names don't ("donut" vs "Doughnuts, cake-type"). */
        private val SPELLINGS = mapOf("donut" to "doughnut", "donuts" to "doughnut", "yoghurt" to "yogurt", "chilli" to "chili",
            "chillies" to "chili", "curd" to "dahi")
        /** Names that say what kind of food it is but not which one. */
        private val GENERIC = setOf("curry", "gravy", "sauce", "sabzi", "sabji", "subzi", "dish", "food", "meal", "vegetable", "vegetables",
            "mixed", "red", "green", "yellow", "brown", "orange", "white", "indian", "and", "with", "veg", "side", "item")
        /** Words that describe a food without changing what it is; dropped only when the full name finds nothing. */
        private val DESCRIBING = setOf("basmati", "white", "steamed", "boiled", "cooked", "plain", "fresh", "homemade", "home", "made",
            "indian", "style", "garnish", "side", "small", "large", "bowl", "serving", "portion", "hot", "warm")

        /** Bump with every rebuilt foods.db so phones copy the new one over. */
        private const val VERSION = "2026.12.06-2"

        fun open(context: Context): FoodDb {
            val dir = File(context.filesDir, "fuel").apply { mkdirs() }
            val db = File(dir, "foods.db")
            val stamp = File(dir, "foods.version")
            if (!db.exists() || stamp.takeIf { it.exists() }?.readText() != VERSION) {
                val tmp = File(dir, "foods.db.tmp")
                context.assets.open("fuel/foods.db").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(db)
                stamp.writeText(VERSION)
            }
            return FoodDb(BundledSQLiteDriver().open(db.path, SQLITE_OPEN_READONLY))
        }
    }
}
