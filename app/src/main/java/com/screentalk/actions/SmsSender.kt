package com.screentalk.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager

/** Sends SMS directly (needs SEND_SMS), splitting long texts into parts. */
internal class SmsSender(private val context: Context) {
    val allowed: Boolean
        get() = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** Throws [SecurityException] without permission, [IllegalArgumentException] for a bad number. */
    fun send(number: String, text: String) {
        val sms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        } ?: throw IllegalArgumentException("No SMS on this device")
        val parts = sms.divideMessage(text)
        if (parts.size >
            1
        ) {
            sms.sendMultipartTextMessage(number, null, parts, null, null)
        } else {
            sms.sendTextMessage(number, null, text, null, null)
        }
    }
}
