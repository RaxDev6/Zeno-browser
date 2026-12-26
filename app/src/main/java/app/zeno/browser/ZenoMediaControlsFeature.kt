/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.Engine

/**
 * Legacy compatibility facade delegating all playback-speed and PiP video operations
 * directly to [PlaybackSpeedController].
 */
object ZenoMediaControlsFeature {
    const val MIN_SPEED = PlaybackSpeedController.MIN_SPEED
    const val MAX_SPEED = PlaybackSpeedController.MAX_SPEED

    val SUPPORTED_SPEEDS: List<Float>
        get() = PlaybackSpeedController.enabledSpeedOptions.value

    val currentSpeed: StateFlow<Float>
        get() = PlaybackSpeedController.currentSpeed

    val defaultSpeed: StateFlow<Float>
        get() = PlaybackSpeedController.defaultSpeed

    val playbackStatus: StateFlow<PlaybackSpeedStatus>
        get() = PlaybackSpeedController.playbackStatus

    fun ensureLoaded(context: Context) = PlaybackSpeedController.ensureLoaded(context)

    fun getSpeedForTab(tabId: String?): Float = PlaybackSpeedController.getSpeedForTab(tabId)

    fun formatSpeed(speed: Float): String = PlaybackSpeedController.formatSpeed(speed)

    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) = PlaybackSpeedController.syncAtStartup(context, engine)

    fun observeStore(store: BrowserStore) = PlaybackSpeedController.observeStore(store)

    fun reapplyCurrentSpeed(
        context: Context,
        tabId: String? = null,
    ) = PlaybackSpeedController.reapplyCurrentSpeed(context, tabId)

    fun setPlaybackSpeed(
        context: Context,
        speed: Float,
        saveAsDefault: Boolean = false,
        tabId: String? = null,
    ) = PlaybackSpeedController.setPlaybackSpeed(context, speed, saveAsDefault, tabId)

    fun setPipVideoMode(
        context: Context,
        enabled: Boolean,
    ) = PlaybackSpeedController.setPipVideoMode(context, enabled)
}
