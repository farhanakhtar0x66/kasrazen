package app.kasrazen.fuel

/** Meals the user has corrected and saved, offered back as "Same as yesterday's rajma chawal?". */
object Memory {
    /** Order-free fingerprint of a plate: the sorted food ids. */
    fun signature(foodIds: Collection<Long>): String = foodIds.distinct().sorted().joinToString(",")

    /** Share of [now]'s foods found in [saved], weighted both ways (Jaccard). 1 = the same plate. */
    fun likeness(now: Collection<Long>, saved: Collection<Long>): Double {
        val a = now.toSet(); val b = saved.toSet()
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return (a intersect b).size.toDouble() / (a union b).size
    }
}
