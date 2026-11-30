package com.screentalk.wake

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/** Feeds text-to-speech audio through the detector: "Hey Jarvis" must fire, other phrases must not. */
@RunWith(AndroidJUnit4::class)
class WakeWordDetectorTest {

    @Test
    fun heyJarvisTriggers() {
        val best = (0 until 3).maxOf { maxScore(speech("Hey Jarvis", rate = 0.9f + it * 0.1f)) }
        Log.i(TAG, "hey jarvis max=$best")
        assertTrue("expected wake word to fire, max score $best", best >= 0.5f)
    }

    @Test
    fun otherSpeechDoesNotTrigger() {
        for (phrase in listOf("Good morning everyone", "What is on my screen", "Hey Siri", "Harvest time")) {
            val s = maxScore(speech(phrase))
            Log.i(TAG, "'$phrase' max=$s")
            assertTrue("'$phrase' falsely triggered with $s", s < 0.5f)
        }
    }

    @Test
    fun presetWakeWordsTriggerTheirOwnModel() {
        for ((phrase, model) in listOf("Alexa" to "alexa_v0.1.onnx", "Hey Mycroft" to "hey_mycroft_v0.1.onnx")) {
            val best = (0 until 3).maxOf { maxScore(speech(phrase, rate = 0.9f + it * 0.1f), model) }
            val other = maxScore(speech("Good morning everyone"), model)
            Log.i(TAG, "'$phrase' on $model max=$best, other=$other")
            assertTrue("'$phrase' should fire $model, max $best", best >= 0.5f)
            assertTrue("'Good morning' falsely fired $model with $other", other < 0.5f)
        }
    }

    @Test
    fun customPhraseWithVosk() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        if (!VoskModel.isReady(ctx)) kotlinx.coroutines.runBlocking { VoskModel.download(ctx) {} }
        assertTrue(VoskModel.unknownWords(ctx, "hey friday").isEmpty())
        fun fires(audio: ShortArray): Boolean = VoskPhraseDetector(VoskModel.dir(ctx), "hey friday").use { d ->
            val padded = ShortArray(16_000) + audio + ShortArray(24_000)
            var hit = false
            var i = 0
            while (i + WakeWordDetector.CHUNK <= padded.size) {
                if (d.hears(padded.copyOfRange(i, i + WakeWordDetector.CHUNK))) hit = true
                i += WakeWordDetector.CHUNK
            }
            hit
        }
        val yes = (0 until 3).any { fires(speech("Hey Friday", rate = 0.85f + it * 0.1f)) }
        val no = fires(speech("Good morning everyone"))
        Log.i(TAG, "vosk 'hey friday' fired=$yes, 'good morning' fired=$no")
        assertTrue("custom phrase should fire", yes)
        assertTrue("other speech should not fire", !no)
    }

    /** The full pipeline (gain + smoothed trigger) hears a quiet "Hey Jarvis" the first time. */
    @Test
    fun quietHeyJarvisFiresFirstTime() {
        for (volume in listOf(1f, QUIET)) {
            val audio = scaled(speech("Hey Jarvis"), volume)
            val plain = maxScore(audio)
            val fired = presetFires(audio)
            Log.i(TAG, "volume $volume: plain max=$plain, pipeline fired=$fired")
            assertTrue("'Hey Jarvis' at volume $volume should fire on the first try", fired)
        }
    }

    @Test
    fun pipelineIgnoresOtherSpeechAtAnyVolume() {
        for (phrase in listOf("Good morning everyone", "What is on my screen", "Hey Siri", "Harvest time", "Hey there Jarvis is a name")) {
            for (volume in listOf(1f, QUIET)) {
                val fired = presetFires(scaled(speech(phrase), volume))
                Log.i(TAG, "'$phrase' at $volume fired=$fired")
                if (phrase.startsWith("Hey there")) continue // contains the name; only logged
                assertTrue("'$phrase' at $volume falsely fired", !fired)
            }
        }
    }

    @Test
    fun silenceDoesNotTrigger() {
        val s = maxScore(ShortArray(16_000 * 3))
        Log.i(TAG, "silence max=$s")
        assertTrue(s < 0.1f)
    }

    private fun scaled(audio: ShortArray, volume: Float) = ShortArray(audio.size) { (audio[it] * volume).toInt().toShort() }

    /** Runs [audio] through [PresetDetector] as the listener does; true if it fired. */
    private fun presetFires(audio: ShortArray): Boolean {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PresetDetector(WakeWordDetector(ctx), threshold = 0.5f).use { d ->
            val padded = ShortArray(16_000) + audio + ShortArray(16_000)
            var fired = false
            var i = 0
            while (i + WakeWordDetector.CHUNK <= padded.size) {
                if (d.hears(padded.copyOfRange(i, i + WakeWordDetector.CHUNK))) fired = true
                i += WakeWordDetector.CHUNK
            }
            return fired
        }
    }

    private fun maxScore(audio: ShortArray, model: String = "hey_jarvis_v0.1.onnx"): Float {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        WakeWordDetector(ctx, model).use { d ->
            // 1 s of silence first to get past warm-up, then the audio, then 1 s of silence.
            val padded = ShortArray(16_000) + audio + ShortArray(16_000)
            var max = 0f
            var i = 0
            while (i + WakeWordDetector.CHUNK <= padded.size) {
                max = maxOf(max, d.process(padded.copyOfRange(i, i + WakeWordDetector.CHUNK)))
                i += WakeWordDetector.CHUNK
            }
            return max
        }
    }

    /** Synthesize [text] to 16 kHz mono PCM with the device's TTS engine. */
    private fun speech(text: String, rate: Float = 1f): ShortArray {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val out = File(ctx.cacheDir, "tts_${text.hashCode()}_$rate.wav")
        val done = CountDownLatch(1)
        tts.setSpeechRate(rate)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = done.countDown()

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = done.countDown()
        })
        tts.synthesizeToFile(text, null, out, "u")
        assertTrue("TTS timed out", done.await(30, TimeUnit.SECONDS))
        return readWavAs16k(out.readBytes())
    }

    private fun readWavAs16k(bytes: ByteArray): ShortArray {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var rate = 0
        var channels = 1
        var data: ShortArray? = null
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = b.getInt(pos + 4)
            if (id == "fmt ") {
                channels = b.getShort(pos + 10).toInt()
                rate = b.getInt(pos + 12)
            } else if (id == "data") {
                val n = minOf(size, bytes.size - pos - 8) / 2
                data = ShortArray(n) { b.getShort(pos + 8 + it * 2) }
                break
            }
            pos += 8 + size + (size and 1)
        }
        var pcm = requireNotNull(data) { "no data chunk" }
        if (channels == 2) pcm = ShortArray(pcm.size / 2) { ((pcm[2 * it] + pcm[2 * it + 1]) / 2).toShort() }
        if (rate == 16_000) return pcm
        // Linear resample to 16 kHz.
        val outLen = (pcm.size.toLong() * 16_000 / rate).toInt()
        return ShortArray(outLen) { i ->
            val src = i.toDouble() * rate / 16_000
            val j = src.toInt().coerceAtMost(pcm.size - 2)
            val f = src - j
            (pcm[j] * (1 - f) + pcm[j + 1] * f).toInt().toShort()
        }
    }

    companion object {
        private const val TAG = "WakeWordTest"
        private const val QUIET = 0.25f // −12 dB
        private lateinit var tts: TextToSpeech

        @JvmStatic
        @BeforeClass
        fun setUp() {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            val ready = CountDownLatch(1)
            var ok = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                tts = TextToSpeech(ctx) {
                    ok = it == TextToSpeech.SUCCESS
                    ready.countDown()
                }
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS) && ok)
            tts.language = Locale.US
        }

        @JvmStatic
        @AfterClass
        fun tearDown() = tts.shutdown()
    }
}
