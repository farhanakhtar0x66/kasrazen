package app.kasrazen.feature.you

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** The days of [month] in weeks from Monday, with nulls where a week starts or ends in another month. */
internal fun weeksOf(month: YearMonth): List<List<LocalDate?>> {
    val before = List<LocalDate?>(month.atDay(1).dayOfWeek.value - 1) { null }
    return (before + (1..month.lengthOfMonth()).map { month.atDay(it) }).chunked(7).map { it + List(7 - it.size) { null } }
}

/** A month with the days you trained filled in. Goes back to the month of the first workout. */
@Composable
fun Month(trained: Set<Long>, modifier: Modifier = Modifier) {
    val c = Kz.colors
    val locale = LocalLocale.current.platformLocale
    val today = LocalDate.now()
    var back by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(today).minusMonths(back.toLong())
    val first = trained.minOrNull()?.let { YearMonth.from(LocalDate.ofEpochDay(it)) } ?: month
    val count = trained.count { YearMonth.from(LocalDate.ofEpochDay(it)) == month }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(month.format(DateTimeFormatter.ofPattern(if (month.year == today.year) "LLLL" else "LLLL yyyy", locale)), Kz.type.bodyStrong)
                Txt(if (count == 1) "1 day trained" else "$count days trained", Kz.type.label, color = c.inkSoft)
            }
            IconAction(Ico.BACK, "Month before", { back++ }, enabled = month > first)
            IconAction(Ico.NEXT, "Month after", { back-- }, enabled = back > 0)
        }
        // The line above says it in words, so the grid itself is one picture to a screen reader.
        Column(Modifier.fillMaxWidth().padding(top = Kz.s2).clearAndSetSemantics { contentDescription = "Calendar" }) {
            Row { DayOfWeek.entries.forEach { d -> Txt(d.getDisplayName(TextStyle.NARROW, locale), Kz.type.label, Modifier.weight(1f), color = c.inkSoft, align = TextAlign.Center) } }
            weeksOf(month).forEach { week ->
                Row(Modifier.padding(top = Kz.s1)) {
                    week.forEach { d ->
                        Box(Modifier.weight(1f).heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                            if (d != null) {
                                val on = d.toEpochDay() in trained
                                Box(
                                    Modifier.size(38.dp).background(if (on) c.band else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                                        .then(if (d == today) Modifier.border(2.dp, c.danger, CircleShape) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) { Txt("${d.dayOfMonth}", if (on) Kz.type.bodyStrong else Kz.type.body, color = if (on) c.onBand else if (d > today) c.faint else c.inkSoft, maxLines = 1) }
                            }
                        }
                    }
                }
            }
        }
    }
}
