@file:OptIn(ExperimentalTextApi::class)

package app.kasrazen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.kasrazen.R

/** One variable Archivo file, cut at different widths and weights. */
private fun archivo(weight: Int, width: Float) = Font(
    R.font.archivo,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

/** Expanded black: headlines and the big numbers. */
val Display = FontFamily(archivo(900, 125f))
val Heading = FontFamily(archivo(800, 112f))
val Body = FontFamily(archivo(400, 100f), archivo(500, 100f), archivo(600, 100f))
val Mono = FontFamily(
    Font(R.font.dm_mono_regular, FontWeight.Normal),
    Font(R.font.dm_mono_medium, FontWeight.Medium),
)

private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

@Immutable
data class KzType(
    val giant: TextStyle = TextStyle(fontFamily = Display, fontSize = 168.sp, lineHeight = 150.sp, letterSpacing = (-0.04).em, lineHeightStyle = tight),
    val display: TextStyle = TextStyle(fontFamily = Display, fontSize = 52.sp, lineHeight = 50.sp, letterSpacing = (-0.03).em, lineHeightStyle = tight),
    val headline: TextStyle = TextStyle(fontFamily = Heading, fontSize = 30.sp, lineHeight = 32.sp, letterSpacing = (-0.02).em),
    val title: TextStyle = TextStyle(fontFamily = Heading, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.01).em),
    val body: TextStyle = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp),
    val bodyStrong: TextStyle = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp),
    /** Monospace caps for codes and labels: EXR×042 · PULL · LV 7.3 */
    val label: TextStyle = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.08.em),
    val mono: TextStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp, lineHeight = 20.sp),
)
