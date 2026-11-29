package com.screentalk.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import java.io.File

/** Facts Jarvis remembers about the user, saved in filesDir/memory.json (only on this phone). */
object MemoryStore {
    private var file: File? = null
    private val list = MemoryList()
    private val _facts = MutableStateFlow<List<String>>(emptyList())
    val facts: StateFlow<List<String>> = _facts

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        file = File(context.applicationContext.filesDir, "memory.json")
        runCatching {
            val arr = JSONArray(file!!.readText())
            for (i in 0 until arr.length()) list.add(arr.getString(i))
        }
        _facts.value = list.all
    }

    @Synchronized fun add(fact: String): Boolean = list.add(fact).also { save() }
    @Synchronized fun forget(query: String): Int = list.forget(query).also { save() }
    @Synchronized fun remove(fact: String) { list.remove(fact); save() }
    @Synchronized fun clear() { list.clear(); save() }

    private fun save() {
        _facts.value = list.all
        file?.writeText(JSONArray(list.all).toString())
    }
}
