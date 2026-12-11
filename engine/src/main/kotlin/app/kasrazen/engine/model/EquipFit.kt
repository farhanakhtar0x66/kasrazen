package app.kasrazen.engine.model

/**
 * The progressions sheet lists gear by family ("pull-up bar", "rings"), but not every bar or set of rings can take
 * every move. A doorway bar has a door frame behind and below it; suspension straps sway. [extra] adds the sturdier
 * kind to the moves that need it, so a user who picked the lighter kind gets the exercise's listed alternative, or
 * the next step their setup allows, instead (see [app.kasrazen.engine.Eligibility.ladder]).
 */
object EquipFit {

    /** Gear an exercise needs on top of what the catalog lists. */
    fun extra(e: Exercise): Set<Equip> = buildSet {
        if (Equip.PULLUP_BAR in e.equipment && needsFixedBar(e)) add(Equip.FIXED_BAR)
        if (Equip.RINGS_STRAPS in e.equipment && needsGymRings(e)) add(Equip.GYM_RINGS)
    }

    /**
     * Support work: the body sits on top of the handles, so straps that sway or slide would drop you. Pulling,
     * pushing from the floor, curls and rollouts work on straps.
     */
    fun needsGymRings(e: Exercise): Boolean {
        val n = e.name.lowercase()
        return listOf("support", "dip", "planche", "handstand", "cross", "maltese", "elbow lever", "shoulder stand",
            "frog stand", "muscle-up", "rto l-sit").any { it in n }
    }

    /**
     * True when this bar exercise can't be done on a doorway pull-up bar, so it needs [Equip.FIXED_BAR]. A doorway bar
     * has a wall or door frame behind, beside and below it, and is held by the frame's lip, so it rules out:
     * - going over or around the bar: muscle-ups, pullovers, 360s, skin the cat, German hangs;
     * - the body horizontal or upside down under the bar: front and back levers and their rows, inverted hangs;
     * - swinging or sideways legs: kipping, windshield wipers;
     * - loads that can unseat it: clap and explosive pull-ups;
     * - moves that need different gear altogether: the human flag (a vertical pole), monkey bars, the Korean dip
     *   (the bar behind you).
     * Pull-ups, chin-ups, hangs, knee and leg raises, toes to bar and one-arm work stay doorway-friendly.
     */
    fun needsFixedBar(e: Exercise): Boolean {
        val n = e.name.lowercase()
        return FIXED_BAR_ONLY.any { it in n }
    }

    private val FIXED_BAR_ONLY = listOf(
        "muscle-up", "pullover", "360", "skin the cat", "german hang",
        "lever", "ice cream maker", "inverted",
        "kipping", "windshield wiper",
        "clap", "explosive",
        "flag", "monkey bars", "korean dip",
    )
}
