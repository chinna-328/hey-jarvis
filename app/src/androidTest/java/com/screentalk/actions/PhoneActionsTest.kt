package com.screentalk.actions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.screentalk.R
import com.screentalk.appContainer
import com.screentalk.core.AndroidStrings
import com.screentalk.core.crypto.EncryptedFiles
import com.screentalk.core.crypto.KeystoreDataCipher
import com.screentalk.data.activity.ActivityLog
import com.screentalk.data.memory.MemoryRepository
import com.screentalk.data.settings.ConfirmMode
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.notify.MessageInbox
import java.io.File
import java.util.Calendar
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

    /** PhoneActions with test storage; calls and texts only open the dialer / message screen. */
    private fun actions(memory: MemoryRepository): PhoneActions {
        val c = ctx.appContainer
        val settings = SettingsRepository(ctx.getSharedPreferences("test-settings", Context.MODE_PRIVATE)).apply {
            confirmMode = ConfirmMode.SCREEN
        }
        val log = ActivityLog(File(ctx.cacheDir, "test-activity.json").apply { delete() }, EncryptedFiles(KeystoreDataCipher))
        return PhoneActions(
            ctx,
            ActionDeps(memory, AndroidStrings(ctx), settings, log, MessageInbox(), c.modes, c.calls, NoTasks) {
                false
            }
        )
    }

    @Test
    fun runsActions() {
        val memory = MemoryRepository(File(ctx.cacheDir, "test-memory.json").apply { delete() }, EncryptedFiles(KeystoreDataCipher))
        val a = actions(memory)
        val alarm = a.run(PhoneAction.SetAlarm(7, 5, "Test"))
        assertTrue(alarm.message, alarm.ok)
        assertEquals(ctx.getString(R.string.act_alarm_set, DateFormat.getTimeFormat(ctx).format(sevenOFive())), alarm.message)
        assertTrue(a.run(PhoneAction.SetTimer(90, null)).ok)
        assertTrue(a.run(PhoneAction.OpenApp("setings")).ok) // typo still finds Settings
        assertTrue(a.run(PhoneAction.Call("+91 98765 43210")).ok) // a number said directly
        val reminder = a.run(PhoneAction.Remind("drink water", 30, null, null))
        assertTrue(reminder.message, reminder.ok)
        val unknown = a.run(PhoneAction.OpenApp("zzqx nonexistent"))
        assertTrue(!unknown.ok)
    }

    @Test
    fun remembersAndForgets() {
        val memory = MemoryRepository(File(ctx.cacheDir, "test-memory.json").apply { delete() }, EncryptedFiles(KeystoreDataCipher))
        val a = actions(memory)
        assertTrue(a.run(PhoneAction.Remember("Likes tea")).ok)
        assertEquals(listOf("Likes tea"), memory.facts.value)
        assertTrue(a.run(PhoneAction.Forget("tea")).ok)
        assertTrue(!a.run(PhoneAction.Forget("tea")).ok)
    }

    private fun sevenOFive() = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 7)
        set(Calendar.MINUTE, 5)
    }.time

    @Test
    fun fuzzyMatching() {
        val items = listOf("WhatsApp" to 1, "Google Maps" to 2, "YouTube Music" to 3, "YouTube" to 4)
        assertEquals(1, NameMatcher.best("whatsapp", items)?.second)
        assertEquals(2, NameMatcher.best("maps", items)?.second)
        assertEquals(4, NameMatcher.best("youtube", items)?.second)
        assertEquals(1, NameMatcher.best("whatsap", items)?.second)
    }
}

private object NoTasks : ScreenTasks {
    override fun start(goal: String) = false

    override fun tapSend(pkg: String, onDone: (Boolean) -> Unit) = false
}
