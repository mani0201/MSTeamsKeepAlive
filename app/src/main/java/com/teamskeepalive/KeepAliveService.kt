package com.teamskeepalive

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** FR-1: foreground service that keeps the process alive and shows the status notification. */
class KeepAliveService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifs.ensureChannels(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(
            this, Notifs.ID_SERVICE,
            Notifs.serviceNotification(this, Status.summaryLine(this)), type
        )
        running = true
        Metrics.serviceStarted(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Prefs(this).serviceEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        applyWakeLock()
        // Run a first tick shortly after (re)start; the receiver then keeps the chain going.
        TickScheduler.scheduleNext(this, 2_000)
        return START_STICKY
    }

    private fun applyWakeLock() {
        val want = Prefs(this).holdWakeLock
        val held = wakeLock?.isHeld == true
        if (want && !held) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TeamsKeepAlive:service")
                .apply { setReferenceCounted(false); acquire() }
        } else if (!want && held) {
            wakeLock?.release()
            wakeLock = null
        }
    }

    override fun onDestroy() {
        running = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        @Volatile var running = false
            private set

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, KeepAliveService::class.java))
        }

        fun stop(ctx: Context) {
            TickScheduler.cancel(ctx)
            if (running) Metrics.serviceStopped(ctx)
            ctx.stopService(Intent(ctx, KeepAliveService::class.java))
            KeepAliveWorker.clearPresenceAsync(ctx)
        }

        fun refreshNotification(ctx: Context) {
            if (running) Notifs.notifySafe(ctx, Notifs.ID_SERVICE, Notifs.serviceNotification(ctx, Status.summaryLine(ctx)))
        }
    }
}
