package app.kasrazen.fuel

/**
 * Reads a nutrition panel from OCR text. Indian (FSSAI) labels list "per 100 g" first and often "per serving"
 * next to it; the first number on each line is taken, and kJ is converted when no kcal is printed.
 */
object Label {
    data class Read(val per100: Nutrients, val servingG: Double?, val found: Int)

    private val num = Regex("""(\d+(?:[.,]\d+)?)""")
    private val rows = listOf(
        "kcal" to Regex("""\b(energy|calories|calorie|kcal)\b""", RegexOption.IGNORE_CASE),
        "protein" to Regex("""\bprotein""", RegexOption.IGNORE_CASE),
        "carbs" to Regex("""\b(total\s+)?carbohydrate""", RegexOption.IGNORE_CASE),
        "fat" to Regex("""\b(total\s+)?fat\b""", RegexOption.IGNORE_CASE),
        "fiber" to Regex("""\b(dietary\s+)?fib(er|re)\b""", RegexOption.IGNORE_CASE),
    )
    private val skip = Regex("""\b(saturated|trans|mono|poly|added|sugars?)\b""", RegexOption.IGNORE_CASE)
    private val serving = Regex("""serving\s*size[^0-9]*(\d+(?:[.,]\d+)?)\s*(g|ml)""", RegexOption.IGNORE_CASE)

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
                // The number may sit on the same line or, in column layouts, on the next one.
                val tail = line.substring(re.find(line)!!.range.last + 1) + " " + (lines.getOrNull(i + 1) ?: "")
                val v = if (key == "kcal") energy(tail) else num.find(tail)?.value?.replace(',', '.')?.toDoubleOrNull()
                if (v == null) continue
                got[key] = v
            }
        }
        if (got.size < 3 || "kcal" !in got && got.size < 4) return null
        val p = got["protein"] ?: 0.0; val c = got["carbs"] ?: 0.0; val f = got["fat"] ?: 0.0
        val kcal = got["kcal"] ?: (4 * p + 4 * c + 9 * f)
        if (p + c + f > 101 || kcal > 950) return null
        val s = serving.find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        return Read(Nutrients(kcal, p, c, f, got["fiber"] ?: 0.0), s, got.size)
    }
}
