package com.screentalk.llm

/**
 * A rough token count, without a real tokenizer: about 4 characters per token for Latin text, but
 * Indian scripts (Devanagari, Telugu, …) take far more tokens per character, so they count higher
 * to stay on the safe side.
 */
object TokenEstimate {
    private const val LATIN_CHARS_PER_TOKEN = 4.0
    private const val OTHER_CHARS_PER_TOKEN = 1.5
    private const val ASCII_END = 0x250 // Latin, Latin-1 and Latin Extended

    /** What one attached image roughly costs. */
    const val IMAGE_TOKENS = 1_500

    fun of(text: String): Int {
        var latin = 0
        var other = 0
        text.forEach { if (it.code < ASCII_END) latin++ else other++ }
        return Math.ceil(latin / LATIN_CHARS_PER_TOKEN + other / OTHER_CHARS_PER_TOKEN).toInt()
    }

    fun of(turn: Turn): Int = of(turn.text) + turn.images.size * IMAGE_TOKENS

    fun of(turns: List<Turn>): Int = turns.sumOf(::of)
}

/**
 * How much chat history goes with each question, like ChatGPT's context window: once the history
 * passes [historyTokens], everything but the last [keepRecentExchanges] question-and-answer pairs
 * is folded into a short summary ([foldPoint]). If that can't happen (offline, or the summary
 * failed), [hardTrim] drops the oldest turns so a request never grows past [hardCapTokens].
 */
class ContextBudget(
    val historyTokens: Int = 12_000,
    val keepRecentExchanges: Int = 3,
    val hardCapTokens: Int = 40_000
) {
    /** One saved message, as far as folding is concerned. */
    data class Item(val fromUser: Boolean, val tokens: Int)

    /**
     * Where to cut [items] (all messages of the chat) so the part from the cut on keeps only the
     * recent exchanges; null when nothing needs folding. [from] is the current cut (messages
     * before it are already summarized, in [summaryTokens]). The cut always lands on a user message
     * so the remaining history starts with a question.
     */
    fun foldPoint(items: List<Item>, from: Int, summaryTokens: Int): Int? {
        val live = items.drop(from).sumOf { it.tokens } + summaryTokens
        if (from >= items.size || live <= historyTokens) return null
        // The cut goes just before the N-th question from the end, and only moves forward.
        val questions = items.indices.filter { items[it].fromUser }
        return questions.getOrNull(questions.size - keepRecentExchanges)?.takeIf { it > from }
    }

    /** The newest turns that fit in [hardCapTokens], starting with a user turn. */
    fun hardTrim(turns: List<Turn>, reserved: Int = 0): List<Turn> {
        var total = TokenEstimate.of(turns) + reserved
        var start = 0
        while (total > hardCapTokens && start < turns.size) {
            total -= TokenEstimate.of(turns[start])
            start++
        }
        while (start < turns.size && turns[start].role != Role.USER) start++
        return if (start == 0) turns else turns.subList(start, turns.size)
    }
}
