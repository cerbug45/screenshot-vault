package com.baris.screenshotvault.feature.premium

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.R
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

sealed interface RedeemResult {
    data class Success(val until: Long, val entitlement: String?) : RedeemResult
    data class Locked(val seconds: Long) : RedeemResult
    data object Invalid : RedeemResult
    data object Network : RedeemResult

    /** The account has no premium time from a code, or none that is left. */
    data object Nothing : RedeemResult
}

private suspend fun <T> Task<T>.await(): T = suspendCoroutine { next ->
    addOnCompleteListener {
        if (it.isSuccessful) next.resume(it.result) else next.resumeWithException(it.exception ?: IllegalStateException())
    }
}

/** Signs in if needed. [context] must be the Activity, for the account sheet. */
suspend fun signIn(context: Context) {
    val auth = FirebaseAuth.getInstance()
    if (auth.currentUser != null) return
    auth.signInWithCredential(askGoogle(context)).await()
}

private suspend fun askGoogle(context: Context): AuthCredential {
    val option = GetSignInWithGoogleOption.Builder(context.getString(R.string.default_web_client_id)).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential = CredentialManager.create(context).getCredential(context, request).credential
    return GoogleAuthProvider.getCredential(GoogleIdTokenCredential.createFrom(credential.data).idToken, null)
}

/** The address of the account a code was used with, or null. An account is only made for that. */
fun signedInAs(): String? = try {
    FirebaseAuth.getInstance().currentUser?.let { it.email ?: "" }
} catch (_: IllegalStateException) {
    null // A build without Firebase's settings.
}

/** The account's own number, or null when nobody is signed in. */
internal fun accountId(): String? = try {
    FirebaseAuth.getInstance().currentUser?.uid
} catch (_: IllegalStateException) {
    null
}

suspend fun signOut(context: Context) {
    FirebaseAuth.getInstance().signOut()
    try {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    } catch (_: ClearCredentialException) {
        // Only means that the sheet may offer the same account first the next time.
    }
}

/**
 * Deletes what our server knows about the account and then the account with Firebase, for good. After a while Google wants to
 * see the person again first.
 */
suspend fun deleteAccount(context: Context) {
    val user = FirebaseAuth.getInstance().currentUser ?: return
    // First, as the server only listens to an account that exists. A server that does not know the question has nothing to delete.
    if (BuildConfig.PREMIUM_API_URL.isNotEmpty() && ask("DELETE", "/account").first.let { it != 200 && it != 404 && it != 405 }) throw IOException("not deleted")
    try {
        user.delete().await()
    } catch (_: FirebaseAuthRecentLoginRequiredException) {
        user.reauthenticate(askGoogle(context)).await()
        user.delete().await()
    }
    signOut(context)
}

suspend fun redeem(code: String): RedeemResult = answer {
    val (status, body) = ask("POST", "/redeem", JSONObject().put("code", code))
    when (status) {
        200 -> RedeemResult.Success(body.getLong("premiumUntil"), body.optString("entitlement").ifEmpty { null })
        429 -> RedeemResult.Locked(body.getLong("retryAfter"))
        400 -> RedeemResult.Invalid
        else -> RedeemResult.Network
    }
}

/** Brings back the time a code has given this account before, on another phone or before the app was installed again. */
suspend fun restoreCode(): RedeemResult = answer {
    val (status, body) = ask("GET", "/entitlement")
    when (status) {
        200 -> RedeemResult.Success(body.getLong("premiumUntil"), body.optString("entitlement").ifEmpty { null })
        404 -> RedeemResult.Nothing
        else -> RedeemResult.Network
    }
}

private suspend fun answer(question: suspend () -> RedeemResult): RedeemResult = try {
    question()
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (_: Exception) {
    RedeemResult.Network
}

/** Asks our server in the name of the account that is signed in. What it answers without JSON counts as empty. */
private suspend fun ask(method: String, path: String, question: JSONObject? = null): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
    val token = FirebaseAuth.getInstance().currentUser!!.getIdToken(false).await().token
    val connection = URL(BuildConfig.PREMIUM_API_URL + path).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Authorization", "Bearer $token")
        if (question != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(question.toString().toByteArray()) }
        }
        val status = connection.responseCode
        val text = (if (status < 400) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        status to try { JSONObject(text) } catch (_: JSONException) { JSONObject() }
    } finally {
        connection.disconnect()
    }
}
