package com.screentalk.actions

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhoneActionsTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val pm = ctx.packageManager

    @Test
    fun systemIntentsResolve() {
        // The app can see handlers for every action it uses (package visibility via <queries>).
        assertNotNull(Intent(AlarmClock.ACTION_SET_ALARM).resolveActivity(pm))
        assertNotNull(Intent(AlarmClock.ACTION_SET_TIMER).resolveActivity(pm))
        assertNotNull(Intent(Intent.ACTION_DIAL, Uri.parse("tel:123")).resolveActivity(pm))
        assertNotNull(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:123")).resolveActivity(pm))
    }

    @Test
    fun runsActions() {
        val a = PhoneActions(ctx)
        val alarm = a.run(PhoneAction.SetAlarm(7, 5, "Test"))
        assertTrue(alarm.message, alarm.ok)
        assertEquals("Alarm set for 7:05 AM", alarm.message)
        assertTrue(a.run(PhoneAction.SetTimer(90, null)).ok)
        assertTrue(a.run(PhoneAction.OpenApp("setings")).ok)        // typo still finds Settings
        assertTrue(a.run(PhoneAction.Call("+91 98765 43210")).ok)    // a number said directly
        val reminder = a.run(PhoneAction.Remind("drink water", 30, null, null))
        assertTrue(reminder.message, reminder.ok)
        val unknown = a.run(PhoneAction.OpenApp("zzqx nonexistent"))
        assertTrue(!unknown.ok)
    }

    @Test
    fun fuzzyMatching() {
        val items = listOf("WhatsApp" to 1, "Google Maps" to 2, "YouTube Music" to 3, "YouTube" to 4)
        assertEquals(1, PhoneActions.bestMatch("whatsapp", items)?.second)
        assertEquals(2, PhoneActions.bestMatch("maps", items)?.second)
        assertEquals(4, PhoneActions.bestMatch("youtube", items)?.second)
        assertEquals(1, PhoneActions.bestMatch("whatsap", items)?.second)
    }
}
