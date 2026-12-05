package app.kasrazen.fuel

/**
 * The fast gate in front of the vision model (System 1). Every photo is routed here first, so the 2.6 GB model is
 * only woken for a real plate of food. Same three outputs as the Laya recipe: is it food (`noul`), which kind of shot
 * (`choice`), and how hard it looks (`score`, 1–5).
 */
enum class Route { PLATED_MEAL, BARCODE_PACKAGE, NUTRITION_LABEL, BLURRY_UNUSABLE, NOT_FOOD }

data class RouteVerdict(
    val route: Route,
    /** `noul`: probability the photo holds food or drink. */
    val food: Double,
    /** `choice` probabilities over the four shot kinds. */
    val choice: Map<Route, Double>,
    /** `score`: 1 simple … 5 complex or oily, a hint for how carefully to check hidden fat. */
    val score: Int,
    /** The barcode or label text already read on the way, so the short-circuit needs no second pass. */
    val barcode: String? = null,
    val label: Label.Read? = null,
)

/** What the cheap detectors found in one photo. Filled by ML Kit today; a trained router can fill [plated] directly. */
data class RouteSignals(
    val barcode: String? = null,
    val label: Label.Read? = null,
    /** Variance of the Laplacian on a small grey copy; low means blurry. */
    val sharpness: Double = 100.0,
    /** Food-ness from an image labeler, 0..1. */
    val food: Double = 0.0,
    /** How many distinct food labels fired, a proxy for how busy the plate is. */
    val foodLabels: Int = 0,
    /** Words of text on the image (packaging tends to have many). */
    val textWords: Int = 0,
)

object Router {
    /** Wake the vision model only above this plated-meal probability. */
    const val PLATED_THRESHOLD = 0.85
    const val BLUR_LIMIT = 40.0

    fun decide(s: RouteSignals, threshold: Double = PLATED_THRESHOLD): RouteVerdict {
        val label = s.label?.takeIf { it.found >= 3 }
        val blurry = s.sharpness < BLUR_LIMIT
        // Packaging pulls plated-meal probability down: lots of print usually means a packet, not a plate.
        val packaging = (s.textWords / 40.0).coerceIn(0.0, 1.0)
        val plated = when {
            s.barcode != null || label != null -> 0.0
            blurry -> s.food * 0.3
            else -> s.food * (1 - 0.6 * packaging)
        }
        val choice = mapOf(
            Route.BARCODE_PACKAGE to if (s.barcode != null) 1.0 else 0.0,
            Route.NUTRITION_LABEL to if (label != null) 1.0 else 0.0,
            Route.BLURRY_UNUSABLE to if (blurry) 1.0 else 0.0,
            Route.PLATED_MEAL to plated,
        )
        val route = when {
            s.barcode != null -> Route.BARCODE_PACKAGE
            label != null -> Route.NUTRITION_LABEL
            blurry -> Route.BLURRY_UNUSABLE
            plated >= threshold -> Route.PLATED_MEAL
            else -> Route.NOT_FOOD
        }
        val score = (1 + s.foodLabels.coerceAtMost(4)).coerceIn(1, 5)
        return RouteVerdict(route, s.food, choice, score, s.barcode, label)
    }

    /**
     * The trained classifier's verdict, with ML Kit's reads on top. A barcode or nutrition table that was actually
     * read always wins (it is certain, and it carries the value). Otherwise the classifier's top route stands,
     * except that PLATED_MEAL needs [threshold] confidence before the 2.6 GB model is woken; below it the photo
     * counts as not food, and the user can still insist.
     *
     * A packet or label the classifier saw but ML Kit couldn't read keeps its route with no value attached, so
     * the scanner can say "point at the barcode" instead of guessing.
     */
    fun fromClassifier(probs: Map<Route, Double>, quality: Double, barcode: String?, label: Label.Read?,
                       threshold: Double = PLATED_THRESHOLD): RouteVerdict {
        val read = label?.takeIf { it.found >= 3 }
        val top = probs.maxByOrNull { it.value }?.key ?: Route.NOT_FOOD
        val route = when {
            barcode != null -> Route.BARCODE_PACKAGE
            read != null -> Route.NUTRITION_LABEL
            top == Route.PLATED_MEAL -> if ((probs[Route.PLATED_MEAL] ?: 0.0) >= threshold) Route.PLATED_MEAL else Route.NOT_FOOD
            else -> top
        }
        val food = listOf(Route.PLATED_MEAL, Route.BARCODE_PACKAGE, Route.NUTRITION_LABEL).sumOf { probs[it] ?: 0.0 }.coerceIn(0.0, 1.0)
        // The classifier has no plate-complexity signal; a blurry-looking photo gets more care, a clean one the middle.
        val score = if (quality < 0.5) 4 else 3
        return RouteVerdict(route, food, probs.filterKeys { it != Route.NOT_FOOD }, score, barcode, read)
    }
}
