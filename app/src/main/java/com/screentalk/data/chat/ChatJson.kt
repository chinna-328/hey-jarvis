package com.screentalk.data.chat

import org.json.JSONArray
import org.json.JSONObject

/** JSON (de)serialization for [Chat]. */
internal object ChatJson {
    fun write(c: Chat): String = JSONObject()
        .put("id", c.id)
        .put("title", c.title)
        .put("app", c.app ?: JSONObject.NULL)
        .put("created", c.created)
        .put("updated", c.updated)
        .put("messages", JSONArray().apply { c.messages.forEach { put(message(it)) } })
        .apply {
            c.folderId?.let { put("folder", it) }
            c.recordingId?.let { put("recording", it) }
            c.digest?.let { put("digest", JSONObject().put("summary", it.summary).put("messages", it.messages)) }
        }
        .toString()

    private fun message(m: StoredMessage) = JSONObject()
        .put("user", m.fromUser)
        .put("text", m.text)
        .put("web", m.usedWeb)
        .put("error", m.isError)
        .put("at", m.at)
        .apply {
            m.image?.let { put("image", it) }
            if (m.notes.isNotEmpty()) put("notes", JSONArray(m.notes))
        }

    fun read(json: String): Chat {
        val o = JSONObject(json)
        val arr = o.getJSONArray("messages")
        val messages = (0 until arr.length()).map { i ->
            val m = arr.getJSONObject(i)
            val notes = m.optJSONArray("notes")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty()
            StoredMessage(
                fromUser = m.getBoolean("user"),
                text = m.getString("text"),
                usedWeb = m.optBoolean("web"),
                isError = m.optBoolean("error"),
                at = m.optLong("at"),
                image = if (m.has("image")) m.getString("image") else null,
                notes = notes
            )
        }
        return Chat(
            id = o.getString("id"),
            title = o.getString("title"),
            app = if (o.isNull("app")) null else o.optString("app"),
            created = o.getLong("created"),
            updated = o.getLong("updated"),
            messages = messages,
            folderId = o.optStringOrNull("folder"),
            recordingId = o.optStringOrNull("recording"),
            digest = o.optJSONObject("digest")?.let { d -> ChatDigest(d.getString("summary"), d.getInt("messages")) }
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
}
