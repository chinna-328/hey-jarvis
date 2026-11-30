package com.screentalk.ui.automation

/** What [AutomationScreen] can ask Android for. */
class AutomationRequests(
    val callsAndSms: () -> Unit,
    val callControl: () -> Unit,
    val notificationAccess: () -> Unit,
    val callerId: () -> Unit,
    val dnd: () -> Unit,
    val calendar: () -> Unit,
    val bluetooth: () -> Unit
)
