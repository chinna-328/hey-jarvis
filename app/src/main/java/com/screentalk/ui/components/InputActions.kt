package com.screentalk.ui.components

/**
 * What the input bar can do; [onPickPhoto] is null where photos aren't supported.
 * [onConfirm]: the Cancel / Yes buttons before a call or text.
 */
class InputActions(
    val onSend: (String) -> Unit,
    val onMic: () -> Unit,
    val onPickPhoto: ((camera: Boolean) -> Unit)? = null,
    val onClearPhoto: () -> Unit = {},
    val onConfirm: (Boolean) -> Unit = {}
)
