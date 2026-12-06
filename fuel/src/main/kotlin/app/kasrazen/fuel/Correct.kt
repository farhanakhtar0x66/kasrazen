package app.kasrazen.fuel

/** An amount someone typed: "2 roti", "200 g rice", "1 katori dal". */
data class Amount(val count: Double? = null, val grams: Double? = null, val katori: Double? = null)

/** One change to the plate on screen, from the "What's wrong?" box. Names are as typed; the app finds the foods. */
sealed interface Edit {
    data class Replace(val old: String, val new: String, val amount: Amount? = null) : Edit
    data class Remove(val name: String) : Edit
    data class Add(val name: String, val amount: Amount? = null) : Edit
    data class SetAmount(val name: String, val amount: Amount) : Edit
}

/**
 * Reads what the user says is wrong with a photo's plate: "it's rajma not dal, 2 rotis, add curd, no salad".
 * Clauses are split on commas, full stops and "and"; each becomes one [Edit]. Pure, so it's tested on the JVM.
 * Anything it can't place is left to the cloud reader (with the user's words) or to search.
 */
object Correct {
    private val NUM_WORDS = mapOf("a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "half" to 0.5, "ek" to 1.0, "do" to 2.0, "teen" to 3.0, "char" to 4.0)
    private val REPLACE = Regex("""^(?:it'?s|its|it is|this is|that'?s|thats|that is|should be|actually)?\s*(.+?)\s+(?:not|instead of|in place of|rather than)\s+(.+)$""")
    private val NOT_BUT = Regex("""^(?:not|no)\s+(.+?)\s+(?:but|it'?s|its)\s+(.+)$""")
    private val REMOVE = Regex("""^(?:no|not|remove|delete|without|minus|there'?s no|there is no|didn'?t eat|did not eat)\s+(.+)$""")
    private val ADD = Regex("""^(?:add|also|plus|with|and|there'?s also|there is also|i also had|also had)\s+(.+)$""")
    private val GRAMS_FIRST = Regex("""^(\d+(?:\.\d+)?)\s*(?:g|gm|gms|gram|grams)\b\s*(?:of\s+)?(.+)$""")
    private val GRAMS_LAST = Regex("""^(.+?)\s+(\d+(?:\.\d+)?)\s*(?:g|gm|gms|gram|grams)$""")
    private val KATORI = Regex("""^(\d+(?:\.\d+)?|a|an|one|two|three|half)\s*(?:katori|katoris|bowl|bowls|cup|cups)\s*(?:of\s+)?(.+)$""")
    private val COUNT_FIRST = Regex("""^(\d+(?:\.\d+)?|a|an|one|two|three|four|five|six|seven|eight|nine|ten|half|ek|do|teen|char)\s+(.+)$""")
    private val COUNT_LAST = Regex("""^(.+?)\s*[x×]\s*(\d+)$""")

    fun parse(text: String, onPlate: List<String>): List<Edit> {
        val clauses = text.lowercase().replace('’', '\'')
            .split(Regex("""[,;.\n]+|\s+and\s+(?=(?:add|no|not|remove|also|\d|a |an |one|two|three)\b)"""))
            .map { it.trim().trim('!', '?', '"') }.filter { it.isNotBlank() }
        val edits = mutableListOf<Edit>()
        for (c in clauses) {
            NOT_BUT.matchEntire(c)?.let { m -> edits += replace(m.groupValues[1], m.groupValues[2]); continue }
            REPLACE.matchEntire(c)?.let { m -> edits += replace(m.groupValues[2], m.groupValues[1]); continue }
            REMOVE.matchEntire(c)?.let { m -> edits += Edit.Remove(food(m.groupValues[1])); continue }
            ADD.matchEntire(c)?.let { m -> val (n, a) = amountOf(m.groupValues[1]); edits += Edit.Add(n, a); continue }
            val (name, amount) = amountOf(c)
            when {
                amount != null && match(name, onPlate) != null -> edits += Edit.SetAmount(name, amount)
                amount != null -> edits += Edit.Add(name, amount)
                match(name, onPlate) != null -> Unit   // already on the plate: nothing to change
                // A bare food name on a one-food plate means "it's this, not that".
                onPlate.size == 1 && edits.isEmpty() -> edits += Edit.Replace(onPlate[0], name)
                else -> edits += Edit.Add(name)
            }
        }
        return edits
    }

    private fun replace(oldPart: String, newPart: String): Edit {
        val (name, amount) = amountOf(newPart)
        return Edit.Replace(food(oldPart), name, amount)
    }

    /** "2 rotis" → ("roti", count 2); "200 g rice" → ("rice", 200 g); "1 katori dal" → ("dal", 1 katori). */
    fun amountOf(phrase: String): Pair<String, Amount?> {
        val p = phrase.trim()
        GRAMS_FIRST.matchEntire(p)?.let { return food(it.groupValues[2]) to Amount(grams = it.groupValues[1].toDouble()) }
        GRAMS_LAST.matchEntire(p)?.let { return food(it.groupValues[1]) to Amount(grams = it.groupValues[2].toDouble()) }
        KATORI.matchEntire(p)?.let { return food(it.groupValues[2]) to Amount(katori = num(it.groupValues[1])) }
        COUNT_LAST.matchEntire(p)?.let { return food(it.groupValues[1]) to Amount(count = it.groupValues[2].toDouble()) }
        COUNT_FIRST.matchEntire(p)?.let { m ->
            val n = num(m.groupValues[1])
            // "a little rice", "a lot of dal" aren't counts
            if (m.groupValues[2].startsWith("little") || m.groupValues[2].startsWith("lot") || m.groupValues[2].startsWith("bit")) return food(p) to null
            return food(m.groupValues[2]) to Amount(count = n)
        }
        return food(p) to null
    }

    private fun num(s: String) = s.toDoubleOrNull() ?: NUM_WORDS[s] ?: 1.0

    /** The food words only: articles, filler and plural endings dropped ("some rotis" → "roti"). */
    fun food(phrase: String): String = phrase.trim().split(Regex("\\s+"))
        .filter { it !in FILLER }
        .joinToString(" ") { singular(it) }
        .trim()

    private val FILLER = setOf("the", "a", "an", "some", "my", "of", "piece", "pieces", "pcs", "pc", "plate", "serving", "servings", "is", "was", "were", "it", "only", "just")

    fun singular(w: String): String = when {
        w in KEEP_S -> w
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }
    /** Words that end in s but aren't plurals, or whose plural is the name ("fries"). */
    private val KEEP_S = setOf("fries", "chips", "oats", "peas", "chaas", "hummus", "lentils")

    /** Which food on the plate the user meant: the one sharing the most words with what they typed. */
    fun match(name: String, onPlate: List<String>): Int? {
        val want = words(name)
        if (want.isEmpty()) return null
        val scored = onPlate.mapIndexed { i, n -> i to (words(n) intersect want).size }.filter { it.second > 0 }
        return scored.maxByOrNull { it.second }?.first
    }

    private fun words(s: String) = s.lowercase().split(Regex("[^a-z]+")).filter { it.length > 1 }.map { singular(it) }.toSet() - FILLER

    /**
     * Grams for an amount of [food]: grams as typed; katori × the food's own "1 katori" portion (or the user's katori
     * size); count × its one-piece portion ("1 roti"), else × its main portion.
     */
    fun grams(a: Amount, food: Food, katoriMl: Int = 150): Double? {
        a.grams?.let { return it }
        a.katori?.let { k -> return k * (food.portions.firstOrNull { it.label.startsWith("1 katori") }?.grams?.times(katoriMl / 150.0) ?: katoriMl.toDouble()) }
        a.count?.let { n ->
            val piece = food.portions.firstOrNull { p -> p.label.startsWith("1 ") && listOf("katori", "plate", "bowl", "cup", "glass", "tbsp", "tsp").none { it in p.label } }
                ?: food.portions.firstOrNull { it.main }
            return piece?.let { n * it.grams }
        }
        return null
    }
}
