/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * Fullscreen video orientation lock/unlock button shown on the right side of fullscreen playback.
 *
 * - Visible ONLY in fullscreen mode.
 * - Appears when the user touches the screen (matching video player controls).
 * - Automatically hides after [AUTO_HIDE_DELAY_MS] of inactivity.
 * - Locks the current screen orientation via [ActivityInfo.SCREEN_ORIENTATION_LOCKED] and restores
 *   natural rotation via [ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED] when unlocked or exiting fullscreen.
 */
object FullscreenOrientationLockOverlay {
    private const val AUTO_HIDE_DELAY_MS = 3500L
    private const val BUTTON_SIZE_DP = 44
    private const val END_MARGIN_DP = 16
    private const val FADE_DURATION_MS = 180L
    private const val TAG_BUTTON = "zeno_fullscreen_orientation_lock"

    private val handler = Handler(Looper.getMainLooper())
    private var hideRunnable: Runnable? = null
    private var locked = false
    private var buttonRef: ImageButton? = null
    private var previousTouchListener: View.OnTouchListener? = null

    /** Shows or hides the orientation lock overlay as fullscreen mode changes. */
    @SuppressLint("ClickableViewAccessibility")
    fun onFullScreenChanged(
        activity: Activity,
        rootContainer: ViewGroup,
        touchHost: View,
        inFullScreen: Boolean,
    ) {
        if (!inFullScreen) {
            release(activity, rootContainer, touchHost)
            return
        }

        val button = ensureButton(activity, rootContainer)
        buttonRef = button
        updateButtonAppearance(button)
        showTemporarily(button)

        // Non-consuming touch listener reveals the lock icon whenever the player controls are summoned.
        touchHost.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                buttonRef?.let(::showTemporarily)
            }
            false
        }
    }

    /** Cleans up the button, cancels auto-hide timers, and restores natural screen rotation. */
    fun release(
        activity: Activity?,
        rootContainer: ViewGroup?,
        touchHost: View?,
    ) {
        cancelAutoHide()
        touchHost?.setOnTouchListener(previousTouchListener)
        previousTouchListener = null

        buttonRef?.let { btn ->
            (btn.parent as? ViewGroup)?.removeView(btn)
        }
        rootContainer?.findViewWithTag<View>(TAG_BUTTON)?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
        }
        buttonRef = null

        if (locked) {
            locked = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun ensureButton(
        activity: Activity,
        container: ViewGroup,
    ): ImageButton {
        val existing = container.findViewWithTag<ImageButton>(TAG_BUTTON)
        if (existing != null) return existing

        val density = activity.resources.displayMetrics.density
        val sizePx = (BUTTON_SIZE_DP * density).toInt()
        val endMarginPx = (END_MARGIN_DP * density).toInt()
        val padPx = (10 * density).toInt()

        val button =
            ImageButton(activity).apply {
                tag = TAG_BUTTON
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(padPx, padPx, padPx, padPx)
                elevation = 16f * density
                alpha = 0f
                visibility = View.GONE
                setOnClickListener {
                    locked = !locked
                    activity.requestedOrientation =
                        if (locked) {
                            ActivityInfo.SCREEN_ORIENTATION_LOCKED
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    updateButtonAppearance(this)
                    showTemporarily(this)
                }
            }

        val params =
            CoordinatorLayout.LayoutParams(sizePx, sizePx).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                marginEnd = endMarginPx
            }
        container.addView(button, params)
        return button
    }

    private fun updateButtonAppearance(button: ImageButton) {
        val bg =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    if (locked) {
                        Color.argb(210, 232, 121, 165) // soft Zeno rose tint when locked
                    } else {
                        Color.argb(150, 24, 24, 28)
                    },
                )
            }
        button.background = bg
        val iconRes =
            if (locked) {
                iconsR.drawable.mozac_ic_lock_24
            } else {
                iconsR.drawable.mozac_ic_lock_slash_24
            }
        val drawable = ContextCompat.getDrawable(button.context, iconRes)?.mutate()
        drawable?.setTint(Color.WHITE)
        button.setImageDrawable(drawable)
        button.contentDescription =
            button.context.getString(
                if (locked) {
                    R.string.zeno_fullscreen_orientation_unlock
                } else {
                    R.string.zeno_fullscreen_orientation_lock
                },
            )
    }

    private fun showTemporarily(button: ImageButton) {
        cancelAutoHide()
        if (button.visibility != View.VISIBLE) {
            button.alpha = 0f
            button.visibility = View.VISIBLE
        }
        button.animate().cancel()
        button.animate().alpha(1f).setDuration(FADE_DURATION_MS).start()

        val runnable =
            Runnable {
                button.animate().cancel()
                button.animate()
                    .alpha(0f)
                    .setDuration(FADE_DURATION_MS)
                    .withEndAction { button.visibility = View.GONE }
                    .start()
            }
        hideRunnable = runnable
        handler.postDelayed(runnable, AUTO_HIDE_DELAY_MS)
    }

    private fun cancelAutoHide() {
        hideRunnable?.let { handler.removeCallbacks(it) }
        hideRunnable = null
    }
}
