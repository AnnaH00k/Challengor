package tech.hookin.challengor.data.sync.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * An invisible activity that runs one login step and reports back, so logins work from anywhere (a
 * connect button, or "Sync now" asking again) with just the app context:
 * - a login page in a Custom Tab, ended by [OAuthRedirectActivity] (or by coming back without it = cancelled);
 * - a Google sign-in sheet (an [IntentSender] from AuthorizationClient).
 * Works like AppAuth's management activity.
 */
class OAuthActivity : ComponentActivity() {
    private var launched = false
    private var done = false

    private val sheet = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        finishWith(Outcome.Sheet(result))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launched = savedInstanceState?.getBoolean(KEY_LAUNCHED) ?: false
        // Started again by the redirect after the process was killed: nobody waits any more.
        if (pending == null) {
            done = true
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        if (done) return
        if (!launched) {
            launched = true
            val url = intent.getStringExtra(EXTRA_URL)
            val sender = intent.getIntentSenderExtraCompat()
            when {
                url != null -> runCatching { CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url)) }
                    .onFailure { finishWith(Outcome.Redirect(null)) }
                sender != null -> sheet.launch(IntentSenderRequest.Builder(sender).build())
                else -> finishWith(Outcome.Redirect(null))
            }
        } else if (intent.getStringExtra(EXTRA_URL) != null) {
            // Back from the browser without a redirect: the user closed it.
            finishWith(Outcome.Redirect(null))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { finishWith(Outcome.Redirect(it.toString())) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LAUNCHED, launched)
    }

    private fun finishWith(outcome: Outcome) {
        if (done) return
        done = true
        pending?.complete(outcome)
        pending = null
        finish()
    }

    @Suppress("DEPRECATION")
    private fun Intent.getIntentSenderExtraCompat(): IntentSender? = getParcelableExtra(EXTRA_SENDER)

    sealed interface Outcome {
        /** The redirect URL, or `null` if the user closed the page. */
        class Redirect(val url: String?) : Outcome
        class Sheet(val result: ActivityResult) : Outcome
    }

    companion object {
        private const val EXTRA_URL = "oauth_url"
        private const val EXTRA_SENDER = "oauth_sender"
        private const val KEY_LAUNCHED = "launched"

        @Volatile
        private var pending: CompletableDeferred<Outcome>? = null
        private val oneAtATime = Mutex()

        /** Opens [url] in a Custom Tab; returns the redirect URL, or `null` if the user closed it. */
        suspend fun browse(context: Context, url: String): String? =
            (run(context) { putExtra(EXTRA_URL, url) } as? Outcome.Redirect)?.url

        /** Shows a sign-in sheet; returns its result intent, or `null` if the user cancelled. */
        suspend fun resolve(context: Context, sender: IntentSender): Intent? =
            (run(context) { putExtra(EXTRA_SENDER, sender) } as? Outcome.Sheet)?.result
                ?.takeIf { it.resultCode == Activity.RESULT_OK }?.data

        private suspend fun run(context: Context, extras: Intent.() -> Unit): Outcome = oneAtATime.withLock {
            val answer = CompletableDeferred<Outcome>()
            pending?.cancel()
            pending = answer
            val intent = Intent(context, OAuthActivity::class.java).apply {
                extras()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            try {
                answer.await()
            } finally {
                if (pending === answer) pending = null
            }
        }

        /** Hands a redirect to the waiting [OAuthActivity] (and closes the Custom Tab above it). */
        internal fun deliver(context: Context, uri: Uri) {
            val intent = Intent(context, OAuthActivity::class.java).apply {
                data = uri
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
        }
    }
}

/** Receives the login redirect (msauth://<package>/<hash>?code=…) and passes it to [OAuthActivity]. */
class OAuthRedirectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.data?.let { OAuthActivity.deliver(this, it) }
        finish()
    }
}
