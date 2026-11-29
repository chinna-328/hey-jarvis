package com.screentalk.conversation

import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Runs work on the UI thread (replaced by an immediate runner in tests). */
fun interface MainThread {
    fun post(block: () -> Unit)
}

/** Android main looper. */
object AndroidMainThread : MainThread {
    private val handler = Handler(Looper.getMainLooper())

    override fun post(block: () -> Unit) {
        handler.post(block)
    }
}

/** Makes small preview images from JPEG bytes (replaced in tests). */
fun interface ImageDecoder {
    /** Decodes at 1/[sample] size; null if the bytes aren't an image. */
    fun thumbnail(jpeg: ByteArray, sample: Int): ImageBitmap?
}

object AndroidImageDecoder : ImageDecoder {
    override fun thumbnail(jpeg: ByteArray, sample: Int): ImageBitmap? =
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?.asImageBitmap()
}
