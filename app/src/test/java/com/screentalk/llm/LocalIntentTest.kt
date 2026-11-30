package com.screentalk.llm

import com.screentalk.actions.PhoneAction
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalIntentTest {
    private val checks = object : ActionChecks {
        override fun contactExists(name: String) = name.lowercase() in setOf("brother", "bhai", "mom")

        override fun appExists(name: String) = name.lowercase() in setOf("whatsapp", "camera")
    }
    private var asked = 0

    private fun intent(reply: String?) = LocalIntent({ _, _ ->
        asked++
        reply
    }, checks)

    @Test
    fun validCheckedActionsRun() = runTest {
        assertEquals(
            PhoneAction.Call("brother"),
            intent("""<action>{"type":"call","contact":"brother"}</action>""").resolve("can you ring my brother")
        )
        assertEquals(
            PhoneAction.OpenApp("WhatsApp"),
            intent("""<action>{"type":"open_app","name":"WhatsApp"}</action>""").resolve("whatsapp kholo")
        )
        assertEquals(
            PhoneAction.Play("old kishore songs", PhoneAction.Play.YOUTUBE),
            intent(
                """<action>{"type":"play","query":"old kishore songs","app":"youtube"}</action>"""
            ).resolve("put on some old kishore songs")
        )
    }

    @Test
    fun anythingDoubtfulGoesToTheCloud() = runTest {
        assertNull(intent("<none/>").resolve("open the pod bay doors"))
        assertNull(intent("""<action>{"type":"call","contact":"Uncle Bob"}</action>""").resolve("call uncle bob")) // not a contact
        assertNull(intent("""<action>{"type":"open_app","name":"Zoomz"}</action>""").resolve("open zoomz")) // not installed
        assertNull(intent("""<action>{"type":"call","contact":"mom"} oops""").resolve("call mom please")) // broken tag
        assertNull(intent("""<action>{"type":"remember","fact":"x"}</action>""").resolve("remember to call mom")) // not allowed offline
        assertNull(intent("""<action>{"type":"message","contact":"mom","text":""}</action>""").resolve("text mom")) // no text
        assertNull(
            intent(
                """<action>{"type":"call","contact":"mom"}</action><action>{"type":"call","contact":"bhai"}</action>"""
            ).resolve("call mom and bhai")
        )
        assertNull(intent(null).resolve("call mom")) // model not installed
    }

    @Test
    fun questionsNeverReachTheModel() = runTest {
        val i = intent("""<action>{"type":"call","contact":"mom"}</action>""")
        assertNull(i.resolve("what is the capital of France"))
        assertNull(i.resolve("who won the match yesterday"))
        assertEquals(0, asked)
    }
}
