package app.kasrazen.fuel

import kotlin.math.abs

/**
 * Reads a nutrition panel from OCR text. Indian (FSSAI) labels list "per 100 g" first and often "per serving"
 * next to it; the first number on each line is taken, and kJ is converted when no kcal is printed.
 */
object Label {
    /** [perServing]: the amounts are per serving and its weight couldn't be read, so they aren't per 100 g yet. */
    data class Read(val per100: Nutrients, val servingG: Double?, val found: Int, val perServing: Boolean = false)

    private val num = Regex("""(\d+(?:[.,]\d+)?)""")
    private val rows = listOf(
        "kcal" to Regex("""\b(energy|calories|calorie|kcal)\b""", RegexOption.IGNORE_CASE),
        "protein" to Regex("""\bprotein""", RegexOption.IGNORE_CASE),
        "carbs" to Regex("""\b(total\s+)?carbohydrate""", RegexOption.IGNORE_CASE),
        "fat" to Regex("""\b(total\s+)?fat\b""", RegexOption.IGNORE_CASE),
        "fiber" to Regex("""\b(dietary\s+)?fib(er|re)\b""", RegexOption.IGNORE_CASE),
    )
    private val skip = Regex("""\b(saturated|trans|mono|poly|added|sugars?)\b""", RegexOption.IGNORE_CASE)
    /** The first weight on the "Serving size" line: "Serving size 30 g", "Serving size 2/3 cup (55g)". Never the next line's. */
    private val serving = Regex("""serving[ \t]*size[^\n]*?(\d+(?:[.,]\d+)?)[ \t]*(g|ml)\b""", RegexOption.IGNORE_CASE)
    /** "2/3 cup (55g)" on a line of its own, where OCR split it from "Serving size". */
    private val parenGrams = Regex("""\(\s*(\d+(?:[.,]\d+)?)\s*(g|ml)\s*\)""", RegexOption.IGNORE_CASE)
    private val startsWithNumber = Regex("""^\d""")
    private val loneNumber = Regex("""^(\d+(?:[.,]\d+)?)\s*(kcal)?$""", RegexOption.IGNORE_CASE)
    private val perServing = Regex("""per\s+serv""", RegexOption.IGNORE_CASE)
    private val per100 = Regex("""100\s*(g|ml)\b""", RegexOption.IGNORE_CASE)

    private val kcalNum = Regex("""(\d+(?:[.,]\d+)?)\s*kcal""", RegexOption.IGNORE_CASE)
    private val kjNum = Regex("""(\d+(?:[.,]\d+)?)\s*kj""", RegexOption.IGNORE_CASE)

    /** "2176 kJ / 520 kcal" → 520; "2176 kJ" alone → 520; a bare number → as kcal. */
    private fun energy(tail: String): Double? {
        kcalNum.find(tail)?.let { return it.groupValues[1].replace(',', '.').toDouble() }
        kjNum.find(tail)?.let { return it.groupValues[1].replace(',', '.').toDouble() / 4.184 }
        return num.find(tail)?.value?.replace(',', '.')?.toDoubleOrNull()
    }

    fun parse(text: String): Read? {
        val got = mutableMapOf<String, Double>()
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for ((i, line) in lines.withIndex()) {
            for ((key, re) in rows) {
                if (key in got || !re.containsMatchIn(line)) continue
                if (key == "fat" && skip.containsMatchIn(line)) continue
                if (key == "carbs" && Regex("of which|sugar", RegexOption.IGNORE_CASE).containsMatchIn(line)) continue
                // The number may sit on the same line or, in column layouts, on the next one when that line is a number.
                // Never the next row's own number: "Calories" over "Total Fat 8g" read as 8 kcal on a US label.
                val next = lines.getOrNull(i + 1)?.takeIf { startsWithNumber.containsMatchIn(it) } ?: ""
                val tail = line.substring(re.find(line)!!.range.last + 1) + " " + next
                val v = if (key == "kcal") energy(tail) else num.find(tail)?.value?.replace(',', '.')?.toDoubleOrNull()
                if (v == null) continue
                got[key] = v
            }
        }
        val p = got["protein"] ?: 0.0; val c = got["carbs"] ?: 0.0; val f = got["fat"] ?: 0.0
        val atwater = 4 * p + 4 * c + 9 * f
        // Big print gets split off: US labels put "Calories" and "230" in separate OCR blocks. A number standing alone
        // that agrees with the macros is the energy.
        if ("kcal" !in got && atwater > 0) lines.mapNotNull { loneNumber.find(it)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() }
            .filter { abs(it - atwater) <= 0.2 * atwater }.minByOrNull { abs(it - atwater) }?.let { got["kcal"] = it }
        if (got.size < 3 || "kcal" !in got && got.size < 4) return null
        var kcal = got["kcal"] ?: atwater
        val s = (serving.find(text) ?: lines.firstNotNullOfOrNull { parenGrams.find(it) })?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
            ?.takeIf { it in 1.0..1000.0 }
        // A label that gives amounts per serving only (US style) is turned into per 100 g when the serving's weight is known.
        val servingOnly = perServing.containsMatchIn(text) && !per100.containsMatchIn(text)
        val k = if (servingOnly && s != null) 100.0 / s else 1.0
        kcal *= k
        if ((p + c + f) * k > 101 || kcal > 950) return null
        return Read(Nutrients(kcal, p * k, c * k, f * k, (got["fiber"] ?: 0.0) * k), s, got.size, perServing = servingOnly && s == null)
    }
}
