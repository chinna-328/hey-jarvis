package com.screentalk.wake

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

/** The offline English speech model used for custom wake phrases (~40 MB, downloaded once). */
object VoskModel {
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

    /** Download and unpack the model. [onProgress] gets 0..1. */
    suspend fun download(context: Context, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val target = dir(context)
        val tmp = File(context.filesDir, "vosk/tmp").apply { deleteRecursively(); mkdirs() }
        val conn = URL(URL_ZIP).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            if (conn.responseCode != 200) error("Download failed (HTTP ${conn.responseCode})")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: 41_000_000L
            var read = 0L
            val counting = object : FilterInputStream(conn.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { if (it > 0) { read += it; onProgress((read.toFloat() / total).coerceAtMost(1f)) } }
            }
            ZipInputStream(counting.buffered()).use { zip ->
                while (true) {
                    coroutineContext.ensureActive()
                    val e = zip.nextEntry ?: break
                    // Strip the top-level folder ("vosk-model-small-en-us-0.15/").
                    val rel = e.name.substringAfter('/', "")
                    if (rel.isEmpty() || rel.contains("..")) continue
                    val out = File(tmp, rel)
                    if (e.isDirectory) out.mkdirs()
                    else { out.parentFile?.mkdirs(); out.outputStream().use { copy(zip, it) } }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!File(tmp, "conf/model.conf").exists()) error("Downloaded model looks incomplete")
        target.deleteRecursively()
        target.parentFile?.mkdirs()
        if (!tmp.renameTo(target)) error("Couldn't save the model")
        vocab = null
    }

    private fun copy(input: InputStream, out: java.io.OutputStream) {
        val buf = ByteArray(64 * 1024)
        while (true) { val n = input.read(buf); if (n <= 0) break; out.write(buf, 0, n) }
    }
}
