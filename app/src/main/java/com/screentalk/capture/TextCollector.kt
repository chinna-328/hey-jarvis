package com.screentalk.capture

/** Collects screen text lines, skipping blanks and immediate repeats, up to [limit] characters. */
class TextCollector(private val limit: Int = DEFAULT_LIMIT) {
    private val sb = StringBuilder()
    private var last: String? = null

    val full get() = sb.length >= limit

    /** True once a password field was seen (its text is never collected). */
    var sawPassword = false
        private set

    fun passwordField() {
        sawPassword = true
    }

    fun add(raw: CharSequence?) {
        val line = raw?.toString()?.replace(WHITESPACE, " ")?.trim().orEmpty()
        if (line.isEmpty() || line == last || full) return
        last = line
        sb.append(line).append('\n')
    }

    /** Starts a new section (e.g. a window title). */
    fun header(title: String) {
        if (!full) sb.append("--- ").append(title).append(" ---\n")
        last = null
    }

    override fun toString() = sb.toString().trim()

    private companion object {
        const val DEFAULT_LIMIT = 40_000
        val WHITESPACE = Regex("\\s+")
    }
}
