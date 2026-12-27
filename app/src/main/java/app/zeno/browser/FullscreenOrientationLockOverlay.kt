/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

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
import android.widget.LinearLayout
import android.widget.TextView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.SwipeGestureLayout

/**
 * Fullscreen video overlay with orientation lock/unlock and PiP controls.
 *
 * - Visible ONLY in fullscreen mode.
 * - Uses a non-consuming touch observer in [SwipeGestureLayout.dispatchTouchEvent] so controls
 *   reappear every time the user taps the video screen, even when EngineView consumes the touch.
 * - Automatically hides after [AUTO_HIDE_DELAY_MS] of inactivity.
 * - Locks the current screen orientation via [ActivityInfo.SCREEN_ORIENTATION_LOCKED] and restores
 *   natural rotation via [ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED] when unlocked or exiting fullscreen.
 */
object FullscreenOrientationLockOverlay {
    private const val AUTO_HIDE_DELAY_MS = 3500L
    private const val BUTTON_SIZE_DP = 44
    private const val BUTTON_GAP_DP = 10
    private const val END_MARGIN_DP = 16
    private const val FADE_DURATION_MS = 180L
    private const val TAG_CONTAINER = "zeno_fullscreen_media_overlay"
    private const val TAG_LEGACY_BUTTON = "zeno_fullscreen_orientation_lock"

    private val COLOR_BG_IDLE = Color.argb(150, 24, 24, 28)
    private val COLOR_BG_ACTIVE = Color.argb(215, 232, 121, 165) // soft Zeno rose tint

    private val handler = Handler(Looper.getMainLooper())
    private var hideRunnable: Runnable? = null
    private var locked = false
    private var hiddenForPip = false
    private var onPipClickAction: (() -> Unit)? = null

    private var containerRef: WeakReference<LinearLayout>? = null
    private var orientationButtonRef: WeakReference<ImageButton>? = null
    private var pipButtonRef: WeakReference<ImageButton>? = null
    private var speedButtonRef: WeakReference<TextView>? = null
    private var observedTouchHost: WeakReference<SwipeGestureLayout>? = null

    /** Shows or hides the fullscreen orientation lock and PiP controls. */
    fun onFullScreenChanged(
        activity: Activity,
        rootContainer: ViewGroup,
        touchHost: View,
        inFullScreen: Boolean,
        @Suppress("UNUSED_PARAMETER") sessionId: String? = null,
        onPipClick: (() -> Unit)? = null,
    ) {
        if (!inFullScreen) {
            release(activity, rootContainer, touchHost)
            return
        }

        onPipClickAction = onPipClick
        hiddenForPip = activity.isInPictureInPictureMode

        // Rebuild cleanly so we never accumulate duplicate buttons or stale Activity listeners.
        clearOverlayViews(rootContainer)
        clearTouchObserver(touchHost)

        val container = createOverlay(activity)
        rootContainer.addView(container)
        containerRef = WeakReference(container)

        updateOrientationAppearance(orientationButtonRef?.get())
        if (!hiddenForPip) {
            showTemporarily(container)
        } else {
            container.visibility = View.GONE
            container.alpha = 0f
        }

        val gestureLayout = touchHost as? SwipeGestureLayout
        if (gestureLayout != null) {
            observedTouchHost = WeakReference(gestureLayout)
            gestureLayout.onTouchObserver = { event ->
                if (!hiddenForPip && event.actionMasked == MotionEvent.ACTION_DOWN) {
                    containerRef?.get()?.let(::showTemporarily)
                }
            }
        }
    }

    /** Hides fullscreen overlay buttons while in PiP mode and restores visibility on exit. */
    fun setHiddenForPip(hidden: Boolean) {
        hiddenForPip = hidden
        val container = containerRef?.get() ?: return
        if (hidden) {
            cancelAutoHide()
            container.animate().cancel()
            container.alpha = 0f
            container.visibility = View.GONE
        } else {
            showTemporarily(container)
        }
    }

    /** Refreshes the visible fullscreen badge after a speed change from another app surface. */
    fun refreshPlaybackSpeed() {
        val target = speedButtonRef?.get() ?: return
        target.text = formatSpeed(SpeedController.speed(target.context))
    }

    /** Cleans up overlay views, cancels auto-hide timers, and restores natural screen rotation. */
    fun release(
        activity: Activity?,
        rootContainer: ViewGroup?,
        touchHost: View?,
    ) {
        cancelAutoHide()
        hiddenForPip = false
        onPipClickAction = null
        clearTouchObserver(touchHost)
        clearOverlayViews(rootContainer)

        if (locked) {
            locked = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun clearTouchObserver(touchHost: View?) {
        observedTouchHost?.get()?.onTouchObserver = null
        observedTouchHost = null
        (touchHost as? SwipeGestureLayout)?.onTouchObserver = null
    }

    private fun clearOverlayViews(rootContainer: ViewGroup?) {
        containerRef?.get()?.let { existing ->
            existing.animate().cancel()
            (existing.parent as? ViewGroup)?.removeView(existing)
        }
        rootContainer?.findViewWithTag<View>(TAG_CONTAINER)?.let { existing ->
            existing.animate().cancel()
            (existing.parent as? ViewGroup)?.removeView(existing)
        }
        rootContainer?.findViewWithTag<View>(TAG_LEGACY_BUTTON)?.let { existing ->
            existing.animate().cancel()
            (existing.parent as? ViewGroup)?.removeView(existing)
        }
        containerRef = null
        orientationButtonRef = null
        pipButtonRef = null
        speedButtonRef = null
    }

    private fun createOverlay(activity: Activity): LinearLayout {
        val density = activity.resources.displayMetrics.density
        val buttonSizePx = (BUTTON_SIZE_DP * density).toInt()
        val gapPx = (BUTTON_GAP_DP * density).toInt()
        val endMarginPx = (END_MARGIN_DP * density).toInt()
        val padPx = (10 * density).toInt()

        val root =
            LinearLayout(activity).apply {
                tag = TAG_CONTAINER
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                elevation = 16f * density
                alpha = 0f
                visibility = View.GONE
                layoutParams =
                    CoordinatorLayout.LayoutParams(
                        CoordinatorLayout.LayoutParams.WRAP_CONTENT,
                        CoordinatorLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        gravity = Gravity.END or Gravity.CENTER_VERTICAL
                        marginEnd = endMarginPx
                    }
            }

        val orientationButton =
            ImageButton(activity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(padPx, padPx, padPx, padPx)
                setOnClickListener {
                    locked = !locked
                    activity.requestedOrientation =
                        if (locked) {
                            ActivityInfo.SCREEN_ORIENTATION_LOCKED
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    updateOrientationAppearance(this)
                    showTemporarily(root)
                }
            }
        root.addView(
            orientationButton,
            LinearLayout.LayoutParams(buttonSizePx, buttonSizePx),
        )
        orientationButtonRef = WeakReference(orientationButton)

        val speedButton = TextView(activity).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(COLOR_BG_IDLE) }
            text = formatSpeed(SpeedController.speed(activity))
            contentDescription = activity.getString(R.string.zeno_playback_speed_title)
            setOnClickListener {
                val panel = root.findViewWithTag<LinearLayout>("zeno_fullscreen_speed_panel")
                panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                showTemporarily(root)
            }
        }
        root.addView(speedButton, LinearLayout.LayoutParams(buttonSizePx, buttonSizePx).apply { topMargin = gapPx })
        speedButtonRef = WeakReference(speedButton)

        val speedPanel = LinearLayout(activity).apply {
            tag = "zeno_fullscreen_speed_panel"
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply { cornerRadius = 12 * density; setColor(Color.argb(225, 24, 24, 28)) }
            visibility = View.GONE
        }
        val stepRow = LinearLayout(activity).apply { gravity = Gravity.CENTER }
        fun addSpeedAction(label: String, value: () -> Double, parent: LinearLayout) {
            val action = TextView(activity).apply {
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding((8 * density).toInt(), (7 * density).toInt(), (8 * density).toInt(), (7 * density).toInt())
                setOnClickListener {
                    SpeedController.set(activity, value())
                    speedButton.text = formatSpeed(SpeedController.speed(activity))
                    showTemporarily(root)
                }
            }
            parent.addView(action)
        }
        addSpeedAction("−0.1", { SpeedController.speed(activity) - 0.1 }, stepRow)
        addSpeedAction("+0.1", { SpeedController.speed(activity) + 0.1 }, stepRow)
        addSpeedAction("1x", { 1.0 }, stepRow)
        speedPanel.addView(stepRow)
        val presetRow = LinearLayout(activity).apply { gravity = Gravity.CENTER }
        PlaybackSpeeds.PRESETS.forEach { preset -> addSpeedAction(formatSpeed(preset), { preset }, presetRow) }
        speedPanel.addView(presetRow)
        root.addView(speedPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = gapPx })

        if (onPipClickAction != null && ZenoMediaPip.isPipAllowed(activity)) {
            val pipButton =
                ImageButton(activity).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(padPx, padPx, padPx, padPx)
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(COLOR_BG_IDLE)
                        }
                    val drawable = ContextCompat.getDrawable(activity, R.drawable.ic_zeno_pip_24)?.mutate()
                    drawable?.setTint(Color.WHITE)
                    setImageDrawable(drawable)
                    contentDescription = activity.getString(R.string.zeno_fullscreen_enter_pip)
                    setOnClickListener {
                        onPipClickAction?.invoke()
                    }
                }
            val pipButtonParams =
                LinearLayout.LayoutParams(buttonSizePx, buttonSizePx).apply {
                    topMargin = gapPx
                }
            root.addView(pipButton, pipButtonParams)
            pipButtonRef = WeakReference(pipButton)
        }

        return root
    }

    private fun updateOrientationAppearance(button: ImageButton?) {
        val target = button ?: return
        val context = target.context
        target.background =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (locked) COLOR_BG_ACTIVE else COLOR_BG_IDLE)
            }
        val iconRes =
            if (locked) {
                iconsR.drawable.mozac_ic_lock_24
            } else {
                iconsR.drawable.mozac_ic_lock_24
            }
        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
        drawable?.setTint(Color.WHITE)
        target.setImageDrawable(drawable)
        target.contentDescription =
            context.getString(
                if (locked) {
                    R.string.zeno_fullscreen_unlock_orientation
                } else {
                    R.string.zeno_fullscreen_lock_orientation
                },
            )
    }

    private fun formatSpeed(value: Double): String = "${"%.1f".format(java.util.Locale.ROOT, value)}x"

    private fun showTemporarily(view: View) {
        if (hiddenForPip) return
        cancelAutoHide()
        view.animate().cancel()
        if (view.visibility != View.VISIBLE) {
            view.visibility = View.VISIBLE
        }
        view.animate()
            .alpha(1f)
            .setDuration(FADE_DURATION_MS)
            .withEndAction(null)
            .start()

        val runnable =
            Runnable {
                view.animate()
                    .alpha(0f)
                    .setDuration(FADE_DURATION_MS)
                    .withEndAction {
                        view.visibility = View.GONE
                    }
                    .start()
            }
        hideRunnable = runnable
        handler.postDelayed(runnable, AUTO_HIDE_DELAY_MS)
    }

    private fun cancelAutoHide() {
        hideRunnable?.let(handler::removeCallbacks)
        hideRunnable = null
    }
}
