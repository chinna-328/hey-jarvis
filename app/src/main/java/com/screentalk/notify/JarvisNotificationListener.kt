package com.screentalk.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.screentalk.appContainer

/**
 * Sees messaging notifications (with the user's permission) so Jarvis can read them out, reply
 * through their Reply button, and auto-reply while a mode is on. Private apps (banking, password
 * apps, the user's list) are ignored. Nothing is saved; the inbox lives in memory.
 */
class JarvisNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val c = appContainer
        if (sbn.packageName == packageName || c.screenPrivacy.isPrivate(sbn.packageName)) return
        if (sbn.notification.category == Notification.CATEGORY_CALL) {
            c.calls.onCallNotification(sbn)
            return
        }
        val m = NotificationParser.parse(this, sbn) ?: return
        c.inbox.post(m)
        c.autoReplier.onMessage(m)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        appContainer.inbox.remove(sbn.key)
    }

    companion object {
        /** Connected listener, or null when notification access is off. */
        @Volatile var instance: JarvisNotificationListener? = null
            private set
    }
}
