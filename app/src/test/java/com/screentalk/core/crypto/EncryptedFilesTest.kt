package com.screentalk.core.crypto

import com.screentalk.testing.TestFiles
import java.io.IOException
import javax.crypto.KeyGenerator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EncryptedFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun roundTripAndNothingReadableOnDisk() {
        val f = tmp.root.resolve("chat.json")
        TestFiles.writeText(f, """{"secret":"my bank PIN is 4321"}""")
        assertEquals("""{"secret":"my bank PIN is 4321"}""", TestFiles.readText(f))
        val raw = f.readBytes()
        assertTrue(TestFiles.isEncrypted(f))
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("4321"))
        assertFalse(tmp.root.resolve("chat.json.tmp").exists())
    }

    @Test
    fun sameTextEncryptsDifferentlyEachTime() {
        val a = tmp.root.resolve("a")
        val b = tmp.root.resolve("b")
        TestFiles.writeText(a, "hello")
        TestFiles.writeText(b, "hello")
        assertFalse(a.readBytes().contentEquals(b.readBytes()))
    }

    @Test(expected = IOException::class)
    fun wrongKeyFails() {
        val f = tmp.root.resolve("x")
        TestFiles.writeText(f, "hello")
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        EncryptedFiles(AesGcmCipher { other }).readText(f)
    }

    @Test(expected = IOException::class)
    fun tamperingIsDetected() {
        val f = tmp.root.resolve("x")
        TestFiles.writeText(f, "hello")
        val raw = f.readBytes()
        raw[raw.size - 1] = (raw[raw.size - 1].toInt() xor 1).toByte()
        f.writeBytes(raw)
        TestFiles.readText(f)
    }

    @Test
    fun plaintextFromOlderVersionsIsReadThenMigrated() {
        val f = tmp.root.resolve("memory.json")
        f.writeText("""["Lives in Hyderabad"]""")
        assertEquals("""["Lives in Hyderabad"]""", TestFiles.readText(f))
        assertTrue(TestFiles.migrate(f))
        assertTrue(TestFiles.isEncrypted(f))
        assertFalse(TestFiles.migrate(f))
        assertEquals("""["Lives in Hyderabad"]""", TestFiles.readText(f))
    }

    @Test
    fun binaryRoundTrip() {
        val f = tmp.root.resolve("p.jpg")
        val jpeg = ByteArray(5000) { (it * 31).toByte() }
        TestFiles.writeBytes(f, jpeg)
        assertArrayEquals(jpeg, TestFiles.readBytes(f))
    }
}
