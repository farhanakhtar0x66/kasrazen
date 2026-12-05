package app.kasrazen.fuel

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** Energy and macros. Per 100 g on a [Food]; for an amount everywhere else. */
@Serializable
data class Nutrients(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val fiber: Double = 0.0,
) {
    operator fun plus(o: Nutrients) = Nutrients(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat, fiber + o.fiber)
    operator fun times(k: Double) = Nutrients(kcal * k, protein * k, carbs * k, fat * k, fiber * k)

    /** [this] is per 100 g: what [grams] of it holds. calories = kcal_per_100g / 100 × grams, and so on. */
    fun forGrams(grams: Double) = this * (grams / 100.0)

    companion object {
        val ZERO = Nutrients()
        fun sum(xs: Iterable<Nutrients>) = xs.fold(ZERO) { a, b -> a + b }
    }
}

/** Where a number came from, shown as a badge: green exact, blue photo + database, amber model-only guess. */
enum class Trust { EXACT, GROUNDED, GUESS }

enum class Source { BARCODE, LABEL, SEARCH, COMBO, PHOTO, FALLBACK, QUICK, MEMORY, CUSTOM }

@Serializable
data class Portion(val label: String, val grams: Double, val main: Boolean = false)

/** A row of the food database. */
data class Food(
    val id: Long,
    val name: String,
    val per100: Nutrients,
    val portions: List<Portion> = emptyList(),
    val kind: String = "dish",
    val prep: String? = null,
    val pack: String = "",
    val quality: Int = 2,
    val rank: Double = 0.0,
    val brand: String? = null,
) {
    val mainPortion: Portion get() = portions.firstOrNull { it.main } ?: portions.firstOrNull() ?: Portion("100 g", 100.0, true)
}

/** A one-tap extra for fat that hides in cooking: "+1 tsp ghee". */
@Serializable
data class Addon(val label: String, val add: Nutrients) {
    companion object {
        // Per the usual household measures: oil 4.5 g/tsp, ghee 5 g/tsp, butter 14 g/tbsp, dressing 2 tbsp ≈ 30 g.
        val OIL = Addon("+1 tsp oil", Nutrients(40.0, 0.0, 0.0, 4.5))
        val GHEE = Addon("+1 tsp ghee", Nutrients(45.0, 0.0, 0.0, 5.0))
        val BUTTER = Addon("+1 tbsp butter", Nutrients(100.0, 0.1, 0.0, 11.4))
        val DRESSING = Addon("+2 tbsp dressing", Nutrients(110.0, 0.3, 4.0, 10.5))
        val ALL = listOf(OIL, GHEE, BUTTER, DRESSING)
    }
}

/** One line of a meal: a food, how much, and any extras. Values are worked out, never stored by hand. */
data class Item(
    val food: Food,
    val grams: Double,
    val addons: List<Addon> = emptyList(),
    val source: Source = Source.SEARCH,
    val trust: Trust = Trust.EXACT,
    val portionLabel: String? = null,
    /** The vision model thought this looks oily or fried. */
    val hiddenFat: Boolean = false,
) {
    val nutrients: Nutrients get() = food.per100.forGrams(grams) + Nutrients.sum(addons.map { it.add })

    /** "1 katori", "1.5 katori", or grams when the amount matches no named portion. */
    fun amountText(): String {
        val p = food.portions.firstOrNull { it.label == portionLabel } ?: food.mainPortion
        val k = grams / p.grams
        val half = (k * 2).roundToInt() / 2.0
        return if (p.label != "100 g" && kotlin.math.abs(k - half) < 0.02 && half > 0) "${fmt(half)} × ${p.label.removePrefix("1 ")}".let { if (half == 1.0) p.label else it }
        else "${grams.roundToInt()} g"
    }

    private fun fmt(x: Double) = if (x == x.toInt().toDouble()) x.toInt().toString() else x.toString()

    /** Hidden fat is likely when the photo looked oily, it's fried, a curry or a gravy, or the database says so. */
    val likelyHiddenFat: Boolean get() = hiddenFat || food.prep in setOf("fried", "curry") || food.kind == "dish"
}

/** Quick 0.5× / 1× / 1.5× keys work off the main portion. */
fun Item.scaled(k: Double): Item = copy(grams = (food.mainPortion.grams * k).coerceAtLeast(1.0))
