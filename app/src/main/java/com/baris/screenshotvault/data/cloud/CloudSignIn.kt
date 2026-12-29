package com.baris.screenshotvault.data.cloud

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How connecting an account is going. */
sealed interface SignInState {
    data object Working : SignInState

    /** Google wants the user to choose an account or agree. */
    data class AskGoogle(val question: PendingIntent) : SignInState
    data class Done(val account: CloudAccount) : SignInState

    /** [isNotSetUp]: the developer has not registered this build at the provider. The way through the provider's app still works. */
    data class Failed(val error: CloudError?, val isNotSetUp: Boolean = false) : SignInState
}

/** Connects the user's own accounts. Passwords are typed at the provider and never here, except for a WebDAV server, which knows no other way. */
@Singleton
class CloudSignIn @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: CloudAccounts,
    private val clients: CloudClients,
) {
    private val waiting = context.getSharedPreferences("cloud-sign-in", Context.MODE_PRIVATE)
    private val seal = DeviceSeal("cloud-sign-in")
    private val mutableState = MutableStateFlow<SignInState?>(null)
    val state = mutableState.asStateFlow()

    /** Whether this build can sign in there itself. */
    fun isReady(provider: CloudProvider): Boolean = provider == CloudProvider.GOOGLE_DRIVE || provider == CloudProvider.WEBDAV || OAuth.of(provider) != null

    fun shown() { mutableState.value = null }

    suspend fun google() = working {
        val answer = Identity.getAuthorizationClient(context).authorize(googleRequest()).await()
        val question = answer.pendingIntent
        if (answer.hasResolution() && question != null) SignInState.AskGoogle(question) else connectGoogle(answer)
    }

    /** What came back from Google's question, null if the user closed it. */
    suspend fun googleAnswered(data: Intent?) = working {
        if (data == null) SignInState.Failed(null) else connectGoogle(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    }

    private suspend fun connectGoogle(answer: GoogleAnswer): SignInState {
        val access = answer.accessToken ?: throw CloudException(CloudError.SIGN_IN)
        val (id, name) = clients.of(CloudProvider.GOOGLE_DRIVE, access).who()
        return connected(CloudAccount(CloudProvider.GOOGLE_DRIVE, id, name))
    }

    /** Opens the provider's page in the browser. False if there is none. */
    fun browser(activity: Context, provider: CloudProvider): Boolean {
        val oauth = OAuth.of(provider) ?: return false
        val verifier = newVerifier()
        val state = newVerifier()
        // The app may be closed while the user signs in, so what is needed afterwards is kept, encrypted.
        waiting.edit().putString("open", seal.close("${provider.name} $state $verifier")).commit()
        return try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(oauth.page(verifier, state))))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** The browser has come back with [answer]. Only counts for a sign-in that this app has begun, and only once. */
    suspend fun returned(answer: Uri) = working {
        val parts = waiting.getString("open", null)?.let(seal::open)?.split(' ')
        waiting.edit().clear().commit()
        val provider = CloudProvider.entries.firstOrNull { it.name == parts?.getOrNull(0) }
        val oauth = provider?.let(OAuth::of)
        if (parts?.size != 3 || oauth == null || answer.getQueryParameter("state") != parts[1]) throw CloudException(CloudError.SIGN_IN)
        val code = answer.getQueryParameter("code") ?: return@working SignInState.Failed(null)
        val keys = oauth.exchange(code, parts[2])
        val (id, name) = clients.of(provider, keys.access).who()
        val account = CloudAccount(provider, id, name, token = keys.refresh)
        clients.keep(account.key, keys)
        connected(account)
    }

    suspend fun webDav(address: String, user: String, password: String) = working {
        val url = address.trim().let { if ("://" in it) it else "https://$it" }.trimEnd('/')
        val (id, name) = WebDav(url, user.trim(), password).who()
        connected(CloudAccount(CloudProvider.WEBDAV, id, name, token = writeLogin(user.trim(), password), url = url))
    }

    private fun connected(account: CloudAccount): SignInState {
        accounts.connect(account)
        return SignInState.Done(account)
    }

    private suspend fun working(action: suspend () -> SignInState) {
        mutableState.value = SignInState.Working
        mutableState.value = try {
            action()
        } catch (e: CancellationException) {
            mutableState.value = null
            throw e
        } catch (e: CloudException) {
            SignInState.Failed(e.error)
        } catch (e: ApiException) {
            when (e.statusCode) {
                CommonStatusCodes.CANCELED -> SignInState.Failed(null)
                CommonStatusCodes.NETWORK_ERROR -> SignInState.Failed(CloudError.OFFLINE)
                // Also what Google says when it does not know the app by its name and signature.
                else -> SignInState.Failed(CloudError.SIGN_IN, isNotSetUp = true)
            }
        } catch (_: Exception) {
            SignInState.Failed(CloudError.REFUSED)
        }
    }
}
