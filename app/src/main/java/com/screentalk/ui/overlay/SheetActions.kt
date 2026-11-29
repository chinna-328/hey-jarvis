package com.screentalk.ui.overlay

/** Header actions of the sheet; null hides an action. */
class SheetActions(
    val onClose: () -> Unit,
    val onRescan: (() -> Unit)? = null,
    val onOpenHistory: (() -> Unit)? = null,
    val onReadAloud: (String) -> Unit = {}
)
