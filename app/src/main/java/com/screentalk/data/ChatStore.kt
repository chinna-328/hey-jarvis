package com.screentalk.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class StoredMessage(
    val fromUser: Boolean, val text: String, val usedWeb: Boolean, val isError: Boolean, val at: Long,
    /** File name of an attached photo in chats/img, if any. */
    val image: String? = null,
    /** Phone-action results shown under the reply. */
    val notes: List<String> = emptyList(),
)

class Chat(
    val id: String,
    val title: String,
    /** App that was on screen when the chat started ("Chrome"), or null for chats started in Jarvis. */
    val app: String?,
    val created: Long,
    val updated: Long,
    val messages: List<StoredMessage>,
)

class ChatSummary(val id: String, val title: String, val app: String?, val updated: Long, val preview: String)

/**
 * Chat history on this phone: one JSON file per conversation in filesDir/chats.
 * Only the conversation text and the app name are stored, never screen contents or screenshots.
 */
object ChatStore {
    private var dir: File? = null
    private val _chats = MutableStateFlow<List<ChatSummary>>(emptyList())

    /** All chats, newest first. Updates live. */
    val chats: StateFlow<List<ChatSummary>> = _chats

    @Synchronized
    fun init(context: Context) {
        if (dir != null) return
        dir = File(context.applicationContext.filesDir, "chats").apply { mkdirs() }
        _chats.value = dir!!.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { runCatching { summary(parse(it.readText())) }.getOrNull() }
            .sortedByDescending { it.updated }
    }

    @Synchronized
    fun save(chat: Chat) {
        val d = dir ?: return
        val tmp = File(d, "${chat.id}.tmp")
        tmp.writeText(toJson(chat).toString())
        tmp.renameTo(File(d, "${chat.id}.json"))
        _chats.value = (listOf(summary(chat)) + _chats.value.filter { it.id != chat.id }).sortedByDescending { it.updated }
    }

    @Synchronized
    fun load(id: String): Chat? = dir?.let { d ->
        runCatching { parse(File(d, "$id.json").readText()) }.getOrNull()
    }

    @Synchronized
    fun delete(id: String) {
        dir?.let { d ->
            load(id)?.messages?.mapNotNull { it.image }?.forEach { File(imgDir(d), it).delete() }
            File(d, "$id.json").delete()
        }
        _chats.value = _chats.value.filter { it.id != id }
    }

    private fun imgDir(d: File) = File(d, "img").apply { mkdirs() }

    /** Save a photo the user attached; returns its file name. */
    @Synchronized
    fun saveImage(jpeg: ByteArray): String? = dir?.let { d ->
        val name = java.util.UUID.randomUUID().toString() + ".jpg"
        File(imgDir(d), name).writeBytes(jpeg)
        name
    }

    fun loadImage(name: String): ByteArray? = dir?.let { d -> runCatching { File(imgDir(d), name).readBytes() }.getOrNull() }

    /** Chats whose title or any message contains [query] (ignoring case), newest first. */
    @Synchronized
    fun search(query: String): List<ChatSummary> {
        val q = query.trim()
        if (q.isEmpty()) return _chats.value
        return _chats.value.filter { s ->
            s.title.contains(q, true) || s.preview.contains(q, true) ||
                (load(s.id)?.messages?.any { it.text.contains(q, true) } == true)
        }
    }

    @Synchronized
    fun deleteAll() {
        dir?.let { File(it, "img").deleteRecursively() }
        dir?.listFiles()?.forEach { it.delete() }
        _chats.value = emptyList()
    }

    private fun summary(c: Chat) = ChatSummary(
        c.id, c.title, c.app, c.updated,
        c.messages.lastOrNull { !it.fromUser }?.text ?: c.messages.lastOrNull()?.text.orEmpty(),
    )

    fun toJson(c: Chat): JSONObject = JSONObject()
        .put("id", c.id).put("title", c.title).put("app", c.app ?: JSONObject.NULL)
        .put("created", c.created).put("updated", c.updated)
        .put("messages", JSONArray().apply {
            c.messages.forEach { m ->
                put(JSONObject().put("user", m.fromUser).put("text", m.text).put("web", m.usedWeb)
                    .put("error", m.isError).put("at", m.at)
                    .apply { m.image?.let { put("image", it) }; if (m.notes.isNotEmpty()) put("notes", JSONArray(m.notes)) })
            }
        })

    fun parse(json: String): Chat {
        val o = JSONObject(json)
        val arr = o.getJSONArray("messages")
        val msgs = (0 until arr.length()).map { i ->
            val m = arr.getJSONObject(i)
            val notes = m.optJSONArray("notes")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            StoredMessage(
                m.getBoolean("user"), m.getString("text"), m.optBoolean("web"), m.optBoolean("error"), m.optLong("at"),
                if (m.has("image")) m.getString("image") else null, notes,
            )
        }
        return Chat(
            o.getString("id"), o.getString("title"), if (o.isNull("app")) null else o.optString("app"),
            o.getLong("created"), o.getLong("updated"), msgs,
        )
    }
}
