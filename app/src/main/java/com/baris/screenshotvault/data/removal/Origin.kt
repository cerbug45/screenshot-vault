package com.baris.screenshotvault.data.removal

import java.net.URLDecoder

/** What is behind the address of an image that is not the app's own copy. */
sealed interface Origin {
    /** An image Android's media library knows by [id]. */
    data class Media(val id: Long) : Origin

    /** A file on the device, which the media library can be asked about. */
    data object File : Origin

    /** Not on this device, or nothing the app can do anything about. */
    data object Elsewhere : Origin

    companion object {
        private const val PICKER = "com.android.providers.media.photopicker"

        /** [user] is the number of the Android user: a second one on the same phone has a media library of its own. */
        fun of(uri: String, user: Int = 0): Origin {
            if (!uri.startsWith("content://")) return Elsewhere
            val parts = uri.removePrefix("content://").substringBefore('?').split('/')
            val last = parts.last()
            return when (parts.first()) {
                "media" -> when {
                    // picker/<user>/<who has it>/media/<id>. What is only in a cloud has another name there.
                    parts.getOrNull(1).orEmpty().startsWith("picker") ->
                        if (parts.getOrNull(2) == "$user" && parts.getOrNull(3) == PICKER) media(last) else Elsewhere
                    "images" in parts || "file" in parts -> media(last)
                    else -> Elsewhere
                }
                "com.android.providers.media.documents" -> document(last, "image:")
                "com.android.providers.downloads.documents" -> document(last, "msf:")
                "com.android.externalstorage.documents" -> File
                else -> Elsewhere
            }
        }

        private fun media(id: String): Origin = id.toLongOrNull()?.let(::Media) ?: Elsewhere

        private fun document(id: String, prefix: String): Origin {
            val name = URLDecoder.decode(id, "UTF-8")
            return if (name.startsWith(prefix)) media(name.removePrefix(prefix)) else File
        }
    }
}
