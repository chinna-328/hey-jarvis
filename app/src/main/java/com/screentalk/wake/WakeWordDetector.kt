package com.screentalk.wake

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.nio.FloatBuffer
import kotlin.random.Random

/**
 * Offline "Hey Jarvis" detector: a Kotlin port of openWakeWord's streaming inference
 * (melspectrogram → speech embedding → wake-word classifier), run with ONNX Runtime.
 *
 * Feed 16 kHz mono 16-bit audio in chunks of [CHUNK] samples to [process]; it returns a score in 0..1.
 * Not thread-safe: use from one thread.
 */
class WakeWordDetector(context: Context, modelFile: String = "hey_jarvis_v0.1.onnx") : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(1) }

    private val mel = session(context, "melspectrogram.onnx")
    private val emb = session(context, "embedding_model.onnx")
    private val ww = session(context, modelFile)

    private val melIn = mel.inputNames.first()
    private val embIn = emb.inputNames.first()
    private val wwIn = ww.inputNames.first()

    /** How many embeddings the classifier looks at (16 for hey_jarvis, ≈1.3 s). */
    val featureFrames: Int = (ww.inputInfo.getValue(wwIn).info as TensorInfo).shape[1].toInt()

    private val prev = ShortArray(CONTEXT) // last 480 samples of the previous chunk
    private val melBuf = ArrayDeque<FloatArray>() // 32-bin mel frames
    private val features = ArrayDeque<FloatArray>() // 96-d embeddings
    private var muted = 0 // predictions to force to 0

    init {
        // Like openWakeWord: seed the embedding buffer from random noise, start the mel buffer at ones.
        reset()
        val rnd = Random(0)
        val noise = ShortArray(CHUNK)
        repeat(NOISE_SEED_CHUNKS) {
            for (i in noise.indices) noise[i] = rnd.nextInt(-NOISE_AMPLITUDE, NOISE_AMPLITUDE).toShort()
            updateFeatures(noise)
        }
        reset()
    }

    /** Clear audio history and ignore the next few predictions (warm-up, as in openWakeWord). */
    fun reset() {
        prev.fill(0)
        melBuf.clear()
        repeat(EMB_WINDOW) { melBuf.addLast(FloatArray(MEL_BINS) { 1f }) }
        muted = maxOf(muted, WARMUP)
    }

    /**
     * Ignore the next [chunks] predictions, so audio from before a pause (e.g. the wake word
     * itself) can't trigger again right away.
     */
    fun suppress(chunks: Int = featureFrames) {
        muted = maxOf(muted, chunks)
    }

    /** Process exactly [CHUNK] samples and return the wake-word score (0..1). */
    fun process(chunk: ShortArray): Float {
        require(chunk.size == CHUNK) { "chunk must be $CHUNK samples" }
        updateFeatures(chunk)

        val n = featureFrames
        val input = FloatArray(n * EMB_DIM)
        val start = features.size - n
        for (i in 0 until n) features[start + i].copyInto(input, i * EMB_DIM)
        val score = run(ww, wwIn, input, longArrayOf(1, n.toLong(), EMB_DIM.toLong()))[0]

        if (muted > 0) {
            muted--
            return 0f
        }
        return score
    }

    private fun updateFeatures(chunk: ShortArray) {
        // Melspectrogram over the new chunk plus 3 hops (480 samples) of context; raw int16 values as float.
        val audio = FloatArray(CONTEXT + CHUNK)
        for (i in 0 until CONTEXT) audio[i] = prev[i].toFloat()
        for (i in 0 until CHUNK) audio[CONTEXT + i] = chunk[i].toFloat()
        chunk.copyInto(prev, 0, CHUNK - CONTEXT, CHUNK)

        val spec = run(mel, melIn, audio, longArrayOf(1, audio.size.toLong()))
        val frames = spec.size / MEL_BINS
        for (f in 0 until frames) {
            melBuf.addLast(FloatArray(MEL_BINS) { b -> spec[f * MEL_BINS + b] / MEL_SCALE + MEL_OFFSET })
        }
        while (melBuf.size > MEL_MAX) melBuf.removeFirst()

        // One embedding from the newest 76 mel frames.
        val win = FloatArray(EMB_WINDOW * MEL_BINS)
        val s = melBuf.size - EMB_WINDOW
        for (i in 0 until EMB_WINDOW) melBuf[s + i].copyInto(win, i * MEL_BINS)
        val e = run(emb, embIn, win, longArrayOf(1, EMB_WINDOW.toLong(), MEL_BINS.toLong(), 1))
        features.addLast(e.copyOf(EMB_DIM))
        while (features.size > FEATURE_MAX) features.removeFirst()
    }

    private fun run(s: OrtSession, name: String, data: FloatArray, shape: LongArray): FloatArray =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape).use { t ->
            s.run(mapOf(name to t)).use { r ->
                val out = (r[0] as OnnxTensor).floatBuffer
                FloatArray(out.remaining()).also { out.get(it) }
            }
        }

    private fun session(context: Context, file: String): OrtSession =
        env.createSession(context.assets.open("wakeword/$file").use { it.readBytes() }, opts)

    override fun close() {
        mel.close()
        emb.close()
        ww.close()
        opts.close()
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK = 1280 // 80 ms
        private const val CONTEXT = 480 // 3 × 160-sample hops
        private const val MEL_BINS = 32
        private const val EMB_WINDOW = 76
        private const val EMB_DIM = 96
        private const val MEL_MAX = 970
        private const val FEATURE_MAX = 120
        private const val WARMUP = 5
        private const val NOISE_SEED_CHUNKS = 50
        private const val NOISE_AMPLITUDE = 1000

        /** openWakeWord's mel normalisation: x / 10 + 2. */
        private const val MEL_SCALE = 10f
        private const val MEL_OFFSET = 2f
    }
}
