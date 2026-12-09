package com.teamskeepalive

import android.content.Context
import java.text.DateFormat
import java.util.Date

/** Builds the text for the service notification and the status card. */
object Status {

    private fun time(ms: Long): String =
        if (ms == 0L) "never" else DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

    fun summaryLine(ctx: Context): String {
        val st = Prefs(ctx).state
        val s = st.lastStatus.ifEmpty { "Starting…" }
        return "Last check ${time(st.lastTick)} · $s"
    }

    fun details(ctx: Context): String {
        val p = Prefs(ctx)
        val st = p.state
        val account = if (GraphClient(ctx).isSignedIn) "Signed in as ${st.userName ?: "Microsoft 365 user"}"
        else "Not signed in to Microsoft 365"
        val schedule = when {
            !p.scheduleEnabled -> "Always active"
            Schedule.isActiveNow(p) -> "Inside working hours"
            else -> "Outside working hours (paused)"
        }
        return buildString {
            appendLine(if (p.serviceEnabled && KeepAliveService.running) "Running · every ${p.intervalMinutes} min" else "Stopped")
            appendLine("Last check: ${time(st.lastTick)}")
            if (st.lastStatus.isNotEmpty()) appendLine(st.lastStatus)
            appendLine(account)
            append(schedule)
        }
    }
}
