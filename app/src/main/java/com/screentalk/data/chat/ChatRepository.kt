package com.screentalk.data.chat

import com.screentalk.core.AppLog
import com.screentalk.core.crypto.EncryptedFiles
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONException

/**
 * Chat history on this phone: one encrypted JSON file per conversation in [dir], photos in
 * `dir/img` (see [EncryptedFiles]). Chats saved before encryption are converted on first load.
 * Thread-safe; one instance per process.
 */
class ChatRepository(private val dir: File, private val files: EncryptedFiles) {
    private val imgDir = File(dir, "img")
    private val _chats: MutableStateFlow<List<ChatSummary>>

    /** All chats, newest first. Updates live. */
    val chats: StateFlow<List<ChatSummary>>

    init {
        dir.mkdirs()
        migrate()
        _chats = MutableStateFlow(loadSummaries())
        chats = _chats
    }

    @Synchronized
    fun save(chat: Chat) {
        try {
            files.writeText(File(dir, "${chat.id}.json"), ChatJson.write(chat))
        } catch (e: IOException) {
            AppLog.w("Couldn't save chat ${chat.id}", e)
        }
        _chats.value = (listOf(summary(chat)) + _chats.value.filter { it.id != chat.id }).sortedByDescending { it.updated }
    }

    /** Deletes chats (and their photos) last updated before [cutoffMs]. Returns how many. */
    @Synchronized
    fun deleteOlderThan(cutoffMs: Long): Int {
        val old = _chats.value.filter { it.updated < cutoffMs }
        old.forEach { delete(it.id) }
        return old.size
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
        files.writeBytes(File(imgDir, name), jpeg)
        name
    } catch (e: IOException) {
        AppLog.w("Couldn't save photo", e)
        null
    }

    fun loadImage(name: String): ByteArray? = try {
        File(imgDir, name).takeIf { it.exists() }?.let(files::readBytes)
    } catch (e: IOException) {
        AppLog.w("Couldn't read photo $name", e)
        null
    }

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

    /** Encrypts chats and photos saved by older versions (once; later loads find nothing to do). */
    private fun migrate() {
        val all = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().toList() + imgDir.listFiles().orEmpty()
        val converted = all.count { f ->
            try {
                files.migrate(f)
            } catch (e: IOException) {
                AppLog.w("Couldn't encrypt ${f.name}", e)
                false
            }
        }
        if (converted > 0) AppLog.i("Encrypted $converted chat files")
    }

    private fun loadSummaries(): List<ChatSummary> = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { readFile(it)?.let(::summary) }
        .sortedByDescending { it.updated }

    private fun readFile(f: File): Chat? = try {
        if (f.exists()) ChatJson.read(files.readText(f)) else null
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
        preview = c.messages.lastOrNull { !it.fromUser }?.text ?: c.messages.lastOrNull()?.text.orEmpty(),
        folderId = c.folderId,
        recordingId = c.recordingId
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
