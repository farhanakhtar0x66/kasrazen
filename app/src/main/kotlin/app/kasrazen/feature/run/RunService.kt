package app.kasrazen.feature.run

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import app.kasrazen.KasrazenApp
import app.kasrazen.MainActivity
import app.kasrazen.R

/** Keeps measuring an outdoor run with the screen off. It starts with the run and ends with it; locations never leave the phone. */
class RunService : Service() {
    private val run get() = (application as KasrazenApp).container.run
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: android.location.Location) {
            val r = run ?: return stopSelf()
            r.onLocation(location)
            getSystemService(NotificationManager::class.java)?.notify(ID, note())
        }
        // Not abstract from API 30 on, but older phones call them.
        override fun onProviderDisabled(provider: String) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission") // start() checks it.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (run == null || !allowed(this)) { stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Runs", NotificationManager.IMPORTANCE_LOW).apply { description = "Shown while a run is measured" })
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(ID, note())
        val lm = getSystemService(LocationManager::class.java)
        if (lm != null && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { getSystemService(LocationManager::class.java)?.removeUpdates(listener); super.onDestroy() }

    private fun note(): Notification {
        val r = run
        val text = if (r == null) "" else "%.2f km, %d:%02d".format(r.track.metres / 1000, r.seconds / 60, r.seconds % 60)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle(if (r?.paused == true) "Run paused" else "Running")
            .setContentText(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build()
    }

    companion object {
        private const val ID = 7002
        private const val CHANNEL = "runs"

        fun allowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Call with the app on screen: Android only lets a location service start from there. */
        fun start(ctx: Context) { if (allowed(ctx)) runCatching { ctx.startForegroundService(Intent(ctx, RunService::class.java)) } }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, RunService::class.java)) }
    }
}
