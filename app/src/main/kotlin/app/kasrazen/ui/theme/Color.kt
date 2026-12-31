package app.kasrazen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** What a colour is for, on the plain parts of a screen. The navy cards and the ring take theirs from [Look]. */
@Immutable
data class KzColors(
    val paper: Color,      // the page
    val key: Color,        // panels, rows and quiet buttons on it
    val keyEdge: Color,    // outlines of empty checkboxes and dots
    val ink: Color,        // text and icons
    val inkSoft: Color,    // secondary text, 4.5:1 on paper and key
    val line: Color,       // hairlines and empty tracks
    val faint: Color,      // disabled and locked
    /** Words about pain, mistakes and deleting. */
    val danger: Color,
    /** What's picked: a filled choice, a chip, a day. */
    val band: Color,
    val onBand: Color,
    /** The next action. One per screen. */
    val primary: Color,
    val onPrimary: Color,
    val isDark: Boolean,
) {
    val protein get() = Color(0xFFD23110)
    val carbs get() = Color(0xFFB5832A)
    val fat get() = if (isDark) Color(0xFF6FA3C7) else Color(0xFF4F7C9C)
    val fiber get() = if (isDark) Color(0xFF5FA97A) else Color(0xFF3B7D54)
    /** Water in the outline figure. */
    val water get() = Color(0xFF2F86B0)
}

val Paper = KzColors(
    paper = Color(0xFFFFFFFF), key = Color(0xFFF2F0ED), keyEdge = Color(0xFFB9B4AC), ink = Color(0xFF0D1D33), inkSoft = Color(0xFF55606F),
    line = Color(0xFFDEDAD4), faint = Color(0xFF8B929C), danger = Color(0xFFC22C0D), band = Color(0xFF0E213A), onBand = Color(0xFFFFFFFF),
    primary = Color(0xFFD23110), onPrimary = Color(0xFFFFFFFF), isDark = false,
)

val Graphite = KzColors(
    paper = Color(0xFF070F1B), key = Color(0xFF182739), keyEdge = Color(0xFF52657E), ink = Color(0xFFF3F1EE), inkSoft = Color(0xFFA9B6C6),
    line = Color(0xFF2C3F57), faint = Color(0xFF6F8097), danger = Color(0xFFFF9478), band = Color(0xFFF3F1EE), onBand = Color(0xFF0D1D33),
    primary = Color(0xFFD23110), onPrimary = Color(0xFFFFFFFF), isDark = true,
)
