/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.animation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.scene.Scene
import androidx.navigationevent.NavigationEvent
import app.zeno.browser.theme.ZenoMotion
import org.mozilla.fenix.tabstray.navigation.TabManagerNavDestination

/** An animation spec matching Zeno's crisp, no-bounce settle curve. */
private val SpringAnimationSpec: FiniteAnimationSpec<IntOffset> =
    spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = ZenoMotion.SETTLE_STIFFNESS,
    )

private val EnteringTransitionDirection = AnimatedContentTransitionScope.SlideDirection.Start

private val LeavingTransitionDirection = AnimatedContentTransitionScope.SlideDirection.End

private typealias TabManagerScene = Scene<TabManagerNavDestination>

/**
 * Animation spec for transitioning from the Tab Manager's root screen to other tab screens, such as Tab Search.
 *
 * This performs a right-to-left transition when navigating to a new screen.
 */
internal fun defaultTransitionSpec(): AnimatedContentTransitionScope<TabManagerScene>.() -> ContentTransform = {
    (slideIntoContainer(
        towards = EnteringTransitionDirection,
        animationSpec = SpringAnimationSpec,
    ) + fadeIn(tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.FadeRevealEasing))) togetherWith
        (slideOutOfContainer(
            towards = EnteringTransitionDirection,
            animationSpec = SpringAnimationSpec,
        ) + fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)))
}

/**
 * Animation spec for transitioning from a screen, such as Tab Search, back to the Tab Manager's root screen via the
 * back button.
 *
 * This performs a left-to-right transition when leaving a screen.
 */
internal fun popTransitionSpec(): AnimatedContentTransitionScope<TabManagerScene>.() -> ContentTransform = {
    (slideIntoContainer(
        towards = LeavingTransitionDirection,
        animationSpec = SpringAnimationSpec,
    ) + fadeIn(tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.FadeRevealEasing))) togetherWith
        (slideOutOfContainer(
            towards = LeavingTransitionDirection,
            animationSpec = SpringAnimationSpec,
        ) + fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)))
}

/**
 * Animation spec for transitioning from a screen, such as Tab Search, back to the Tab Manager's root screen via the
 * navigate back gesture.
 *
 * This gently scales and fades out the current screen, so the previous screen becomes visible as the user performs
 * the navigation gesture.
 */
internal fun defaultPredictivePopTransitionSpec():
    AnimatedContentTransitionScope<TabManagerScene>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform = {
    fadeIn(initialAlpha = 0.85f, animationSpec = tween(ZenoMotion.POPUP_ENTER_MS, easing = ZenoMotion.FadeRevealEasing)) togetherWith
        (scaleOut(targetScale = 0.94f, animationSpec = tween(ZenoMotion.DISMISS_MS, easing = ZenoMotion.ExpandEasing)) +
            fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)))
}
