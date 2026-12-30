package com.baris.screenshotvault.data.cloud

import android.accounts.Account
import android.content.Context
import com.baris.screenshotvault.BuildConfig
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

/** What signing in at a provider in the browser needs. [clientId] names this app there and is not a secret. */
internal class OAuth(val clientId: String, val authorize: String, val token: String, val scope: String, val extra: Map<String, String> = emptyMap()) {
    companion object {
        /** Comes back to this app. Has to be entered at each provider exactly like this, see docs/CLOUD.md. */
        const val REDIRECT = "com.baris.screenshotvault://cloud"

        fun of(provider: CloudProvider): OAuth? = when (provider) {
            CloudProvider.DROPBOX -> OAuth(
                BuildConfig.DROPBOX_APP_KEY, "https://www.dropbox.com/oauth2/authorize", "https://api.dropboxapi.com/oauth2/token",
                "account_info.read files.metadata.read files.content.read files.content.write", mapOf("token_access_type" to "offline"),
            )
            CloudProvider.ONEDRIVE -> OAuth(
                BuildConfig.ONEDRIVE_CLIENT_ID, "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize",
                "https://login.microsoftonline.com/consumers/oauth2/v2.0/token", "offline_access User.Read Files.ReadWrite.AppFolder", mapOf("prompt" to "select_account"),
            )
            else -> null
        }?.takeIf { it.clientId.isNotBlank() }
    }

    /** The page the user signs in on. The password is only ever typed there, at the provider itself. */
    fun page(verifier: String, state: String): String = authorize.toHttpUrl().newBuilder()
        .addQueryParameter("client_id", clientId).addQueryParameter("response_type", "code").addQueryParameter("redirect_uri", REDIRECT)
        .addQueryParameter("scope", scope).addQueryParameter("state", state)
        .addQueryParameter("code_challenge", challenge(verifier)).addQueryParameter("code_challenge_method", "S256")
        .apply { extra.forEach { (name, value) -> addQueryParameter(name, value) } }.build().toString()

    suspend fun exchange(code: String, verifier: String): Keys =
        ask(FormBody.Builder().add("grant_type", "authorization_code").add("code", code).add("code_verifier", verifier).add("redirect_uri", REDIRECT))

    suspend fun refresh(refresh: String): Keys = ask(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh), refresh)

    private suspend fun ask(form: FormBody.Builder, old: String = ""): Keys {
        val answer = Http.send(Request.Builder().url(token).post(form.add("client_id", clientId).build()).build())
        // "invalid_grant": the user has taken the permission back, or it has run out.
        if (answer.code == 400 || answer.code == 401) throw CloudException(CloudError.SIGN_IN)
        if (!answer.isOk) throw Http.failure(answer)
        val keys = answer.json()
        val lasts = keys.optLong("expires_in", 3_600)
        return Keys(keys.getString("access_token"), keys.optString("refresh_token").ifEmpty { old }, System.currentTimeMillis() + (lasts - 120) * 1_000)
    }
}

/** [access] opens the account until [until]; [refresh] gets the next one. */
internal class Keys(val access: String, val refresh: String, val until: Long)

internal fun newVerifier(): String = base64Url(ByteArray(48).also(SecureRandom()::nextBytes))

internal fun challenge(verifier: String): String = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

private fun base64Url(bytes: ByteArray): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

/** The user name and the password of a WebDAV account, as one text. */
internal fun writeLogin(user: String, password: String): String = JSONObject().put("user", user).put("password", password).toString()

/** Makes the clients, and sees to it that they have a key that is valid now. */
@Singleton
class CloudClients @Inject constructor(@ApplicationContext private val context: Context, private val accounts: CloudAccounts) {
    private val lock = Mutex()
    private val keys = ConcurrentHashMap<String, Keys>()
    private val lastGoogleKey = ConcurrentHashMap<String, String>()

    fun of(account: CloudAccount): CloudClient = when (account.provider) {
        CloudProvider.GOOGLE_DRIVE -> GoogleDrive { google(account.name).also { lastGoogleKey[account.key] = it } }
        CloudProvider.ONEDRIVE -> OneDrive { key(account.key) }
        CloudProvider.DROPBOX -> Dropbox { key(account.key) }
        CloudProvider.WEBDAV -> JSONObject(account.token).let { WebDav(account.url, it.getString("user"), it.getString("password")) }
    }

    /** For an account that is not connected yet. */
    internal fun of(provider: CloudProvider, access: String): CloudClient = when (provider) {
        CloudProvider.GOOGLE_DRIVE -> GoogleDrive { access }
        CloudProvider.ONEDRIVE -> OneDrive { access }
        CloudProvider.DROPBOX -> Dropbox { access }
        CloudProvider.WEBDAV -> throw CloudException(CloudError.REFUSED)
    }

    internal fun keep(key: String, first: Keys) { keys[key] = first }

    fun forget(key: String) { keys.remove(key) }

    /** For a key that was refused although it should still be good. */
    suspend fun renew(key: String) {
        keys.remove(key)
        val used = lastGoogleKey.remove(key) ?: return
        withContext(Dispatchers.IO) { runCatching { GoogleAuthUtil.clearToken(context, used) } }
    }

    private suspend fun key(account: String): String = lock.withLock {
        keys[account]?.takeIf { it.until > System.currentTimeMillis() }?.let { return@withLock it.access }
        val known = accounts.find(account) ?: throw CloudException(CloudError.SIGN_IN)
        val oauth = OAuth.of(known.provider) ?: throw CloudException(CloudError.SIGN_IN)
        val next = oauth.refresh(known.token)
        // Microsoft gives a new one each time, and the old one ends some day.
        if (next.refresh != known.token) accounts.change(account) { it.copy(token = next.refresh) }
        keys[account] = next
        next.access
    }

    /** Google Play services keep the permission. It is asked for without showing anything; if that does not go, the user has to sign in again. */
    private suspend fun google(name: String): String {
        val result = try {
            Identity.getAuthorizationClient(context).authorize(googleRequest(name)).await()
        } catch (e: ApiException) {
            throw CloudException(if (e.statusCode == CommonStatusCodes.NETWORK_ERROR) CloudError.OFFLINE else CloudError.SIGN_IN, cause = e)
        }
        return result.accessToken?.takeIf { !result.hasResolution() } ?: throw CloudException(CloudError.SIGN_IN)
    }
}

internal const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"

/** Asks for the app's own files in Drive, in the account called [name] or in one the user chooses. */
internal fun googleRequest(name: String? = null): AuthorizationRequest = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
    .apply { if (!name.isNullOrEmpty()) setAccount(Account(name, "com.google")) }.build()

internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}

/** What Google says once the user has agreed. */
internal typealias GoogleAnswer = AuthorizationResult
