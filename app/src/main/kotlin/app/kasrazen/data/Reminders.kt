package app.kasrazen.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import app.kasrazen.AppModel
import app.kasrazen.MainActivity
import app.kasrazen.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Training reminders: one alarm at a time, set for the next chosen day and time. When it goes off
 * it posts a nudge and sets the one after. Inexact on purpose (a few minutes late is fine, and it
 * needs no special alarm permission).
 */
object Reminders {
    private const val CHANNEL = "reminders"
    private const val ID = 7

    fun schedule(ctx: Context, s: Saved) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        am.cancel(pi)
        if (!s.reminder.on || s.reminder.days.isEmpty() || !s.onboarded) return
        val at = next(s.reminder, ZonedDateTime.now()) ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 10 * 60_000L, pi)
    }

    /** The next time on a chosen day, strictly after [now]. */
    fun next(r: Reminder, now: ZonedDateTime): Long? {
        val h = r.minute / 60; val m = r.minute % 60
        for (d in 0..7) {
            val t = now.toLocalDate().plusDays(d.toLong()).atTime(h, m).atZone(now.zone)
            if (t.dayOfWeek.value in r.days && t.isAfter(now)) return t.toInstant().toEpochMilli()
        }
        return null
    }

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, ID, Intent(ctx, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun post(ctx: Context, s: Saved) {
        if (!canNotify(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Training reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A nudge on your training days"
        })
        val unlock = AppModel.unlockAt(s)
        val name = s.profile?.name.orEmpty()
        val (title, text) = if (unlock != null) {
            val t = java.time.Instant.ofEpochMilli(unlock).atZone(ZoneId.systemDefault())
            val day = if (t.toLocalDate() == LocalDate.now()) "" else "tomorrow "
            "Still resting" to "Your next session opens ${day}at ${t.format(DateTimeFormatter.ofPattern("h:mm a"))}."
        } else (if (name.isNotEmpty()) "Training day, $name" else "Training day") to "Your next session is ready. Hold to start."
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(ID, n)
    }

    /** Reads saved settings off the main thread, then runs [f]; keeps the receiver alive until done. */
    fun withSaved(r: BroadcastReceiver, ctx: Context, f: (Saved) -> Unit) {
        val done = r.goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { f(Store(File(ctx.filesDir, "kasrazen")).load()) } finally { done.finish() }
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Reminders.withSaved(this, ctx) { s ->
        if (s.reminder.on) Reminders.post(ctx, s)
        Reminders.schedule(ctx, s)
    }
}

/** Alarms don't survive a restart or an app update; this sets the next one again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Reminders.withSaved(this, ctx) { s -> Reminders.schedule(ctx, s) }
}
