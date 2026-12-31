package app.kasrazen.feature.run

import android.location.Location
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A run while it happens: its clock and its track. Lives with the process, so turning the phone or locking it changes nothing. */
class LiveRun(val plan: Intervals, val outside: Boolean, val lap: Int) {
    var track by mutableStateOf(Track()); private set
    var paused by mutableStateOf(false); private set
    var laps by mutableIntStateOf(0); private set
    /** Updated by the screen and the service; reading it makes the numbers move. */
    var now by mutableLongStateOf(SystemClock.elapsedRealtime()); private set
    private var started = SystemClock.elapsedRealtime()
    private var pausedAt = 0L

    val seconds: Int get() = (((if (paused) pausedAt else now) - started) / 1000).toInt().coerceAtLeast(0)
    val at: Intervals.At get() = plan.at(seconds)

    fun tick() { now = SystemClock.elapsedRealtime() }

    fun pause() {
        tick()
        if (paused) { started += now - pausedAt; paused = false } else { pausedAt = now; paused = true; track = track.paused() }
    }

    fun onLocation(l: Location) {
        tick()
        if (!paused && !at.over) track = track.plus(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 99f, l.elapsedRealtimeNanos / 1_000_000, seconds)
    }

    fun onLap() { laps++; track = track.lap(lap, seconds) }
}
