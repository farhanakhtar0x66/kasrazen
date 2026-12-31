package app.kasrazen.feature.run

import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackTest {
    /** Degrees of latitude for [m] metres. */
    private fun north(m: Double) = 28.6 + m / 111_194.93

    /** A steady run north at [speed] m/s, one fix a second. */
    private fun steady(seconds: Int, speed: Double = 3.0, start: Track = Track(), from: Int = 0) =
        (from..from + seconds).fold(start) { t, s -> t.plus(north(s * speed), 77.2, 5f, s * 1000L, s) }

    @Test fun aSteadyRunAddsUp() {
        val t = steady(600)
        assertTrue(abs(t.metres - 1800) < 10, "${t.metres}")
        assertEquals(1, t.splits.size)
        assertTrue(t.splits[0] in 330..338)
        assertTrue(Track.pace(t.metres, 600)!! in 330..336)
    }

    @Test fun standingStillAddsNothing() {
        // GPS wanders a couple of metres around one spot.
        val t = (0..300).fold(Track()) { t, s -> t.plus(north(if (s % 2 == 0) 0.0 else 2.5), 77.2, 6f, s * 1000L, s) }
        assertEquals(0.0, t.metres)
    }

    @Test fun jumpsAndVagueFixesAreLeftOut() {
        val before = steady(60)
        assertEquals(before, before.plus(north(5000.0), 77.2, 5f, 61_000, 61))
        assertEquals(before, before.plus(north(190.0), 77.2, 60f, 61_000, 61))
        // The next good fix carries on from the last good one.
        assertTrue(steady(60, start = before, from = 61).metres > before.metres + 170)
    }

    @Test fun theWayWalkedDuringAPauseIsntCounted() {
        val before = steady(60)
        val after = before.paused().plus(north(400.0), 77.2, 5f, 300_000, 60)
        assertEquals(before.metres, after.metres)
        assertTrue(after.fixes.last().gap)
    }

    @Test fun lapsCountByHand() {
        val t = (1..6).fold(Track()) { t, i -> t.lap(400, i * 120) }
        assertEquals(2400.0, t.metres)
        assertEquals(listOf(360, 600), t.splits)
    }

    @Test fun noPaceUntilThereIsEnoughToSay() { assertNull(Track.pace(20.0, 30)); assertNull(Track.pace(500.0, 5)) }

    @Test fun theClockKnowsRunFromWalk() {
        val p = Intervals(listOf(60, 60, 60), walk = 30)
        assertEquals(Intervals.At(0, false, 60, 0, false), p.at(0))
        assertEquals(Intervals.At(0, true, 30, 60, false), p.at(60))
        assertEquals(Intervals.At(1, false, 45, 75, false), p.at(105))
        assertEquals(Intervals.At(2, false, 0, 180, true), p.at(240))
        assertTrue(p.at(9999).over)
    }

    @Test fun stoppingEarlyKeepsWhatWasRun() {
        val p = Intervals(listOf(60, 60, 60), walk = 30)
        assertEquals(listOf(60, 60, 60), p.done(240))
        assertEquals(listOf(60), p.done(70))
        assertEquals(listOf(60), p.done(100))     // 10 s into the second: not worth a mark against it
        assertEquals(listOf(60, 40), p.done(130)) // most of it
        assertEquals(listOf(20), p.done(20))
        assertEquals(emptyList(), p.done(0))
    }
}
