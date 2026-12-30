@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package app.kasrazen.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.kasrazen.R

/**
 * The look in DESIGN.md: Home has it, and the other screens move to it one at a time. Until then they use [KzColors]
 * and [KzType]. Don't mix the two on one screen.
 */
@Immutable
data class Look(
    val paper: Color,
    val ink: Color,
    val soft: Color,
    /** Panels and quiet buttons on [paper]. */
    val fill: Color,
    /** Hairlines and the empty part of a ring. */
    val line: Color,
    /** Red for words and thin marks. */
    val redText: Color,
    /** The next action: a fill under white text. */
    val red: Color = Color(0xFFD23110),
    val card: Color = Color(0xFF16304D),
    val cardDeep: Color = Color(0xFF0E213A),
    /** The ring up to today's goal, and past it. */
    val ringGoal: Color = Color(0xFFFF8F70),
    val ringPush: Color = Color(0xFF7FD6CB),
    val fuel: Color = Color(0xFFC98A1B),
    val discipline: Color = Color(0xFF2F86B0),
) {
    companion object {
        val current: Look @Composable @ReadOnlyComposable get() = if (Kz.colors.isDark) Night else Day
    }
}

private val Day = Look(
    paper = Color(0xFFFFFFFF), ink = Color(0xFF0D1D33), soft = Color(0xFF55606F),
    fill = Color(0xFFF2F0ED), line = Color(0xFFDEDAD4), redText = Color(0xFFC22C0D),
)
private val Night = Look(
    paper = Color(0xFF070F1B), ink = Color(0xFFF3F1EE), soft = Color(0xFFA9B6C6),
    fill = Color(0xFF182739), line = Color(0xFF2C3F57), redText = Color(0xFFFF9478),
)

private fun anek(weight: Int, width: Float) = FontFamily(Font(R.font.anek, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width))))
private val centred = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** Anek Latin at the sizes and widths DESIGN.md names. */
object Anek {
    private val numbers = anek(750, 118f)
    private val titles = anek(720, 112f)
    private val strong = anek(650, 100f)
    private val text = anek(400, 100f)

    fun number(size: Int) = TextStyle(fontFamily = numbers, fontWeight = FontWeight(750), fontSize = size.sp, lineHeight = (size * 1.1f).sp,
        letterSpacing = (-0.02).em, lineHeightStyle = centred, fontFeatureSettings = "tnum")
    val title = TextStyle(fontFamily = titles, fontWeight = FontWeight(720), fontSize = 26.sp, lineHeight = 32.sp, lineHeightStyle = centred)
    val action = TextStyle(fontFamily = titles, fontWeight = FontWeight(720), fontSize = 22.sp, lineHeight = 28.sp, lineHeightStyle = centred, fontFeatureSettings = "tnum")
    val strongBody = TextStyle(fontFamily = strong, fontWeight = FontWeight(650), fontSize = 16.sp, lineHeight = 22.sp, lineHeightStyle = centred)
    /** A row you pick from a list. */
    val row = TextStyle(fontFamily = strong, fontWeight = FontWeight(650), fontSize = 19.sp, lineHeight = 26.sp, lineHeightStyle = centred)
    val body = TextStyle(fontFamily = text, fontSize = 16.sp, lineHeight = 23.sp, lineHeightStyle = centred)
    val label = TextStyle(fontFamily = strong, fontWeight = FontWeight(650), fontSize = 13.sp, lineHeight = 16.sp, lineHeightStyle = centred)
}
