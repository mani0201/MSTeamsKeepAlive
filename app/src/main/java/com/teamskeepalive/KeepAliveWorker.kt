package com.teamskeepalive

import android.content.Context
import android.os.PowerManager
import android.util.Log
import java.util.concurrent.Executors

/** Runs one tick on a single background thread (design: "Tick loop"). */
object KeepAliveWorker {
    private val executor = Executors.newSingleThreadExecutor()

    fun trigger(context: Context) {
        val ctx = context.applicationContext
        val wl = ctx.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TeamsKeepAlive:tick")
            .apply { setReferenceCounted(false); acquire(2 * 60_000L) }
        executor.execute {
            try {
                runTick(ctx)
            } catch (t: Throwable) {
                Log.e(TAG, "Tick failed", t)
                Prefs(ctx).state.lastStatus = "Error: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                if (wl.isHeld) wl.release()
                KeepAliveService.refreshNotification(ctx)
            }
        }
    }

    private fun runTick(ctx: Context) {
        val p = Prefs(ctx)
        val st = p.state
        val active = Schedule.isActiveNow(p)
        st.lastTick = System.currentTimeMillis()
        val parts = mutableListOf<String>()
        var ok = true

        val graph = GraphClient(ctx)
        if (graph.isSignedIn) {
            // FR-3 presence
            if (p.presenceEnabled && active) {
                parts += try {
                    graph.keepPresence(p.presenceAvailability, p.intervalMinutes)
                    if (!st.presenceWasSet) Metrics.event(ctx, "Presence set to ${p.presenceAvailability}", "presence")
                    st.presenceWasSet = true
                    Metrics.presenceOk(ctx)
                    "Presence: ${p.presenceAvailability}"
                } catch (e: Exception) {
                    ok = false
                    Metrics.event(ctx, "Presence error: ${e.message}", "error")
                    "Presence error: ${e.message}"
                }
            } else if (st.presenceWasSet) {
                runCatching { graph.clearPresence() }
                st.presenceWasSet = false
                Metrics.event(ctx, "Presence override released", "presence")
                parts += "Presence: released"
            }
            // FR-6 Graph alerts
            if (p.graphAlerts && (active || !p.alertsFollowSchedule)) {
                try {
                    val n = MessagePoller.poll(ctx, graph)
                    if (n > 0) parts += "$n new alert(s)"
                } catch (e: Exception) {
                    ok = false
                    Metrics.event(ctx, "Messages error: ${e.message}", "error")
                    parts += "Messages error: ${e.message}"
                }
            }
        } else if (p.presenceEnabled || p.graphAlerts) {
            parts += "Not signed in to Microsoft 365"
        }

        // FR-7 Teams nudge
        if (p.nudgeTeams && active) TeamsApp.nudgeIfPossible(ctx)

        if (!active) parts.add(0, "Outside working hours")
        st.lastStatus = parts.joinToString(" · ").ifEmpty { "OK" }
        Metrics.check(ctx, ok)
    }

    /** Called when the service stops: release the presence override. */
    fun clearPresenceAsync(context: Context) {
        val ctx = context.applicationContext
        executor.execute {
            val st = Prefs(ctx).state
            if (st.presenceWasSet) {
                runCatching { GraphClient(ctx).clearPresence() }
                st.presenceWasSet = false
            }
            st.lastStatus = "Stopped"
        }
    }

    fun runOnWorker(block: () -> Unit) = executor.execute(block)
}
