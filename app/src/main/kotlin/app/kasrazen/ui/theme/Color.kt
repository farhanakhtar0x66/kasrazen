package app.kasrazen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.kasrazen.engine.model.Family

/** Ice and midnight palettes for the System windows. */
@Immutable
data class KzColors(
    val paper: Color,      // the work surface behind cards
    val key: Color,        // cards, rows, secondary buttons
    val keyEdge: Color,    // outlines of cards and secondary buttons
    val ink: Color,        // primary text and lines
    val inkSoft: Color,    // secondary text (AA on paper and key)
    val line: Color,       // hairlines and tracks
    val faint: Color,      // disabled and locked
    val onAccent: Color,   // text on highlight and family fills
    val danger: Color,     // pain flag, destructive
    /** Luminous highlights and selected controls. */
    val band: Color = Color(0xFF80E6FF),
    /** Text and pictograms on [band]. */
    val onBand: Color = Color(0xFF07172D),
    /** Pictogram squares, the primary action, the navigation bar. */
    val sign: Color,
    val onSign: Color,
    /** The one primary action on a screen. */
    val primary: Color,
    val onPrimary: Color,
    val isDark: Boolean,
    // Family accents mark which ladder a move belongs to (small squares, the figure, ladder dots). Never buttons.
    val push: Color = Color(0xFF8E5BD9),
    val pull: Color = Color(0xFFE8590C),
    val core: Color = Color(0xFF2E9E4F),
    val legs: Color = Color(0xFF2F6FD6),
    val discipline: Color = Color(0xFF29A3C9),
) {
    val arc: Color get() = if (isDark) Color(0xFF80E6FF) else Color(0xFF005C97)

    fun accent(f: Family): Color = when (f) {
        Family.PUSH -> push
        Family.PULL, Family.GRIP -> pull
        Family.CORE, Family.BACK -> core
        Family.LEGS -> legs
        Family.RUN, Family.SWIM, Family.MARTIAL, Family.ACRO, Family.WARMUP -> discipline
    }
}

val Paper = KzColors(
    paper = Color(0xFFEDF6FF),
    key = Color(0xFFFFFFFF),
    keyEdge = Color(0xFFB3CCDF),
    ink = Color(0xFF07172D),
    inkSoft = Color(0xFF405E79),
    line = Color(0xFFCDDFEF),
    faint = Color(0xFF627891),
    onAccent = Color(0xFF07172D),
    danger = Color(0xFFB3261E),
    sign = Color(0xFF07172D),
    onSign = Color(0xFFFFFFFF),
    primary = Color(0xFF075992),
    onPrimary = Color(0xFFFFFFFF),
    isDark = false,
)

val Graphite = KzColors(
    paper = Color(0xFF020814),
    key = Color(0xFF091C34),
    keyEdge = Color(0xFF23517A),
    ink = Color(0xFFF0F9FF),
    inkSoft = Color(0xFFA8C4DE),
    line = Color(0xFF193B5A),
    faint = Color(0xFF7393B3),
    onAccent = Color(0xFF07172D),
    danger = Color(0xFFFFB4AB),
    sign = Color(0xFF103557),
    onSign = Color(0xFFFFFFFF),
    primary = Color(0xFF80E6FF),
    onPrimary = Color(0xFF07172D),
    isDark = true,
)
