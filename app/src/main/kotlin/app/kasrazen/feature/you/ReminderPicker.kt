package app.kasrazen.feature.you

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.kasrazen.data.Reminder
import app.kasrazen.data.Reminders
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.kit.KeyCap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Reminder days and time. Turning it on asks for notification permission (Android 13+) right
 * then, with the reason on screen, instead of at app start.
 */
@Composable
fun ReminderPicker(r: Reminder, onChange: (Reminder) -> Unit) {
    val ctx = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        onChange(r.copy(on = ok))
    }
    Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) {
        Choice("Remind me to train", r.on, {
            if (r.on) onChange(r.copy(on = false))
            else if (Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(ctx)) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else onChange(r.copy(on = true))
        }, sub = if (r.on) "On your days, at ${time(r.minute)}" else "Off", accent = Kz.colors.discipline)
        if (denied) Txt("Notifications are blocked for Kasrazen. Allow them in the phone's settings to get reminders.", Kz.type.label, color = Kz.colors.danger)
        if (r.on) {
            Label("Days")
            Days(r.days) { onChange(r.copy(days = it)) }
            Label("Time")
            TimeStepper(r.minute) { onChange(r.copy(minute = it)) }
            if (r.days.isEmpty()) Txt("Pick at least one day.", Kz.type.label, color = Kz.colors.inkSoft)
        }
    }
}

private val dayNames = listOf("M", "T", "W", "T", "F", "S", "S")
private val dayFull = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

/** Seven small keys, Monday first; lit = a reminder that day. */
@Composable
private fun Days(days: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val f = feel
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..7).forEach { d ->
            val on = d in days
            KeyCap({ f?.tick(0.4f); onChange(if (on) days - d else days + d) }, Modifier.weight(1f), height = 44.dp,
                face = if (on) Kz.colors.discipline else Kz.colors.key, label = dayFull[d - 1] + if (on) ", on" else ", off") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Txt(dayNames[d - 1], Kz.type.bodyStrong, color = if (on) Kz.colors.onAccent else Kz.colors.inkSoft)
                }
            }
        }
    }
}

/** − 6:00 PM + in quarter hours; holding isn't needed, the steps are coarse enough. */
@Composable
private fun TimeStepper(minute: Int, onChange: (Int) -> Unit) {
    val f = feel
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        KeyCap({ f?.tick(0.4f); onChange(Math.floorMod(minute - 15, 24 * 60)) }, Modifier.width(56.dp), height = 56.dp, label = "Earlier") { Txt("−", Kz.type.headline) }
        Box(Modifier.width(150.dp), contentAlignment = Alignment.Center) { Txt(time(minute), Kz.type.headline) }
        KeyCap({ f?.tick(0.6f); onChange((minute + 15) % (24 * 60)) }, Modifier.width(56.dp), height = 56.dp, label = "Later") { Txt("+", Kz.type.headline) }
    }
}

fun time(minute: Int): String = LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern("h:mm a"))

