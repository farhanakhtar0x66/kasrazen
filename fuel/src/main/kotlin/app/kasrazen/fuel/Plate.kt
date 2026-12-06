package app.kasrazen.fuel

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One dish the recognizer knows (ml-pipeline/configs/dish.yaml): its exact foods.db row and a typical serving. */
@Serializable
data class DishClass(
    val key: String,
    /** Exact `food.name` in foods.db, or `combo:<combo.name>` for a whole plate. */
    val food: String,
    val grams: Double,
    /** Counted things (roti, idli, samosa): [grams] is one piece. */
    val count: Boolean = false,
    /** A whole plate's classes: seen together with the plate, they're the plate's own and not logged again. */
    val parts: List<String> = emptyList(),
    /** "katori" or "glass": [grams] is for a 150 ml katori / 250 ml glass and scales to the user's own. */
    val type: String? = null,
) {
    /** The typical serving in the user's own katori or glass. */
    fun gramsFor(d: Dishware): Double = when (type) {
        "katori" -> grams * d.katoriMl / 150.0
        "glass" -> grams * d.glassMl / 250.0
        else -> grams
    }

    val isCombo get() = food.startsWith(COMBO)
    val row get() = food.removePrefix(COMBO)

    companion object { const val COMBO = "combo:" }
}

/** assets/dish/classes.json, written by ml-pipeline/dish/export_dish.py. */
@Serializable
data class DishMeta(
    val size: Int, val tile: Double, val threshold: Double, val classes: List<DishClass>,
    /** Once one dish passes [threshold], others this sure are listed too (a plate's second dish scores lower). */
    val also: Double = 0.5,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): DishMeta = json.decodeFromString(serializer(), text)
    }
}

/**
 * Turns the recognizer's per-class scores into the plate's foods. Pure, so it's tested on the JVM; the model call
 * itself is DishNet.kt in the app.
 */
object Plate {
    const val MAX_ITEMS = 6
    /** Below the threshold but this sure of its best guess: shown as a guess when there's no photo model to ask. */
    const val GUESS = 0.2

    /**
     * [sure]: at least one dish passed the threshold. Otherwise [items] holds at most the single best guess, and
     * the caller asks the photo model (if downloaded) before showing it.
     */
    data class Reading(val items: List<SeenItem>, val sure: Boolean, val scores: List<Pair<String, Double>>)

    fun read(probs: FloatArray, meta: DishMeta, dishware: Dishware = Dishware()): Reading {
        require(probs.size == meta.classes.size) { "model gives ${probs.size} scores for ${meta.classes.size} classes" }
        val order = probs.indices.sortedByDescending { probs[it] }
        val top = order.take(5).map { meta.classes[it].key to probs[it].toDouble() }
        val sure = order.any { probs[it] >= meta.threshold }
        // On real plates the second dish scores lower than the first (sambar 0.68 beside a 0.85 masala dosa), so once
        // one dish is certain, the bar for the rest of the plate drops to `also`.
        val hits = if (!sure) emptyList() else order.filter { probs[it] >= minOf(meta.also, meta.threshold) }.map { meta.classes[it] to probs[it].toDouble() }
        if (hits.isEmpty()) {
            val best = order.firstOrNull()?.takeIf { probs[it] >= GUESS }
            return Reading(listOfNotNull(best?.let { item(meta.classes[it], probs[it].toDouble(), dishware) }), sure = false, scores = top)
        }
        // A plate class covers its parts: "rajma chawal" with "rice" seen too is one plate, not a plate and more rice.
        val covered = hits.filter { it.first.isCombo }.flatMap { it.first.parts }.toSet()
        val kept = hits.filter { (c, _) -> c.key !in covered }.take(MAX_ITEMS)
        return Reading(kept.map { (c, p) -> item(c, p, dishware) }, sure = true, scores = top)
    }

    /**
     * A recognized dish in the photo model's shape, so grounding and the confirm screen treat both alike. The term is
     * the exact row name (FoodDb grounds it directly); a whole plate's grams are 0, meaning "the combo's own portions".
     */
    fun item(c: DishClass, p: Double, d: Dishware = Dishware()) = SeenItem(
        displayName = display(c.row),
        term = c.row,
        prep = "other",
        grams = if (c.isCombo) 0.0 else c.gramsFor(d),
        confidence = p,
    )

    /** "Dal tadka (toor / arhar)" → "Dal tadka"; "Roti / chapati (plain, no ghee)" → "Roti". */
    fun display(row: String): String = row.substringBefore(" (").substringBefore(" /").substringBefore(",").trim().ifEmpty { row }
}
