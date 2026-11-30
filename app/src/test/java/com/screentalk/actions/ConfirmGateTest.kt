package com.screentalk.actions

import com.screentalk.data.settings.ConfirmMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmGateTest {
    @Test
    fun countdownGoesAheadUnlessCancelled() {
        assertTrue(ConfirmGate.proceed(ConfirmMode.COUNTDOWN, ""))
        assertTrue(ConfirmGate.proceed(ConfirmMode.COUNTDOWN, "okay"))
        listOf("cancel", "No!", "wait wait", "stop it", "ruko", "vaddu", "nahi", "don't").forEach {
            assertFalse(it, ConfirmGate.proceed(ConfirmMode.COUNTDOWN, it))
        }
    }

    @Test
    fun askNeedsAClearYes() {
        assertFalse(ConfirmGate.proceed(ConfirmMode.ASK, ""))
        assertFalse(ConfirmGate.proceed(ConfirmMode.ASK, "hmm"))
        assertFalse(ConfirmGate.proceed(ConfirmMode.ASK, "yes no wait"))
        listOf("yes", "Yeah go ahead", "haan", "avunu", "ok send it").forEach {
            assertTrue(it, ConfirmGate.proceed(ConfirmMode.ASK, it))
        }
    }

    @Test
    fun onlyCallsAndTextsAreGated() {
        assertTrue(PhoneAction.Call("Mom").needsConfirm)
        assertTrue(PhoneAction.Message("Mom", "hi", PhoneAction.Message.SMS).needsConfirm)
        assertTrue(PhoneAction.ScheduleMessage("Mom", "hi", 5, null, null).needsConfirm)
        assertTrue(PhoneAction.Message("Mom", "hi", PhoneAction.Message.WHATSAPP).needsConfirm) // Send is tapped for the user
        assertTrue(PhoneAction.Reply("Mom", "hi").needsConfirm)
        assertFalse(PhoneAction.SetAlarm(7, 0, null).needsConfirm)
    }
}
