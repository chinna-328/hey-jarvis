package com.screentalk.data.memory

/** The facts Jarvis remembers about the user. Pure logic; [MemoryStore] saves it. */
class MemoryList(initial: List<String> = emptyList()) {
    private val facts = initial.map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
    val all: List<String> get() = facts.toList()

    /** Adds [fact] unless it's already known. Keeps the newest [MAX]. Returns true if added. */
    fun add(fact: String): Boolean {
        val f = fact.trim().removeSuffix(".").trim()
        if (f.isEmpty() || facts.any { it.equals(f, ignoreCase = true) }) return false
        facts += f
        while (facts.size > MAX) facts.removeAt(0)
        return true
    }

    /** Removes facts matching [query] (either contains the other, ignoring case). Returns how many. */
    fun forget(query: String): Int {
        val q = query.trim().removeSuffix(".").lowercase()
        if (q.isEmpty()) return 0
        val before = facts.size
        facts.removeAll {
            val f = it.lowercase()
            f.contains(q) || q.contains(f)
        }
        return before - facts.size
    }

    fun remove(fact: String) = facts.remove(fact)
    fun clear() = facts.clear()

    companion object {
        const val MAX = 50
    }
}
