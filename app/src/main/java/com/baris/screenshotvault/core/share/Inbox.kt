package com.baris.screenshotvault.core.share

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** What another app hands over when the user shares images with this one. */
object Inbox {
    /** More than anyone picks by hand. Whole folders are added with the folder import. */
    const val MOST = 500

    fun of(intent: Intent, own: String): List<String> {
        val given = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filterNotNull()
            else -> emptyList()
        }
        return accepted(given.map { it.toString() }, own)
    }

    /**
     * Only what another app gives out through a provider of its own. This app may read its own files, so an address that leads
     * there would let the sender have a private file, such as the database, taken for an image. [own] is this app's id.
     */
    internal fun accepted(uris: List<String>, own: String): List<String> = uris.filter { uri ->
        val authority = uri.substringAfter(SCHEME, "").substringBefore('/').substringAfterLast('@')
        uri.startsWith(SCHEME) && authority.isNotEmpty() && authority != own && !authority.startsWith("$own.")
    }.distinct().take(MOST)

    private const val SCHEME = "content://"
}
