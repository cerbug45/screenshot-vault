package com.baris.screenshotvault.core.security

import javax.crypto.Cipher

/** Lets a fingerprint or face release a key. Device PIN and pattern are not accepted here. */
interface BiometricGate {
    fun isAvailable(): Boolean

    /** [onResult] gets the released cipher, or null if the person cancelled or was not recognised. */
    fun release(cipher: Cipher, title: String, onResult: (Cipher?) -> Unit)
}
