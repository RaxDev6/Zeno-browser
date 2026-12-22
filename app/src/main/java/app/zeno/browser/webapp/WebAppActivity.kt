/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.app.ActivityManager
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.fenix.ext.components
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView

/**
 * Exported fullscreen web app host launched by installed shell APKs via startActivityForResult.
 * Strictly validates callingPackage, signing certificate, and saved https URL before loading.
 */
class WebAppActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "ZenoWebAppActivity"
        private const val STATE_CURRENT_URL = "state_current_url"
        private const val MAX_PROCESS_LOSS_RETRIES = 2
        private const val RETRY_WINDOW_MS = 10_000L
    }

    private var geckoView: GeckoView? = null
    private var geckoSession: GeckoSession? = null
    private var canGoBack = false
    private var currentUrl: String? = null
    private var initialUrl: String? = null
    private val processLossTimestamps = ArrayDeque<Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val record = WebAppRegistry.verifyCaller(this, callingPackage)
        if (record == null) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        initialUrl = record.url
        val restoredUrl = savedInstanceState?.getString(STATE_CURRENT_URL)
            ?.takeIf { WebAppRegistry.isEligibleHttpsUrl(it) }
        currentUrl = restoredUrl ?: record.url

        // Update Recents task title and icon off the main thread.
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(record.appName))
        lifecycleScope.launch {
            val iconBitmap = withContext(Dispatchers.IO) {
                WebAppRegistry.loadIcon(this@WebAppActivity, record)
            }
            if (iconBitmap != null && !isFinishing && !isDestroyed) {
                @Suppress("DEPRECATION")
                setTaskDescription(ActivityManager.TaskDescription(record.appName, iconBitmap))
            }
        }

        val view = GeckoView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        setContentView(view)
        geckoView = view
        applyFullscreen()

        val session = createSession()
        geckoSession = session
        try {
            session.open(components.core.geckoRuntime)
            view.setSession(session)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open GeckoSession", e)
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val activeSession = geckoSession
                    if (activeSession != null && canGoBack) {
                        activeSession.goBack()
                    } else {
                        setResult(RESULT_OK)
                        finish()
                    }
                }
            },
        )

        session.loadUri(currentUrl ?: record.url)
    }

    private fun createSession(): GeckoSession {
        return GeckoSession(
            GeckoSessionSettings.Builder()
                .usePrivateMode(false)
                .build(),
        ).apply {
            historyDelegate = object : GeckoSession.HistoryDelegate {
                override fun onHistoryStateChange(
                    session: GeckoSession,
                    historyList: GeckoSession.HistoryDelegate.HistoryList,
                ) {
                    canGoBack = historyList.currentIndex > 0
                }
            }
            navigationDelegate = object : GeckoSession.NavigationDelegate {
                override fun onLocationChange(
                    session: GeckoSession,
                    url: String?,
                    perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                    hasUserGesture: Boolean,
                ) {
                    if (WebAppRegistry.isEligibleHttpsUrl(url)) {
                        currentUrl = url
                    }
                }
            }
            contentDelegate = object : GeckoSession.ContentDelegate {
                override fun onCrash(session: GeckoSession) {
                    Log.w(TAG, "GeckoView content process crashed; reloading session")
                    reloadAfterProcessLoss(session)
                }

                override fun onKill(session: GeckoSession) {
                    Log.w(TAG, "GeckoView content process killed; reloading session")
                    reloadAfterProcessLoss(session)
                }
            }
        }
    }

    private fun reloadAfterProcessLoss(crashedSession: GeckoSession) {
        if (isFinishing || isDestroyed) return
        val now = System.currentTimeMillis()
        while (processLossTimestamps.isNotEmpty() && now - processLossTimestamps.first() > RETRY_WINDOW_MS) {
            processLossTimestamps.removeFirst()
        }
        if (processLossTimestamps.size >= MAX_PROCESS_LOSS_RETRIES) {
            Log.e(TAG, "GeckoView content process lost repeatedly; aborting automatic reload")
            return
        }
        processLossTimestamps.addLast(now)

        val urlToLoad = currentUrl ?: initialUrl ?: return
        try {
            geckoView?.releaseSession()
            if (crashedSession !== geckoSession) {
                runCatching { crashedSession.close() }
            }
            geckoSession?.let { runCatching { it.close() } }
            val freshSession = createSession()
            geckoSession = freshSession
            freshSession.open(components.core.geckoRuntime)
            geckoView?.setSession(freshSession)
            freshSession.loadUri(urlToLoad)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to reload GeckoSession after process loss", e)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentUrl?.let { outState.putString(STATE_CURRENT_URL, it) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyFullscreen()
        }
    }

    private fun applyFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onDestroy() {
        geckoView?.releaseSession()
        geckoSession?.close()
        geckoSession = null
        geckoView = null
        super.onDestroy()
    }
}
