package com.screentalk.notify

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.screentalk.capture.ScreenCapture
import com.screentalk.core.AppLog

/** Reads a messaging app's notification: who wrote what, in which chat, and how to reply. */
internal object NotificationParser {
    /** The newest message in [sbn], or null if it isn't a message someone else sent. */
    fun parse(context: Context, sbn: StatusBarNotification): InboxMessage? {
        val n = sbn.notification
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val reply = replyAction(n)
        if (!isMessage(sbn, style, reply)) return null
        val extras = n.extras
        val last = style?.messages?.lastOrNull()
        val sender = last?.person?.name?.toString() ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = last?.text?.toString() ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        if (sender == null || text == null) return null
        val title = style?.conversationTitle?.toString() ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        return InboxMessage(
            key = sbn.key,
            packageName = sbn.packageName,
            app = ScreenCapture.appLabel(context, sbn.packageName),
            conversation = title ?: sender,
            sender = sender,
            text = text,
            time = last?.timestamp ?: sbn.postTime,
            isGroup = style?.isGroupConversation == true || extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION),
            replyHandle = reply?.let { a -> ReplyHandle { t -> send(context, a, t) } }
        )
    }

    /**
     * A new message from someone else: not a summary or ongoing notification, and not the user's
     * own message (e.g. Jarvis's auto-reply), which has no person in MessagingStyle.
     */
    private fun isMessage(sbn: StatusBarNotification, style: NotificationCompat.MessagingStyle?, reply: Notification.Action?): Boolean {
        val n = sbn.notification
        val summaryOrOngoing = n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || sbn.isOngoing
        val looksLikeMessage = style != null || n.category == Notification.CATEGORY_MESSAGE || reply != null
        val last = style?.messages?.lastOrNull()
        val fromUser = style != null && last != null && last.person == null
        return !summaryOrOngoing && looksLikeMessage && !fromUser
    }

    /** The action with a text box: the notification's Reply button. */
    private fun replyAction(n: Notification): Notification.Action? {
        val withInput = n.actions.orEmpty().filter { !it.remoteInputs.isNullOrEmpty() }
        return withInput.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY } ?: withInput.firstOrNull()
    }

    private fun send(context: Context, action: Notification.Action, text: String): Boolean {
        val inputs = action.remoteInputs ?: return false
        val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } }
        val fill = Intent()
        RemoteInput.addResultsToIntent(inputs, fill, results)
        return try {
            action.actionIntent.send(context, 0, fill)
            true
        } catch (e: PendingIntent.CanceledException) {
            AppLog.w("Reply failed: the notification is gone", e)
            false
        }
    }
}
