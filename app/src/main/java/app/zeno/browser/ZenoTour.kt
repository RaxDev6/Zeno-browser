/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.fenix.customtabs.ExternalAppBrowserActivity
import app.zeno.browser.ui.ZenoTourSheet

/**
 * The first-run setup tour.
 *
 * It shows once on a genuinely fresh install, never over an upgrade or inside custom-tab/auth
 * activities, and can be replayed from Zeno Settings. Skip, finish, sign-in launch and dismissing
 * the overlay all mark it seen.
 */
object ZenoTour {
    const val TAG = "zeno_tour"
    internal const val PREFS = "zeno_tour"
    private const val SEEN = "seen"

    @Volatile
    private var preloadedShouldShow: Boolean? = null

    /** Preloads the fresh-install / seen check off the main thread during startup. */
    fun preload(context: Context) {
        val app = context.applicationContext
        preloadedShouldShow = shouldShow(app)
    }

    /**
     * Shows the tour if this is a fresh, unseen install. Never shows on [ExternalAppBrowserActivity]
     * (such as the Firefox Account auth custom tab) so it cannot stack over authentication.
     */
    fun maybeShow(activity: FragmentActivity) {
        if (activity is ExternalAppBrowserActivity) return

        val cached = preloadedShouldShow
        if (cached != null) {
            if (
                cached &&
                !hasSeen(activity) &&
                !activity.isFinishing &&
                !activity.isDestroyed &&
                !activity.supportFragmentManager.isStateSaved
            ) {
                show(activity.supportFragmentManager)
            }
            return
        }

        activity.lifecycleScope.launch {
            val showNow = withContext(Dispatchers.IO) { shouldShow(activity) }
            if (
                showNow &&
                !hasSeen(activity) &&
                !activity.isFinishing &&
                !activity.isDestroyed &&
                // The activity may have saved state while the disk read ran (screen off, background).
                !activity.supportFragmentManager.isStateSaved
            ) {
                show(activity.supportFragmentManager)
            }
        }
    }

    /** Shows the tour, unless it is already on screen. */
    fun show(fragmentManager: FragmentManager) {
        if (fragmentManager.isStateSaved) return
        if (fragmentManager.findFragmentByTag(TAG) != null) return
        ZenoTourSheet().show(fragmentManager, TAG)
    }

    fun markSeen(context: Context) {
        preloadedShouldShow = false
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(SEEN, true)
            .apply()
    }

    fun hasSeen(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(SEEN, false)

    fun shouldShow(context: Context): Boolean = shouldShow(hasSeen(context), isFreshInstall(context))

    /** The gate itself: unseen, and a fresh install rather than an upgrade. */
    internal fun shouldShow(
        seen: Boolean,
        freshInstall: Boolean,
    ): Boolean = !seen && freshInstall

    internal fun isFreshInstall(context: Context): Boolean {
        val info =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        // An upgrade moves lastUpdateTime past firstInstallTime; a fresh install has them equal.
        return info.firstInstallTime == info.lastUpdateTime
    }
}
