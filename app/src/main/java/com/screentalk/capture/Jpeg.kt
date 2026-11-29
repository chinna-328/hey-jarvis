package com.screentalk.capture

import android.graphics.Bitmap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream

/** JPEG helpers for screenshots and photos sent to the AI. */
object Jpeg {
    private const val MAX_SIDE = 1280
    private const val QUALITY = 75

    /** Downscale so the long side is at most 1280 px and encode as JPEG. */
    fun encode(src: Bitmap): ByteArray {
        val scale = MAX_SIDE.toFloat() / maxOf(src.width, src.height)
        val sized = if (scale < 1f) src.scale((src.width * scale).toInt(), (src.height * scale).toInt()) else src
        val soft = if (sized.config == Bitmap.Config.HARDWARE) sized.copy(Bitmap.Config.ARGB_8888, false) else sized
        return ByteArrayOutputStream().also { soft.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray()
    }

    /** The power-of-two sample size that brings an image of the given size close to [MAX_SIDE]. */
    fun sampleSizeFor(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= MAX_SIDE) sample *= 2
        return sample
    }
}
