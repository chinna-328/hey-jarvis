package com.screentalk.ui.drawer

/** Where the side menu can take the user. */
class DrawerActions(
    val onNewChat: () -> Unit,
    val onOpenChat: (String) -> Unit,
    val onSeeAll: () -> Unit,
    val onAutomation: () -> Unit,
    val onMemory: () -> Unit,
    val onProfile: () -> Unit
)
