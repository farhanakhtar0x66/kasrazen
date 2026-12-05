package app.kasrazen.fuel

import kotlin.math.max

/**
 * The parts of search that don't need a database: building the FTS5 query, ranking what it returns,
 * and splitting "rajma rice dahi" into a plate of separate foods when no single row covers it.
 */
object Search {
    /** A hit from the database before ranking. [bm25] is FTS5's score (lower is better); [terms] the folded index text. */
    data class Hit(val id: Long, val bm25: Double, val terms: String, val rank: Double, val quality: Int, val isCombo: Boolean = false, val prep: String? = null)

    /**
     * FTS5 MATCH text. Every word must appear (AND), the last one as a prefix while the user is still typing.
     * [any] gives the looser OR form used to gather candidates for a plate.
     */
    fun matchQuery(query: String, syn: Map<String, String>, any: Boolean = false): String? {
        val w = Text.words(query, syn).filter { it.length > 1 || it.all(Char::isDigit) }.distinct()
        if (w.isEmpty()) return null
        val parts = w.mapIndexed { i, s -> if (i == w.lastIndex || any) "\"$s\"*" else "\"$s\"" }
        return parts.joinToString(if (any) " OR " else " ")
    }

    /** A word and its plurals ("tomato" → tomato, tomatos, tomatoes), for whole-word matching of a name the model gave. */
    fun forms(w: String): List<String> = if (w.endsWith("s") || w.length < 3) listOf(w) else listOf(w, w + "s", w + "es")

    /** FTS5 MATCH for a complete food name: every word, whole, singular or plural. */
    fun wholeWords(term: String, syn: Map<String, String>): String? {
        val w = Text.words(term, syn).filter { it.length > 1 || it.all(Char::isDigit) }.distinct()
        if (w.isEmpty()) return null
        // FTS5 needs an explicit AND between bracketed groups.
        return w.joinToString(" AND ") { word -> forms(word).joinToString(" OR ", "(", ")") { "\"$it\"" } }
    }

    /** Smaller is better, like bm25. Common Indian staples and well-measured rows float up; prep can break ties. */
    fun score(h: Hit, wantPrep: String? = null): Double {
        var s = h.bm25 - h.rank / 20.0 - h.quality * 0.3
        if (h.isCombo) s -= 2.0
        if (wantPrep != null && h.prep == wantPrep) s -= 1.5
        return s
    }

    fun rank(hits: List<Hit>, wantPrep: String? = null): List<Hit> = hits.sortedBy { score(it, wantPrep) }

    /**
     * Greedily covers the query's words with separate foods: "paneer roti salad" → paneer dish, roti, salad.
     * Returns the chosen hits in query order, or empty when one hit already covers every word.
     */
    fun plate(query: String, syn: Map<String, String>, hits: List<Hit>): List<Hit> {
        val words = Text.words(query, syn).filter { it.length > 1 }.distinct()
        if (words.size < 2) return emptyList()
        fun covers(h: Hit): Set<String> {
            val t = h.terms.split(' ').toSet()
            return words.filter { w -> t.any { it == w || (w.length >= 3 && it.startsWith(w)) } }.toSet()
        }
        val ranked = rank(hits.filter { !it.isCombo })
        if (hits.any { covers(it).size == words.size }) return emptyList()
        val left = words.toMutableSet()
        val picked = mutableListOf<Pair<Hit, Set<String>>>()
        while (left.isNotEmpty()) {
            val best = ranked.filter { h -> picked.none { it.first.id == h.id } }
                .map { it to covers(it) }
                // Only foods about words still uncovered: one that also names an already-picked word is a different dish.
                .filter { (_, c) -> c.isNotEmpty() && left.containsAll(c) }
                // Best-scored hit wins. Covering more words earns only a small bonus, so a niche dish that happens to
                // mention two of the words ("sweet chana dal roti") can't beat plain roti + dal.
                .minByOrNull { (h, c) -> score(h) - 0.2 * (c.size - 1) } ?: break
            picked += best
            left -= best.second
        }
        if (picked.size < 2) return emptyList()
        return picked.sortedBy { (_, c) -> c.minOf { words.indexOf(it) } }.map { it.first }
    }

    /** How sure a snap to the database is, 0..1, from the bm25 gap to the runner-up. Used by photo matching (M2). */
    fun confidence(best: Double, second: Double?): Double = if (second == null) 1.0 else (max(0.0, second - best) / 4.0).coerceIn(0.0, 1.0)
}
