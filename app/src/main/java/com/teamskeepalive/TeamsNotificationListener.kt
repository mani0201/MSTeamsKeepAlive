package com.teamskeepalive

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

/**
 * FR-5: reads notifications posted by the Teams app and passes each new message to [AlertManager],
 * which vibrates, counts and optionally shows a popup.
 */
class TeamsNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != TeamsApp.PACKAGE) return
        val p = Prefs(this)
        if (!p.deviceSource) return

        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return // calls, sync, etc.
        if (n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_PROGRESS) return

        val extras = n.extras
        var sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var chat: String? = null
        var text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        var isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)

        NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)?.let { style ->
            isGroup = isGroup || style.isGroupConversation
            style.messages.lastOrNull()?.let { last ->
                text = last.text?.toString() ?: text
                last.person?.name?.toString()?.let { sender = it }
                if (isGroup) chat = style.conversationTitle?.toString()
            }
        }
        if (sender.isBlank() && text.isBlank()) return

        val addressed = MentionMatcher.isAddressedToMe(sender, text, isGroup, p.keywords)
        AlertManager.onMessage(this, sender.ifBlank { "Teams" }, chat, text, addressed)
    }
}
