/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import org.mozilla.fenix.ext.components
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.Navigation
import app.zeno.browser.AnimationLevel
import app.zeno.browser.PreferencesSidebarModeStore
import app.zeno.browser.SidebarGate
import app.zeno.browser.theme.ZenoBrowserThemes
import org.mozilla.fenix.HomeActivity
import org.mozilla.fenix.R
import org.mozilla.fenix.components.toolbar.ToolbarPosition
import java.lang.ref.WeakReference
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Centralised animation helpers for Zeno Browser.
 *
 * Implements the single unified New Tab opening transition:
 * 1. A compact dark rounded card anchored at the top-left of the content area sweeps outward
 *    (FastOutSlowIn) while the remaining content gently dims toward black.
 * 2. At full opaque coverage, the new tab is created/selected behind the curtain and held briefly
 *    so there is zero flicker, zero old-homepage flash, and no fragment transition jump.
 * 3. The curtain smoothly fades out (EaseOut) to reveal the newly created tab.
 *
 * Uses direct GPU DisplayList drawing (`drawRect` / `drawRoundRect`) with zero bitmaps, blurs,
 * `clipPath`, or container scaling for steady performance on Android 11 and lower-end devices.
 */
object ZenoAnimations {
    /** FastOutSlowIn curve matching the sweeping top-left collapse/expand phase. */
    val ExpandInterpolator = PathInterpolator(0.4f, 0.0f, 0.2f, 1.0f)

    /** Smooth EaseOut curve for revealing the newly created tab. */
    val FadeRevealInterpolator = PathInterpolator(0.0f, 0.0f, 0.2f, 1.0f)

    /** Material 3 Emphasized Decelerate — retained for shared motion helpers. */
    val RevealInterpolator = PathInterpolator(0.20f, 0.0f, 0.0f, 1.0f)

    /** Snappy, gentle-settle interpolator for tab switches, closes, menus, and dialogs. */
    val SettleInterpolator = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    private const val NEW_TAB_DURATION_MS = 500L
    private const val NEW_TAB_REDUCED_DURATION_MS = 240L
    private const val TOOLBAR_CLEARANCE_DP = 56f

    private var activeOverlayRef: WeakReference<ZenoNewTabTransitionOverlay>? = null
    private var hostActivityRef: WeakReference<Activity>? = null

    /** Returns true while a New Tab transition overlay is actively running. */
    fun isNewTabTransitionActive(): Boolean = activeOverlayRef?.get()?.isRunning == true

    /**
     * Cancels any in-flight view-property animation on [R.id.container] and restores identity
     * transforms so GeckoView surfaces never clip, alpha-blend, or show black border gaps.
     */
    fun resetContainerTransform(activity: Activity) {
        val target = activity.findViewById<View>(R.id.container) ?: return
        target.animate().cancel()
        target.alpha = 1f
        target.scaleX = 1f
        target.scaleY = 1f
        target.translationY = 0f
    }

    /** Registers the currently active [HomeActivity] so middleware can trigger transitions safely. */
    fun registerHostActivity(activity: Activity) {
        hostActivityRef = WeakReference(activity)
    }

    /** Clears the registered host activity reference and cancels any in-flight overlay for it. */
    fun unregisterHostActivity(activity: Activity) {
        if (hostActivityRef?.get() === activity) {
            activeOverlayRef?.get()?.cancelAndDetach(runPendingSwitch = false)
            activeOverlayRef = null
            hostActivityRef = null
        }
    }

    /**
     * Triggers the New Tab transition on the currently registered host activity and runs
     * [onSwitchTab] behind the opaque curtain (or immediately if no activity is attached
     * or animations are disabled).
     */
    fun playNewTabTransitionFromCurrentActivity(
        isPrivate: Boolean = false,
        onSwitchTab: () -> Unit,
    ) {
        val activity = hostActivityRef?.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onSwitchTab()
            return
        }
        playNewTabTransition(
            activity = activity,
            isPrivate = isPrivate,
            onSwitchTab = onSwitchTab,
        )
    }

    /**
     * Plays the unified New Tab transition over [activity]'s content viewport and invokes
     * [onSwitchTab] exactly once after the solid cover frame has been submitted.
     *
     * Never stacks with fragment or container animations, and falls back synchronously to
     * [onSwitchTab] when animations are disabled or the window is unavailable.
     */
    fun playNewTabTransition(
        activity: Activity,
        isPrivate: Boolean = false,
        onSwitchTab: () -> Unit,
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onSwitchTab()
            return
        }

        val userLevel = PreferencesSidebarModeStore.get(activity).animations.value
        val level = effectiveAnimationLevel(activity, userLevel)
        if (level == AnimationLevel.Off) {
            resetContainerTransform(activity)
            onSwitchTab()
            return
        }

        val root = activity.window?.decorView as? ViewGroup
        if (root == null || root.width <= 0 || root.height <= 0) {
            onSwitchTab()
            return
        }

        // Cancel any container transition so GeckoView layers never overlap or stay transformed.
        resetContainerTransform(activity)

        // Finish any previous in-flight transition cleanly so rapid taps never drop a tab or stack.
        activeOverlayRef?.get()?.let { previous ->
            activeOverlayRef = null
            previous.cancelAndDetach(runPendingSwitch = true)
        }

        val settings = (activity as? HomeActivity)?.components?.settings
        val coverColor =
            ZenoBrowserThemes.resolveSurfaceColor(
                context = activity,
                settings = settings,
                isPrivate = isPrivate,
            )

        val (contentTop, contentBottom) = computeContentBounds(activity, root)
        val reduced = level == AnimationLevel.Reduced
        val durationMs = if (reduced) NEW_TAB_REDUCED_DURATION_MS else NEW_TAB_DURATION_MS

        val activityRef = WeakReference(activity)
        var switchExecuted = false
        val dispatchSwitchOnce = {
            if (!switchExecuted) {
                switchExecuted = true
                val host = activityRef.get()
                if (host != null && !host.isFinishing && !host.isDestroyed) {
                    onSwitchTab()
                }
            }
        }

        val overlay =
            ZenoNewTabTransitionOverlay(
                context = activity,
                hostActivityRef = activityRef,
                hostRootRef = WeakReference(root),
                coverColor = coverColor,
                contentTop = contentTop,
                contentBottom = contentBottom,
                reduced = reduced,
                onCovered = dispatchSwitchOnce,
            )

        root.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        activeOverlayRef = WeakReference(overlay)
        overlay.start(
            durationMs = durationMs,
            onFinished = {
                dispatchSwitchOnce()
                if (activeOverlayRef?.get() === overlay) {
                    activeOverlayRef = null
                }
            },
        )
    }

    /**
     * Resolves the vertical bounds of the content area between system bars and visible toolbars
     * using the live [R.id.container] frame when available so IME/layout changes never misalign
     * or clip the transition overlay.
     */
    internal fun computeContentBounds(
        activity: Activity,
        root: ViewGroup,
    ): Pair<Float, Float> {
        val insets = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.systemBars())
        val sysTop = insets?.top ?: 0
        val sysBottom = insets?.bottom ?: 0
        val rootHeight = root.height
        val container = activity.findViewById<View>(R.id.container)
        val containerTop: Int
        val containerBottom: Int
        if (container != null && container.isLaidOut && container.height > 0) {
            val location = IntArray(2)
            container.getLocationInWindow(location)
            containerTop = max(location[1], sysTop)
            containerBottom = (location[1] + container.height).coerceIn(containerTop, rootHeight - sysBottom)
        } else {
            containerTop = sysTop
            containerBottom = (rootHeight - sysBottom).coerceAtLeast(sysTop)
        }

        val settings = (activity as? HomeActivity)?.components?.settings ?: return containerTop.toFloat() to containerBottom.toFloat()
        if (SidebarGate.toolbarHidden.value) {
            return containerTop.toFloat() to containerBottom.toFloat()
        }

        val currentDestId =
            runCatching { Navigation.findNavController(activity, R.id.container).currentDestination?.id }.getOrNull()
        if (currentDestId == R.id.tabManagementFragment) {
            return containerTop.toFloat() to containerBottom.toFloat()
        }

        val toolbarPx = (TOOLBAR_CLEARANCE_DP * activity.resources.displayMetrics.density).toInt()
        val isTopToolbar = settings.toolbarPosition == ToolbarPosition.TOP
        val top =
            if (isTopToolbar) {
                (containerTop + toolbarPx).coerceAtMost(containerBottom)
            } else {
                containerTop
            }
        val bottom =
            when {
                !isTopToolbar -> (containerBottom - toolbarPx).coerceAtLeast(top)
                settings.shouldUseExpandedToolbar -> (containerBottom - toolbarPx).coerceAtLeast(top)
                else -> containerBottom
            }
        return top.toFloat() to bottom.toFloat()
    }
}

/**
 * Transient GPU-accelerated overlay driving the three-phase New Tab transition:
 * - Phase 1 (0.00 -> 0.40): compact top-left rounded card expands across the content viewport
 *   while the remaining uncovered area subtly dims toward the theme surface color.
 * - Phase 2 (0.40 -> 0.64): solid opaque hold while the new tab is created/swapped out of sight.
 *   The tab switch is dispatched via `postOnAnimation` after the full cover frame commits, and
 *   the reveal animator starts cleanly afterward so heavy tab/fragment work can never skip the
 *   fade-out phase.
 * - Phase 3 (0.64 -> 1.00): smooth ease-out fade revealing the new tab.
 *
 * Uses `LAYER_TYPE_NONE` (direct GPU DisplayList drawing) and zero per-frame allocations for
 * smooth frame pacing on Android 11 and lower-end devices.
 */
private class ZenoNewTabTransitionOverlay(
    context: Context,
    private val hostActivityRef: WeakReference<Activity>,
    private val hostRootRef: WeakReference<ViewGroup>,
    coverColor: Int,
    private var contentTop: Float,
    private var contentBottom: Float,
    private val reduced: Boolean,
    private val onCovered: () -> Unit,
) : View(context) {
    private enum class Phase { Expand, Hold, FadeReveal, Done }

    private val density = context.resources.displayMetrics.density
    private val coverPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = coverColor
        }
    private val dimPaint =
        Paint().apply {
            style = Paint.Style.FILL
            color = coverColor
        }
    private val rect = RectF()
    private val maxCornerRadiusPx = 24f * density
    private val minStartWidthPx = 84f * density
    private val minStartHeightPx = 120f * density

    private val coverEndFraction = 0.40f
    private val holdEndFraction = if (reduced) 0.58f else 0.64f

    private var phase = Phase.Expand
    private var expandProgress = 0f
    private var fadeProgress = 0f
    private var coveredDispatched = false
    private var expandAnimator: ValueAnimator? = null
    private var revealAnimator: ValueAnimator? = null
    private var pendingSwitchRunnable: Runnable? = null
    private var detached = false
    private var onFinishedCallback: (() -> Unit)? = null

    private val layoutChangeListener =
        OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!detached) {
                refreshBounds()
            }
        }

    val isRunning: Boolean
        get() = !detached && phase != Phase.Done

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_NONE, null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        hostRootRef.get()?.addOnLayoutChangeListener(layoutChangeListener)
        refreshBounds()
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        refreshBounds()
    }

    private fun refreshBounds() {
        val activity = hostActivityRef.get() ?: return
        val root = hostRootRef.get() ?: return
        if (root.width <= 0 || root.height <= 0) return
        val (newTop, newBottom) = ZenoAnimations.computeContentBounds(activity, root)
        if (newTop != contentTop || newBottom != contentBottom) {
            contentTop = newTop
            contentBottom = newBottom
            invalidate()
        }
    }

    fun start(
        durationMs: Long,
        onFinished: () -> Unit,
    ) {
        onFinishedCallback = onFinished
        val expandDurationMs = (durationMs * coverEndFraction).roundToLong().coerceAtLeast(1L)
        val holdDurationMs = (durationMs * (holdEndFraction - coverEndFraction)).roundToLong().coerceAtLeast(1L)
        val fadeDurationMs = (durationMs - expandDurationMs - holdDurationMs).coerceAtLeast(1L)

        expandAnimator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = expandDurationMs
                interpolator = null
                addUpdateListener { anim ->
                    expandProgress = anim.animatedValue as Float
                    invalidate()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        private var cancelled = false

                        override fun onAnimationCancel(animation: Animator) {
                            cancelled = true
                        }

                        override fun onAnimationEnd(animation: Animator) {
                            if (cancelled || detached) return
                            expandProgress = 1f
                            phase = Phase.Hold
                            invalidate()
                            scheduleSwitchAndReveal(holdDurationMs, fadeDurationMs)
                        }
                    },
                )
                start()
            }
    }

    private fun scheduleSwitchAndReveal(
        holdDurationMs: Long,
        fadeDurationMs: Long,
    ) {
        val runnable =
            Runnable {
                pendingSwitchRunnable = null
                if (detached) return@Runnable
                dispatchCoveredOnce()
                if (detached) return@Runnable
                startRevealAnimator(holdDurationMs, fadeDurationMs)
            }
        pendingSwitchRunnable = runnable
        // Post one animation frame so the opaque cover frame commits before tab/fragment work runs.
        postOnAnimation(runnable)
    }

    private fun startRevealAnimator(
        holdDurationMs: Long,
        fadeDurationMs: Long,
    ) {
        val totalRevealMs = holdDurationMs + fadeDurationMs
        val holdFraction = holdDurationMs.toFloat() / totalRevealMs.toFloat()
        var drewHold = true

        revealAnimator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = totalRevealMs
                interpolator = null
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    if (t <= holdFraction) {
                        phase = Phase.Hold
                        if (!drewHold) {
                            drewHold = true
                            invalidate()
                        }
                        return@addUpdateListener
                    }
                    drewHold = false
                    phase = Phase.FadeReveal
                    fadeProgress = ((t - holdFraction) / (1f - holdFraction)).coerceIn(0f, 1f)
                    invalidate()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            finishAndDetach()
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            finishAndDetach()
                        }
                    },
                )
                start()
            }
    }

    private fun dispatchCoveredOnce() {
        if (!coveredDispatched) {
            coveredDispatched = true
            onCovered()
        }
    }

    fun cancelAndDetach(runPendingSwitch: Boolean) {
        if (runPendingSwitch) {
            dispatchCoveredOnce()
        }
        finishAndDetach()
    }

    private fun finishAndDetach() {
        if (detached) return
        detached = true
        phase = Phase.Done
        pendingSwitchRunnable?.let { removeCallbacks(it) }
        pendingSwitchRunnable = null
        expandAnimator?.cancel()
        expandAnimator = null
        revealAnimator?.cancel()
        revealAnimator = null
        hostRootRef.get()?.removeOnLayoutChangeListener(layoutChangeListener)
        val callback = onFinishedCallback
        onFinishedCallback = null
        (parent as? ViewGroup)?.removeView(this)
        callback?.invoke()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        hostRootRef.get()?.removeOnLayoutChangeListener(layoutChangeListener)
        pendingSwitchRunnable?.let { removeCallbacks(it) }
        pendingSwitchRunnable = null
        expandAnimator?.cancel()
        expandAnimator = null
        revealAnimator?.cancel()
        revealAnimator = null
        if (!detached) {
            detached = true
            phase = Phase.Done
            val callback = onFinishedCallback
            onFinishedCallback = null
            callback?.invoke()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val top = contentTop.coerceIn(0f, height.toFloat())
        val bottom = contentBottom.coerceIn(top, height.toFloat())
        val contentH = bottom - top
        if (w <= 0f || contentH <= 0f || phase == Phase.Done) return

        // Phase 2: Solid opaque hold while the new tab mounts behind the curtain.
        if (phase == Phase.Hold) {
            coverPaint.alpha = 255
            canvas.drawRect(0f, top, w, bottom, coverPaint)
            return
        }

        // Phase 3: Smooth fade-out revealing the newly created tab.
        if (phase == Phase.FadeReveal) {
            val easedFade = ZenoAnimations.FadeRevealInterpolator.getInterpolation(fadeProgress)
            val alpha = (255f * (1f - easedFade)).toInt().coerceIn(0, 255)
            if (alpha > 0) {
                coverPaint.alpha = alpha
                canvas.drawRect(0f, top, w, bottom, coverPaint)
            }
            return
        }

        // Phase 1 (Reduced): Simple fade to cover with no expanding card geometry.
        val phaseT = expandProgress.coerceIn(0f, 1f)
        if (reduced) {
            val eased = ZenoAnimations.ExpandInterpolator.getInterpolation(phaseT)
            coverPaint.alpha = (255f * eased).toInt().coerceIn(0, 255)
            canvas.drawRect(0f, top, w, bottom, coverPaint)
            return
        }

        // Phase 1 (Full): Softly dim the remaining background while the compact top-left rounded
        // card sweeps across the content area to full coverage.
        val easedExpand = ZenoAnimations.ExpandInterpolator.getInterpolation(phaseT)
        val dimAlpha = (76f * easedExpand).toInt().coerceIn(0, 255)
        if (dimAlpha > 0) {
            dimPaint.alpha = dimAlpha
            canvas.drawRect(0f, top, w, bottom, dimPaint)
        }

        val startW = max(w * 0.23f, minStartWidthPx).coerceAtMost(w)
        val startH = max(contentH * 0.25f, minStartHeightPx).coerceAtMost(contentH)
        val right = (startW + (w - startW) * easedExpand).coerceAtMost(w)
        val cardBottom = (top + startH + (contentH - startH) * easedExpand).coerceAtMost(bottom)
        val cornerRadius = maxCornerRadiusPx * (1f - easedExpand)

        coverPaint.alpha = 255
        if (easedExpand >= 0.999f || cornerRadius <= 0.5f) {
            canvas.drawRect(0f, top, w, bottom, coverPaint)
        } else {
            rect.set(0f, top, right, cardBottom)
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, coverPaint)
        }
    }
}

/**
 * Tactile spring press scale micro-interaction for Compose buttons, shortcuts, and cards.
 */
fun Modifier.zenoPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.955f,
): Modifier =
    composed {
        val isPressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (isPressed) pressedScale else 1f,
            animationSpec =
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            label = "zenoPressScale",
        )
        graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
