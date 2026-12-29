@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package app.kasrazen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.kasrazen.R

/** Geist for instructions, Rajdhani for live readings, Cinzel for System window titles. */
private fun geist(weight: Int) = Font(R.font.geist, weight = FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
val Geist = FontFamily(geist(400), geist(500), geist(600), geist(700), geist(800))

private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
private const val TABULAR = "tnum"

@Immutable
data class KzType(
    /** The gate number: reps, seconds, kcal left. */
    val giant: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Bold, fontSize = 128.sp, lineHeight = 120.sp,
        letterSpacing = (-0.05).em, lineHeightStyle = tight, fontFeatureSettings = TABULAR),
    val display: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp,
        letterSpacing = (-0.035).em, lineHeightStyle = tight, fontFeatureSettings = TABULAR),
    val headline: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, lineHeight = 32.sp, letterSpacing = (-0.025).em),
    val title: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.01).em),
    val body: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    val bodyStrong: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 22.sp),
    /** Small secondary lines: what a number is, which set, which family. Sentence case. */
    val label: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    /** Numbers in rows: targets, grams, kcal. */
    val mono: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, fontFeatureSettings = TABULAR),
    /** Button text. */
    val button: TextStyle = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
)

private val Digits = FontFamily(Font(R.font.rajdhani))
private val Titles = FontFamily(Font(R.font.cinzel, variationSettings = FontVariation.Settings(FontVariation.weight(610))))

fun poster(size: Int) = TextStyle(
    fontFamily = Digits, fontSize = size.sp, lineHeight = (size * 1.05f).sp,
    lineHeightStyle = tight, fontFeatureSettings = TABULAR,
)

fun inscription(size: Int, spacing: Float = .085f) = TextStyle(
    fontFamily = Titles, fontSize = size.sp, lineHeight = (size * 1.35f).sp, letterSpacing = spacing.em,
)
