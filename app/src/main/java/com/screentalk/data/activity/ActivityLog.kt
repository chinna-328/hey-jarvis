package com.screentalk.data.activity

import com.screentalk.core.AppLog
import com.screentalk.core.crypto.EncryptedFiles
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One thing Jarvis did on its own, e.g. "Called Mom" or "Auto-replied to Ravi". */
data class ActivityEntry(val time: Long, val kind: Kind, val text: String) {
    enum class Kind { CALL, MESSAGE, AUTO_REPLY, CALL_SCREENED, AGENT, OTHER }
}

/**
 * Everything Jarvis did automatically (calls, texts, auto-replies), newest first, so the user can
 * always check. Stored encrypted; keeps the last [MAX_ENTRIES]. Thread-safe.
 */
class ActivityLog(private val file: File, private val files: EncryptedFiles) {
    private val _entries = MutableStateFlow(read())
    val entries: StateFlow<List<ActivityEntry>> = _entries

    @Synchronized
    fun add(kind: ActivityEntry.Kind, text: String, time: Long = System.currentTimeMillis()) {
        _entries.value = (listOf(ActivityEntry(time, kind, text)) + _entries.value).take(MAX_ENTRIES)
        save()
    }

    @Synchronized
    fun deleteOlderThan(cutoffMs: Long): Int {
        val keep = _entries.value.filter { it.time >= cutoffMs }
        val removed = _entries.value.size - keep.size
        if (removed > 0) {
            _entries.value = keep
            save()
        }
        return removed
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
        save()
    }

    private fun read(): List<ActivityEntry> = try {
        if (!file.exists()) {
            emptyList()
        } else {
            val arr = JSONArray(files.readText(file))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val kind = ActivityEntry.Kind.entries.firstOrNull { it.name == o.optString("kind") } ?: ActivityEntry.Kind.OTHER
                ActivityEntry(o.getLong("time"), kind, o.getString("text"))
            }
        }
    } catch (e: JSONException) {
        AppLog.w("Activity log unreadable; starting fresh", e)
        emptyList()
    } catch (e: IOException) {
        AppLog.w("Couldn't read the activity log", e)
        emptyList()
    }

    private fun save() {
        val arr = JSONArray()
        _entries.value.forEach { arr.put(JSONObject().put("time", it.time).put("kind", it.kind.name).put("text", it.text)) }
        try {
            files.writeText(file, arr.toString())
        } catch (e: IOException) {
            AppLog.w("Couldn't save the activity log", e)
        }
    }

    companion object {
        const val MAX_ENTRIES = 500
    }
}
