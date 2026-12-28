/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.StrictMode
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
    private const val SAVED_STEP = "saved_step"
    private const val JUST_COMPLETED = "just_completed"

    @Volatile
    private var preloadedShouldShow: Boolean? = null

    @Volatile
    private var markedSeenInProcess = false

    /** Preloads the fresh-install / seen check off the main thread during startup. */
    fun preload(context: Context) {
        val app = context.applicationContext
        val value = shouldShow(app)
        if (!markedSeenInProcess) {
            preloadedShouldShow = value
        }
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

    /**
     * Atomically marks setup complete: persists [SEEN], clears [SAVED_STEP], and optionally flags
     * the one-time first-homepage entrance before any navigation occurs.
     */
    fun markCompleted(context: Context, markJustCompleted: Boolean = true) {
        markedSeenInProcess = true
        preloadedShouldShow = false
        val oldPolicy = StrictMode.allowThreadDiskWrites()
        try {
            val editor =
                context.applicationContext
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(SEEN, true)
                    .remove(SAVED_STEP)
            if (markJustCompleted) {
                editor.putBoolean(JUST_COMPLETED, true)
            }
            editor.commit()
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
    }

    /**
     * Synchronously determines whether the first-run setup flow should be shown, using the
     * preloaded decision when available and always honoring [hasSeen].
     */
    fun shouldShowNow(context: Context): Boolean {
        val oldPolicy = StrictMode.allowThreadDiskReads()
        return try {
            if (hasSeen(context)) {
                false
            } else {
                preloadedShouldShow ?: shouldShow(context)
            }
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
    }

    fun markSeen(context: Context) = markCompleted(context, markJustCompleted = false)

    /** Saves the user's current onboarding step so setup resumes cleanly if interrupted. */
    fun saveStep(context: Context, step: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(SAVED_STEP, step.coerceAtLeast(0))
            .apply()
    }

    /** Returns the last saved onboarding step, or 0 for a fresh start. */
    fun savedStep(context: Context): Int =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(SAVED_STEP, 0)
            .coerceAtLeast(0)

    /** Flags that setup just finished so the first homepage plays its one-time entrance. */
    fun markJustCompletedSetup(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(JUST_COMPLETED, true)
            .apply()
    }

    /** Atomically reads and clears the one-time first-homepage entrance flag. */
    fun consumeJustCompletedSetup(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pending = prefs.getBoolean(JUST_COMPLETED, false)
        if (pending) {
            prefs.edit().putBoolean(JUST_COMPLETED, false).apply()
        }
        return pending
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
