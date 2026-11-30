package com.screentalk.llm

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LiteRtLmJniException
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.screentalk.core.AppLog
import com.screentalk.data.models.LocalModelRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A small model on the phone that completes one short prompt. Null when it isn't available. */
fun interface IntentModel {
    suspend fun complete(system: String, user: String): String?
}

/**
 * The offline model through Google's LiteRT-LM, on the CPU. Loaded when first needed (or by
 * [warmUp] when the wake word is heard) and unloaded after [IDLE_MS] to give the memory back.
 */
class LiteRtModel(private val models: LocalModelRepository, private val cacheDir: File) : IntentModel {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private var engine: Engine? = null
    private var unload: Job? = null

    /** Start loading in the background so the first command doesn't wait for it. */
    fun warmUp() {
        if (models.installed) scope.launch { lock.withLock { loaded() } }
    }

    /**
     * Runs in the model's own scope, so a caller that stops waiting (a time limit) doesn't leave
     * the native call half done; the next request simply waits for the lock.
     */
    override suspend fun complete(system: String, user: String): String? {
        if (!models.installed) return null
        return scope.async { run(system, user) }.await()
    }

    private suspend fun run(system: String, user: String): String? = withContext(Dispatchers.Default) {
        lock.withLock {
            try {
                val e = loaded() ?: return@withLock null
                val config = ConversationConfig(
                    systemInstruction = Contents.of(system),
                    samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0),
                    maxOutputToken = MAX_OUTPUT_TOKENS,
                    thinkingConfig = ThinkingConfig(enableThinking = false)
                )
                e.createConversation(config).use { c ->
                    c.sendMessage(user).contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                }
            } catch (ex: LiteRtLmJniException) {
                AppLog.w("Offline model failed", ex)
                null
            } finally {
                scheduleUnload()
            }
        }
    }

    /** The engine, loading it if needed (call with [lock] held). */
    private fun loaded(): Engine? = engine ?: try {
        val started = System.currentTimeMillis()
        Engine(
            EngineConfig(
                modelPath = models.file.absolutePath,
                backend = Backend.CPU(),
                maxNumTokens = MAX_TOKENS,
                cacheDir = cacheDir.absolutePath
            )
        )
            .also {
                it.initialize()
                engine = it
                AppLog.i("Offline model loaded in ${System.currentTimeMillis() - started} ms")
            }
    } catch (ex: LiteRtLmJniException) {
        AppLog.w("Offline model couldn't load", ex)
        null
    }

    private fun scheduleUnload() {
        unload?.cancel()
        unload = scope.launch {
            delay(IDLE_MS)
            lock.withLock {
                engine?.close()
                engine = null
            }
        }
    }

    private companion object {
        const val MAX_TOKENS = 1024
        const val MAX_OUTPUT_TOKENS = 96
        const val IDLE_MS = 5 * 60_000L
    }
}
