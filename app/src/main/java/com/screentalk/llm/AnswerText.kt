package com.screentalk.llm

/**
 * Makes a model reply clean to read and to speak: removes the source links that web search
 * adds (e.g. "([bbc.com](https://…))", "[1]", "【3†source】"), bare URLs and markdown symbols.
 */
object AnswerText {
    private val citationInParens = Regex("""\s*\(\s*\[[^\]]*]\([^)]*\)(\s*,?\s*\[[^\]]*]\([^)]*\))*\s*\)""")
    private val markdownLink = Regex("""\[([^\]]+)]\((?:https?://|www\.)[^)]*\)""")
    private val bareUrl = Regex("""(?:https?://|www\.)[^\s)\]]+""")
    private val footnote = Regex("""\s*(\[\d+(?:,\s*\d+)*]|【[^】]*】)""")
    private val markdownSymbols = Regex("""(\*\*|__|`|^#{1,6}\s+)""", RegexOption.MULTILINE)
    private val spaceBeforePunct = Regex("""\s+([.,;:!?])""")
    private val multiSpace = Regex("""[ \t]{2,}""")

    private val actionTag = Regex("""<action>.*?(</action>|$)""", RegexOption.DOT_MATCHES_ALL)

    fun clean(raw: String): String {
        var s = actionTag.replace(raw, "")
        s = citationInParens.replace(s, "")
        s = markdownLink.replace(s) { it.groupValues[1] }
        // Drop the URL but keep sentence punctuation that was stuck to its end.
        s = bareUrl.replace(s) { m -> m.value.takeLastWhile { it in ".,;:!?" } }
        s = footnote.replace(s, "")
        s = markdownSymbols.replace(s, "")
        s = spaceBeforePunct.replace(s, "$1")
        s = multiSpace.replace(s, " ")
        s = s.replace(Regex("""\(\s*\)"""), "")
        return s.lines().joinToString("\n") { it.trim() }.trim()
    }
}
