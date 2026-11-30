package com.screentalk.data.retention

import com.screentalk.core.AppLog
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.settings.SettingsRepository
import java.util.concurrent.TimeUnit

/** Auto-delete: removes chats (and their photos) older than the user's chosen number of days. */
class Retention(private val settings: SettingsRepository, private val chats: ChatRepository) {
    /** Extra stores to prune (e.g. the activity log); each gets the cutoff time in ms. */
    private val others = mutableListOf<(Long) -> Int>()

    fun register(prune: (cutoffMs: Long) -> Int) {
        others += prune
    }

    /** Deletes everything older than the setting allows. Returns how many items were removed. */
    fun run(nowMs: Long = System.currentTimeMillis()): Int {
        val cutoff = cutoff(nowMs, settings.retentionDays) ?: return 0
        val removed = chats.deleteOlderThan(cutoff) + others.sumOf { it(cutoff) }
        if (removed > 0) AppLog.i("Auto-delete removed $removed items")
        return removed
    }

    companion object {
        /** Items last updated before this time are deleted; null when [days] is 0 (keep forever). */
        fun cutoff(nowMs: Long, days: Int): Long? = if (days <= 0) null else nowMs - TimeUnit.DAYS.toMillis(days.toLong())
    }
}
