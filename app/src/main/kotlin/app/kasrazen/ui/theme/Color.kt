package app.kasrazen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.kasrazen.engine.model.Family

/**
 * Two palettes: warm paper and graphite. Accents come from the skill-tree families and only
 * ever mark the thing that is active right now.
 */
@Immutable
data class KzColors(
    val paper: Color,      // background
    val key: Color,        // keycap face
    val keyEdge: Color,    // keycap side / shadow edge
    val ink: Color,        // primary text and lines
    val inkSoft: Color,    // secondary text
    val line: Color,       // hairlines
    val faint: Color,      // disabled / locked
    val onAccent: Color,   // text on accent fills
    val danger: Color,     // pain flag, destructive
    val push: Color = Color(0xFFF5C542),
    val pull: Color = Color(0xFFF29E1F),
    val core: Color = Color(0xFF3BAA35),
    val legs: Color = Color(0xFF4C74D9),
    val discipline: Color = Color(0xFF9CCBF5),
    val isDark: Boolean,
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
    paper = Color(0xFFEEE8DF),
    key = Color(0xFFFBF8F3),
    keyEdge = Color(0xFFD9D0C3),
    ink = Color(0xFF161514),
    inkSoft = Color(0xFF6B655E),
    line = Color(0xFFCFC6B8),
    faint = Color(0xFFB3AA9E),
    onAccent = Color(0xFF161514),
    danger = Color(0xFFC8442B),
    isDark = false,
)

val Graphite = KzColors(
    paper = Color(0xFF1A1918),
    key = Color(0xFF2B2927),
    keyEdge = Color(0xFF0D0C0B),
    ink = Color(0xFFEEE8DF),
    inkSoft = Color(0xFFA39B91),
    line = Color(0xFF3A3734),
    faint = Color(0xFF5A5550),
    onAccent = Color(0xFF161514),
    danger = Color(0xFFE5644A),
    isDark = true,
)
