package app.kasrazen.fuel

/**
 * Search text normalisation, identical to ml-pipeline/db/text.py: lower-case, ASCII letters and digits only,
 * each word folded through the synonym table (rajmah→rajma, chawal→rice, curd→dahi).
 */
object Text {
    private val word = Regex("[a-z0-9]+")

    fun words(s: String, syn: Map<String, String>): List<String> =
        word.findAll(s.lowercase()).map { syn[it.value] ?: it.value }.toList()

    fun fold(s: String, syn: Map<String, String>): String = words(s, syn).joinToString(" ")
}
