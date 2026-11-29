package com.screentalk.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import com.screentalk.R

/** Long-press [content] for Copy, Share and (when [onReadAloud] is set) Read aloud. */
@Composable
fun MessageMenuBox(text: String, onReadAloud: ((String) -> Unit)?, content: @Composable (Modifier) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    Box {
        content(
            Modifier.combinedClickable(onClick = {}, onLongClick = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                open = true
            })
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_copy)) },
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                onClick = {
                    open = false
                    copy(context, text)
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_share)) },
                leadingIcon = { Icon(Icons.Outlined.Share, null) },
                onClick = {
                    open = false
                    share(context, text)
                }
            )
            if (onReadAloud != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_read_aloud)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.VolumeUp, null) },
                    onClick = {
                        open = false
                        onReadAloud(text)
                    }
                )
            }
        }
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.action_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
