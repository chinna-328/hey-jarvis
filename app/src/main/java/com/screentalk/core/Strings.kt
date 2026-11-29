package com.screentalk.core

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** Looks up user-facing text, so non-UI classes stay testable without Android resources. */
interface StringResolver {
    fun get(@StringRes id: Int, vararg args: Any): String

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String
}

/** [StringResolver] backed by the app's string resources. */
class AndroidStrings(context: Context) : StringResolver {
    private val res = context.applicationContext.resources

    override fun get(id: Int, vararg args: Any): String = res.getString(id, *args)

    override fun plural(id: Int, count: Int, vararg args: Any): String = res.getQuantityString(id, count, *args)
}
