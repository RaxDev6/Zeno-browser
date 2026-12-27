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
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Centralised premium animation helpers for Zeno Browser.
 *
 * All transitions respect both Zeno's Animation Level setting and Android's system animator scale
 * via [effectiveAnimationLevel], and run entirely on lightweight overlay/transform properties so
 * GeckoView surfaces never flicker or tear down.
 */
object ZenoAnimations {
    /** Silky strong ease-out matching modern mobile browser card reveals. */
    val RevealInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    /** Snappy, gentle-settle interpolator for tab switches and closes. */
    val SettleInterpolator = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    private const val NEW_TAB_REVEAL_DURATION_MS = 380L
    private const val NEW_TAB_REVEAL_REDUCED_MS = 180L
    private const val NEW_TAB_FLAG_TTL_MS = 1_500L

    private val lastNewTabTimestampMs = AtomicLong(0L)
    private var activeOverlayRef: WeakReference<ZenoNewTabRevealOverlay>? = null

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
     * Plays the expanding rounded-card reveal animation over [activity]'s window when opening a
     * new tab. The card starts small with soft rounded corners at ([originXRatio], [originYRatio])
     * and expands rapidly across the viewport while flattening its corners, then fades away to
     * expose the freshly opened tab underneath.
     */
    fun playNewTabReveal(
        activity: Activity,
        isPrivate: Boolean = false,
        originXRatio: Float = 0.08f,
        originYRatio: Float = 0.06f,
    ) {
        val userLevel = PreferencesSidebarModeStore.get(activity).animations.value
        val level = effectiveAnimationLevel(activity, userLevel)
        if (level == AnimationLevel.Off) return

        val root = activity.window?.decorView as? ViewGroup ?: return
        if (root.width <= 0 || root.height <= 0) return

        // Cancel any previous in-flight reveal so rapid taps stay crisp.
        activeOverlayRef?.get()?.cancelAndDetach()
        activeOverlayRef = null

        val isDark =
            isPrivate ||
                (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        val cardColor =
            when {
                isPrivate -> Color.parseColor("#1B1626")
                isDark -> Color.parseColor("#101012")
                else -> Color.parseColor("#F5F4F8")
            }
        val borderColor =
            when {
                isPrivate -> Color.argb(110, 198, 154, 255)
                isDark -> Color.argb(72, 217, 119, 87) // Subtle Zeno clay accent glow
                else -> Color.argb(60, 217, 119, 87)
            }

        val reduced = level == AnimationLevel.Reduced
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
            durationMs = if (reduced) NEW_TAB_REVEAL_REDUCED_MS else NEW_TAB_REVEAL_DURATION_MS,
            onFinished = {
                if (activeOverlayRef?.get() === overlay) {
                    activeOverlayRef = null
                }
            },
        )
    }
}

/**
 * Lightweight GPU-friendly expanding rounded-card overlay used when opening a new tab.
 * Never intercepts touch events or accessibility focus and removes itself automatically.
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
            strokeWidth = 1.5f * density
            color = borderColor
        }
    private val rect = RectF()
    private val maxCornerRadiusPx = 28f * density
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

        // Fade out smoothly over the final 38% so the real new tab is seamlessly revealed.
        val fadeFraction =
            if (progress <= 0.62f) {
                1f
            } else {
                (1f - (progress - 0.62f) / 0.38f).coerceIn(0f, 1f)
            }

        if (reduced) {
            cardPaint.alpha = (initialCardAlpha * fadeFraction * 0.65f).toInt()
            canvas.drawRect(0f, 0f, w, h, cardPaint)
            return
        }

        // Expand rapidly from a compact rounded card near the origin to full viewport.
        val expand = (progress / 0.72f).coerceIn(0f, 1f)
        val easedExpand = ZenoAnimations.RevealInterpolator.getInterpolation(expand)

        val anchorX = w * originXRatio
        val anchorY = h * originYRatio
        val startW = max(w * 0.14f, 64f * density)
        val startH = max(h * 0.12f, 84f * density)

        val startLeft = (anchorX - startW * 0.25f).coerceIn(0f, w - startW)
        val startTop = (anchorY - startH * 0.25f).coerceIn(0f, h - startH)
        val startRight = startLeft + startW
        val startBottom = startTop + startH

        val left = startLeft * (1f - easedExpand)
        val top = startTop * (1f - easedExpand)
        val right = startRight + (w - startRight) * easedExpand
        val bottom = startBottom + (h - startBottom) * easedExpand

        val cornerRadius = maxCornerRadiusPx * (1f - easedExpand)
        rect.set(left, top, right, bottom)

        cardPaint.alpha = (initialCardAlpha * fadeFraction).toInt()
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, cardPaint)

        // Subtle accent edge glow visible while the card is expanding.
        val borderFade = ((1f - easedExpand) * 0.9f + fadeFraction * 0.25f).coerceIn(0f, 1f)
        if (borderFade > 0.02f && cornerRadius > 1f) {
            borderPaint.alpha = (initialBorderAlpha * borderFade).toInt()
            val inset = borderPaint.strokeWidth * 0.5f
            rect.inset(inset, inset)
            canvas.drawRoundRect(rect, max(0f, cornerRadius - inset), max(0f, cornerRadius - inset), borderPaint)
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
