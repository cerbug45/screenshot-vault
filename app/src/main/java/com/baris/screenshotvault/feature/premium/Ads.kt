package com.baris.screenshotvault.feature.premium

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.premium.AdPlacement
import com.baris.screenshotvault.core.premium.AdPolicy
import com.baris.screenshotvault.core.premium.AdSituation
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.data.importing.ImportState
import com.baris.screenshotvault.domain.repository.LibraryRepository
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * What all ads share: consent is asked for once per start and only where the law wants it, and the library starts after
 * that. Nothing in here runs before a screen is about to show an ad, see [AdPolicy].
 */
object Ads {
    private val state = MutableStateFlow(false)
    val ready = state.asStateFlow()
    private var asked = false

    /** [then] runs on the main thread, with whether ads may be asked for. */
    fun prepare(activity: Activity, then: (Boolean) -> Unit = {}) {
        val consent = UserMessagingPlatform.getConsentInformation(activity)
        fun start() {
            if (consent.canRequestAds() && !state.value) {
                MobileAds.setRequestConfiguration(
                    RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG).build(),
                )
                val app = activity.applicationContext
                // Reads files, so not on the main thread.
                Thread { MobileAds.initialize(app) }.start()
            }
            state.value = consent.canRequestAds()
            then(state.value)
        }
        if (asked) return start()
        asked = true
        consent.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            { UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { start() } },
            {
                // Without a connection the earlier answer counts, and it is asked again the next time.
                asked = false
                start()
            },
        )
    }

    /** Shows a video the user has asked for, unless it is no longer [isWanted] once it has arrived. */
    fun showReward(activity: Activity, isWanted: () -> Boolean, onEnd: (Outcome) -> Unit) {
        if (BuildConfig.ADMOB_REWARDED_ID.isEmpty()) return onEnd(Outcome.UNAVAILABLE)
        prepare(activity) { allowed ->
            if (!allowed) return@prepare onEnd(Outcome.UNAVAILABLE)
            RewardedAd.load(activity, BuildConfig.ADMOB_REWARDED_ID, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                override fun onAdFailedToLoad(error: LoadAdError) = onEnd(Outcome.UNAVAILABLE)

                override fun onAdLoaded(ad: RewardedAd) {
                    if (!isWanted() || activity.isDestroyed || activity.isFinishing) return
                    var earned = false
                    ad.fullScreenContentCallback = object : com.google.android.gms.ads.FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() = onEnd(if (earned) Outcome.EARNED else Outcome.STOPPED)
                        override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) = onEnd(Outcome.UNAVAILABLE)
                    }
                    ad.show(activity) { earned = true }
                }
            })
        }
    }

    enum class Outcome { EARNED, STOPPED, UNAVAILABLE }
}

/** One ad and what is known of it. */
private class Kept(val view: AdView, val width: Int) {
    var askedAt: Long? = null
    var failed = false
    var shown by mutableStateOf(false)
}

/** Keeps the ad of each place while the app is open, so that going back and forth does not ask for a new one every time. */
class AdShelf {
    private val kept = mutableMapOf<AdPlacement, Kept>()

    internal fun view(activity: Context, placement: AdPlacement, width: Int): AdView = get(activity, placement, width).view

    internal fun isShown(placement: AdPlacement) = kept[placement]?.shown == true

    private fun get(activity: Context, placement: AdPlacement, width: Int): Kept {
        kept[placement]?.let { if (it.width == width) return it.also(::ask) else it.view.destroy() }
        val view = AdView(activity).apply {
            adUnitId = BuildConfig.ADMOB_BANNER_ID
            setAdSize(AdSize.getInlineAdaptiveBannerAdSize(width, MAX_HEIGHT))
        }
        return Kept(view, width).also { new ->
            view.adListener = object : AdListener() {
                override fun onAdLoaded() { new.failed = false; new.shown = true }
                override fun onAdFailedToLoad(error: LoadAdError) { new.failed = true }
            }
            kept[placement] = new
            ask(new)
        }
    }

    private fun ask(ad: Kept) {
        val now = System.currentTimeMillis()
        if (!AdPolicy.asksAgain(ad.askedAt, ad.failed, now)) return
        ad.askedAt = now
        ad.view.loadAd(AdRequest.Builder().build())
    }

    fun clear() {
        kept.values.forEach { it.view.destroy() }
        kept.clear()
    }

    private companion object {
        const val MAX_HEIGHT = 100
    }
}

private val LocalAdShelf = staticCompositionLocalOf<AdShelf?> { null }

/** Around all screens, so that ads outlive the single one. */
@Composable
fun WithAds(content: @Composable () -> Unit) {
    val shelf = remember { AdShelf() }
    DisposableEffect(shelf) { onDispose(shelf::clear) }
    CompositionLocalProvider(LocalAdShelf provides shelf, content = content)
}

@HiltViewModel
class AdViewModel @Inject constructor(library: LibraryRepository, imports: ImportManager, @ApplicationContext context: Context) : ViewModel() {
    private val since = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime

    /** Null until the database has answered. Whether there is premium is for the screen to add. */
    val situation = combine(library.observeStats(), imports.state) { stats, state ->
        AdSituation(false, since, System.currentTimeMillis(), stats.total, state is ImportState.Running || state is ImportState.Paused)
    }.catch { }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Takes no room until an ad is there. It belongs at the end of a screen, where its coming moves nothing else. */
@Composable
fun AdBanner(placement: AdPlacement, modifier: Modifier = Modifier, viewModel: AdViewModel = hiltViewModel()) {
    val shelf = LocalAdShelf.current ?: return
    val premium = isPremium()
    val situation by viewModel.situation.collectAsStateWithLifecycle()
    val current = situation?.copy(isPremium = premium) ?: return
    if (BuildConfig.ADMOB_BANNER_ID.isEmpty() || !AdPolicy.showsBanner(current)) return
    val context = LocalContext.current
    val ready by Ads.ready.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { context.activity()?.let { Ads.prepare(it) } }
    if (!ready) return

    // As wide as the inside of the card: the edges of the screen and the padding are taken off.
    val width = LocalConfiguration.current.screenWidthDp - 48
    val view = remember(placement, width) { shelf.view(context, placement, width) }
    DisposableEffect(view) {
        view.resume()
        onDispose { view.pause() }
    }
    if (!shelf.isShown(placement)) return
    OutlinedCard(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)) {
            Text(
                stringResource(R.string.ad_label), Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
            )
            key(view) {
                AndroidView(
                    // The screen it was on before may still be fading out with it.
                    { view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                    Modifier.align(Alignment.CenterHorizontally), onRelease = { (it.parent as? ViewGroup)?.removeView(it) },
                )
            }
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
            R.drawable.ic_eye,
        ) { Chevron() }
    }
}
