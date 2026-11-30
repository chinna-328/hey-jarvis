package com.screentalk.actions

import android.content.Context
import android.content.Intent
import com.screentalk.core.activitiesFor
import com.screentalk.llm.ActionChecks

/** [ActionChecks] against the phone's real contacts and installed apps. */
class DeviceActionChecks(private val context: Context) : ActionChecks {
    private val contacts = Contacts(context)

    override fun contactExists(name: String): Boolean = contacts.lookup(name) != null

    override fun appExists(name: String): Boolean {
        val pm = context.packageManager
        val apps = pm.activitiesFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
        return NameMatcher.best(name, apps) != null
    }
}
