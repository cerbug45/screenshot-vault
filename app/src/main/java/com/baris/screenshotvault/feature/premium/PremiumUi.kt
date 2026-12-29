package com.baris.screenshotvault.feature.premium

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.feature.collections.Tool

internal tailrec fun Context.activity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

@get:StringRes
val PremiumFeature.title: Int
    get() = when (this) {
        PremiumFeature.SAFE_SHARE -> R.string.share_safe
        PremiumFeature.REPORT -> R.string.report_title
        PremiumFeature.PDF -> R.string.share_pdf
        PremiumFeature.WATCH -> R.string.albums_watch
        PremiumFeature.FINANCE -> R.string.finance_title
        PremiumFeature.PRODUCTS -> R.string.products_title
        PremiumFeature.TRIPS -> R.string.trips_title
        PremiumFeature.STATISTICS -> R.string.statistics_title
    }

@get:StringRes
val PremiumFeature.text: Int
    get() = when (this) {
        PremiumFeature.SAFE_SHARE -> R.string.share_safe_text
        PremiumFeature.REPORT -> R.string.report_text
        PremiumFeature.PDF -> R.string.share_pdf_text
        PremiumFeature.WATCH -> R.string.albums_watch_text
        PremiumFeature.FINANCE -> R.string.tool_finance_text
        PremiumFeature.PRODUCTS -> R.string.tool_products_text
        PremiumFeature.TRIPS -> R.string.tool_trips_text
        PremiumFeature.STATISTICS -> R.string.tool_statistics_text
    }

@get:DrawableRes
val PremiumFeature.icon: Int
    get() = when (this) {
        PremiumFeature.SAFE_SHARE -> R.drawable.ic_shield
        PremiumFeature.REPORT -> R.drawable.ic_receipt
        PremiumFeature.PDF -> R.drawable.ic_copies
        PremiumFeature.WATCH -> R.drawable.ic_folder
        PremiumFeature.FINANCE -> R.drawable.ic_finance
        PremiumFeature.PRODUCTS -> R.drawable.ic_product
        PremiumFeature.TRIPS -> R.drawable.ic_trip
        PremiumFeature.STATISTICS -> R.drawable.ic_chart
    }

/** What a tool needs, or null for those that are free. */
val Tool.feature: PremiumFeature?
    get() = when (this) {
        Tool.FINANCE -> PremiumFeature.FINANCE
        Tool.PRODUCTS -> PremiumFeature.PRODUCTS
        Tool.TRIPS -> PremiumFeature.TRIPS
        Tool.STATISTICS -> PremiumFeature.STATISTICS
        else -> null
    }

@Composable
fun isPremium(): Boolean {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        Premium.connect(context)
        onPauseOrDispose {}
    }
    val active by Premium.active.collectAsStateWithLifecycle()
    return active
}

/** With premium, or for the day after a video. */
@Composable
fun isUnlocked(feature: PremiumFeature): Boolean {
    val open by Unlocks.until.collectAsStateWithLifecycle()
    return isPremium() || Unlocks.isOpen(feature, open)
}

/** Opens the premium screen, saying what the user was about to do. */
val LocalPremiumDoor = staticCompositionLocalOf<(PremiumFeature?) -> Unit> { {} }

/** Runs what it is given if [feature] is open, and otherwise says how to get it. */
@Composable
fun premiumGate(feature: PremiumFeature): (() -> Unit) -> Unit {
    val unlocked = isUnlocked(feature)
    val door = LocalPremiumDoor.current
    return { action -> if (unlocked) action() else door(feature) }
}

/** Shows [content], or in its place what premium is. */
@Composable
fun PremiumOnly(feature: PremiumFeature, onBack: () -> Unit, content: @Composable () -> Unit) {
    if (isUnlocked(feature)) content() else PremiumScreen(feature, onBack)
}

/** At the end of a row that needs premium. Takes no room once it is open. */
@Composable
fun PremiumMark(feature: PremiumFeature) {
    if (!isUnlocked(feature)) {
        Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.premium_locked_hint), Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
    }
}
