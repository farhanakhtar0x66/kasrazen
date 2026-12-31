package app.kasrazen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/** Anek Latin by role. [Anek] has the family and the sizes that belong to one place. */
@Immutable
data class KzType(
    /** The one number a screen is about. */
    val giant: TextStyle = Anek.number(112),
    val display: TextStyle = Anek.number(40),
    val headline: TextStyle = Anek.title,
    val title: TextStyle = Anek.row,
    val body: TextStyle = Anek.body,
    val bodyStrong: TextStyle = Anek.strongBody,
    /** Small lines that say what a number is. */
    val label: TextStyle = Anek.body.copy(fontSize = 14.sp, lineHeight = 19.sp),
    /** Numbers in rows: targets, grams, kcal. */
    val mono: TextStyle = Anek.strongBody.copy(fontFeatureSettings = "tnum"),
    val button: TextStyle = Anek.action.copy(fontSize = 18.sp, lineHeight = 24.sp),
)
