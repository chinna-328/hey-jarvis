package com.screentalk.data.chat

import com.screentalk.core.AppLog
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONException

/**
 * Chat history on this phone: one JSON file per conversation in [dir], photos in `dir/img`.
 * Thread-safe; one instance per process.
 */
class ChatRepository(private val dir: File) {
    private val imgDir = File(dir, "img")
    private val _chats = MutableStateFlow(loadSummaries())

    /** All chats, newest first. Updates live. */
    val chats: StateFlow<List<ChatSummary>> = _chats

    init {
        dir.mkdirs()
    }

    @Synchronized
    fun save(chat: Chat) {
        dir.mkdirs()
        val tmp = File(dir, "${chat.id}.tmp")
        tmp.writeText(ChatJson.write(chat))
        if (!tmp.renameTo(File(dir, "${chat.id}.json"))) AppLog.w("Couldn't save chat ${chat.id}")
        _chats.value = (listOf(summary(chat)) + _chats.value.filter { it.id != chat.id }).sortedByDescending { it.updated }
    }

    @Synchronized
    fun load(id: String): Chat? = readFile(File(dir, "$id.json"))

    @Synchronized
    fun delete(id: String) {
        load(id)?.messages?.mapNotNull { it.image }?.forEach { File(imgDir, it).delete() }
        File(dir, "$id.json").delete()
        _chats.value = _chats.value.filter { it.id != id }
    }

    @Synchronized
    fun deleteAll() {
        imgDir.deleteRecursively()
        dir.listFiles()?.forEach { it.delete() }
        _chats.value = emptyList()
    }

    /** Save a photo the user attached; returns its file name. */
    @Synchronized
    fun saveImage(jpeg: ByteArray): String? = try {
        imgDir.mkdirs()
        val name = UUID.randomUUID().toString() + ".jpg"
        File(imgDir, name).writeBytes(jpeg)
        name
    } catch (e: IOException) {
        AppLog.w("Couldn't save photo", e)
        null
    }

    fun loadImage(name: String): ByteArray? = File(imgDir, name).takeIf { it.exists() }?.readBytes()

    /** Chats whose title or any message contains [query] (ignoring case), newest first. */
    @Synchronized
    fun search(query: String): List<ChatSummary> {
        val q = query.trim()
        if (q.isEmpty()) return _chats.value
        return _chats.value.filter { s ->
            s.title.contains(q, ignoreCase = true) ||
                s.preview.contains(q, ignoreCase = true) ||
                load(s.id)?.messages?.any { it.text.contains(q, ignoreCase = true) } == true
        }
    }

    private fun loadSummaries(): List<ChatSummary> = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { readFile(it)?.let(::summary) }
        .sortedByDescending { it.updated }

    private fun readFile(f: File): Chat? = try {
        if (f.exists()) ChatJson.read(f.readText()) else null
    } catch (e: JSONException) {
        AppLog.w("Skipping unreadable chat ${f.name}", e)
        null
    } catch (e: IOException) {
        AppLog.w("Couldn't read chat ${f.name}", e)
        null
    }

    private fun summary(c: Chat) = ChatSummary(
        id = c.id,
        title = c.title,
        app = c.app,
        updated = c.updated,
        preview = c.messages.lastOrNull { !it.fromUser }?.text ?: c.messages.lastOrNull()?.text.orEmpty()
    )

    companion object {
        /** Title for a new chat: its first question, shortened. */
        fun titleFor(firstQuestion: String): String {
            val oneLine = firstQuestion.replace('\n', ' ').trim()
            return if (oneLine.length > MAX_TITLE) oneLine.take(MAX_TITLE - 1).trimEnd() + "…" else oneLine
        }

        private const val MAX_TITLE = 60
    }
}
