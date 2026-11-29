package com.screentalk.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.screentalk.core.servicesFor

/** Finds a real speech recognizer that isn't Jarvis's own proxy. */
object RecognizerPicker {
    private val PREFERRED = listOf(
        "com.google.android.googlequicksearchbox",
        "com.google.android.tts",
        "com.google.android.as"
    )
    private const val NOT_PREFERRED = 99

    fun pick(context: Context): ComponentName? {
        val services = context.packageManager
            .servicesFor(Intent(RecognitionService.SERVICE_INTERFACE))
            .map { it.serviceInfo }
            .filter { it.packageName != context.packageName }
        val best = services.minByOrNull { PREFERRED.indexOf(it.packageName).let { i -> if (i < 0) NOT_PREFERRED else i } }
        return best?.let { ComponentName(it.packageName, it.name) }
    }

    fun create(context: Context): SpeechRecognizer? {
        pick(context)?.let { return SpeechRecognizer.createSpeechRecognizer(context, it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        }
        return null
    }
}
