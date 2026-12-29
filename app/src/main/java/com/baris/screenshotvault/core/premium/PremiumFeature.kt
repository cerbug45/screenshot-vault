package com.baris.screenshotvault.core.premium

/** What premium adds, in the order it is presented. Stored by name: never rename. */
enum class PremiumFeature { SAFE_SHARE, REPORT, PDF, WATCH, FINANCE, PRODUCTS, TRIPS, STATISTICS }

/** Whether something may be used right now. */
fun interface Entitlements {
    fun has(feature: PremiumFeature): Boolean
}
