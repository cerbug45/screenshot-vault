package com.baris.screenshotvault.data.ocr

import javax.inject.Inject
import javax.inject.Singleton

/** The image the user is looking at. If its text is still to be read, it goes before all others. */
@Singleton
class ReadFirst @Inject constructor() {
    @Volatile
    var id: Long? = null
}
