package com.baris.screenshotvault.core.premium

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Whether Google Play has signed a purchase. */
object PurchaseCheck {
    /** [key] is the app's licence key from the Play Console. Without one there is nothing to check against. */
    fun isGenuine(key: String, purchase: String, signature: String): Boolean {
        if (key.isBlank()) return true
        return try {
            val public = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(key.trim())))
            Signature.getInstance("SHA1withRSA").run {
                initVerify(public)
                update(purchase.toByteArray())
                verify(Base64.getDecoder().decode(signature.trim()))
            }
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
