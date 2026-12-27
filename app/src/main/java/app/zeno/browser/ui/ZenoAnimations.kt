/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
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
import app.zeno.browser.AnimationLevel
import app.zeno.browser.PreferencesSidebarModeStore
import org.mozilla.fenix.R
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Centralised premium animation helpers for Zeno Browser.
 *
 * Implements a Chrome-style origin-anchored expanding rounded-card new tab reveal optimised for
 * consistent 60 FPS on Android 11+ devices (including Vivo V19). All transitions respect both
 * Zeno's Animation Level setting and Android's system reduced-animation scale, never tear down
 * GeckoView surfaces, and avoid black flashes or blank frames.
 */
object ZenoAnimations {
    /** Material 3 Emphasized Decelerate — matches Chrome's fluid card expansion feel. */
    val RevealInterpolator = PathInterpolator(0.20f, 0.0f, 0.0f, 1.0f)

    /** Snappy, gentle-settle interpolator for tab switches, closes, and page exits. */
    val SettleInterpolator = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    private const val NEW_TAB_REVEAL_DURATION_MS = 320L
    private const val NEW_TAB_REVEAL_REDUCED_MS = 160L
    private const val NEW_TAB_FLAG_TTL_MS = 1_500L

    /** Default anchor matching a bottom toolbar `+` button when no explicit view origin is known. */
    private const val DEFAULT_ORIGIN_X_RATIO = 0.38f
    private const val DEFAULT_ORIGIN_Y_RATIO = 0.90f

    private val lastNewTabTimestampMs = AtomicLong(0L)
    private var activeOverlayRef: WeakReference<ZenoNewTabRevealOverlay>? = null
    private var hostActivityRef: WeakReference<Activity>? = null

    /** Registers the currently active [HomeActivity] so middleware can trigger animations safely. */
    fun registerHostActivity(activity: Activity) {
        hostActivityRef = WeakReference(activity)
    }

    /** Clears the registered host activity reference if it matches [activity]. */
    fun unregisterHostActivity(activity: Activity) {
        if (hostActivityRef?.get() === activity) {
            hostActivityRef = null
        }
    }

    /** Marks that a new tab was just opened so the homepage can play its staggered entrance. */
    fun notifyNewTabOpened() {
        lastNewTabTimestampMs.set(SystemClock.uptimeMillis())
    }

    /** Returns true once if a new tab was opened within the last [NEW_TAB_FLAG_TTL_MS]. */
    fun consumeNewTabOpened(): Boolean {
        val ts = lastNewTabTimestampMs.getAndSet(0L)
        if (ts == 0L) return false
        return (SystemClock.uptimeMillis() - ts) <= NEW_TAB_FLAG_TTL_MS
    }

    /**
     * Triggers the Chrome-style new-tab reveal on the currently registered host activity.
     * Safe no-op if no activity is attached.
     */
    fun playNewTabRevealFromCurrentActivity(
        isPrivate: Boolean = false,
        originXRatio: Float = DEFAULT_ORIGIN_X_RATIO,
        originYRatio: Float = DEFAULT_ORIGIN_Y_RATIO,
    ) {
        val activity = hostActivityRef?.get() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        notifyNewTabOpened()
        playNewTabReveal(
            activity = activity,
            isPrivate = isPrivate,
            originXRatio = originXRatio,
            originYRatio = originYRatio,
        )
    }

    /**
     * Plays a Chrome-style rounded-card reveal expanding outward from ([originXRatio], [originYRatio])
     * while smoothly scaling the existing content container slightly back.
     *
     * Runs entirely via GPU-accelerated `drawRoundRect` on a transient hardware-layered overlay
     * (no bitmaps, no blurs, no `clipPath`) for steady 60 FPS on Android 11 / Vivo V19.
     */
    fun playNewTabReveal(
        activity: Activity,
        isPrivate: Boolean = false,
        originXRatio: Float = DEFAULT_ORIGIN_X_RATIO,
        originYRatio: Float = DEFAULT_ORIGIN_Y_RATIO,
    ) {
        val userLevel = PreferencesSidebarModeStore.get(activity).animations.value
        val level = effectiveAnimationLevel(activity, userLevel)
        if (level == AnimationLevel.Off) return

        val root = activity.window?.decorView as? ViewGroup ?: return
        if (root.width <= 0 || root.height <= 0) return

        // Cancel any previous in-flight reveal so rapid `+` taps remain crisp and leak-free.
        activeOverlayRef?.get()?.cancelAndDetach()
        activeOverlayRef = null

        val isDark =
            isPrivate ||
                (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        val cardColor =
            when {
                isPrivate -> Color.parseColor("#1B1626")
                isDark -> Color.parseColor("#121214")
                else -> Color.parseColor("#F5F4F8")
            }
        val borderColor =
            when {
                isPrivate -> Color.argb(95, 198, 154, 255)
                isDark -> Color.argb(56, 255, 255, 255)
                else -> Color.argb(44, 0, 0, 0)
            }

        val reduced = level == AnimationLevel.Reduced
        val durationMs = if (reduced) NEW_TAB_REVEAL_REDUCED_MS else NEW_TAB_REVEAL_DURATION_MS

        // Subtle smooth exit/enter pulse on the underlying content container (never drops near 0 alpha).
        val contentContainer = activity.findViewById<View>(R.id.container)
        if (contentContainer != null) {
            contentContainer.animate().cancel()
            contentContainer.pivotX = root.width * originXRatio.coerceIn(0f, 1f)
            contentContainer.pivotY = root.height * originYRatio.coerceIn(0f, 1f)
            if (reduced) {
                contentContainer.alpha = 0.88f
                contentContainer.scaleX = 1f
                contentContainer.scaleY = 1f
            } else {
                contentContainer.alpha = 0.86f
                contentContainer.scaleX = 0.96f
                contentContainer.scaleY = 0.96f
            }
            contentContainer.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(durationMs)
                .setInterpolator(RevealInterpolator)
                .withEndAction {
                    contentContainer.alpha = 1f
                    contentContainer.scaleX = 1f
                    contentContainer.scaleY = 1f
                    contentContainer.pivotX = contentContainer.width * 0.5f
                    contentContainer.pivotY = contentContainer.height * 0.5f
                }
                .start()
        }

        val overlay =
            ZenoNewTabRevealOverlay(
                context = activity,
                cardColor = cardColor,
                borderColor = borderColor,
                originXRatio = originXRatio.coerceIn(0f, 1f),
                originYRatio = originYRatio.coerceIn(0f, 1f),
                reduced = reduced,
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
                if (activeOverlayRef?.get() === overlay) {
                    activeOverlayRef = null
                }
            },
        )
    }
}

/**
 * Lightweight GPU-accelerated expanding rounded-card overlay anchored at the `+` button's
 * position, matching Chrome's fluid new-tab opening animation. Never intercepts touch events
 * or accessibility focus and removes itself automatically when finished.
 */
private class ZenoNewTabRevealOverlay(
    context: Context,
    cardColor: Int,
    borderColor: Int,
    private val originXRatio: Float,
    private val originYRatio: Float,
    private val reduced: Boolean,
) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val cardPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = cardColor
        }
    private val borderPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
            color = borderColor
        }
    private val rect = RectF()
    private val maxCornerRadiusPx = 24f * density
    private val initialBorderAlpha = Color.alpha(borderColor)
    private val initialCardAlpha = Color.alpha(cardColor)

    private var progress = 0f
    private var animator: ValueAnimator? = null
    private var detached = false

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun start(
        durationMs: Long,
        onFinished: () -> Unit,
    ) {
        animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = ZenoAnimations.RevealInterpolator
                addUpdateListener { anim ->
                    progress = anim.animatedValue as Float
                    invalidate()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            detachSelf()
                            onFinished()
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            detachSelf()
                            onFinished()
                        }
                    },
                )
                start()
            }
    }

    fun cancelAndDetach() {
        animator?.cancel()
        detachSelf()
    }

    private fun detachSelf() {
        if (detached) return
        detached = true
        (parent as? ViewGroup)?.removeView(this)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Fade out cleanly over the final 40% so the real new tab is seamlessly revealed.
        val fadeFraction =
            if (progress <= 0.60f) {
                1f
            } else {
                (1f - (progress - 0.60f) / 0.40f).coerceIn(0f, 1f)
            }

        if (reduced) {
            cardPaint.alpha = (initialCardAlpha * fadeFraction * 0.55f).toInt()
            canvas.drawRect(0f, 0f, w, h, cardPaint)
            return
        }

        // Expand rapidly from a compact rounded card anchored at the `+` button position.
        val expand = (progress / 0.68f).coerceIn(0f, 1f)
        val easedExpand = ZenoAnimations.RevealInterpolator.getInterpolation(expand)

        // When anchored near the bottom (toolbar `+` button), keep the expansion emerging
        // upward from just above the toolbar bar for the exact Chrome visual feel.
        val isBottomOrigin = originYRatio > 0.6f
        val toolbarClearance = if (isBottomOrigin) 56f * density else 0f

        val startW = max(w * 0.24f, 92f * density)
        val startH = max(h * 0.14f, 110f * density)

        val anchorX = w * originXRatio
        val anchorY = if (isBottomOrigin) (h - toolbarClearance) else (h * originYRatio)

        val startLeft = (anchorX - startW * 0.5f).coerceIn(0f, w - startW)
        val startBottom =
            if (isBottomOrigin) {
                anchorY.coerceIn(startH, h)
            } else {
                (anchorY + startH * 0.5f).coerceIn(startH, h)
            }
        val startTop = (startBottom - startH).coerceAtLeast(0f)
        val startRight = startLeft + startW

        val targetBottom = if (isBottomOrigin) (h - toolbarClearance * (1f - easedExpand)) else h

        val left = startLeft * (1f - easedExpand)
        val top = startTop * (1f - easedExpand)
        val right = startRight + (w - startRight) * easedExpand
        val bottom = startBottom + (targetBottom - startBottom) * easedExpand

        val cornerRadius = maxCornerRadiusPx * (1f - easedExpand)
        rect.set(left, top, right, bottom)

        cardPaint.alpha = (initialCardAlpha * fadeFraction).toInt()
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, cardPaint)

        // Subtle crisp outline visible while the card is expanding.
        val borderFade = ((1f - easedExpand) * 0.85f + fadeFraction * 0.20f).coerceIn(0f, 1f)
        if (borderFade > 0.02f && cornerRadius > 1f) {
            borderPaint.alpha = (initialBorderAlpha * borderFade).toInt()
            val inset = borderPaint.strokeWidth * 0.5f
            rect.inset(inset, inset)
            canvas.drawRoundRect(
                rect,
                max(0f, cornerRadius - inset),
                max(0f, cornerRadius - inset),
                borderPaint,
            )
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
