package com.screentalk.data.memory

import com.screentalk.core.AppLog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException

/** Facts Jarvis remembers about the user, saved in [file] (only on this phone). */
class MemoryRepository(private val file: File) {
    private val list = MemoryList(read())
    private val _facts = MutableStateFlow(list.all)

    val facts: StateFlow<List<String>> = _facts

    @Synchronized
    fun add(fact: String): Boolean = list.add(fact).also { save() }

    @Synchronized
    fun forget(query: String): Int = list.forget(query).also { save() }

    @Synchronized
    fun remove(fact: String) {
        list.remove(fact)
        save()
    }

    @Synchronized
    fun clear() {
        list.clear()
        save()
    }

    private fun read(): List<String> = try {
        if (!file.exists()) {
            emptyList()
        } else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map(arr::getString)
        }
    } catch (e: JSONException) {
        AppLog.w("Memory file unreadable; starting fresh", e)
        emptyList()
    } catch (e: IOException) {
        AppLog.w("Couldn't read memory", e)
        emptyList()
    }

    private fun save() {
        _facts.value = list.all
        try {
            file.writeText(JSONArray(list.all).toString())
        } catch (e: IOException) {
            AppLog.w("Couldn't save memory", e)
        }
    }
}
