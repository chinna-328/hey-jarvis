package com.screentalk.core

import android.util.Log
import com.screentalk.BuildConfig

/**
 * App-wide logging. Debug messages are dropped in release builds.
 * Never log API keys, screen contents or what the user said.
 */
object AppLog {
    private const val TAG = "Jarvis"

    fun d(message: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, message)
    }

    fun i(message: String) {
        Log.i(TAG, message)
    }

    fun w(message: String, error: Throwable? = null) {
        Log.w(TAG, message, error)
    }

    fun e(message: String, error: Throwable? = null) {
        Log.e(TAG, message, error)
    }
}
