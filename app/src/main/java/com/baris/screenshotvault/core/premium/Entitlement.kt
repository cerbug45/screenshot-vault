package com.baris.screenshotvault.core.premium

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Premium time that a code has given, as signed by our server (worker/entitlement.js). What an app has stored can be edited on
 * a device that its owner has opened up; a signature cannot be made there.
 *
 * It looks like "payload.signature", both Base64url, and the payload like "sv1:account:until:issued", in seconds.
 */
data class Entitlement(val account: String, val until: Long, val issued: Long) {
    /** [latest] is the latest time this device has shown before: setting the clock back must not make premium last longer. */
    fun isRunning(now: Long, latest: Long): Boolean = until > maxOf(now, latest)

    companion object {
        private const val VERSION = "sv1"

        /** Null unless it was signed with the key that belongs to [key], an RSA key as the Worker's instructions make it. */
        fun read(key: String, token: String?): Entitlement? {
            val (payload, signature) = token.orEmpty().split('.').takeIf { it.size == 2 } ?: return null
            return try {
                val signed = Base64.getUrlDecoder().decode(payload)
                val public = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(key.trim())))
                val isGenuine = Signature.getInstance("SHA256withRSA").run {
                    initVerify(public)
                    update(signed)
                    verify(Base64.getUrlDecoder().decode(signature))
                }
                if (!isGenuine) return null
                val parts = String(signed, Charsets.UTF_8).split(':')
                if (parts.size != 4 || parts[0] != VERSION || parts[1].isEmpty()) return null
                Entitlement(parts[1], parts[2].toLongOrNull() ?: return null, parts[3].toLongOrNull() ?: return null)
            } catch (_: GeneralSecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
