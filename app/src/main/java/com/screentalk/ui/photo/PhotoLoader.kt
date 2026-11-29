package com.screentalk.ui.photo

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import com.screentalk.capture.Jpeg
import com.screentalk.core.AppLog
import java.io.File
import java.io.IOException

/** Turns a picked or captured photo into a JPEG that's ready to send. */
object PhotoLoader {
    /** A content:// file the camera app can write the photo to. */
    fun cameraFile(context: Context): Uri {
        val f = File(context.cacheDir, "photos/camera.jpg").apply {
            parentFile?.mkdirs()
            delete()
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }

    /** Decode (downsampled) and re-encode as a ≤1280 px JPEG; null if it isn't a readable image. */
    fun loadJpeg(context: Context, uri: Uri): ByteArray? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = Jpeg.sampleSizeFor(bounds.outWidth, bounds.outHeight)
        context.contentResolver.openInputStream(uri)
            ?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?.let(Jpeg::encode)
    } catch (e: IOException) {
        AppLog.w("Couldn't read photo", e)
        null
    } catch (e: SecurityException) {
        AppLog.w("No access to photo", e)
        null
    }
}
