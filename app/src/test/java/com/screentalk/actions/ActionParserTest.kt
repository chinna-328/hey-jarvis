package com.screentalk.actions

import com.screentalk.llm.AnswerText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionParserTest {
    @Test
    fun parsesActions() {
        val text = """Sure, alarm set. <action>{"type":"set_alarm","hour":7,"minute":30,"label":"Gym"}</action>
            <action>{"type":"message","contact":"Mom","text":"On my way","app":"WhatsApp"}</action>"""
        assertEquals(
            listOf(PhoneAction.SetAlarm(7, 30, "Gym"), PhoneAction.Message("Mom", "On my way", "whatsapp")),
            ActionParser.parse(text)
        )
    }

    @Test
    fun ignoresMalformedAndOutOfRange() {
        val text = """<action>{"type":"set_alarm","hour":27}</action><action>{not json}</action>
            <action>{"type":"launch_rockets"}</action><action>{"type":"call"}</action>
            <action>{"type":"remind","text":"water plants","in_minutes":45}</action>"""
        assertEquals(listOf(PhoneAction.Remind("water plants", 45, null, null)), ActionParser.parse(text))
    }

    @Test
    fun defaultsAndMemory() {
        assertEquals(
            listOf(
                PhoneAction.Play("lofi beats", "youtube"),
                PhoneAction.Message("Ravi", "", "sms"),
                PhoneAction.Remember("User's name is Varun"),
                PhoneAction.Flashlight(false)
            ),
            ActionParser.parse(
                """<action>{"type":"play","query":"lofi beats"}</action>
                <action>{"type":"message","contact":"Ravi"}</action>
                <action>{"type":"remember","fact":"User's name is Varun"}</action>
                <action>{"type":"flashlight","on":false}</action>"""
            )
        )
    }

    @Test
    fun actionTagsAreHiddenFromText() {
        val t = AnswerText.clean("Opening WhatsApp now. <action>{\"type\":\"open_app\",\"name\":\"WhatsApp\"}</action>")
        assertEquals("Opening WhatsApp now.", t)
        assertTrue(AnswerText.clean("Setting it. <action>{\"type\":\"set_ti").startsWith("Setting it."))
        assertEquals("Setting it.", AnswerText.clean("Setting it. <action>{\"type\":\"set_ti"))
    }
}
