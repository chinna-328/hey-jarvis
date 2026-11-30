package com.screentalk.calls

import android.telecom.Call
import android.telecom.CallScreeningService
import com.screentalk.appContainer
import com.screentalk.automation.CallDecision

/**
 * Bound by Android for incoming calls once Jarvis is the caller ID & spam app. While a mode is on,
 * it rejects calls and texts back (see [CallAssistant.screen]); otherwise every call rings.
 */
class JarvisCallScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val incoming = details.callDirection == Call.Details.DIRECTION_INCOMING
        val number = details.handle?.schemeSpecificPart.orEmpty()
        val decision = if (incoming) appContainer.calls.screen(number) else CallDecision.RING
        val reject = decision != CallDecision.RING
        respondToCall(
            details,
            CallResponse.Builder()
                .setDisallowCall(reject)
                .setRejectCall(reject)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build()
        )
    }
}
