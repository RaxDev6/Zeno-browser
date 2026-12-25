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
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.engine.EngineView
import mozilla.components.concept.engine.manifest.WebAppManifest
import org.mozilla.fenix.ext.components

/**
 * Exported fullscreen web app host launched by installed shell APKs via startActivityForResult.
 * Strictly validates callingPackage, signing certificate, and saved https URL before loading.
 * Uses Zeno's [EngineSession] and [EngineView] so installed WebExtensions and engine defaults
 * are enabled automatically.
 */
class WebAppActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "ZenoWebAppActivity"
        private const val STATE_CURRENT_URL = "state_current_url"
        private const val MAX_PROCESS_LOSS_RETRIES = 2
        private const val RETRY_WINDOW_MS = 10_000L
    }

    private var engineView: EngineView? = null
    private var engineSession: EngineSession? = null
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

        val view = components.core.engine.createView(this).apply {
            asView().layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        setContentView(view.asView())
        engineView = view
        applyFullscreen()

        val session = try {
            createSession().also {
                engineSession = it
                view.render(it)
                it.markActiveForWebExtensions(true)
                it.setSessionActive(true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open EngineSession", e)
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val activeSession = engineSession
                    if (activeSession != null && canGoBack) {
                        activeSession.goBack()
                    } else {
                        setResult(RESULT_OK)
                        finish()
                    }
                }
            },
        )

        session.loadUrl(currentUrl ?: record.url)
    }

    private fun createSession(): EngineSession {
        return components.core.engine.createSession(private = false).apply {
            setDisplayMode(WebAppManifest.DisplayMode.STANDALONE)
            register(
                object : EngineSession.Observer {
                    override fun onNavigationStateChange(canGoBack: Boolean?, canGoForward: Boolean?) {
                        if (canGoBack != null) {
                            this@WebAppActivity.canGoBack = canGoBack
                        }
                    }

                    override fun onLocationChange(url: String, hasUserGesture: Boolean) {
                        if (WebAppRegistry.isEligibleHttpsUrl(url)) {
                            currentUrl = url
                        }
                    }

                    override fun onCrash() {
                        Log.w(TAG, "Web app content process crashed; reloading session")
                        reloadAfterProcessLoss(this@apply)
                    }

                    override fun onProcessKilled() {
                        Log.w(TAG, "Web app content process killed; reloading session")
                        reloadAfterProcessLoss(this@apply)
                    }
                },
            )
        }
    }

    private fun reloadAfterProcessLoss(crashedSession: EngineSession) {
        if (isFinishing || isDestroyed) return
        val now = System.currentTimeMillis()
        while (processLossTimestamps.isNotEmpty() && now - processLossTimestamps.first() > RETRY_WINDOW_MS) {
            processLossTimestamps.removeFirst()
        }
        if (processLossTimestamps.size >= MAX_PROCESS_LOSS_RETRIES) {
            Log.e(TAG, "Web app content process lost repeatedly; aborting automatic reload")
            return
        }
        processLossTimestamps.addLast(now)

        val urlToLoad = currentUrl ?: initialUrl ?: return
        try {
            engineView?.release()
            if (crashedSession !== engineSession) {
                runCatching { crashedSession.close() }
            }
            engineSession?.let {
                runCatching { it.markActiveForWebExtensions(false) }
                runCatching { it.close() }
            }
            val freshSession = createSession()
            engineSession = freshSession
            engineView?.render(freshSession)
            freshSession.markActiveForWebExtensions(true)
            freshSession.setSessionActive(true)
            freshSession.loadUrl(urlToLoad)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to reload EngineSession after process loss", e)
        }
    }

    override fun onResume() {
        super.onResume()
        engineSession?.let {
            it.markActiveForWebExtensions(true)
            it.setSessionActive(true)
        }
    }

    override fun onPause() {
        engineSession?.let {
            it.setSessionActive(false)
            it.markActiveForWebExtensions(false)
        }
        super.onPause()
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
        engineSession?.let {
            runCatching { it.markActiveForWebExtensions(false) }
            runCatching { it.setSessionActive(false) }
        }
        engineView?.release()
        engineSession?.close()
        engineSession = null
        engineView = null
        super.onDestroy()
    }
}
