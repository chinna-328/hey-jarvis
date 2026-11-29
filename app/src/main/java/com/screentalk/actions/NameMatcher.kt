package com.screentalk.actions

/** Finds the item whose name best matches what the user said: exact, prefix, word, contains, then small typos. */
object NameMatcher {
    private const val TYPO_DIVISOR = 4

    fun <T> best(query: String, items: List<Pair<String, T>>): Pair<String, T>? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        val lower = items.map { it.first.lowercase() to it }
        return lower.firstOrNull { it.first == q }?.second
            ?: lower.firstOrNull { it.first.startsWith(q) }?.second
            ?: lower.firstOrNull { (name, _) -> name.split(" ").any { it == q } }?.second
            ?: lower.firstOrNull { it.first.contains(q) }?.second
            ?: lower.map { it.second to distance(q, it.first) }
                .filter { (_, d) -> d <= maxOf(1, q.length / TYPO_DIVISOR) }
                .minByOrNull { it.second }?.first
    }

    /** Levenshtein edit distance. */
    fun distance(a: String, b: String): Int {
        val row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var diagonal = row[0]
            row[0] = i
            for (j in 1..b.length) {
                val above = row[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                row[j] = minOf(row[j] + 1, row[j - 1] + 1, diagonal + cost)
                diagonal = above
            }
        }
        return row[b.length]
    }
}
