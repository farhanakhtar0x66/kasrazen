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
        appendLine("List every separate food and drink in this photo.")
        appendLine("Rules:")
        appendLine("- One item per food, even when foods are mixed on the plate. Rajma poured over rice with dahi is three items: rajma, rice, dahi, each with its own grams.")
        appendLine("- canonical_search_term: the plain name a food database would use, in English or the common Indian name. Examples: rajma, rice, dahi, roti, dal tadka, paneer butter masala, aloo paratha, idli, sambar, chicken curry, boiled egg, banana. No brands, no amounts.")
        appendLine("- estimated_grams: the cooked weight as served. Reference sizes: 1 katori or small bowl of dal or curry = 150 g; rice filling half a dinner plate = 200 g; 1 medium roti = 40 g; 1 paratha = 80 g; 1 idli = 40 g; 1 dosa = 90 g; 1 slice of bread = 30 g; 1 large egg = 50 g; 1 tablespoon = 15 g.")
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
        val seen = runCatching { json.decodeFromString(Seen.serializer(), raw.substring(start, end + 1)) }.getOrNull() ?: return null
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
        }.take(MAX_ITEMS)
        return Seen(seen.mealName.trim().take(60), items)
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
    fun fallbackFood(s: SeenItem): Food? {
        val m = s.fallbackMacros
        val atwater = m?.let { 4 * it.protein + 4 * it.carbs + 9 * it.fat }
        val kcal = s.fallbackKcal ?: atwater ?: return null
        val sane = if (atwater != null && atwater > 0 && kotlin.math.abs(atwater - kcal) > 0.35 * maxOf(kcal, atwater)) atwater else kcal
        return Food(0, s.displayName.replaceFirstChar { it.uppercase() }, Nutrients(sane, m?.protein ?: 0.0, m?.carbs ?: 0.0, m?.fat ?: 0.0),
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
