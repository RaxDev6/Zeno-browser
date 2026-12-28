/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.utils

import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.Animation.AnimationListener
import android.view.animation.AnimationSet
import android.view.animation.TranslateAnimation
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntSize
import androidx.fragment.app.Fragment
import app.zeno.browser.theme.ZenoMotion
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

const val DURATION_MS_SUB_MENU = 200
const val DELAY_MS_SUB_MENU = 0
const val DURATION_MS_MAIN_MENU = 180
const val DELAY_MS_MAIN_MENU = 0
const val DURATION_MS_TRANSLATIONS = 190
const val DURATION_MS_MAIN_MENU_ITEM = 200
const val DELAY_MS_TRANSLATIONS = 0
private const val SLIDE_DOWN_ANIMATION_DURATION_MS = 170L
private const val SLIDE_DOWN_ANIMATION_ALPHA_DURATION_MS = 140L

/** [EnterTransition] when navigating to the main content sheet. */
fun enterMenu(duration: Int, delay: Int, easing: Easing = ZenoMotion.EaseOutStrong): EnterTransition {
    return fadeIn(
        animationSpec =
            tween(
                durationMillis = duration,
                delayMillis = delay,
                easing = ZenoMotion.FadeRevealEasing,
            )
    ) +
        slideInHorizontally(
            initialOffsetX = { fullWidth -> -fullWidth / 12 },
            animationSpec =
                tween(
                    durationMillis = duration,
                    delayMillis = delay,
                    easing = easing,
                ),
        )
}

/** [ExitTransition] when navigating from the main content sheet. */
fun exitMenu(duration: Int, easing: Easing = ZenoMotion.ExpandEasing): ExitTransition {
    return fadeOut(
        animationSpec =
            tween(
                durationMillis = (duration * 0.75f).toInt().coerceAtLeast(90),
                easing = easing,
            )
    ) +
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> -fullWidth / 12 },
            animationSpec =
                tween(
                    durationMillis = duration,
                    easing = easing,
                ),
        )
}

/** [EnterTransition] when navigating to the sub menu content sheet. */
fun enterSubmenu(duration: Int, delay: Int, easing: Easing = ZenoMotion.EaseOutStrong): EnterTransition {
    return fadeIn(
        animationSpec =
            tween(
                durationMillis = duration,
                delayMillis = delay,
                easing = ZenoMotion.FadeRevealEasing,
            )
    ) +
        slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 12 },
            animationSpec =
                tween(
                    durationMillis = duration,
                    delayMillis = delay,
                    easing = easing,
                ),
        )
}

/** [ExitTransition] when navigating from sub menu content sheet. */
fun exitSubmenu(duration: Int, easing: Easing = ZenoMotion.ExpandEasing): ExitTransition {
    return fadeOut(
        animationSpec =
            tween(
                durationMillis = (duration * 0.75f).toInt().coerceAtLeast(90),
                easing = easing,
            )
    ) +
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 12 },
            animationSpec =
                tween(
                    durationMillis = duration,
                    easing = easing,
                ),
        )
}

/** For use with [SizeTransform] to smoothly resize menu content without stalling. */
fun contentGrowth(
    initialSize: IntSize,
    targetSize: IntSize,
    duration: Int,
): FiniteAnimationSpec<IntSize> =
    tween(
        durationMillis = duration,
        easing = ZenoMotion.EaseOutStrong,
    )

/** Fragment animation when navigating a [BottomSheetDialogFragment] to other [Fragment]. */
@Suppress("EmptyFunctionBlock")
fun View.slideDown(endOfAnimationCallback: () -> Unit) {
    val animationSet = AnimationSet(false)

    val translateAnimation = TranslateAnimation(0f, 0f, 0f, this.height.toFloat())

    translateAnimation.duration = SLIDE_DOWN_ANIMATION_DURATION_MS

    val alphaAnimation = AlphaAnimation(1f, 0f)
    alphaAnimation.duration = SLIDE_DOWN_ANIMATION_ALPHA_DURATION_MS

    animationSet.addAnimation(translateAnimation)
    animationSet.addAnimation(alphaAnimation)
    animationSet.setAnimationListener(
        object : AnimationListener {
            override fun onAnimationStart(p0: Animation?) {}

            override fun onAnimationEnd(p0: Animation?) {
                endOfAnimationCallback()
            }

            override fun onAnimationRepeat(p0: Animation?) {}
        }
    )
    this.startAnimation(animationSet)
}
