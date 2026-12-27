package com.baris.screenshotvault.data.backup

import android.system.ErrnoException
import android.system.OsConstants
import androidx.sqlite.SQLiteException
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ImportError
import java.io.IOException

/** SQLITE_FULL, as the SQLite driver words it. */
private val SQLITE_FULL = Regex("^Error code: 13(\\D|$)")

/**
 * True only if the failure itself, or one of its causes, says that storage ran out. The free space at the time of
 * asking is not looked at: the half-written files may be gone by then, and a full disk does not explain every error.
 */
internal fun Throwable.isDiskFull(): Boolean = generateSequence(this) { it.cause }.take(8).any { error ->
    val message = error.message.orEmpty()
    when (error) {
        is ErrnoException -> error.errno == OsConstants.ENOSPC
        is ImageStoreException -> error.error == ImportError.NO_SPACE
        is SQLiteException -> SQLITE_FULL.containsMatchIn(message)
        is IOException -> "ENOSPC" in message || "No space left on device" in message
        else -> false
    }
}
