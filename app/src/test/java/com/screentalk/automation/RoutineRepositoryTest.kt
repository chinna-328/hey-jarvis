package com.screentalk.automation

import com.screentalk.testing.TestFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RoutineRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val morning = Routine("m", "good morning", listOf("what time is it", "read my messages"))

    @Test
    fun matchesThePhraseLoosely() {
        val repo = RoutineRepository(tmp.root.resolve("r.json"), TestFiles, listOf(morning))
        assertEquals(morning, repo.match("Good morning!"))
        assertEquals(morning, repo.match("hey Jarvis, good morning"))
        assertEquals(morning, repo.match("good mornin"))
        assertNull(repo.match("good morning, what's the news"))
        assertNull(repo.match(""))
    }

    @Test
    fun savesEditsAndDeletesEncrypted() {
        val f = tmp.root.resolve("r.json")
        val repo = RoutineRepository(f, TestFiles, listOf(morning))
        val gym = Routine("g", "gym time", listOf("play workout mix on spotify", "set a timer for 45 minutes"))
        repo.save(gym)
        repo.save(morning.copy(steps = listOf("read my calendar")))
        assertTrue(TestFiles.isEncrypted(f))

        val reloaded = RoutineRepository(f, TestFiles, emptyList())
        assertEquals(listOf("gym time", "good morning"), reloaded.routines.value.map { it.phrase })
        assertEquals(listOf("read my calendar"), reloaded.match("good morning")!!.steps)
        reloaded.delete("g")
        assertNull(RoutineRepository(f, TestFiles, emptyList()).match("gym time"))
    }
}
