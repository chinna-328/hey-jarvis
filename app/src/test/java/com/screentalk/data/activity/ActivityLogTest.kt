package com.screentalk.data.activity

import com.screentalk.testing.TestFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActivityLogTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun newestFirstPersistedEncryptedAndPruned() {
        val f = tmp.root.resolve("activity.json")
        val log = ActivityLog(f, TestFiles)
        log.add(ActivityEntry.Kind.CALL, "Called Mom", time = 1_000)
        log.add(ActivityEntry.Kind.MESSAGE, "Texted Ravi", time = 5_000)
        assertEquals(listOf("Texted Ravi", "Called Mom"), log.entries.value.map { it.text })
        assertTrue(TestFiles.isEncrypted(f))

        val reloaded = ActivityLog(f, TestFiles)
        assertEquals(log.entries.value, reloaded.entries.value)
        assertEquals(1, reloaded.deleteOlderThan(2_000))
        assertEquals(listOf("Texted Ravi"), ActivityLog(f, TestFiles).entries.value.map { it.text })
    }

    @Test
    fun keepsOnlyTheNewest() {
        val log = ActivityLog(tmp.root.resolve("a.json"), TestFiles)
        repeat(ActivityLog.MAX_ENTRIES + 5) { log.add(ActivityEntry.Kind.OTHER, "e$it", time = it.toLong()) }
        assertEquals(ActivityLog.MAX_ENTRIES, log.entries.value.size)
        assertEquals("e${ActivityLog.MAX_ENTRIES + 4}", log.entries.value.first().text)
    }
}
