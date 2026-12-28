package com.baris.screenshotvault.feature.premium

import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Group
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val codeFormat = Regex("SV-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}")

@Composable
fun PremiumSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { context.getSharedPreferences("premium", Context.MODE_PRIVATE) }
    var until by remember { mutableLongStateOf(store.getLong("until", 0)) }
    var code by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val invalid = stringResource(R.string.premium_invalid)
    val success = stringResource(R.string.premium_success)
    val network = stringResource(R.string.premium_network)
    val signInFailed = stringResource(R.string.premium_sign_in_failed)
    val unavailable = stringResource(R.string.premium_unavailable)
    val locked = stringResource(R.string.premium_locked)

    fun activate() {
        val entered = code.trim().uppercase(java.util.Locale.ROOT)
        if (BuildConfig.PREMIUM_API_URL.isEmpty()) {
            message = unavailable
            return
        }
        if (!codeFormat.matches(entered)) {
            message = invalid
            return
        }
        busy = true
        message = null
        scope.launch {
            try {
                signIn(context)
                message = when (val result = redeem(entered)) {
                    is RedeemResult.Success -> {
                        until = result.until
                        store.edit().putLong("until", until).apply()
                        code = ""
                        Premium.reload(context)
                        success
                    }
                    is RedeemResult.Locked -> String.format(locked, (result.seconds + 59) / 60)
                    RedeemResult.Invalid -> invalid
                    RedeemResult.Network -> network
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The reason is shown, so that a setup fault can be told from a closed account sheet.
                android.util.Log.w("Premium", "Sign-in failed", e)
                message = "$signInFailed (${e.javaClass.simpleName}: ${e.message.orEmpty().take(120)})"
            } finally {
                busy = false
            }
        }
    }

    var typing by rememberSaveable { mutableStateOf(false) }
    Group {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (until * 1000 > System.currentTimeMillis()) {
                val date = DateFormat.getDateInstance().format(Date(until * 1000))
                Text(stringResource(R.string.premium_active_until, date), color = MaterialTheme.colorScheme.primary)
            }
            Plans()
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton({ typing = !typing }) { Text(stringResource(R.string.premium_have_code)) }
                TextButton({ Premium.refresh(context) }) { Text(stringResource(R.string.plan_restore)) }
            }
            if (typing) {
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
            Button(
                onClick = ::activate,
                enabled = !busy && code.isNotBlank(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.premium_activate)) }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
