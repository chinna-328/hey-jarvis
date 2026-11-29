package com.screentalk.llm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.screentalk.actions.ActionParser
import com.screentalk.actions.PhoneAction
import com.screentalk.voice.SentenceSpeaker
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The same text logic as the JVM unit tests, but on Android's own regex/JSON engines. */
@RunWith(AndroidJUnit4::class)
class OnDeviceTextTest {
    @Test
    fun cleaningWorksOnAndroid() {
        assertEquals("It's sunny.", AnswerText.clean("It's sunny. ([w.com](https://w.com/x?utm_source=openai))"))
        assertEquals("Opening it.", AnswerText.clean("Opening it. <action>{\"type\":\"open_app\",\"name\":\"X\"}</action>"))
        assertEquals("See the report.", AnswerText.clean("See the [report](https://r.com/a)."))
        assertEquals("Up 2% today.", AnswerText.clean("Up **2%** today [1]. https://e.com/n"))
    }

    @Test
    fun parsingAndSpeakingWorkOnAndroid() {
        assertEquals(
            listOf(PhoneAction.SetAlarm(7, 0, null)),
            ActionParser.parse("ok <action>{\"type\":\"set_alarm\",\"hour\":7}</action>")
        )
        val out = mutableListOf<String>()
        SentenceSpeaker { out += it }.finish("One. Two! <action>{}</action>")
        assertEquals(listOf("One.", "Two!"), out)
        assertEquals(true, Prompts.system(listOf("Name is Varun"), "Hindi").contains("Varun"))
    }
}
