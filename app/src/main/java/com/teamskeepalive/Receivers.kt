package com.teamskeepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Fires every interval: schedules the next alarm first, then hands the work to the worker thread. */
class TickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        if (!Prefs(ctx).serviceEnabled) return
        TickScheduler.scheduleNext(ctx)
        if (!KeepAliveService.running) {
            // Process was killed and restarted by the alarm: bring the foreground service back.
            try { KeepAliveService.start(ctx) } catch (e: Exception) { Log.w(TAG, "Could not restart service", e) }
        }
        KeepAliveWorker.trigger(ctx)
    }
}

/** Restarts the service after reboot or after the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!Prefs(ctx).serviceEnabled) return
        try {
            KeepAliveService.start(ctx)
        } catch (e: Exception) {
            Log.w(TAG, "Could not start service at boot; falling back to alarm", e)
            TickScheduler.scheduleNext(ctx, 5_000)
        }
    }
}

const val TAG = "TeamsKeepAlive"
