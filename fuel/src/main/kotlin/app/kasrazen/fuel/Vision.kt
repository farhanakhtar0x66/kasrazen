package app.kasrazen.fuel

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * The contract with a photo reader (the dish recognizer, Gemini; until v0.3 the on-device Gemma 4 E2B). A reader says
 * *what* is on the plate and *how many grams*; it never decides the calories. Those come from the database: kcal = kcal_per_100g / 100 × grams.
 */
@Serializable
data class FallbackMacros(
    @SerialName("protein_g") val protein: Double = 0.0,
    @SerialName("carbs_g") val carbs: Double = 0.0,
    @SerialName("fat_g") val fat: Double = 0.0,
)

/** One food the model saw. [fallbackKcal] and [fallbackMacros] are used only when the database has no match. */
@Serializable
data class SeenItem(
    @SerialName("display_name") val displayName: String = "",
    @SerialName("canonical_search_term") val term: String = "",
    @SerialName("prep_method") val prep: String = "other",
    @SerialName("estimated_grams") val grams: Double = 0.0,
    @SerialName("likely_hidden_fats") val hiddenFat: Boolean = false,
    val confidence: Double = 0.5,
    @SerialName("fallback_kcal_per_100g") val fallbackKcal: Double? = null,
    @SerialName("fallback_macros_per_100g") val fallbackMacros: FallbackMacros? = null,
)

@Serializable
data class Seen(@SerialName("meal_name") val mealName: String = "", val items: List<SeenItem> = emptyList())

/** How the model should judge size: a measured plate (depth sensor) or familiar things in the frame. */
sealed interface ScaleHint {
    data class Depth(val plateCm: Double) : ScaleHint
    data object Anchors : ScaleHint
}

object Vision {
    val PREPS = listOf("grilled", "boiled", "fried", "curry", "raw", "baked", "steamed", "other")
    const val MAX_ITEMS = 8

    /**
     * Shape of what [parse] returns, as JSON schema. The training pipeline checks its targets against it; the model itself
     * answers in [render]'s line format, which costs a fifth of the tokens of JSON (decode is the slow part on a phone).
     */
    val SCHEMA: String = """
        {"type":"object","properties":{
          "meal_name":{"type":"string"},
          "items":{"type":"array","maxItems":$MAX_ITEMS,"items":{"type":"object","properties":{
            "display_name":{"type":"string"},
            "canonical_search_term":{"type":"string"},
            "prep_method":{"type":"string","enum":[${PREPS.joinToString(",") { "\"$it\"" }}]},
            "estimated_grams":{"type":"number"},
            "likely_hidden_fats":{"type":"boolean"},
            "confidence":{"type":"number"},
            "fallback_kcal_per_100g":{"type":"number"},
            "fallback_macros_per_100g":{"type":"object","properties":{
              "protein_g":{"type":"number"},"carbs_g":{"type":"number"},"fat_g":{"type":"number"}},
              "required":["protein_g","carbs_g","fat_g"]}},
            "required":["display_name","canonical_search_term","prep_method","estimated_grams","likely_hidden_fats","confidence","fallback_kcal_per_100g","fallback_macros_per_100g"]}}},
         "required":["meal_name","items"]}
    """.trimIndent().replace("\n", "")

    val SYSTEM = """
        You log food from photos for a nutrition app. You name each food and estimate its weight; the app looks up the calories itself.
    """.trimIndent()

    /** Kept short on purpose: every word is prefilled on the phone before the first food appears. */
    fun prompt(hint: ScaleHint): String = buildString {
        appendLine("Look closely at this photo and list every food and drink in it. Reply in exactly this form, nothing else:")
        appendLine("<food> | <grams> | <prep> | <kcal> | <protein> | <carbs> | <fat>")
        appendLine("meal: <short name for the meal>")
        appendLine("One line per food, then the meal line last. prep is one of ${PREPS.joinToString(", ")}. The four numbers are per 100 g, used only if the app has no match.")
        appendLine("- Name each food from what you see: colour, shape, texture. Never add a food that isn't there. Plates, bowls and spoons are not food.")
        appendLine("- Dal or curry poured over rice is two lines. Gravy is part of its curry. Each food once.")
        appendLine("- Use the common Indian name for Indian dishes. No brands, no amounts in the name.")
        appendLine("- Indian foods: dal = yellow or orange lentils, smooth or grainy, no whole beans; chole = beige chickpeas in brown gravy; rajma = whole dark red kidney beans in red-brown gravy; " +
            "paneer = firm white cubes with straight edges (orange gravy: paneer butter masala, green: palak paneer); dahi = soft white curd, lumpy or smooth; raita = curd with cucumber or boondi; " +
            "ghee = golden melted fat or a small soft pale lump, about a teaspoon; poha = yellow rice flakes with peanuts; upma = pale semolina; khichdi = rice and lentil mash; " +
            "biryani = spiced rice mixed with meat or vegetables; roti, paratha, bhatura = flatbreads; idli = white steamed cakes; medu vada = brown fried lentil ring like a doughnut; dosa = thin golden crepe; sambar = thin orange stew.")
        appendLine("- grams = cooked weight shown. Rice over a quarter of a dinner plate is about 100 g, half 200 g, all of it 400 g. A katori a third full is 50 g, full 150 g. A flatbread is 30 to 80 g, a tablespoon 15 g.")
        when (hint) {
            is ScaleHint.Depth -> appendLine("- The depth sensor measured the plate at ${hint.plateCm.roundToInt()} cm across.")
            ScaleHint.Anchors -> appendLine("- Sizes: dinner plate 26 cm, katori 10 cm, spoon 15 cm, hand 18 cm, roti 15 cm.")
        }
        append("- No food or drink: reply meal: none")
    }

    /** One item as the model writes it. Numbers are whole except macros, so the line stays short. */
    fun render(seen: Seen): String = buildString {
        for (s in seen.items) {
            val m = s.fallbackMacros
            appendLine(listOf(s.term, n(s.grams), s.prep, n(s.fallbackKcal ?: 0.0), n(m?.protein ?: 0.0), n(m?.carbs ?: 0.0), n(m?.fat ?: 0.0)).joinToString(" | "))
        }
        append("meal: ${seen.mealName.ifBlank { "none" }}")
    }

    private fun n(x: Double): String = if (x == Math.floor(x)) x.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, x)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /**
     * Reads the model's reply. Tolerates code fences or chatter around the object, then makes the values safe:
     * grams 1–2000, confidence 0–1, a known prep method, at most [MAX_ITEMS] named items. Null if there's no object.
     */
    fun parse(raw: String): Seen? {
        lines(raw)?.let { return clean(it) }
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val seen = runCatching { json.decodeFromString(Seen.serializer(), raw.substring(start, end + 1)) }.getOrNull()
            ?: salvage(raw)?.let { runCatching { json.decodeFromString(Seen.serializer(), it) }.getOrNull() }
            ?: return null
        return clean(seen)
    }

    /** Makes any model answer safe to show: grams 1–2000, a known prep, no utensils, at most [MAX_ITEMS]. */
    fun clean(seen: Seen): Seen {
        val items = seen.items.mapNotNull { s ->
            val term = s.term.replace('_', ' ').trim().ifBlank { s.displayName.replace('_', ' ').trim() }
            if (term.isBlank() || s.grams.isNaN() || s.grams <= 0 || term.lowercase() in NOT_FOOD) return@mapNotNull null
            s.copy(
                term = term.lowercase().take(60),
                displayName = s.displayName.replace('_', ' ').trim().ifBlank { term }.take(60),
                prep = s.prep.lowercase().takeIf { it in PREPS } ?: "other",
                grams = s.grams.coerceIn(1.0, 2000.0),
                confidence = s.confidence.takeIf { !it.isNaN() }?.coerceIn(0.0, 1.0) ?: 0.5,
                fallbackKcal = s.fallbackKcal?.takeIf { it in 0.0..900.0 },
                fallbackMacros = s.fallbackMacros?.takeIf { m -> listOf(m.protein, m.carbs, m.fat).all { it in 0.0..100.0 } && m.protein + m.carbs + m.fat <= 101 },
            )
        }
        return Seen(seen.mealName.trim().take(60), tidy(items).take(MAX_ITEMS))
    }

    /** Things in the frame a small model sometimes lists as food. */
    private val NOT_FOOD = setOf("spoon", "spoons", "fork", "knife", "plate", "steel plate", "bowl", "katori", "glass", "cup", "hand", "napkin",
        "tissue", "tray", "table", "thali plate", "banana leaf", "container", "lid", "tablespoon", "teaspoon")

    private val BULLET = Regex("""^\s*(?:[-*•]|\d+[.)])\s*""")
    private val NUMBER = Regex("""\d+(?:\.\d+)?""")

    /**
     * The line format from [prompt]: `meal: …` then `food | grams | prep | kcal | protein | carbs | fat`. Forgiving
     * about bullets, code fences, markdown table pipes, "150 g" and missing trailing numbers. Null when the reply has
     * neither a meal line nor a food line, so a JSON answer can still be read.
     */
    fun lines(raw: String): Seen? {
        var meal: String? = null
        val items = mutableListOf<SeenItem>()
        for (line in raw.lines()) {
            val l = line.replace(BULLET, "").trim().trim('`').trim()
            if (l.isEmpty()) continue
            if (l.startsWith("meal:", ignoreCase = true)) {
                meal = l.substringAfter(':').trim().trim('*', '"').let { if (it.equals("none", true)) "" else it }
                continue
            }
            if ('|' !in l) continue
            val f = l.split('|').map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
            val name = f.getOrNull(0)?.trim('*', '"', '<', '>')?.trim().orEmpty()
            val num = { i: Int -> f.getOrNull(i)?.let { NUMBER.find(it)?.value?.toDoubleOrNull() } }
            val grams = num(1) ?: continue // header rows ("food | grams | …") and "---" rows have no number here
            val m = listOf(num(4), num(5), num(6))
            items += SeenItem(
                displayName = name, term = name, grams = grams,
                prep = f.getOrNull(2)?.lowercase()?.trim('<', '>').orEmpty().ifBlank { "other" },
                fallbackKcal = num(3)?.takeIf { it > 0 },
                fallbackMacros = if (m.any { it != null && it > 0 }) FallbackMacros(m[0] ?: 0.0, m[1] ?: 0.0, m[2] ?: 0.0) else null,
            )
        }
        return if (meal == null && items.isEmpty()) null else Seen(meal.orEmpty(), items)
    }

    private val GRAVY_WORDS =setOf("gravy", "red", "yellow", "green", "brown", "orange", "thick", "thin", "the")
    private val STAPLES = setOf("rice", "roti", "chapati", "naan", "paratha", "bread", "chawal", "bhatura", "puri")

    /**
     * What a small model gets wrong in a list: the same item written twice, and a curry's gravy listed as its own
     * food ("rajma 150 g, rajma gravy 100 g"). Repeats go; the gravy's grams join its curry.
     */
    internal fun tidy(items: List<SeenItem>): List<SeenItem> {
        val out = mutableListOf<SeenItem>()
        for (s in items) if (out.none { it.term == s.term && it.grams == s.grams }) out += s
        val words = { t: String -> t.split(' ', '-').filter { it.isNotBlank() }.toSet() }
        for (g in out.filter { "gravy" in words(it.term) }.toList()) {
            val rest = words(g.term) - GRAVY_WORDS
            val others = out.filter { it !== g }
            val into = if (rest.isNotEmpty()) others.firstOrNull { rest.all { w -> w in words(it.term) } }
                else others.firstOrNull { it.prep == "curry" && words(it.term).none { w -> w in STAPLES } }
                    ?: others.firstOrNull { words(it.term).none { w -> w in STAPLES } }
            if (into != null) {
                out[out.indexOf(into)] = into.copy(grams = (into.grams + g.grams).coerceAtMost(2000.0), hiddenFat = into.hiddenFat || g.hiddenFat)
                out.remove(g)
            }
        }
        return out
    }

    /**
     * A reply cut off by the output cap (`{"meal_name": …, "items": [{…}, {…}, {"display_na`): keeps every item
     * that closed and drops the one in progress, so a long plate still logs what the model finished.
     */
    internal fun salvage(raw: String): String? {
        val start = raw.indexOf('{').takeIf { it >= 0 } ?: return null
        val items = raw.indexOf("\"items\"", start).takeIf { it >= 0 } ?: return null
        val open = raw.indexOf('[', items).takeIf { it >= 0 } ?: return null
        var depth = 0; var inString = false; var escaped = false; var lastItemEnd = -1
        for (i in open + 1 until raw.length) {
            val c = raw[i]
            if (inString) {
                when { escaped -> escaped = false; c == '\\' -> escaped = true; c == '"' -> inString = false }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> depth++
                '}', ']' -> { depth--; if (depth < 0) break; if (depth == 0 && c == '}') lastItemEnd = i }
            }
        }
        return if (lastItemEnd < 0) null else raw.substring(start, lastItemEnd + 1) + "]}"
    }
}

/** Turning what the model saw into loggable items. The database lookup itself lives in the app. */
object Ground {
    /** Pack name for foods that exist only because the model supplied numbers. */
    const val AI_PACK = "ai"

    /**
     * A food from the model's own per-100 g numbers, used when nothing in the database matches (amber badge).
     * Kcal is reconciled with the macros when they disagree badly, so the macros can't add up to more energy than stated.
     */
    /** Highest believable kcal per 100 g for food cooked in water; the macros scale down with it. */
    private val WET_CAP = mapOf("curry" to 220.0, "boiled" to 180.0, "steamed" to 180.0)
    private const val MAX_KCAL = 600.0
    private val DENSE = setOf("ghee", "oil", "butter", "lard", "fat", "nuts", "nut", "almonds", "cashews", "peanuts", "walnuts", "seeds",
        "chocolate", "makhana", "chips", "namkeen", "bhujia")

    fun fallbackFood(s: SeenItem): Food? {
        val m = s.fallbackMacros
        val atwater = m?.let { 4 * it.protein + 4 * it.carbs + 9 * it.fat }
        val kcal = s.fallbackKcal ?: atwater ?: return null
        val sane = if (atwater != null && atwater > 0 && kotlin.math.abs(atwater - kcal) > 0.35 * maxOf(kcal, atwater)) atwater else kcal
        // Wet food can't be dense: a curry, dal or boiled dish is mostly water. The model has said 350 kcal/100 g for one.
        // Nothing but fats, nuts and sweets passes 600 kcal/100 g; the model said 646 for a medu vada it took for a donut.
        val cap = WET_CAP[s.prep] ?: MAX_KCAL.takeIf { s.term.split(' ').none { it in DENSE } }
        val f = if (cap != null && sane > cap) cap / sane else 1.0
        return Food(0, s.displayName.replaceFirstChar { it.uppercase() },
            Nutrients(sane * f, (m?.protein ?: 0.0) * f, (m?.carbs ?: 0.0) * f, (m?.fat ?: 0.0) * f),
            kind = AI_PACK, prep = s.prep, pack = AI_PACK, quality = 0)
    }

    /** A matched database food at the model's grams (blue badge). */
    fun grounded(food: Food, s: SeenItem) = Item(food, s.grams.roundTo5(), source = Source.PHOTO, trust = Trust.GROUNDED, hiddenFat = s.hiddenFat)

    fun guess(food: Food, s: SeenItem) = Item(food, s.grams.roundTo5(), source = Source.FALLBACK, trust = Trust.GUESS, hiddenFat = s.hiddenFat)

    /**
     * The model named a whole plate ("rajma chawal 500 g") that the database knows as a combo: spread its grams
     * over the combo's foods in their usual proportions.
     */
    fun splitCombo(parts: List<Item>, grams: Double): List<Item> {
        val total = parts.sumOf { it.grams }
        if (total <= 0) return parts
        return parts.map { it.copy(grams = (it.grams * grams / total).roundTo5(), source = Source.PHOTO, trust = Trust.GROUNDED, portionLabel = null) }
    }

    private fun Double.roundTo5() = ((this / 5).roundToInt() * 5.0).coerceAtLeast(5.0)
}
