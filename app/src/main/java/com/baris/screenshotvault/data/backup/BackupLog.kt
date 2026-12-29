package com.baris.screenshotvault.data.backup

import android.content.Context

/** Remembers when the last backup was made, so that Home only speaks up when one is due. */
object BackupLog {
    private const val LEAST_IMAGES = 10
    private const val DUE_AFTER_MS = 45 * 86_400_000L

    private fun store(context: Context) = context.getSharedPreferences("backup", Context.MODE_PRIVATE)

    fun last(context: Context): Long = store(context).getLong("last", 0)

    fun done(context: Context) = store(context).edit().putLong("last", System.currentTimeMillis()).apply()

    fun isDue(last: Long, images: Int, now: Long): Boolean = images >= LEAST_IMAGES && now - last > DUE_AFTER_MS
}
