package com.screentalk.capture

import com.screentalk.R
import com.screentalk.core.StringResolver
import com.screentalk.data.settings.SettingsRepository
import com.screentalk.llm.ScreenSnapshot

/** Applies [PrivacyFilter] to a captured screen before it can reach the AI. */
class ScreenPrivacy(private val settings: SettingsRepository, private val strings: StringResolver) {
    /**
     * Private apps: no text and no screenshot, just a note so the AI can explain.
     * A visible password field: no screenshot. Everything else: codes and ID numbers masked.
     */
    fun protect(snap: ScreenSnapshot, passwordVisible: Boolean = false): ScreenSnapshot = when {
        PrivacyFilter.isPrivateApp(snap.packageName, settings.privateApps) ->
            ScreenSnapshot(snap.appName, strings.get(R.string.privacy_screen_hidden, snap.appName), null, snap.packageName)

        else -> ScreenSnapshot(
            snap.appName,
            PrivacyFilter.mask(snap.text),
            snap.jpeg.takeUnless { passwordVisible },
            snap.packageName
        )
    }

    fun isPrivate(pkg: String) = PrivacyFilter.isPrivateApp(pkg, settings.privateApps)
}
