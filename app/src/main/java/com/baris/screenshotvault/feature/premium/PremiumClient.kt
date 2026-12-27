package com.baris.screenshotvault.feature.premium

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.R
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface RedeemResult {
    data class Success(val until: Long) : RedeemResult
    data class Locked(val seconds: Long) : RedeemResult
    data object Invalid : RedeemResult
    data object Network : RedeemResult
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
    val option = GetSignInWithGoogleOption.Builder(context.getString(R.string.default_web_client_id)).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential = CredentialManager.create(context).getCredential(context, request).credential
    val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
    auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
}

suspend fun redeem(code: String): RedeemResult = withContext(Dispatchers.IO) {
    try {
        val token = FirebaseAuth.getInstance().currentUser!!.getIdToken(false).await().token
        val connection = URL("${BuildConfig.PREMIUM_API_URL}/redeem").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(JSONObject().put("code", code).toString().toByteArray()) }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            val body = JSONObject(stream.bufferedReader().use { it.readText() })
            when {
                status == 200 -> RedeemResult.Success(body.getLong("premiumUntil"))
                status == 429 -> RedeemResult.Locked(body.getLong("retryAfter"))
                status == 400 -> RedeemResult.Invalid
                else -> RedeemResult.Network
            }
        } finally {
            connection.disconnect()
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        RedeemResult.Network
    }
}
