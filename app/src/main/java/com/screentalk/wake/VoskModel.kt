package com.screentalk.wake

import android.content.Context
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The offline English speech model used for custom wake phrases (~40 MB, downloaded once). */
object VoskModel {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val EXPECTED_SIZE = 41_000_000L
    private const val COPY_BUFFER = 64 * 1024
    private const val URL_ZIP = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"

    fun dir(context: Context) = File(context.filesDir, "vosk/model")

    fun isReady(context: Context) = File(dir(context), "conf/model.conf").exists()

    private var vocab: Set<String>? = null

    /** Words of [phrase] the model doesn't know (it can't hear those). Empty if all are known. */
    fun unknownWords(context: Context, phrase: String): List<String> {
        val v = vocab ?: File(dir(context), "graph/words.txt").takeIf { it.exists() }
            ?.useLines { lines -> lines.map { it.substringBefore(' ') }.toHashSet() }
            ?.also { vocab = it }
            ?: return emptyList()
        return phrase.split(" ").filter { it.isNotBlank() && it !in v }
    }

    /** Download and unpack the model. [onProgress] gets 0..1. Throws [IOException] on failure. */
    suspend fun download(context: Context, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val target = dir(context)
        val tmp = File(context.filesDir, "vosk/tmp").apply {
            deleteRecursively()
            mkdirs()
        }
        val conn = URL(URL_ZIP).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: EXPECTED_SIZE
            ZipInputStream(ProgressStream(conn.inputStream, total, onProgress).buffered()).use { unzip(it, tmp) }
        } finally {
            conn.disconnect()
        }
        if (!File(tmp, "conf/model.conf").exists()) throw IOException("Downloaded model is incomplete")
        target.deleteRecursively()
        target.parentFile?.mkdirs()
        if (!tmp.renameTo(target)) throw IOException("Could not move the model into place")
        vocab = null
    }

    /** Extracts [zip] into [dir], dropping the archive's top-level folder and skipping unsafe paths. */
    private suspend fun unzip(zip: ZipInputStream, dir: File) {
        var entry = zip.nextEntry
        while (entry != null) {
            currentCoroutineContext().ensureActive()
            val rel = entry.name.substringAfter('/', "")
            if (rel.isNotEmpty() && !rel.contains("..")) {
                val out = File(dir, rel)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { copy(zip, it) }
                }
            }
            entry = zip.nextEntry
        }
    }

    /** Reports how much of [total] bytes has been read. */
    private class ProgressStream(input: InputStream, private val total: Long, private val onProgress: (Float) -> Unit) :
        FilterInputStream(input) {
        private var read = 0L

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
            if (it > 0) {
                read += it
                onProgress((read.toFloat() / total).coerceAtMost(1f))
            }
        }
    }

    private fun copy(input: InputStream, out: OutputStream) {
        input.copyTo(out, COPY_BUFFER)
    }
}
