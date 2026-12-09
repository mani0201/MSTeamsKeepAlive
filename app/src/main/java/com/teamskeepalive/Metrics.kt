package com.teamskeepalive

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/** Counters for the dashboard: daily (reset at midnight), totals, hourly messages, and an activity log. */
object Metrics {
    private const val FILE = "metrics"
    private const val MAX_EVENTS = 40
    private val DAILY = listOf("checks", "presence_ok", "errors", "messages", "addressed", "alerts")

    data class Event(val time: Long, val text: String, val kind: String)

    data class Snapshot(
        val checks: Int,
        val presenceOk: Int,
        val errors: Int,
        val messages: Int,
        val addressed: Int,
        val alerts: Int,
        val hourly: IntArray,
        val checksTotal: Int,
        val messagesTotal: Int,
        val addressedTotal: Int,
        val lastMessageAt: Long,
        val lastMessageFrom: String?,
        val startedAt: Long,
        val events: List<Event>,
    )

    fun sp(ctx: Context): SharedPreferences = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---- Recording ---------------------------------------------------------------------------

    fun check(ctx: Context, ok: Boolean) = update(ctx) { s, e ->
        inc(s, e, "checks"); inc(s, e, "checks_total")
        if (!ok) inc(s, e, "errors")
    }

    fun presenceOk(ctx: Context) = update(ctx) { s, e -> inc(s, e, "presence_ok") }

    fun message(ctx: Context, addressed: Boolean, sender: String) = update(ctx) { s, e ->
        inc(s, e, "messages"); inc(s, e, "messages_total")
        if (addressed) { inc(s, e, "addressed"); inc(s, e, "addressed_total") }
        val hourly = hourly(s)
        hourly[LocalTime.now().hour]++
        e.putString("hourly", hourly.joinToString(","))
        e.putLong("last_message_at", System.currentTimeMillis())
        e.putString("last_message_from", sender)
        addEvent(s, e, if (addressed) "Message for you from $sender" else "Message from $sender", if (addressed) "addressed" else "message")
    }

    fun alerted(ctx: Context) = update(ctx) { s, e -> inc(s, e, "alerts") }

    fun event(ctx: Context, text: String, kind: String = "info") = update(ctx) { s, e -> addEvent(s, e, text, kind) }

    fun serviceStarted(ctx: Context) = update(ctx) { s, e ->
        if (s.getLong("started_at", 0) == 0L) {
            e.putLong("started_at", System.currentTimeMillis())
            addEvent(s, e, "Keep-alive started", "info")
        }
    }

    fun serviceStopped(ctx: Context) = update(ctx) { s, e ->
        e.putLong("started_at", 0)
        addEvent(s, e, "Keep-alive stopped", "info")
    }

    fun reset(ctx: Context) {
        val started = sp(ctx).getLong("started_at", 0)
        sp(ctx).edit(commit = true) { clear(); putLong("started_at", started) }
    }

    // ---- Reading -----------------------------------------------------------------------------

    fun snapshot(ctx: Context): Snapshot {
        rollDay(ctx)
        val s = sp(ctx)
        return Snapshot(
            checks = s.getInt("checks", 0),
            presenceOk = s.getInt("presence_ok", 0),
            errors = s.getInt("errors", 0),
            messages = s.getInt("messages", 0),
            addressed = s.getInt("addressed", 0),
            alerts = s.getInt("alerts", 0),
            hourly = hourly(s),
            checksTotal = s.getInt("checks_total", 0),
            messagesTotal = s.getInt("messages_total", 0),
            addressedTotal = s.getInt("addressed_total", 0),
            lastMessageAt = s.getLong("last_message_at", 0),
            lastMessageFrom = s.getString("last_message_from", null),
            startedAt = s.getLong("started_at", 0),
            events = events(s),
        )
    }

    // ---- Internals ---------------------------------------------------------------------------

    @Synchronized
    private fun update(ctx: Context, block: (SharedPreferences, SharedPreferences.Editor) -> Unit) {
        rollDay(ctx)
        val s = sp(ctx)
        s.edit { block(s, this) }
    }

    /** Resets the daily counters the first time anything touches them on a new day. */
    @Synchronized
    private fun rollDay(ctx: Context) {
        val s = sp(ctx)
        val today = LocalDate.now().toString()
        if (s.getString("day", null) == today) return
        s.edit {
            putString("day", today)
            DAILY.forEach { putInt(it, 0) }
            putString("hourly", IntArray(24).joinToString(","))
        }
    }

    private fun inc(s: SharedPreferences, e: SharedPreferences.Editor, key: String) {
        e.putInt(key, s.getInt(key, 0) + 1)
    }

    private fun hourly(s: SharedPreferences): IntArray {
        val parts = s.getString("hourly", null)?.split(',')
        return IntArray(24) { i -> parts?.getOrNull(i)?.toIntOrNull() ?: 0 }
    }

    private fun events(s: SharedPreferences): List<Event> {
        val arr = runCatching { JSONArray(s.getString("events", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Event(o.optLong("t"), o.optString("x"), o.optString("k", "info"))
        }
    }

    private fun addEvent(s: SharedPreferences, e: SharedPreferences.Editor, text: String, kind: String) {
        val arr = runCatching { JSONArray(s.getString("events", "[]")) }.getOrElse { JSONArray() }
        val now = System.currentTimeMillis()
        // Repeated identical events (e.g. the same error every tick) only refresh their time.
        if (arr.length() > 0 && arr.getJSONObject(0).optString("x") == text) {
            arr.getJSONObject(0).put("t", now)
        } else {
            val out = JSONArray().put(JSONObject().put("t", now).put("x", text).put("k", kind))
            for (i in 0 until minOf(arr.length(), MAX_EVENTS - 1)) out.put(arr.get(i))
            e.putString("events", out.toString())
            return
        }
        e.putString("events", arr.toString())
    }
}
