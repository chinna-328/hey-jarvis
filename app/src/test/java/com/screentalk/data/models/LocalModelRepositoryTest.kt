package com.screentalk.data.models

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalModelRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val data = ByteArray(300_000) { (it * 7).toByte() }
    private val spec = ModelSpec("m.litertlm", "https://example.invalid/m", data.size.toLong(), sha(data))

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /** Serves [data]; the first connection breaks after [breakAt] bytes. */
    private inner class Flaky(private val breakAt: Int?) : Fetcher {
        val froms = mutableListOf<Long>()
        override fun open(url: String, from: Long): Fetched {
            froms += from
            val rest = data.copyOfRange(from.toInt(), data.size)
            val stream: InputStream = if (froms.size == 1 && breakAt != null) Breaking(rest, breakAt) else ByteArrayInputStream(rest)
            return Fetched(stream, resumed = from > 0)
        }
    }

    private class Breaking(bytes: ByteArray, private val after: Int) : InputStream() {
        private val inner = ByteArrayInputStream(bytes)
        private var read = 0
        override fun read(): Int = if (read++ >= after) throw IOException("connection lost") else inner.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (read >= after) throw IOException("connection lost")
            val n = inner.read(b, off, minOf(len, after - read))
            read += n
            return n
        }
    }

    @Test
    fun downloadsVerifiesAndResumes() = runTest {
        val fetcher = Flaky(breakAt = 100_000)
        val repo = LocalModelRepository(tmp.root, spec, fetcher)
        assertFalse(repo.download()) // dropped part-way
        assertTrue(repo.state.value is ModelState.Failed)
        assertTrue(repo.download()) // resumes from where it stopped
        assertEquals(listOf(0L, 100_000L), fetcher.froms)
        assertEquals(ModelState.Ready, repo.state.value)
        assertTrue(repo.file.readBytes().contentEquals(data))
        assertTrue(LocalModelRepository(tmp.root, spec, fetcher).installed) // survives a restart
        repo.delete()
        assertFalse(repo.file.exists())
    }

    @Test
    fun wrongFileIsRejected() = runTest {
        val bad = spec.copy(sha256 = "0".repeat(64))
        val repo = LocalModelRepository(tmp.root, bad, Flaky(breakAt = null))
        assertFalse(repo.download())
        assertFalse(repo.file.exists())
        assertFalse(repo.installed)
    }
}
