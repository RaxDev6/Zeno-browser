/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.feature.session.SessionUseCases
import mozilla.components.lib.state.ext.flow
import org.mozilla.fenix.R

/**
 * Watches tab navigations for Google Sign-In pages (`accounts.google.com`) and opens Android's
 * native Credential Manager Google account chooser bottom sheet.
 *
 * When a user selects an eligible Google account from the device, it completes legitimate app
 * authentication via [ZenoGoogleAuth] and forwards Google's standard `login_hint` / `Email`
 * parameter to `accounts.google.com` so the user proceeds directly to Google's verification or
 * passkey step without manually typing their email. No credentials or cookies are injected.
 */
object ZenoWebGoogleSignInPrompt {
    private const val ACCOUNTS_HOST = "accounts.google.com"
    private const val COOLDOWN_MS = 180_000L

    private val signInPathMarkers =
        listOf(
            "/servicelogin",
            "/signin",
            "/v3/signin",
            "/accountchooser",
            "/o/oauth2/",
            "/interactivelogin",
        )

    private val recentlyHandled = ConcurrentHashMap<String, Long>()

    fun attach(
        activity: FragmentActivity,
        lifecycleOwner: LifecycleOwner,
        store: BrowserStore,
        sessionUseCases: SessionUseCases,
    ) {
        lifecycleOwner.lifecycleScope.launch {
            store.flow()
                .map { state ->
                    val tab = state.selectedTab
                    if (tab == null || tab.content.private) {
                        null
                    } else {
                        tab.id to tab.content.url
                    }
                }
                .distinctUntilChanged()
                .collect { pair ->
                    val (tabId, url) = pair ?: return@collect
                    if (!shouldPrompt(tabId, url)) return@collect
                    if (!ZenoGoogleAuth.isConfigured(activity)) return@collect

                    val key = promptKey(tabId, url)
                    recentlyHandled[key] = SystemClock.elapsedRealtime()

                    if (ZenoGoogleAuth.isSigningIn.value) return@collect

                    ZenoGoogleAuth.signIn(activity)
                        .onSuccess { user ->
                            if (user.email.isNotBlank()) {
                                val hintedUrl = appendLoginHint(url, user.email)
                                if (hintedUrl != url) {
                                    recentlyHandled[promptKey(tabId, hintedUrl)] = SystemClock.elapsedRealtime()
                                    sessionUseCases.loadUrl(hintedUrl, tabId)
                                }
                            }
                        }
                        .onFailure { err ->
                            if (err !is GetCredentialCancellationException) {
                                Toast.makeText(
                                    activity,
                                    err.localizedMessage ?: activity.getString(R.string.zeno_google_sign_in_failed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                }
        }
    }

    internal fun shouldPrompt(
        tabId: String,
        url: String,
    ): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.host.equals(ACCOUNTS_HOST, ignoreCase = true)) return false

        val path = uri.path.orEmpty().lowercase()
        if (signInPathMarkers.none { path.startsWith(it) }) return false

        if (!uri.getQueryParameter("login_hint").isNullOrBlank() ||
            !uri.getQueryParameter("Email").isNullOrBlank()
        ) {
            return false
        }

        val key = promptKey(tabId, url)
        val last = recentlyHandled[key] ?: return true
        return (SystemClock.elapsedRealtime() - last) > COOLDOWN_MS
    }

    internal fun appendLoginHint(
        url: String,
        email: String,
    ): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        return uri.buildUpon()
            .appendQueryParameter("login_hint", email)
            .appendQueryParameter("Email", email)
            .build()
            .toString()
    }

    private fun promptKey(
        tabId: String,
        url: String,
    ): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val hostPath = "${uri?.host.orEmpty()}${uri?.path.orEmpty()}"
        return "$tabId|$hostPath"
    }
}
