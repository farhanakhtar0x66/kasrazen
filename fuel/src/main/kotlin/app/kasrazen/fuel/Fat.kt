package app.kasrazen.fuel

/**
 * How oily the cooking was, chosen with one tap on the confirm screen. Dissolved oil and ghee don't show in a photo
 * and are the biggest single error in Indian meals, so the person says it instead.
 *
 * The database's recipes already assume home cooking, so [HOME] changes nothing; [LIGHT] and [RICH] adjust each cooked
 * dish by its weight ([Fat.OIL_PER_100G] × (factor − 1)).
 */
enum class OilLevel(val label: String, val factor: Double) {
    LIGHT("Light", 0.5), HOME("Home", 1.0), RICH("Restaurant", 2.2)
}

object Fat {
    /** About 6 g of oil in a 150 g katori of home dal or sabzi. */
    const val OIL_PER_100G = 4.0
    private const val PREFIX = "Oil: "

    private val COOKED_WORDS = setOf("curry", "dal", "daal", "sabzi", "sabji", "masala", "paneer", "biryani", "pulao", "khichdi", "sambar",
        "kadhi", "rajma", "chole", "chana", "bhaji", "korma", "fry", "fried", "tadka", "makhani", "bhurji", "upma", "poha", "paratha",
        "gobi", "bhindi", "aloo", "baingan", "keema", "kofta", "pakora", "samosa", "vada", "bhatura", "poori", "puri", "dosa", "uttapam",
        "omelette", "tikka", "butter", "manchurian", "chowmein", "noodles", "fried rice", "halwa")
    private val NOT_COOKED = setOf("rice, plain", "roti / chapati (plain", "dahi", "curd", "raita", "salad", "banana", "apple", "milk",
        "chai", "lassi", "chaas", "papad", "pickle", "idli", "boiled")

    /** Foods cooked in oil or ghee (curries, dals, sabzis, fried things); plain rice, roti, dahi, fruit and drinks aren't. */
    fun cooked(food: Food): Boolean {
        val n = food.name.lowercase()
        if (NOT_COOKED.any { n.startsWith(it) || n.contains("$it ") && it.length > 5 }) return false
        if (food.prep in setOf("curry", "fried")) return true
        return COOKED_WORDS.any { w -> Regex("""\b${Regex.escape(w)}\b""").containsMatchIn(n) }
    }

    /** The oil adjustment for one item, or null when there's none (not cooked, or home cooking). */
    fun addon(item: Item, level: OilLevel): Addon? {
        if (level == OilLevel.HOME || !cooked(item.food)) return null
        val g = OIL_PER_100G * item.grams / 100 * (level.factor - 1)
        val sign = if (g >= 0) "+" else "−"
        return Addon("$PREFIX${level.label.lowercase()} $sign${"%.0f".format(kotlin.math.abs(g))} g", Nutrients(g * 8.84, 0.0, 0.0, g))
    }

    /** The plate with this oil level: previous oil adjustments replaced, other extras kept. */
    fun apply(items: List<Item>, level: OilLevel): List<Item> = items.map { i ->
        val kept = i.addons.filterNot { it.label.startsWith(PREFIX) }
        i.copy(addons = kept + listOfNotNull(addon(i.copy(addons = kept), level)))
    }

    /** Where the pills start: what the photo reader saw (mostly "h" → restaurant, mostly "l" → light), else home. */
    fun guess(oilCues: List<Boolean?>): OilLevel {
        val rich = oilCues.count { it == true }
        return if (rich > 0 && rich * 2 >= oilCues.size) OilLevel.RICH else OilLevel.HOME
    }
}
