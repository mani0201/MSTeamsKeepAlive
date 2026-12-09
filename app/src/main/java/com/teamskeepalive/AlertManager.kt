package com.teamskeepalive

/**
 * One place that decides what happens for a new Teams message, whichever source saw it
 * (Teams notification on the phone, or Microsoft Graph polling):
 *  - de-duplicates the same message seen by both sources,
 *  - records metrics,
 *  - vibrates N times (separate counts for "any message" and "message for me"),
 *  - optionally shows a popup notification.
 */
object AlertManager {
    private const val DEDUPE_WINDOW_MS = 10 * 60_000L
    private val recent = ArrayDeque<Pair<String, Long>>()

    /** Returns true if the user was alerted. */
    fun onMessage(
        ctx: android.content.Context,
        sender: String,
        chat: String?,
        text: String,
        addressed: Boolean,
    ): Boolean {
        val key = normalize(sender, text)
        val now = System.currentTimeMillis()
        synchronized(recent) {
            while (recent.isNotEmpty() && now - recent.first().second > DEDUPE_WINDOW_MS) recent.removeFirst()
            if (recent.any { similar(it.first, key) }) return false
            recent.addLast(key to now)
        }

        Metrics.message(ctx, addressed, sender)

        val p = Prefs(ctx)
        if (!p.alertsEnabled) return false
        if (p.alertsFollowSchedule && !Schedule.isActiveNow(p)) return false
        val wanted = if (addressed) p.alertAddressed else p.alertAll
        if (!wanted) return false

        fire(ctx, p, sender, chat, text, addressed)
        Metrics.alerted(ctx)
        return true
    }

    /** Test buttons: same vibration and popup as a real message, without metrics or de-duplication. */
    fun test(ctx: android.content.Context, addressed: Boolean) {
        val p = Prefs(ctx)
        fire(
            ctx, p, "Test", null,
            if (addressed) ctx.getString(R.string.test_addressed_text) else ctx.getString(R.string.test_all_text),
            addressed
        )
    }

    private fun fire(
        ctx: android.content.Context, p: Prefs,
        sender: String, chat: String?, text: String, addressed: Boolean,
    ) {
        val times = if (addressed) p.vibrateAddressedCount else p.vibrateAllCount
        Buzzer.vibrate(ctx, times, p.vibratePulseMs, p.vibrateStrong)

        val popup = when (p.popupMode) {
            "all" -> true
            "addressed" -> addressed
            else -> false
        }
        if (popup) {
            val who = if (chat != null) "$sender in $chat" else sender
            val title = if (addressed) "Teams · $who · for you" else "Teams · $who"
            Notifs.postAlert(ctx, title, text.ifBlank { "New message" })
        }
    }

    private fun normalize(sender: String, text: String): String {
        val t = text.lowercase().filter { it.isLetterOrDigit() }
        return if (t.length >= 6) t.take(80) else (sender.lowercase() + "|" + t)
    }

    /** Graph and Teams may trim or prefix the text differently, so prefixes count as a match. */
    private fun similar(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.contains('|') || b.contains('|')) return false
        val n = minOf(a.length, b.length, 40)
        return n >= 12 && (a.startsWith(b.take(n)) || b.startsWith(a.take(n)) || a.contains(b.take(n)) || b.contains(a.take(n)))
    }
}
