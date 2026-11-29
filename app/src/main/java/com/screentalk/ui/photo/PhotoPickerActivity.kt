package com.screentalk.ui.photo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Invisible helper that takes or picks a photo for the chat over other apps (services can't use
 * activity results), returns it through [launch]'s callback as a ready-to-send JPEG, and closes.
 */
class PhotoPickerActivity : ComponentActivity() {
    private val gallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { deliver(it) }
    private var cameraUri: Uri? = null
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> deliver(if (ok) cameraUri else null) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        if (intent.getBooleanExtra(EXTRA_CAMERA, false)) {
            val uri = PhotoLoader.cameraFile(this)
            cameraUri = uri
            camera.launch(uri)
        } else {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    private fun deliver(uri: Uri?) {
        callback?.invoke(uri?.let { PhotoLoader.loadJpeg(this, it) })
        callback = null
        finish()
    }

    companion object {
        private const val EXTRA_CAMERA = "camera"

        @Volatile private var callback: ((ByteArray?) -> Unit)? = null

        fun launch(context: Context, camera: Boolean, onResult: (ByteArray?) -> Unit) {
            callback = onResult
            context.startActivity(
                Intent(context, PhotoPickerActivity::class.java).putExtra(EXTRA_CAMERA, camera).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
