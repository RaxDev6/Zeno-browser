/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.text.InputType
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.SwipeGestureLayout
import kotlin.math.abs

/**
 * Fullscreen video overlay with orientation lock/unlock and playback speed controls.
 *
 * - Visible ONLY in fullscreen mode.
 * - Uses a non-consuming touch observer in [SwipeGestureLayout.dispatchTouchEvent] so controls
 *   reappear every time the user taps the video screen, even when EngineView consumes the touch.
 * - Automatically hides after [AUTO_HIDE_DELAY_MS] of inactivity (paused while the speed picker is open).
 * - Locks the current screen orientation via [ActivityInfo.SCREEN_ORIENTATION_LOCKED] and restores
 *   natural rotation via [ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED] when unlocked or exiting fullscreen.
 * - Applies playback speed changes immediately through [ZenoMediaControlsFeature].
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
    private val COLOR_PANEL_BG = Color.argb(215, 20, 20, 24)
    private val COLOR_CHIP_SELECTED = Color.argb(225, 232, 121, 165)

    private val handler = Handler(Looper.getMainLooper())
    private val overlayScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusJob: Job? = null
    private var optionsJob: Job? = null
    private var hideRunnable: Runnable? = null
    private var locked = false
    private var speedPickerOpen = false
    private var hiddenForPip = false
    private var activeSessionId: String? = null
    private var onPipClickAction: (() -> Unit)? = null

    private var containerRef: WeakReference<LinearLayout>? = null
    private var orientationButtonRef: WeakReference<ImageButton>? = null
    private var speedButtonRef: WeakReference<TextView>? = null
    private var pipButtonRef: WeakReference<ImageButton>? = null
    private var speedPanelRef: WeakReference<HorizontalScrollView>? = null
    private val speedChipViews = mutableListOf<Pair<Float, WeakReference<TextView>>>()
    private var observedTouchHost: WeakReference<SwipeGestureLayout>? = null

    /** Shows or hides the fullscreen orientation, playback speed, and PiP controls. */
    fun onFullScreenChanged(
        activity: Activity,
        rootContainer: ViewGroup,
        touchHost: View,
        inFullScreen: Boolean,
        sessionId: String? = null,
        onPipClick: (() -> Unit)? = null,
    ) {
        if (!inFullScreen) {
            release(activity, rootContainer, touchHost)
            return
        }

        PlaybackSpeedController.ensureLoaded(activity)
        activeSessionId = sessionId
        onPipClickAction = onPipClick
        hiddenForPip = activity.isInPictureInPictureMode

        // Rebuild cleanly so we never accumulate duplicate buttons or stale Activity listeners.
        clearOverlayViews(rootContainer)
        clearTouchObserver(touchHost)

        val container = createOverlay(activity)
        rootContainer.addView(container)
        containerRef = WeakReference(container)

        updateOrientationAppearance(orientationButtonRef?.get())
        updateSpeedAppearance(PlaybackSpeedController.getSpeedForTab(activeSessionId))
        PlaybackSpeedController.reapplyCurrentSpeed(activity, activeSessionId)
        if (!hiddenForPip) {
            showTemporarily(container)
        } else {
            container.visibility = View.GONE
            container.alpha = 0f
        }

        statusJob?.cancel()
        statusJob =
            overlayScope.launch {
                PlaybackSpeedController.currentSpeed.collect { speed ->
                    updateSpeedAppearance(speed)
                }
            }

        optionsJob?.cancel()
        optionsJob =
            overlayScope.launch {
                PlaybackSpeedController.enabledSpeedOptions.collect { options ->
                    rebuildSpeedChips(activity, options)
                    updateSpeedAppearance(PlaybackSpeedController.currentSpeed.value)
                }
            }

        val gestureLayout = touchHost as? SwipeGestureLayout
        if (gestureLayout != null) {
            observedTouchHost = WeakReference(gestureLayout)
            gestureLayout.onTouchObserver = { event ->
                if (!hiddenForPip && event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val overlay = containerRef?.get()
                    if (overlay != null) {
                        val insideOverlay = isTouchInsideView(overlay, event)
                        if (speedPickerOpen) {
                            if (!insideOverlay) {
                                hideSpeedPicker()
                                showTemporarily(overlay)
                            } else {
                                cancelAutoHide()
                            }
                        } else {
                            // Refresh speed label in case it was changed from the 3-dot menu or site controls.
                            updateSpeedAppearance(PlaybackSpeedController.currentSpeed.value)
                            showTemporarily(overlay)
                        }
                    }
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
            hideSpeedPicker()
            container.animate().cancel()
            container.alpha = 0f
            container.visibility = View.GONE
        } else {
            updateSpeedAppearance(PlaybackSpeedController.currentSpeed.value)
            showTemporarily(container)
        }
    }

    /** Cleans up overlay views, cancels auto-hide timers, and restores natural screen rotation. */
    fun release(
        activity: Activity?,
        rootContainer: ViewGroup?,
        touchHost: View?,
    ) {
        cancelAutoHide()
        statusJob?.cancel()
        statusJob = null
        optionsJob?.cancel()
        optionsJob = null
        speedPickerOpen = false
        hiddenForPip = false
        activeSessionId = null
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
        speedButtonRef = null
        pipButtonRef = null
        speedPanelRef = null
        speedChipViews.clear()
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
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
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

        // Speed selector panel placed to the left of the right-side buttons when expanded.
        val speedPanel = createSpeedPanel(activity, density)
        val panelParams =
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = gapPx
            }
        root.addView(speedPanel, panelParams)
        speedPanelRef = WeakReference(speedPanel)

        // Right-side vertical stack: orientation lock + playback speed button.
        val buttonColumn =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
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
                    if (!speedPickerOpen) {
                        showTemporarily(root)
                    }
                }
            }
        buttonColumn.addView(
            orientationButton,
            LinearLayout.LayoutParams(buttonSizePx, buttonSizePx),
        )
        orientationButtonRef = WeakReference(orientationButton)

        val speedButton =
            TextView(activity).apply {
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                includeFontPadding = false
                contentDescription = activity.getString(R.string.zeno_fullscreen_playback_speed)
                setOnClickListener {
                    if (speedPickerOpen) {
                        hideSpeedPicker()
                        showTemporarily(root)
                    } else {
                        showSpeedPicker(root)
                    }
                }
            }
        val speedButtonParams =
            LinearLayout.LayoutParams(buttonSizePx, buttonSizePx).apply {
                topMargin = gapPx
            }
        buttonColumn.addView(speedButton, speedButtonParams)
        speedButtonRef = WeakReference(speedButton)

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
                        hideSpeedPicker()
                        onPipClickAction?.invoke()
                    }
                }
            val pipButtonParams =
                LinearLayout.LayoutParams(buttonSizePx, buttonSizePx).apply {
                    topMargin = gapPx
                }
            buttonColumn.addView(pipButton, pipButtonParams)
            pipButtonRef = WeakReference(pipButton)
        }

        root.addView(
            buttonColumn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        return root
    }

    private fun rebuildSpeedChips(
        activity: Activity,
        enabledSpeeds: List<Float>,
    ) {
        val scroll = speedPanelRef?.get() ?: return
        val row = scroll.getChildAt(0) as? LinearLayout ?: return
        val density = activity.resources.displayMetrics.density
        populateSpeedRow(activity, row, density, enabledSpeeds)
    }

    private fun populateSpeedRow(
        activity: Activity,
        row: LinearLayout,
        density: Float,
        enabledSpeeds: List<Float>,
    ) {
        row.removeAllViews()
        speedChipViews.clear()
        val chipHPad = (10 * density).toInt()
        val chipVPad = (8 * density).toInt()
        val chipGap = (2 * density).toInt()

        enabledSpeeds.forEachIndexed { index, speed ->
            val chip =
                TextView(activity).apply {
                    text = PlaybackSpeedController.formatSpeed(speed)
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    includeFontPadding = false
                    setPadding(chipHPad, chipVPad, chipHPad, chipVPad)
                    setOnClickListener {
                        PlaybackSpeedController.setPlaybackSpeed(
                            context = it.context,
                            speed = speed,
                            saveAsDefault = false,
                            tabId = activeSessionId,
                        )
                        updateSpeedAppearance(speed)
                        hideSpeedPicker()
                        containerRef?.get()?.let(::showTemporarily)
                    }
                }
            val lp =
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (index > 0) marginStart = chipGap
                }
            row.addView(chip, lp)
            speedChipViews.add(speed to WeakReference(chip))
        }

        val customChip =
            TextView(activity).apply {
                text = activity.getString(R.string.zeno_playback_speed_custom)
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                includeFontPadding = false
                setPadding(chipHPad, chipVPad, chipHPad, chipVPad)
                setOnClickListener {
                    cancelAutoHide()
                    hideSpeedPicker()
                    showCustomSpeedDialog(activity)
                }
            }
        row.addView(
            customChip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = chipGap
            },
        )
    }

    private fun createSpeedPanel(
        activity: Activity,
        density: Float,
    ): HorizontalScrollView {
        val scroll =
            HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                visibility = View.GONE
                alpha = 0f
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 22f * density
                        setColor(COLOR_PANEL_BG)
                    }
            }

        val row =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val hPad = (6 * density).toInt()
                val vPad = (4 * density).toInt()
                setPadding(hPad, vPad, hPad, vPad)
            }

        populateSpeedRow(
            activity = activity,
            row = row,
            density = density,
            enabledSpeeds = PlaybackSpeedController.enabledSpeedOptions.value,
        )

        scroll.addView(row)
        return scroll
    }

    private fun showCustomSpeedDialog(activity: Activity) {
        val current = PlaybackSpeedController.currentSpeed.value
        val stepCount = ((PlaybackSpeedController.MAX_SPEED - PlaybackSpeedController.MIN_SPEED) / 0.05f).toInt()
        val initialProgress = ((current - PlaybackSpeedController.MIN_SPEED) / 0.05f).toInt().coerceIn(0, stepCount)
        val density = activity.resources.displayMetrics.density
        val pad = (20 * density).toInt()

        val label =
            TextView(activity).apply {
                text = PlaybackSpeedController.formatSpeed(current)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        var selectedSpeed = current
        val input =
            EditText(activity).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                hint = "0.25 - 4.0"
                setText("%.2f".format(current).trimEnd('0').trimEnd('.'))
                gravity = Gravity.CENTER
            }
        val seekBar =
            SeekBar(activity).apply {
                max = stepCount
                progress = initialProgress
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                            selectedSpeed =
                                (PlaybackSpeedController.MIN_SPEED + progress * 0.05f)
                                    .coerceIn(PlaybackSpeedController.MIN_SPEED, PlaybackSpeedController.MAX_SPEED)
                            label.text = PlaybackSpeedController.formatSpeed(selectedSpeed)
                            if (fromUser) {
                                input.setText("%.2f".format(selectedSpeed).trimEnd('0').trimEnd('.'))
                            }
                        }

                        override fun onStartTrackingTouch(sb: SeekBar?) = Unit

                        override fun onStopTrackingTouch(sb: SeekBar?) = Unit
                    },
                )
            }
        val content =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad / 2)
                addView(label)
                addView(
                    seekBar,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = (12 * density).toInt() },
                )
                addView(
                    input,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = (8 * density).toInt() },
                )
            }
        if (activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity)
            .setTitle(R.string.zeno_playback_speed_custom_title)
            .setView(content)
            .setPositiveButton(R.string.zeno_playback_speed_custom_apply) { _, _ ->
                val typed = input.text?.toString()?.toFloatOrNull()
                val finalSpeed =
                    if (typed != null) {
                        PlaybackSpeedController.normalizeSpeed(typed)
                    } else {
                        selectedSpeed
                    }
                PlaybackSpeedController.setPlaybackSpeed(
                    context = activity,
                    speed = finalSpeed,
                    saveAsDefault = false,
                    tabId = activeSessionId,
                )
                updateSpeedAppearance(finalSpeed)
                containerRef?.get()?.let(::showTemporarily)
            }
            .setNegativeButton(R.string.zeno_cancel) { _, _ ->
                containerRef?.get()?.let(::showTemporarily)
            }
            .show()
    }

    private fun updateOrientationAppearance(button: ImageButton?) {
        button ?: return
        button.background =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (locked) COLOR_BG_ACTIVE else COLOR_BG_IDLE)
            }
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

    private fun updateSpeedAppearance(speed: Float) {
        val isCustomSpeed = abs(speed - 1.0f) > 0.001f
        speedButtonRef?.get()?.let { btn ->
            btn.text = PlaybackSpeedController.formatSpeed(speed)
            btn.background =
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (isCustomSpeed) COLOR_BG_ACTIVE else COLOR_BG_IDLE)
                }
        }
        val density = speedButtonRef?.get()?.resources?.displayMetrics?.density ?: 1f
        speedChipViews.forEach { (chipSpeed, chipViewRef) ->
            val chipView = chipViewRef.get() ?: return@forEach
            val selected = abs(chipSpeed - speed) < 0.001f
            chipView.typeface =
                Typeface.create(
                    Typeface.DEFAULT,
                    if (selected) Typeface.BOLD else Typeface.NORMAL,
                )
            chipView.background =
                if (selected) {
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 16f * density
                        setColor(COLOR_CHIP_SELECTED)
                    }
                } else {
                    null
                }
        }
    }

    private fun showSpeedPicker(container: LinearLayout) {
        speedPickerOpen = true
        cancelAutoHide()
        updateSpeedAppearance(PlaybackSpeedController.currentSpeed.value)

        container.animate().cancel()
        if (container.visibility != View.VISIBLE) {
            container.alpha = 0f
            container.visibility = View.VISIBLE
        }
        container.animate().alpha(1f).setDuration(FADE_DURATION_MS).start()

        speedPanelRef?.get()?.let { panel ->
            panel.animate().cancel()
            panel.alpha = 0f
            panel.visibility = View.VISIBLE
            panel.animate().alpha(1f).setDuration(FADE_DURATION_MS).start()
        }
    }

    private fun hideSpeedPicker() {
        speedPickerOpen = false
        speedPanelRef?.get()?.let { panel ->
            panel.animate().cancel()
            if (panel.visibility == View.VISIBLE) {
                panel.animate()
                    .alpha(0f)
                    .setDuration(FADE_DURATION_MS)
                    .withEndAction { panel.visibility = View.GONE }
                    .start()
            }
        }
    }

    private fun showTemporarily(container: LinearLayout) {
        cancelAutoHide()
        if (container.visibility != View.VISIBLE) {
            container.alpha = 0f
            container.visibility = View.VISIBLE
        }
        container.animate().cancel()
        container.animate().alpha(1f).setDuration(FADE_DURATION_MS).start()

        val runnable =
            Runnable {
                if (speedPickerOpen) return@Runnable
                hideSpeedPicker()
                container.animate().cancel()
                container.animate()
                    .alpha(0f)
                    .setDuration(FADE_DURATION_MS)
                    .withEndAction { container.visibility = View.GONE }
                    .start()
            }
        hideRunnable = runnable
        handler.postDelayed(runnable, AUTO_HIDE_DELAY_MS)
    }

    private fun cancelAutoHide() {
        hideRunnable?.let { handler.removeCallbacks(it) }
        hideRunnable = null
    }

    private fun isTouchInsideView(
        view: View,
        event: MotionEvent,
    ): Boolean {
        if (view.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val x = event.rawX
        val y = event.rawY
        return x >= loc[0] && x <= loc[0] + view.width && y >= loc[1] && y <= loc[1] + view.height
    }
}
