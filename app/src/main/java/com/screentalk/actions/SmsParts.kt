package com.screentalk.actions

/**
 * Splits a text into SMS parts without SmsManager.divideMessage, which needs the phone-state
 * permission on some phones as soon as the text has a non-ASCII character (“I’m”, Hindi, Telugu…).
 * Plain ASCII uses 160 characters (153 per part when split); anything else 70 (67).
 */
object SmsParts {
    private const val GSM_SINGLE = 160
    private const val GSM_PART = 153
    private const val UNICODE_SINGLE = 70
    private const val UNICODE_PART = 67
    private const val ASCII_MAX = 0x7E
    private val GSM_EXTENDED = setOf('[', ']', '{', '}', '\\', '^', '~', '|', '`') // take two slots; treated as Unicode to be safe

    fun split(text: String): List<String> {
        val ascii = text.all { (it.code <= ASCII_MAX && it !in GSM_EXTENDED) || it == '\n' }
        val single = if (ascii) GSM_SINGLE else UNICODE_SINGLE
        if (text.length <= single) return listOf(text)
        val part = if (ascii) GSM_PART else UNICODE_PART
        val parts = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            var end = minOf(i + part, text.length)
            // Don't cut a surrogate pair (emoji) in half.
            if (end < text.length && text[end - 1].isHighSurrogate()) end--
            parts += text.substring(i, end)
            i = end
        }
        return parts
    }
}
