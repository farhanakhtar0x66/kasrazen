package app.kasrazen.feature.session

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Exercise
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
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

/**
 * A big time, stacked so it never wraps: minutes on one line, seconds under it. Under a minute it is
 * just the seconds.
 */
@Composable
fun BigClock(sec: Int, style: TextStyle, modifier: Modifier = Modifier, color: Color = Kz.colors.ink) {
    val m = sec / 60
    val s = sec % 60
    val styled = style.copy(color = color)
    Column(modifier) {
        if (m > 0) {
            Row(verticalAlignment = Alignment.Bottom) {
                Odometer(m, styled)
                Txt("min", Kz.type.title, Modifier.padding(start = Kz.s2, bottom = Kz.s3), color = color.copy(alpha = 0.7f))
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Odometer(s, styled, pad = if (m > 0) 2 else 1)
            Txt("sec", Kz.type.title, Modifier.padding(start = Kz.s2, bottom = Kz.s3), color = color.copy(alpha = 0.7f))
        }
    }
}

/**
 * Full-screen lead-in before a timed set: the exercise's colour, a huge countdown, and the two
 * things you might want (more time, or start now).
 */
@Composable
fun GetReady(clock: SetClock, ex: Exercise) {
    val accent = Kz.colors.accent(ex.family)
    val ink = Kz.colors.onAccent
    val f = feel
    Box(Modifier.fillMaxSize().background(accent)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Kz.s5).padding(top = Kz.s4, bottom = Kz.s4)) {
            Label("Get ready", color = ink.copy(alpha = 0.7f))
            Gap(Kz.s2)
            Txt(ex.name, Kz.type.headline, color = ink)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Odometer(clock.readyLeft, Kz.type.giant.copy(fontSize = Kz.type.giant.fontSize * 1.4f, lineHeight = Kz.type.giant.lineHeight * 1.4f, color = ink))
                    Gap(Kz.s4)
                    Txt(ex.cues.firstOrNull() ?: "Get set.", Kz.type.title, color = ink, align = TextAlign.Center)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                KeyButton("5 s", { clock.moreTime(5) }, Modifier.weight(1f), height = 64.dp, icon = Ico.PLUS, description = "5 more seconds")
                KeyButton("Go", { f?.go(); clock.go() }, Modifier.weight(1f), height = 64.dp, icon = Ico.PLAY, description = "Start now")
            }
            Spacer(Modifier.padding(bottom = Kz.s1))
        }
    }
}
