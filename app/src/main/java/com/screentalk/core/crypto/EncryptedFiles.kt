package com.screentalk.core.crypto

import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Reads and writes files encrypted with [cipher]. Encrypted files start with [MAGIC]; files
 * without it are from before encryption and are read as plain text (see [migrate]).
 * Failures surface as [IOException], so callers handle one kind of error.
 */
class EncryptedFiles(private val cipher: DataCipher) {
    fun readBytes(file: File): ByteArray {
        val raw = file.readBytes()
        if (!hasMagic(raw)) return raw // written before encryption
        return try {
            cipher.decrypt(raw.copyOfRange(MAGIC.size, raw.size))
        } catch (e: GeneralSecurityException) {
            throw IOException("Can't decrypt ${file.name}", e)
        }
    }

    fun readText(file: File): String = readBytes(file).toString(Charsets.UTF_8)

    /** Writes atomically: to a temporary file first, then renamed over [file]. */
    fun writeBytes(file: File, data: ByteArray) {
        val sealed = try {
            MAGIC + cipher.encrypt(data)
        } catch (e: GeneralSecurityException) {
            throw IOException("Can't encrypt ${file.name}", e)
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(sealed)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw IOException("Couldn't replace ${file.name}")
        }
    }

    fun writeText(file: File, text: String) = writeBytes(file, text.toByteArray(Charsets.UTF_8))

    fun isEncrypted(file: File): Boolean = file.inputStream().use { s ->
        val head = ByteArray(MAGIC.size)
        s.read(head) == MAGIC.size && head.contentEquals(MAGIC)
    }

    /** Re-saves a file written before encryption, encrypted. Returns true if it was converted. */
    fun migrate(file: File): Boolean {
        if (!file.isFile || isEncrypted(file)) return false
        writeBytes(file, file.readBytes())
        return true
    }

    private fun hasMagic(raw: ByteArray) = raw.size >= MAGIC.size && MAGIC.indices.all { raw[it] == MAGIC[it] }

    companion object {
        /** "JVE1": Jarvis encrypted, format 1. */
        val MAGIC = byteArrayOf(0x4A, 0x56, 0x45, 0x31)
    }
}
