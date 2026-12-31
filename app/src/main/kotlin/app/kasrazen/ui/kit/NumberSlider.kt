package app.kasrazen.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlin.math.roundToInt

/** A number about you: drag for speed, − and + for the last digit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NumberSlider(name: String, value: Int, range: IntRange, unit: String, show: (Int) -> String = { "$it" }, onChange: (Int) -> Unit) {
    val c = Kz.colors
    val f = feel
    fun set(v: Int) { val to = v.coerceIn(range); if (to != value) { f?.tick(.25f); onChange(to) } }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(name, Kz.type.bodyStrong, Modifier.weight(1f))
            Txt(show(value), Kz.type.title)
            Txt(" $unit", Kz.type.body, color = c.inkSoft)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Ico.MINUS, "Less $name", { set(value - 1) })
            Slider(
                value.toFloat().coerceIn(range.first.toFloat(), range.last.toFloat()), { set(it.roundToInt()) },
                Modifier.weight(1f).semantics { contentDescription = "$name, ${show(value)} $unit" },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                thumb = { Box(Modifier.size(28.dp).background(c.ink, CircleShape)) },
                track = { s ->
                    val part = (s.value - s.valueRange.start) / (s.valueRange.endInclusive - s.valueRange.start)
                    Box(Modifier.fillMaxWidth().height(8.dp).background(c.line, RoundedCornerShape(50))) {
                        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(8.dp).background(c.ink, RoundedCornerShape(50)))
                    }
                },
            )
            IconAction(Ico.PLUS, "More $name", { set(value + 1) })
        }
    }
}
