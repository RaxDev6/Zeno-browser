/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import java.util.WeakHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mozilla.components.support.ktx.android.content.isEdgeToEdgeDisabled

/**
 * Full screen (Zeno Settings): hides Android's status bar, or it and the navigation bar, in every
 * Zeno window but another app's tab. A swipe in from the top or bottom edge shows them for a moment.
 * Fenix shows the bars again when a video leaves full screen; its browser screen calls [reapply] from a
 * `ZENO-HOOK` then.
 *
 * Also manages true edge-to-edge immersive fullscreen strictly for **landscape** web/video
 * fullscreen and **Picture-in-Picture** (portrait or landscape) so the Sidebar, rounded frame
 * gutter, corner mask, persistent system-bar padding, and `FLAG_LAYOUT_NO_LIMITS` do not leave
 * visible borders or corrupt the layout on exit.
 */
object SidebarFullScreen {
    private data class SavedWindowState(
        val decorBackground: Drawable?,
        val cutoutMode: Int?,
        val hadLayoutNoLimits: Boolean,
        val contentPaddingLeft: Int,
        val contentPaddingTop: Int,
        val contentPaddingRight: Int,
        val contentPaddingBottom: Int,
    )

    private val savedLandscapeStates = WeakHashMap<Activity, SavedWindowState>()
    private val pipActiveActivities = WeakHashMap<Activity, Boolean>()
    private val _landscapeFullScreen = MutableStateFlow(false)

    /** True while the browser is in landscape fullscreen or Picture-in-Picture full-bleed mode. */
    val landscapeFullScreen: StateFlow<Boolean> = _landscapeFullScreen.asStateFlow()

    /** Whether [activity] currently has full-bleed immersive overrides applied. */
    fun isLandscapeFullScreenActive(activity: Activity?): Boolean =
        activity != null && savedLandscapeStates.containsKey(activity)

    /** The system bars [choice] hides (WindowInsetsCompat types), or 0. */
    fun hiddenBars(choice: FullScreen): Int =
        when (choice) {
            FullScreen.Off -> 0
            FullScreen.StatusBar -> WindowInsetsCompat.Type.statusBars()
            FullScreen.Both -> WindowInsetsCompat.Type.systemBars()
        }

    /** Follows the setting in [activity] for as long as it lives. */
    fun follow(activity: Activity) {
        if (!SidebarGate.hostsSidebar(activity)) return
        val owner = activity as? LifecycleOwner ?: return
        owner.lifecycleScope.launch {
            PreferencesSidebarModeStore.get(activity).fullScreen.flow.collect {
                if (!isLandscapeFullScreenActive(activity)) {
                    apply(activity, it)
                }
            }
        }
    }

    /** Applies the stored setting again (after Fenix showed the bars). */
    fun reapply(activity: Activity?) {
        if (activity == null || !SidebarGate.hostsSidebar(activity)) return
        if (isLandscapeFullScreenActive(activity)) return
        apply(activity, PreferencesSidebarModeStore.get(activity).fullScreen.value)
    }

    /**
     * Ensures full-bleed zero-inset window layout during Picture-in-Picture (portrait or landscape),
     * and restores saved window state when leaving PiP if landscape fullscreen is not still active.
     */
    fun onPipModeChanged(
        activity: Activity,
        inPipMode: Boolean,
        stillInFullScreen: Boolean,
        reapplyBarTheme: (() -> Unit)? = null,
    ) {
        if (inPipMode) {
            pipActiveActivities[activity] = true
            enterLandscapeFullScreen(activity)
        } else {
            pipActiveActivities.remove(activity)
            val stayFullBleed =
                stillInFullScreen &&
                    activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (!stayFullBleed) {
                exitLandscapeFullScreen(activity, restoreCutoutMode = true)
                reapply(activity)
                reapplyBarTheme?.invoke()
            }
        }
    }

    /**
     * Updates landscape-only immersive fullscreen state when web/video fullscreen changes.
     * In portrait orientation, this is a no-op on enter and only restores if overrides were
     * previously applied (unless PiP is currently active).
     */
    fun onFullScreenChanged(
        activity: Activity,
        inFullScreen: Boolean,
        reapplyBarTheme: (() -> Unit)? = null,
    ) {
        if (pipActiveActivities[activity] == true) {
            enterLandscapeFullScreen(activity)
            return
        }
        if (inFullScreen && activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            enterLandscapeFullScreen(activity)
        } else if (exitLandscapeFullScreen(activity, restoreCutoutMode = inFullScreen)) {
            reapplyBarTheme?.invoke()
        }
    }

    /**
     * Handles orientation changes while web/video fullscreen is active, enabling or clearing
     * landscape-only overrides as the user rotates between portrait and landscape.
     */
    fun onConfigurationChanged(
        activity: Activity,
        newConfig: Configuration,
        reapplyBarTheme: (() -> Unit)? = null,
    ) {
        if (pipActiveActivities[activity] == true) {
            enterLandscapeFullScreen(activity)
            return
        }
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            enterLandscapeFullScreen(activity)
        } else if (exitLandscapeFullScreen(activity, restoreCutoutMode = true)) {
            reapply(activity)
            reapplyBarTheme?.invoke()
        }
    }

    private fun enterLandscapeFullScreen(activity: Activity) {
        val window = activity.window ?: return
        val decorView = window.decorView
        val contentView = decorView.findViewById<View>(android.R.id.content)

        if (!savedLandscapeStates.containsKey(activity)) {
            val previousCutoutMode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && activity.isEdgeToEdgeDisabled()) {
                    window.attributes.layoutInDisplayCutoutMode
                } else {
                    null
                }
            val hadNoLimits =
                (window.attributes.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS) != 0
            savedLandscapeStates[activity] =
                SavedWindowState(
                    decorBackground = decorView.background,
                    cutoutMode = previousCutoutMode,
                    hadLayoutNoLimits = hadNoLimits,
                    contentPaddingLeft = contentView?.paddingLeft ?: 0,
                    contentPaddingTop = contentView?.paddingTop ?: 0,
                    contentPaddingRight = contentView?.paddingRight ?: 0,
                    contentPaddingBottom = contentView?.paddingBottom ?: 0,
                )
        }

        // Remove the decorView insets background listener installed by setSystemBarsBackground()
        // so it cannot paint white/grey/frame-color edge strips in fullscreen or PiP.
        ViewCompat.setOnApplyWindowInsetsListener(decorView, null)
        decorView.background = ColorDrawable(Color.BLACK)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && activity.isEdgeToEdgeDisabled()) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            window.attributes = lp
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)

        val controller = WindowCompat.getInsetsController(window, decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        contentView?.let {
            it.setPadding(0, 0, 0, 0)
            ViewCompat.requestApplyInsets(it)
        }

        _landscapeFullScreen.value = true
    }

    /**
     * Restores window state saved by [enterLandscapeFullScreen].
     * Returns true if overrides were active and restored, false otherwise.
     */
    private fun exitLandscapeFullScreen(
        activity: Activity,
        restoreCutoutMode: Boolean,
    ): Boolean {
        val saved = savedLandscapeStates.remove(activity) ?: return false
        val window = activity.window
        val decorView = window?.decorView
        val contentView = decorView?.findViewById<View>(android.R.id.content)

        decorView?.background = saved.decorBackground

        if (window != null && !saved.hadLayoutNoLimits) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        }

        if (restoreCutoutMode &&
            saved.cutoutMode != null &&
            window != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            activity.isEdgeToEdgeDisabled()
        ) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = saved.cutoutMode
            window.attributes = lp
        }

        contentView?.let {
            it.setPadding(
                saved.contentPaddingLeft,
                saved.contentPaddingTop,
                saved.contentPaddingRight,
                saved.contentPaddingBottom,
            )
            ViewCompat.requestApplyInsets(it)
        }

        _landscapeFullScreen.value = false
        return true
    }

    private fun apply(
        activity: Activity,
        choice: FullScreen,
    ) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val hidden = hiddenBars(choice)
        controller.show(WindowInsetsCompat.Type.systemBars() and hidden.inv())
        if (hidden != 0) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(hidden)
        }
    }
}
