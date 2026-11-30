package com.screentalk.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BusyPolicyTest {
    private val min = 60_000L
    private val mom = Contact("+911234567890", known = true, starred = true)
    private val stranger = Contact("+919999999999")

    @Test
    fun everythingRingsWhenNoModeIsOn() {
        assertEquals(CallDecision.RING, BusyPolicy().decideCall(stranger, Mode.OFF, Audience.EVERYONE, 0))
        assertFalse(BusyPolicy().shouldReplyToMessage(stranger, false, Mode.OFF, Audience.EVERYONE, 0))
    }

    @Test
    fun callingTwiceWithinThreeMinutesRingsThrough() {
        val p = BusyPolicy()
        assertEquals(CallDecision.REJECT_AND_TEXT, p.decideCall(stranger, Mode.DRIVING, Audience.EVERYONE, 0))
        assertEquals(CallDecision.RING, p.decideCall(stranger, Mode.DRIVING, Audience.EVERYONE, 2 * min)) // urgent
        assertEquals(CallDecision.REJECT, p.decideCall(stranger, Mode.DRIVING, Audience.EVERYONE, 20 * min)) // already texted
        assertEquals(CallDecision.REJECT_AND_TEXT, p.decideCall(stranger, Mode.DRIVING, Audience.EVERYONE, 60 * min))
    }

    @Test
    fun audience() {
        assertEquals(CallDecision.RING, BusyPolicy().decideCall(mom, Mode.BUSY, Audience.UNKNOWN_ONLY, 0))
        assertEquals(CallDecision.RING, BusyPolicy().decideCall(mom, Mode.BUSY, Audience.EXCEPT_STARRED, 0))
        assertEquals(CallDecision.REJECT_AND_TEXT, BusyPolicy().decideCall(stranger, Mode.BUSY, Audience.EXCEPT_STARRED, 0))
        assertEquals(CallDecision.REJECT_AND_TEXT, BusyPolicy().decideCall(mom, Mode.BUSY, Audience.EVERYONE, 0))
    }

    @Test
    fun messagesOncePerPersonAndNeverInGroups() {
        val p = BusyPolicy()
        assertTrue(p.shouldReplyToMessage(stranger, false, Mode.MEETING, Audience.EVERYONE, 0))
        assertFalse(p.shouldReplyToMessage(stranger, false, Mode.MEETING, Audience.EVERYONE, 10 * min))
        assertTrue(p.shouldReplyToMessage(stranger, false, Mode.MEETING, Audience.EVERYONE, 31 * min))
        assertFalse(p.shouldReplyToMessage(Contact("family group"), true, Mode.MEETING, Audience.EVERYONE, 0))
    }

    @Test
    fun urgentWords() {
        listOf("URGENT pls call", "it's an emergency", "jaldi call karo", "chala avasaram").forEach {
            assertTrue(it, BusyPolicy.isUrgent(it))
        }
        listOf("see you tomorrow", "importantly nothing").forEach { assertFalse(it, BusyPolicy.isUrgent(it)) }
        assertEquals("I'm driving now", BusyPolicy.fill("I'm {mode} now", "driving"))
    }
}
