package app.kasrazen.fuel

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * The contract with the on-device vision model (Gemma 4 E2B). The model says *what* is on the plate and
 * *how many grams*; it never decides the calories. Those come from the database: kcal = kcal_per_100g / 100 × grams.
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

    /** JSON schema handed to the runtime's constrained decoder, so output can only take this shape. */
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
        You log food from photos for a nutrition app. You name each food and estimate its weight. You never total calories; the app looks every food up in its own database.
        Reply with one JSON object only, no other text.
    """.trimIndent()

    fun prompt(hint: ScaleHint): String = buildString {
        appendLine("Look closely at this photo and list each food and drink that is actually in it.")
        appendLine("Rules:")
        appendLine("- Name each dish from what you see: its colour, shape, texture and the pieces in it. Never add a food just because it often comes with another.")
        appendLine("- One item per food, even when foods are mixed on the plate: a curry poured over rice is two items, each with its own grams. A curry's gravy is part of that curry, not an item of its own. List each food once.")
        appendLine("- canonical_search_term: the dish's common name as a food database lists it; for Indian dishes use the usual Indian name. No brands, no amounts.")
        appendLine("- How common Indian foods look: dal = smooth yellow or orange lentils; chole = beige chickpeas in brown gravy; rajma = dark red kidney beans in red-brown gravy; " +
            "paneer butter masala = white cheese cubes in orange creamy gravy; palak paneer = cheese cubes in green spinach gravy; dahi = plain white curd; raita = curd with cucumber or boondi; " +
            "poha = yellow flattened rice flakes with peanuts and curry leaves; upma = pale semolina with vegetables; khichdi = soft mash of rice and lentils; biryani = spiced rice with meat or vegetables mixed in; " +
            "roti = thin round flatbread; paratha = layered flatbread; bhatura = large puffed fried bread; idli = white steamed cakes; dosa = thin golden crepe; sambar = thin orange lentil and vegetable stew.")
        appendLine("- estimated_grams: the cooked weight of the portion shown. Scale it to how much you see: rice covering a quarter of a dinner plate is about 100 g, half about 200 g, all of it about 400 g; a katori a third full is about 50 g, full about 150 g; one flatbread is 30 to 80 g; one tablespoon is 15 g.")
        when (hint) {
            is ScaleHint.Depth -> appendLine("- The phone's depth sensor measured the plate at about ${hint.plateCm.roundToInt()} cm across. Use this scale for the weights.")
            ScaleHint.Anchors -> appendLine("- Judge size from things in the photo: a dinner plate is about 26 cm across, a katori about 10 cm, a spoon about 15 cm, a hand about 18 cm long, a roti about 15 cm.")
        }
        appendLine("- likely_hidden_fats: true for fried food, curries and gravies, tadka, parathas, ghee or butter on top, and glossy or oily surfaces.")
        appendLine("- fallback_kcal_per_100g and fallback_macros_per_100g: your best values per 100 g. They are only used if the database has no match.")
        appendLine("- confidence: 0 to 1, how sure you are of what the food is.")
        append("- If there is no food or drink, return an empty items list.")
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /**
     * Reads the model's reply. Tolerates code fences or chatter around the object, then makes the values safe:
     * grams 1–2000, confidence 0–1, a known prep method, at most [MAX_ITEMS] named items. Null if there's no object.
     */
    fun parse(raw: String): Seen? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val seen = runCatching { json.decodeFromString(Seen.serializer(), raw.substring(start, end + 1)) }.getOrNull()
            ?: salvage(raw)?.let { runCatching { json.decodeFromString(Seen.serializer(), it) }.getOrNull() }
            ?: return null
        val items = seen.items.mapNotNull { s ->
            val term = s.term.trim().ifBlank { s.displayName.trim() }
            if (term.isBlank() || s.grams.isNaN() || s.grams <= 0) return@mapNotNull null
            s.copy(
                term = term.lowercase().take(60),
                displayName = s.displayName.trim().ifBlank { term }.take(60),
                prep = s.prep.lowercase().takeIf { it in PREPS } ?: "other",
                grams = s.grams.coerceIn(1.0, 2000.0),
                confidence = s.confidence.takeIf { !it.isNaN() }?.coerceIn(0.0, 1.0) ?: 0.5,
                fallbackKcal = s.fallbackKcal?.takeIf { it in 0.0..900.0 },
                fallbackMacros = s.fallbackMacros?.takeIf { m -> listOf(m.protein, m.carbs, m.fat).all { it in 0.0..100.0 } && m.protein + m.carbs + m.fat <= 101 },
            )
        }
        return Seen(seen.mealName.trim().take(60), tidy(items).take(MAX_ITEMS))
    }

    private val GRAVY_WORDS = setOf("gravy", "red", "yellow", "green", "brown", "orange", "thick", "thin", "the")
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

    fun fallbackFood(s: SeenItem): Food? {
        val m = s.fallbackMacros
        val atwater = m?.let { 4 * it.protein + 4 * it.carbs + 9 * it.fat }
        val kcal = s.fallbackKcal ?: atwater ?: return null
        val sane = if (atwater != null && atwater > 0 && kotlin.math.abs(atwater - kcal) > 0.35 * maxOf(kcal, atwater)) atwater else kcal
        // Wet food can't be dense: a curry, dal or boiled dish is mostly water. The model has said 350 kcal/100 g for one.
        val cap = WET_CAP[s.prep]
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
