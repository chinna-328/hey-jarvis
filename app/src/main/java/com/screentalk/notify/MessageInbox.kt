package com.screentalk.notify

import com.screentalk.actions.NameMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Sends a reply through a notification's own Reply button. Returns false if the app refused it. */
fun interface ReplyHandle {
    fun reply(text: String): Boolean
}

/** The latest message in one conversation, from a messaging app's notification. */
data class InboxMessage(
    /** Notification key: one per conversation. */
    val key: String,
    val packageName: String,
    val app: String,
    /** Chat name: the person, or the group's name. */
    val conversation: String,
    val sender: String,
    val text: String,
    val time: Long,
    val isGroup: Boolean,
    val replyHandle: ReplyHandle?
)

/**
 * Unread messages from notifications, kept only in memory (never saved). Filled by
 * [JarvisNotificationListener]; read by "read my messages" and "reply to Ravi …". Thread-safe.
 */
class MessageInbox {
    private val _messages = MutableStateFlow<List<InboxMessage>>(emptyList())
    val messages: StateFlow<List<InboxMessage>> = _messages

    @Synchronized
    fun post(m: InboxMessage) {
        _messages.value = (listOf(m) + _messages.value.filter { it.key != m.key }).take(MAX)
    }

    @Synchronized
    fun remove(key: String) {
        _messages.value = _messages.value.filter { it.key != key }
    }

    /** Unread messages, newest first, optionally only from [app] or one [contact]. */
    fun unread(app: String? = null, contact: String? = null): List<InboxMessage> {
        var list = _messages.value
        if (!app.isNullOrBlank()) {
            list =
                list.filter { it.app.contains(app, ignoreCase = true) || it.packageName.contains(app, ignoreCase = true) }
        }
        if (!contact.isNullOrBlank()) list = listOfNotNull(find(contact, list))
        return list
    }

    /** The conversation best matching [contact], or the newest one when [contact] is null. */
    fun find(contact: String?, from: List<InboxMessage> = _messages.value): InboxMessage? {
        if (contact.isNullOrBlank()) return from.firstOrNull()
        val byName = from.flatMap { m -> listOf(m.conversation to m, m.sender to m) }
        return NameMatcher.best(contact, byName)?.second
    }

    private companion object {
        const val MAX = 50
    }
}
