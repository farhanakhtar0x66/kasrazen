package app.kasrazen.feature.you

import app.kasrazen.engine.rpg.Rank
import app.kasrazen.feature.path.areaRank
import org.junit.Test
import java.time.DayOfWeek
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MonthTest {
    @Test fun `every day is there once, under its own weekday`() {
        for (m in 1..12) {
            val month = YearMonth.of(2027, m)
            val weeks = weeksOf(month)
            assertTrue(weeks.all { it.size == 7 })
            assertEquals((1..month.lengthOfMonth()).toList(), weeks.flatten().filterNotNull().map { it.dayOfMonth })
            weeks.forEach { w -> w.forEachIndexed { i, d -> if (d != null) assertEquals(DayOfWeek.of(i + 1), d.dayOfWeek) } }
        }
    }

    @Test fun `an area's score reads as the same letters as the rank`() {
        assertEquals(Rank.E to 0f, areaRank(0))
        assertEquals(Rank.E, areaRank(149).first)
        assertEquals(Rank.D to 0f, areaRank(150))
        assertEquals(Rank.S to 1f, areaRank(999))
        assertEquals(.5f, areaRank(75).second, .01f)
    }
}
