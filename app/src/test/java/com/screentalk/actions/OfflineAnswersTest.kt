package com.screentalk.actions

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineAnswersTest {
    private val today = Calendar.getInstance().apply {
        set(2026, Calendar.NOVEMBER, 30, 10, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun value(said: String) = (OfflineAnswers.answer(said, today) as? OfflineAnswer.Number)?.value

    @Test
    fun arithmeticAndPercentages() {
        assertEquals("360", value("what is 15% of 2400"))
        assertEquals("360", value("15 percent of 2,400"))
        assertEquals("4140", value("345 x 12"))
        assertEquals("4140", value("what's 345 times 12?"))
        assertEquals("450", value("split 1800 among 4 people"))
        assertEquals("0.3333", value("1 divided by 3"))
        assertEquals("14", value("2 + 3 * 4"))
        assertEquals("20", value("(2 + 3) * 4"))
        assertEquals("12", value("square root of 144"))
        assertEquals("625", value("25 squared"))
        assertEquals("-3", value("2 minus 5"))
    }

    @Test
    fun conversions() {
        fun conv(said: String) = (OfflineAnswers.answer(said, today) as OfflineAnswer.Conversion).let { "${it.result} ${it.to}" }
        assertEquals("3.1069 miles", conv("convert 5 km to miles"))
        assertEquals("212 °F", conv("100 celsius in fahrenheit"))
        assertEquals("37 °C", conv("98.6 °F to °C"))
        assertEquals("2.2046 pounds", conv("1 kg to pounds"))
        assertEquals("30.48 cm", conv("1 foot in cm"))
    }

    @Test
    fun dates() {
        val w = OfflineAnswers.answer("what day is 15 August 2027", today) as OfflineAnswer.Weekday
        assertEquals(Calendar.SUNDAY, w.date.get(Calendar.DAY_OF_WEEK))
        val next = OfflineAnswers.answer("what day is 1st January", today) as OfflineAnswer.Weekday
        assertEquals(2027, next.date.get(Calendar.YEAR)) // already past this year, so next year
        val until = OfflineAnswers.answer("how many days until 25 December", today) as OfflineAnswer.DaysUntil
        assertEquals(25, until.days)
        val tomorrow = OfflineAnswers.answer("what day is tomorrow", today) as OfflineAnswer.Weekday
        assertEquals(Calendar.TUESDAY, tomorrow.date.get(Calendar.DAY_OF_WEEK))
    }

    @Test
    fun leavesEverythingElseToTheAi() {
        listOf(
            "how far is Delhi",
            "what is the capital of France",
            "who won the match",
            "what is love",
            "5 reasons to wake up early",
            "what is 1 divided by 0",
            "convert 5 km to kg",
            "what day is it",
            "what day is 31 February",
            "explain 2 + 2 to a child"
        ).forEach { assertNull(it, OfflineAnswers.answer(it, today)) }
    }
}
