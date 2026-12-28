package com.baris.screenshotvault.feature.premium

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.BorderStroke
import com.baris.screenshotvault.feature.collections.Tool
import com.baris.screenshotvault.core.designsystem.premiumBorder
import androidx.compose.ui.Alignment
import androidx.compose.runtime.key
import androidx.compose.material3.OutlinedCard
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

private tailrec fun Context.activity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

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

val PremiumTools = setOf(Tool.FINANCE, Tool.PRODUCTS, Tool.TRIPS, Tool.STATISTICS)

/** A way in that was not locked on the screen before ends here; a code is only asked for in Settings. */
@Composable
fun PremiumOnly(onBack: () -> Unit, content: @Composable () -> Unit) {
    if (isPremium()) return content()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.premium_title), onBack)
        Column(Modifier.fillMaxWidth().padding(ScreenEdge), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Icon(painterResource(R.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.premium_locked_hint))
        }
    }
}

/** Store plans, as small as they can be while the terms stay in sight. */
@Composable
fun Plans() {
    val context = LocalContext.current
    val premium = isPremium()
    val plans by Premium.plans.collectAsStateWithLifecycle()
    if (premium && Premium.subscribed(context)) {
        Text(stringResource(R.string.premium_subscribed), color = MaterialTheme.colorScheme.primary)
    } else if (plans.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            plans.forEach { plan ->
                val label = if (plan.id == "yearly") R.string.plan_yearly else R.string.plan_monthly
                Button({ context.activity()?.let { Premium.buy(it, plan) } }, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(label, plan.price), textAlign = TextAlign.Center)
                }
            }
        }
        val month = plans.firstOrNull { it.id == "monthly" }?.micros ?: 0
        val year = plans.firstOrNull { it.id == "yearly" }?.micros ?: 0
        if (year in 1 until month * 12) {
            Text(stringResource(R.string.plan_save, (100 - year * 100 / (month * 12)).toInt()), color = MaterialTheme.colorScheme.primary)
        }
        Text(stringResource(R.string.plan_terms), style = MaterialTheme.typography.bodySmall)
    }
}

/** Asks for consent where the law wants it, and only then loads an ad. Premium sees neither. */
@Composable
fun AdBanner(modifier: Modifier = Modifier) {
    if (isPremium()) return
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val activity = context.activity() ?: return@LaunchedEffect
        val consent = UserMessagingPlatform.getConsentInformation(context)
        fun start() {
            if (!consent.canRequestAds()) return
            MobileAds.initialize(context)
            ready = true
        }
        consent.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            { UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { start() } },
            { start() },
        )
        start()
    }
    if (!ready) return
    // The ad is as wide as the inside of the card: screen edges and the card's padding are taken off.
    val width = LocalConfiguration.current.screenWidthDp - 48
    val view = remember(width) {
        AdView(context).apply {
            adUnitId = BuildConfig.ADMOB_BANNER_ID
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, width))
            loadAd(AdRequest.Builder().build())
        }
    }
    DisposableEffect(view) { onDispose { view.destroy() } }
    val rim = Brush.linearGradient(listOf(Color(0xB38B5CF6), Color(0x8022D3EE)))
    OutlinedCard(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, rim)) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)) {
            Text(
                stringResource(R.string.ad_label),
                Modifier.padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            key(view) { AndroidView({ view }, Modifier.align(Alignment.CenterHorizontally)) }
        }
    }
}

@Composable
fun AdPrivacyRow() {
    val context = LocalContext.current
    val required = UserMessagingPlatform.getConsentInformation(context).privacyOptionsRequirementStatus ==
        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    if (required) {
        GroupRow(
            stringResource(R.string.privacy_ads_choices),
            Modifier.clickable { context.activity()?.let { UserMessagingPlatform.showPrivacyOptionsForm(it) {} } },
        )
    }
}
