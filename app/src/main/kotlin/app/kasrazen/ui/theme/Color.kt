package app.kasrazen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.kasrazen.engine.model.Family

/**
 * Gate signs, the light rendition: sign yellow is the one accent on a screen (the next-decision card, picked answers,
 * the navigation pill); sign black carries text, pictogram squares and the primary pill; work happens on a warm grey
 * with borderless white cards. Dark is the same signs at night: near-black ground, the yellow unchanged.
 */
@Immutable
data class KzColors(
    val paper: Color,      // the work surface behind cards
    val key: Color,        // cards, rows, secondary buttons
    val keyEdge: Color,    // outlines of cards and secondary buttons
    val ink: Color,        // primary text and lines
    val inkSoft: Color,    // secondary text (AA on paper and key)
    val line: Color,       // hairlines and tracks
    val faint: Color,      // disabled and locked
    val onAccent: Color,   // text on yellow and family fills
    val danger: Color,     // pain flag, destructive
    /** Sign yellow: top bands, the next-decision band, picked answers. */
    val band: Color = Color(0xFFFFCC00),
    /** Text and pictograms on [band]. */
    val onBand: Color = Color(0xFF0B0B0B),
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
    fun accent(f: Family): Color = when (f) {
        Family.PUSH -> push
        Family.PULL, Family.GRIP -> pull
        Family.CORE, Family.BACK -> core
        Family.LEGS -> legs
        Family.RUN, Family.SWIM, Family.MARTIAL, Family.ACRO, Family.WARMUP -> discipline
    }
}

val Paper = KzColors(
    paper = Color(0xFFF4F4F1),
    key = Color(0xFFFFFFFF),
    keyEdge = Color(0xFFE3E3DE),
    ink = Color(0xFF0B0B0B),
    inkSoft = Color(0xFF4D4D49),
    line = Color(0xFFECECE7),
    faint = Color(0xFF9C9C97),
    onAccent = Color(0xFF0B0B0B),
    danger = Color(0xFFB3261E),
    sign = Color(0xFF0B0B0B),
    onSign = Color(0xFFFFFFFF),
    primary = Color(0xFF0B0B0B),
    onPrimary = Color(0xFFFFFFFF),
    isDark = false,
)

val Graphite = KzColors(
    paper = Color(0xFF111111),
    key = Color(0xFF1D1D1C),
    keyEdge = Color(0xFF2C2C2A),
    ink = Color(0xFFF3F3F0),
    inkSoft = Color(0xFFB8B8B2),
    line = Color(0xFF2E2E2B),
    faint = Color(0xFF6E6E69),
    onAccent = Color(0xFF0B0B0B),
    danger = Color(0xFFFFB4AB),
    sign = Color(0xFF34342F),
    onSign = Color(0xFFFFFFFF),
    primary = Color(0xFFFFCC00),
    onPrimary = Color(0xFF0B0B0B),
    isDark = true,
)
