package com.teamskeepalive

import android.content.Context
import org.json.JSONObject
import java.time.Instant

/** FR-6: finds new chat messages addressed to the user through Microsoft Graph. */
object MessagePoller {

    /** Returns the number of alerts posted. */
    fun poll(ctx: Context, g: GraphClient): Int {
        val p = Prefs(ctx)
        val st = p.state
        val me = g.myId()
        val since = st.messageWatermark

        val chats = g.request(
            "GET",
            "/me/chats?\$expand=lastMessagePreview&\$orderby=lastMessagePreview/createdDateTime%20desc&\$top=25"
        ).optJSONArray("value") ?: return 0

        if (since == 0L) { // first run: remember "now", alert for nothing old
            st.messageWatermark = newestTime(chats.length()) { chats.getJSONObject(it) }.coerceAtLeast(System.currentTimeMillis())
            return 0
        }

        var newest = since
        var posted = 0
        for (i in 0 until chats.length()) {
            val chat = chats.getJSONObject(i)
            val preview = chat.optJSONObject("lastMessagePreview") ?: continue
            val created = time(preview.str("createdDateTime")) ?: continue
            if (created <= since) continue
            if (created > newest) newest = created

            val fromUser = preview.optJSONObject("from")?.optJSONObject("user") ?: continue // system event
            if (fromUser.str("id") == me) continue
            if (preview.str("messageType").let { it != null && it != "message" }) continue

            val sender = fromUser.str("displayName") ?: "Someone"
            val topic = chat.str("topic")
            val text = stripHtml(preview.optJSONObject("body")?.str("content").orEmpty())
            val chatType = chat.str("chatType")

            val addressed = when {
                chatType == "oneOnOne" -> true
                MentionMatcher.containsKeyword(text, p.keywords) -> true
                // The mention lookup costs one extra call per chat, so only when it matters.
                p.alertAddressed -> mentionedSince(g, chat.getString("id"), me, since)
                else -> false
            }
            if (AlertManager.onMessage(ctx, sender, topic, text, addressed)) posted++
        }
        st.messageWatermark = newest
        return posted
    }

    private fun mentionedSince(g: GraphClient, chatId: String, me: String, since: Long): Boolean {
        val msgs = g.request("GET", "/chats/${Http.enc(chatId)}/messages?\$top=10")
            .optJSONArray("value") ?: return false
        for (i in 0 until msgs.length()) {
            val m = msgs.getJSONObject(i)
            val created = time(m.str("createdDateTime")) ?: continue
            if (created <= since) continue
            val mentions = m.optJSONArray("mentions") ?: continue
            for (k in 0 until mentions.length()) {
                val mentioned = mentions.getJSONObject(k).optJSONObject("mentioned") ?: continue
                if (mentioned.optJSONObject("user")?.str("id") == me) return true
                if (mentioned.has("conversation")) return true // @everyone / chat mention
            }
        }
        return false
    }

    private inline fun newestTime(n: Int, get: (Int) -> JSONObject): Long {
        var newest = 0L
        for (i in 0 until n) {
            val t = time(get(i).optJSONObject("lastMessagePreview")?.str("createdDateTime")) ?: continue
            if (t > newest) newest = t
        }
        return newest
    }

    private fun time(s: String?): Long? = s?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    /** optString returns "null" for JSON nulls; this returns a real null instead. */
    private fun JSONObject.str(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun stripHtml(s: String): String =
        s.replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'")
            .replace(Regex("\\s+"), " ").trim()
}

/** The shared "addressed to me" rule (spec: Which messages count as addressed to me). */
object MentionMatcher {
    private val MENTION_PHRASES = listOf("mentioned you", "@you", "mentioned everyone", "replied to you")

    fun containsKeyword(text: String, keywords: List<String>): Boolean {
        val t = text.lowercase()
        return keywords.any { t.contains(it.lowercase()) }
    }

    fun isAddressedToMe(title: String, text: String, isGroup: Boolean, keywords: List<String>): Boolean {
        if (!isGroup) return true
        val all = "$title $text".lowercase()
        return MENTION_PHRASES.any { all.contains(it) } || containsKeyword(all, keywords)
    }
}
