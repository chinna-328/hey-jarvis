package com.screentalk.automation

import com.screentalk.actions.CommandRules
import com.screentalk.actions.NameMatcher
import com.screentalk.core.AppLog
import com.screentalk.core.crypto.EncryptedFiles
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** "Good morning" → read the time, calendar and messages, then ask about the weather. */
data class Routine(val id: String, val phrase: String, val steps: List<String>)

/** Finds the routine for something the user said. */
fun interface RoutineSource {
    fun match(said: String): Routine?
}

/**
 * The user's routines, saved encrypted. Each step is something you could say to Jarvis; steps the
 * offline rules know run on the phone, the rest go to the AI together. Thread-safe.
 */
class RoutineRepository(private val file: File, private val files: EncryptedFiles, defaults: List<Routine>) : RoutineSource {
    private val _routines = MutableStateFlow(read() ?: defaults)
    val routines: StateFlow<List<Routine>> = _routines

    /** The routine whose phrase is what was said (ignoring "hey Jarvis", punctuation, small typos). */
    override fun match(said: String): Routine? {
        val text = normalize(CommandRules.clean(said))
        if (text.isEmpty()) return null
        val byPhrase = _routines.value.map { normalize(it.phrase) to it }
        return byPhrase.firstOrNull { it.first == text }?.second
            ?: byPhrase.firstOrNull { (p, _) -> NameMatcher.distance(p, text) <= maxOf(1, p.length / TYPO_DIVISOR) }?.second
    }

    @Synchronized
    fun save(r: Routine) {
        _routines.value = _routines.value.filter { it.id != r.id } + r
        write()
    }

    @Synchronized
    fun delete(id: String) {
        _routines.value = _routines.value.filter { it.id != id }
        write()
    }

    private fun read(): List<Routine>? = try {
        if (!file.exists()) {
            null
        } else {
            val arr = JSONArray(files.readText(file))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val steps = o.getJSONArray("steps")
                Routine(o.getString("id"), o.getString("phrase"), (0 until steps.length()).map(steps::getString))
            }
        }
    } catch (e: JSONException) {
        AppLog.w("Routines unreadable; using defaults", e)
        null
    } catch (e: IOException) {
        AppLog.w("Couldn't read routines", e)
        null
    }

    private fun write() {
        val arr = JSONArray()
        _routines.value.forEach { arr.put(JSONObject().put("id", it.id).put("phrase", it.phrase).put("steps", JSONArray(it.steps))) }
        try {
            files.writeText(file, arr.toString())
        } catch (e: IOException) {
            AppLog.w("Couldn't save routines", e)
        }
    }

    companion object {
        private const val TYPO_DIVISOR = 6

        fun normalize(s: String) = s.lowercase().replace(Regex("""[^\p{L}\p{N} ]"""), "").replace(Regex("""\s+"""), " ").trim()
    }
}
