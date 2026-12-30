package com.baris.screenshotvault

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.baris.screenshotvault.data.cloud.CloudSignIn
import com.baris.screenshotvault.di.ApplicationScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Where the browser comes back to after the user has signed in at a provider. Shows nothing itself. Any app can open this
 * address, so what it says only counts for a sign-in that was begun here, see [CloudSignIn.returned].
 */
@AndroidEntryPoint
class CloudReturnActivity : ComponentActivity() {
    @Inject lateinit var signIn: CloudSignIn
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val answer = intent.data
        if (answer != null && savedInstanceState == null) scope.launch { signIn.returned(answer) }
        // Back to the screen the user came from, which shows what has come of it. This activity is in a task of its own;
        // without the first flag the app would open a second time in that one.
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
