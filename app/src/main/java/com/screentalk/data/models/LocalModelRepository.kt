package com.screentalk.data.models

import com.screentalk.core.AppLog
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** The on-phone model file: where it comes from and how to check it. */
data class ModelSpec(val fileName: String, val url: String, val sizeBytes: Long, val sha256: String) {
    companion object {
        /**
         * Qwen3-0.6B (Apache-2.0), INT4 LiteRT-LM export, pinned to a Hugging Face revision so the
         * file always matches [sha256] and the runtime version in the build.
         */
        val QWEN3_0_6B = ModelSpec(
            fileName = "qwen3-0.6b-int4.litertlm",
            url = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/" +
                "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            sizeBytes = 343_490_560L,
            sha256 = "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0"
        )
    }
}

/** Where the model stands. */
sealed interface ModelState {
    data object NotInstalled : ModelState
    data class Downloading(val progress: Float) : ModelState
    data object Ready : ModelState
    data class Failed(val reason: String) : ModelState
}

/** Opens [url] from byte [from]; returns the stream and whether the server honoured the range. */
fun interface Fetcher {
    fun open(url: String, from: Long): Fetched
}

class Fetched(val stream: InputStream, val resumed: Boolean)

/**
 * Downloads, checks and deletes the offline model. Downloads resume where they stopped (HTTP
 * Range), and a file only counts as installed once its SHA-256 matches. Thread-safe.
 */
class LocalModelRepository(
    private val dir: File,
    val spec: ModelSpec = ModelSpec.QWEN3_0_6B,
    private val fetcher: Fetcher = HttpFetcher
) {
    val file: File get() = File(dir, spec.fileName)
    private val partial get() = File(dir, spec.fileName + ".part")

    private val _state = MutableStateFlow(if (file.isFile) ModelState.Ready else ModelState.NotInstalled)
    val state: StateFlow<ModelState> = _state.asStateFlow()

    val installed: Boolean get() = _state.value == ModelState.Ready

    /** Downloads (or resumes) the model; returns true when it's installed and verified. */
    suspend fun download(): Boolean = withContext(Dispatchers.IO) {
        if (installed) return@withContext true
        dir.mkdirs()
        try {
            fetchRest()
            verifyAndInstall()
        } catch (e: IOException) {
            AppLog.w("Offline model download failed", e)
            _state.value = ModelState.Failed(e.message ?: e.javaClass.simpleName)
            false
        }
    }

    private suspend fun fetchRest() {
        val have = partial.length().takeIf { partial.exists() && it < spec.sizeBytes } ?: 0L
        val fetched = fetcher.open(spec.url, have)
        val append = have > 0 && fetched.resumed
        var done = if (append) have else 0L
        _state.value = ModelState.Downloading(done.toFloat() / spec.sizeBytes)
        fetched.stream.use { input ->
            java.io.FileOutputStream(partial, append).use { out ->
                val buf = ByteArray(BUFFER)
                var lastReport = done
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (done - lastReport >= REPORT_EVERY) {
                        lastReport = done
                        _state.value = ModelState.Downloading(done.toFloat() / spec.sizeBytes)
                    }
                }
            }
        }
    }

    private fun verifyAndInstall(): Boolean {
        if (partial.length() != spec.sizeBytes || sha256(partial) != spec.sha256) {
            partial.delete() // corrupt or wrong file: start over next time
            throw IOException("Downloaded file didn't match")
        }
        if (!partial.renameTo(file)) throw IOException("Couldn't save the model")
        _state.value = ModelState.Ready
        return true
    }

    fun delete() {
        file.delete()
        partial.delete()
        _state.value = ModelState.NotInstalled
    }

    companion object {
        private const val BUFFER = 64 * 1024
        private const val REPORT_EVERY = 2L * 1024 * 1024

        fun sha256(f: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { s ->
                val buf = ByteArray(BUFFER)
                while (true) {
                    val n = s.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** HTTPS download with a Range header for resuming. */
private object HttpFetcher : Fetcher {
    private const val TIMEOUT_MS = 30_000

    override fun open(url: String, from: Long): Fetched {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.instanceFollowRedirects = true
        if (from > 0) conn.setRequestProperty("Range", "bytes=$from-")
        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) throw IOException("HTTP $code")
        return Fetched(conn.inputStream, resumed = code == HttpURLConnection.HTTP_PARTIAL)
    }
}
