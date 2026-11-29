package com.screentalk.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.screentalk.ScreenCapture
import java.io.File

/**
 * Invisible helper that takes or picks a photo for the chat over other apps (services can't use
 * activity results), returns it through [callback] as a ready-to-send JPEG, and closes.
 */
class PhotoPickerActivity : ComponentActivity() {
    private val gallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { deliver(it) }
    private var cameraUri: Uri? = null
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> deliver(if (ok) cameraUri else null) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        if (intent.getBooleanExtra(EXTRA_CAMERA, false)) {
            cameraUri = cameraFile(this)
            camera.launch(cameraUri!!)
        } else {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    private fun deliver(uri: Uri?) {
        val jpeg = uri?.let { loadJpeg(this, it) }
        callback?.invoke(jpeg)
        callback = null
        finish()
    }

    companion object {
        private const val EXTRA_CAMERA = "camera"
        @Volatile private var callback: ((ByteArray?) -> Unit)? = null

        fun launch(context: Context, camera: Boolean, onResult: (ByteArray?) -> Unit) {
            callback = onResult
            context.startActivity(
                Intent(context, PhotoPickerActivity::class.java).putExtra(EXTRA_CAMERA, camera)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        /** A content:// file the camera app can write the photo to. */
        fun cameraFile(context: Context): Uri {
            val f = File(context.cacheDir, "photos/camera.jpg").apply { parentFile?.mkdirs(); delete() }
            return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        }

        /** Decode (downsampled) and re-encode as a ≤1280 px JPEG. */
        fun loadJpeg(context: Context, uri: Uri): ByteArray? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1280) sample *= 2
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            ScreenCapture.toJpeg(bmp)
        }.getOrNull()
    }
}
