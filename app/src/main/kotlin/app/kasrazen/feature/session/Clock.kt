package app.kasrazen.feature.session

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Exercise
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.delay

/**
 * The clock for one timed set: idle → get ready (a lead-in to get on the bar or into position)
 * → running → stopped. Times come from the monotonic clock, so they survive a trip to the background.
 */
@Stable
class SetClock(val leadSec: Int) {
    enum class State { IDLE, READY, RUNNING, STOPPED }

    var state by mutableStateOf(State.IDLE)
        private set
    private var readyEnd by mutableLongStateOf(0L)
    private var start by mutableLongStateOf(0L)
    private var stoppedAt by mutableLongStateOf(0L)
    /** Updated by [DriveClock]; reading it is what makes the numbers move. */
    var now by mutableLongStateOf(SystemClock.elapsedRealtime())
        internal set

    val readyLeft: Int get() = ((readyEnd - now + 999) / 1000L).toInt().coerceAtLeast(0)
    val elapsed: Int get() = when (state) {
        State.IDLE, State.READY -> 0
        State.RUNNING -> ((now - start) / 1000L).toInt()
        State.STOPPED -> ((stoppedAt - start) / 1000L).toInt()
    }

    fun begin() { now = SystemClock.elapsedRealtime(); readyEnd = now + leadSec * 1000L; state = State.READY }
    fun moreTime(sec: Int) { readyEnd += sec * 1000L }
    fun go() { now = SystemClock.elapsedRealtime(); start = now; state = State.RUNNING }
    fun stop() { stoppedAt = SystemClock.elapsedRealtime(); now = stoppedAt; state = State.STOPPED }
    fun reset() { state = State.IDLE }

    companion object {
        /** Hanging and support work needs time to get up there; floor work only a breath. */
        fun leadFor(e: Exercise): Int =
            if (e.equipment.any { it == Equip.PULLUP_BAR || it == Equip.RINGS_STRAPS || it == Equip.PARALLEL_BARS || it == Equip.ROPE }) 10 else 5
    }
}

@Composable
fun rememberSetClock(key: Any, ex: Exercise) = remember(key) { SetClock(SetClock.leadFor(ex)) }

/**
 * Ticks the clock: beats on 3-2-1 of the lead-in, a "go" buzz when it starts, and [onTarget] once
 * when the running clock reaches [target] seconds.
 */
@Composable
fun DriveClock(clock: SetClock, target: Int, onTarget: () -> Unit = {}) {
    val f = feel
    LaunchedEffect(clock, clock.state) {
        var lastBeat = -1
        var hit = clock.elapsed >= target && clock.state == SetClock.State.RUNNING
        while (clock.state == SetClock.State.READY || clock.state == SetClock.State.RUNNING) {
            clock.now = SystemClock.elapsedRealtime()
            if (clock.state == SetClock.State.READY) {
                val left = clock.readyLeft
                if (left != lastBeat && left in 1..3) f?.beat()
                lastBeat = left
                if (left <= 0) { f?.go(); clock.go(); break } // state change restarts this effect
            } else if (!hit && clock.elapsed >= target) { hit = true; f?.confirm(); onTarget() }
            delay(50)
        }
    }
}

/** The lead-in before a timed set, over the lower half: a huge countdown, more time, or start now. */
@Composable
fun GetReady(clock: SetClock, ex: Exercise) {
    val f = feel
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Txt("Get ready", Kz.type.headline)
        Txt(ex.cues.firstOrNull() ?: "Get set.", Kz.type.body, color = Kz.colors.inkSoft, align = TextAlign.Center)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Odometer(clock.readyLeft, Kz.type.giant) }
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
            KeyButton("+5 s", { clock.moreTime(5) }, Modifier.weight(1f), height = 64.dp, description = "5 more seconds")
            KeyButton("Go now", { f?.go(); clock.go() }, Modifier.weight(1f), accent = Kz.colors.primary, height = 64.dp)
        }
    }
}
