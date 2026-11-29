package com.screentalk.core

import android.content.Context

/** Converts density-independent pixels to physical pixels. */
fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
