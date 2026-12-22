/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.app.ActivityManager
import android.os.Bundle
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.mozilla.fenix.ext.components
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView

/**
 * Exported fullscreen web app host launched by installed shell APKs via startActivityForResult.
 * Strictly validates callingPackage, signing certificate, and saved https URL before loading.
 */
class WebAppActivity : AppCompatActivity() {
    private var geckoView: GeckoView? = null
    private var geckoSession: GeckoSession? = null
    private var canGoBack = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val record = WebAppRegistry.verifyCaller(this, callingPackage)
        if (record == null) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        // Update Recents task title and icon to match the installed site.
        val iconBitmap = WebAppRegistry.loadIcon(this, record)
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(record.appName, iconBitmap))

        applyFullscreen()

        val view = GeckoView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        setContentView(view)
        geckoView = view

        val session = GeckoSession(
            GeckoSessionSettings.Builder()
                .usePrivateMode(false)
                .build(),
        )
        session.historyDelegate = object : GeckoSession.HistoryDelegate {
            override fun onHistoryStateChange(
                session: GeckoSession,
                historyList: GeckoSession.HistoryDelegate.HistoryList,
            ) {
                canGoBack = historyList.currentIndex > 0
            }
        }
        session.open(components.core.geckoRuntime)
        view.setSession(session)
        geckoSession = session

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

        session.loadUri(record.url)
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
