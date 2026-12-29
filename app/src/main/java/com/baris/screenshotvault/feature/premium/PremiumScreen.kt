package com.baris.screenshotvault.feature.premium

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.premium.PremiumFeature
import java.text.DateFormat
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val PRIVACY_URL = "https://github.com/cerbug45/screenshot-vault/blob/main/PRIVACY.md"
private const val SUBSCRIPTION_URL = "https://play.google.com/store/account/subscriptions?sku=premium&package="

/** Everything about premium in one place. [wanted] is what the user was about to use when it turned out to be locked. */
@Composable
fun PremiumScreen(wanted: PremiumFeature?, onBack: () -> Unit) {
    val premium = isPremium()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.premium_title), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Headline(wanted, premium)
            if (!premium) {
                Plans()
                if (wanted != null) DayPass(wanted)
            }
            Group {
                PremiumFeature.entries.sortedByDescending { it == wanted }.forEach {
                    GroupRow(stringResource(it.title), icon = it.icon, text = stringResource(it.text))
                }
                GroupRow(stringResource(R.string.premium_no_ads), icon = R.drawable.ic_hide, text = stringResource(R.string.premium_no_ads_text))
            }
            Group {
                CodeRow()
                Restore()
                if (Premium.subscribed(context)) {
                    GroupRow(stringResource(R.string.premium_manage), Modifier.clickable { context.openLink(SUBSCRIPTION_URL + context.packageName) }, R.drawable.ic_settings) { Chevron() }
                }
                GroupRow(stringResource(R.string.privacy_policy), Modifier.clickable { context.openLink(PRIVACY_URL) }, R.drawable.ic_info) { Chevron() }
            }
            Account()
        }
    }
}

fun Context.openPrivacyPolicy() = openLink(PRIVACY_URL)

private fun Context.openLink(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, url, Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun Headline(wanted: PremiumFeature?, premium: Boolean) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(Color(0xFF2E1E72), Color(0xFF6A35F0)))).padding(20.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.ic_star), null, tint = Color.White)
            Text(
                when {
                    premium -> stringResource(R.string.premium_on)
                    wanted != null -> stringResource(R.string.premium_opens, stringResource(wanted.title))
                    else -> stringResource(R.string.premium_headline)
                },
                color = Color.White, style = MaterialTheme.typography.titleLarge,
            )
        }
        val until = Premium.codeUntil(context)
        Text(
            when {
                Premium.subscribed(context) -> stringResource(R.string.premium_subscribed)
                premium -> stringResource(R.string.premium_active_until, DateFormat.getDateInstance().format(Date(until * 1000)))
                else -> stringResource(R.string.premium_subtitle)
            },
            color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** The plans Google Play offers, with its own prices. */
@Composable
private fun Plans() {
    val context = LocalContext.current
    val plans by Premium.plans.collectAsStateWithLifecycle()
    if (plans.isEmpty()) {
        Text(stringResource(R.string.plan_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val month = plans.firstOrNull { it.id == "monthly" }?.micros ?: 0
    val year = plans.firstOrNull { it.id == "yearly" }?.micros ?: 0
    val saving = if (year in 1 until month * 12) (100 - year * 100 / (month * 12)).toInt() else 0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The longer one first: it is what most who stay will want.
        plans.sortedByDescending { it.micros }.forEach { plan ->
            val isYear = plan.id == "yearly"
            val buy = { context.activity()?.let { Premium.buy(it, plan) }; Unit }
            val shape = MaterialTheme.shapes.medium
            val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            val text = @Composable {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(if (isYear) R.string.plan_yearly else R.string.plan_monthly, plan.price), style = MaterialTheme.typography.titleMedium)
                    if (isYear && saving > 0) Text(stringResource(R.string.plan_save, saving), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (isYear) Button(buy, modifier, shape = shape) { text() } else OutlinedButton(buy, modifier, shape = shape) { text() }
        }
        Text(stringResource(R.string.plan_terms), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Opens one tool for a day after a video. It says beforehand what it is and what it brings. */
@Composable
private fun DayPass(feature: PremiumFeature) {
    if (BuildConfig.ADMOB_REWARDED_ID.isEmpty()) return
    val context = LocalContext.current
    var loading by remember { mutableStateOf(false) }
    // Someone who has gone on to another screen meanwhile must not be surprised there.
    val here = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { here[0] = false } }
    if (!Unlocks.mayWatch(context)) return
    val none = stringResource(R.string.premium_try_none)
    OutlinedButton(
        {
            val activity = context.activity() ?: return@OutlinedButton
            loading = true
            Ads.showReward(activity, isWanted = { here[0] }) { outcome ->
                loading = false
                when (outcome) {
                    Ads.Outcome.EARNED -> Unlocks.open(context.applicationContext, feature)
                    Ads.Outcome.UNAVAILABLE -> Toast.makeText(context, none, Toast.LENGTH_LONG).show()
                    Ads.Outcome.STOPPED -> Unit
                }
            }
        },
        Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = !loading, shape = MaterialTheme.shapes.medium,
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        else Text(stringResource(R.string.premium_try), textAlign = TextAlign.Center)
    }
}

/** Looks for a subscription with Google Play and, for someone who is signed in, for a code used before. Says what came of it. */
@Composable
private fun Restore() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    GroupRow(
        stringResource(R.string.plan_restore),
        Modifier.clickable(enabled = !busy) {
            busy = true
            scope.launch {
                try {
                    Premium.connect(context)
                    if (BuildConfig.PREMIUM_API_URL.isNotEmpty() && signedInAs() != null) {
                        (restoreCode() as? RedeemResult.Success)?.let { Premium.setCode(context, it.until, it.entitlement) }
                    }
                    // Google Play answers in its own time.
                    val found = withTimeoutOrNull(RESTORE_MS) { Premium.active.first { it } } != null
                    Toast.makeText(context, if (found) R.string.restore_found else R.string.restore_nothing, Toast.LENGTH_LONG).show()
                } finally {
                    busy = false
                }
            }
        },
        R.drawable.ic_restore,
    ) { if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
}

private const val RESTORE_MS = 5_000L

private val codeFormat = Regex("SV-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}")

@Composable
private fun CodeRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var typing by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val invalid = stringResource(R.string.premium_invalid)
    val success = stringResource(R.string.premium_success)
    val network = stringResource(R.string.premium_network)
    val signInFailed = stringResource(R.string.premium_sign_in_failed)
    val unavailable = stringResource(R.string.premium_unavailable)
    val locked = stringResource(R.string.premium_locked)
    val nothing = stringResource(R.string.restore_nothing)

    /** Asks the server in the name of the account, after signing in where nobody is. */
    fun run(question: suspend () -> RedeemResult) {
        busy = true
        scope.launch {
            try {
                signIn(context)
                message = when (val result = question()) {
                    is RedeemResult.Success -> if (Premium.setCode(context, result.until, result.entitlement)) {
                        code = ""
                        success
                    } else network
                    RedeemResult.Nothing -> nothing
                    is RedeemResult.Locked -> String.format(locked, (result.seconds + 59) / 60)
                    RedeemResult.Invalid -> invalid
                    RedeemResult.Network -> network
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Premium", "Sign-in failed", e)
                // The reason helps to find a fault in the setup, but says too much to someone who only uses the app.
                message = if (BuildConfig.DEBUG) "$signInFailed (${e.javaClass.simpleName}: ${e.message.orEmpty().take(120)})" else signInFailed
            } finally {
                busy = false
            }
        }
    }

    fun activate() {
        val entered = code.trim().uppercase(java.util.Locale.ROOT)
        message = when {
            BuildConfig.PREMIUM_API_URL.isEmpty() -> unavailable
            !codeFormat.matches(entered) -> invalid
            else -> null
        }
        if (message == null) run { redeem(entered) }
    }

    GroupRow(stringResource(R.string.premium_have_code), Modifier.clickable { typing = !typing }, R.drawable.ic_card) { Chevron() }
    if (typing) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(17) },
                label = { Text(stringResource(R.string.premium_code_label)) },
                placeholder = { Text("SV-XXXX-XXXX-XXXX") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(::activate, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy && code.isNotBlank(), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.premium_activate))
            }
            if (BuildConfig.PREMIUM_API_URL.isNotEmpty()) {
                TextButton({ message = null; run { restoreCode() } }, enabled = !busy) { Text(stringResource(R.string.restore_code)) }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** Only there for someone who has used a code, as nothing else makes an account. */
@Composable
private fun Account() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf(signedInAs()) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val name = account ?: return
    fun run(done: Int, action: suspend () -> Unit) {
        scope.launch {
            val text = try {
                action()
                account = null
                done
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                R.string.account_failed
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
    SectionTitle(stringResource(R.string.account_title))
    Group {
        if (name.isNotEmpty()) GroupRow(name, icon = R.drawable.ic_info)
        Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton({ run(R.string.account_signed_out) { signOut(context) } }) { Text(stringResource(R.string.account_sign_out)) }
            TextButton({ deleting = true }) { Text(stringResource(R.string.account_delete), color = MaterialTheme.colorScheme.error) }
        }
    }
    if (deleting) {
        ConfirmDialog(stringResource(R.string.account_delete), stringResource(R.string.account_delete_text), stringResource(R.string.delete), { deleting = false }) {
            deleting = false
            run(R.string.account_deleted) { deleteAccount(context) }
        }
    }
}
