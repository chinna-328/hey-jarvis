package com.screentalk.data.chat

/** One saved message. */
data class StoredMessage(
    val fromUser: Boolean,
    val text: String,
    val usedWeb: Boolean,
    val isError: Boolean,
    val at: Long,
    /** File name of an attached photo, if any. */
    val image: String? = null,
    /** Phone-action results shown under the reply. */
    val notes: List<String> = emptyList()
)

/** A saved conversation. Only text and the app name are stored, never screen contents. */
data class Chat(
    val id: String,
    val title: String,
    /** App on screen when the chat started ("Chrome"), or null for chats started in Jarvis. */
    val app: String?,
    val created: Long,
    val updated: Long,
    val messages: List<StoredMessage>,
    /** Folder the chat is filed in ([com.screentalk.data.folders.Folder]); null = not in a folder. */
    val folderId: String? = null,
    /** The recording this chat is about, if it was started with "Chat about this". */
    val recordingId: String? = null,
    /** Summary of the older messages once the chat outgrew the context window. */
    val digest: ChatDigest? = null
)

/**
 * The first [messages] saved messages of a chat, folded into [summary]: requests send the summary
 * in place of those messages (the user still sees them all).
 */
data class ChatDigest(val summary: String, val messages: Int)

/** What the history list shows for a chat. */
data class ChatSummary(
    val id: String,
    val title: String,
    val app: String?,
    val updated: Long,
    val preview: String,
    val folderId: String? = null,
    val recordingId: String? = null
)
