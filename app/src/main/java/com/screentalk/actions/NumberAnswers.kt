package com.screentalk.actions

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale

/** Exact arithmetic: sums, percentages, splitting a bill, squares and square roots. */
internal object NumberAnswers {
    private const val MAX_DECIMALS = 4
    private const val SQUARE = 2
    private const val CUBE = 3
    private const val NEWTON_STEPS = 4
    private val HUNDRED = BigDecimal(100)
    val MC = MathContext(20)

    private val PERCENT_OF = Regex("""^([\d.,]+)\s*(?:%|percent|per cent)\s+of\s+([\d.,]+)$""", RegexOption.IGNORE_CASE)
    private val SPLIT = Regex(
        """^(?:split|divide|share)\s+([\d.,]+)\s+(?:among|between|by|into|in)\s+(\d+)(?:\s+(?:people|persons|ways|parts|friends))?$""",
        RegexOption.IGNORE_CASE
    )
    private val SQRT = Regex("""^(?:the\s+)?square\s+root\s+of\s+([\d.,]+)$""", RegexOption.IGNORE_CASE)
    private val POWER = Regex("""^([\d.,]+)\s+(squared|cubed)$""", RegexOption.IGNORE_CASE)
    private val WORD_OPS = listOf(
        Regex("""\bmultiplied by\b|\btimes\b|\binto\b|×|\bx\b""", RegexOption.IGNORE_CASE) to "*",
        Regex("""\bdivided by\b|÷|\bover\b""", RegexOption.IGNORE_CASE) to "/",
        Regex("""\bplus\b|\band\b""", RegexOption.IGNORE_CASE) to "+",
        Regex("""\bminus\b|\bless\b""", RegexOption.IGNORE_CASE) to "-"
    )

    /** "15% of 2400", "split 1800 among 4", "square root of 144", "25 squared". */
    fun special(t: String): OfflineAnswer? = percentOf(t) ?: split(t) ?: sqrt(t) ?: power(t)

    private fun percentOf(t: String) = PERCENT_OF.matchEntire(t)?.let { m ->
        val p = num(m.groupValues[1])
        val of = num(m.groupValues[2])
        if (p == null ||
            of == null
        ) {
            null
        } else {
            OfflineAnswer.Number("${show(p)}% of ${show(of)}", show(p.multiply(of, MC).divide(HUNDRED, MC)))
        }
    }

    private fun split(t: String) = SPLIT.matchEntire(t)?.let { m ->
        val total = num(m.groupValues[1])
        val n = m.groupValues[2].toIntOrNull()?.takeIf { it > 0 }
        if (total == null || n == null) null else OfflineAnswer.Number("${show(total)} ÷ $n", show(total.divide(BigDecimal(n), MC)))
    }

    private fun sqrt(t: String) = SQRT.matchEntire(t)?.let { m ->
        num(m.groupValues[1])?.takeIf { it.signum() >= 0 }?.let { x -> OfflineAnswer.Number("√${show(x)}", show(squareRoot(x))) }
    }

    private fun power(t: String) = POWER.matchEntire(t)?.let { m ->
        val cube = m.groupValues[2].equals("cubed", ignoreCase = true)
        num(m.groupValues[1])?.let { x ->
            OfflineAnswer.Number(if (cube) "${show(x)}³" else "${show(x)}²", show(x.pow(if (cube) CUBE else SQUARE, MC)))
        }
    }

    /** Newton's method from the double estimate (BigDecimal.sqrt needs Android 13). */
    private fun squareRoot(x: BigDecimal): BigDecimal {
        if (x.signum() == 0) return BigDecimal.ZERO
        var r = BigDecimal(Math.sqrt(x.toDouble()))
        val two = BigDecimal(SQUARE)
        repeat(NEWTON_STEPS) { r = r.add(x.divide(r, MC), MC).divide(two, MC) }
        return r
    }

    /** Plain sums like "345 x 12" or "(2 + 3) * 4"; needs at least one operator. */
    fun arithmetic(t: String): OfflineAnswer? {
        var e = t.lowercase(Locale.ROOT)
        WORD_OPS.forEach { (re, op) -> e = e.replace(re, " $op ") }
        e = e.replace(",", "").replace(Regex("""\s+"""), "")
        if (!Regex("""^[\d.+\-*/()]+$""").matches(e) || !Regex("""\d[+\-*/(]""").containsMatchIn(e)) return null
        return Calc(e).parse()?.let { OfflineAnswer.Number(pretty(e), show(it)) }
    }

    private fun pretty(e: String) = e.replace("*", " × ").replace("/", " ÷ ").replace("+", " + ").replace(Regex("""(?<=\d)-"""), " − ")

    fun num(s: String): BigDecimal? = s.replace(",", "").toBigDecimalOrNull()

    /** Up to four decimals, no trailing zeros: 360, 3.1069, 0.5. */
    fun show(v: BigDecimal): String = v.setScale(MAX_DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    /** A tiny, exact calculator: + − × ÷ and brackets. Null on anything else (or division by zero). */
    private class Calc(private val s: String) {
        private var i = 0

        fun parse(): BigDecimal? = try {
            expr().takeIf { i == s.length }
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }

        private fun expr(): BigDecimal {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) v = if (s[i++] == '+') v.add(term(), MC) else v.subtract(term(), MC)
            return v
        }

        private fun term(): BigDecimal {
            var v = factor()
            while (i < s.length && (s[i] == '*' || s[i] == '/')) v = if (s[i++] == '*') v.multiply(factor(), MC) else v.divide(factor(), MC)
            return v
        }

        private fun factor(): BigDecimal = when {
            i < s.length && s[i] == '-' -> {
                i++
                factor().negate()
            }

            i < s.length && s[i] == '(' -> {
                i++
                expr().also {
                    if (i >= s.length || s[i] != ')') throw NumberFormatException("missing )")
                    i++
                }
            }

            else -> {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                BigDecimal(s.substring(start, i))
            }
        }
    }
}
