/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.mozilla.fenix.ext.components

/**
 * Built-in WebExtension controller that enforces Zeno's YouTube content filters
 * (Shorts, Playables, recommended content, distracting elements, thumbnails,
 * auto-dubbed videos, and members-only videos) on youtube.com.
 */
object ZenoYoutubeFiltersFeature {
    private const val EXTENSION_ID = "youtube-filters@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-youtube-filters/"
    private const val PORT_NAME = "zenoYoutubeFilters"

    private val controller =
        BuiltInWebExtensionController(
            extensionId = EXTENSION_ID,
            extensionUrl = EXTENSION_URL,
            defaultPort = PORT_NAME,
        )

    @Volatile
    private var backgroundPort: Port? = null

    @Volatile
    private var lastRequestedState: ZenoMediaSettingsState? = null

    /** Registers the built-in extension and syncs persisted YouTube filter flags at startup. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        val current = ZenoMediaSettings.ensureLoaded(context)
        lastRequestedState = current

        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    backgroundPort = port
                    val state = lastRequestedState ?: ZenoMediaSettings.ensureLoaded(context)
                    port.postMessage(state.toYoutubeFiltersJson())
                }

                override fun onPortDisconnected(port: Port) {
                    if (backgroundPort === port) {
                        backgroundPort = null
                    }
                }
            },
        )

        if (current.hasAnyYoutubeFilter) {
            controller.install(engine)
        }
    }

    /** Installs the extension if needed and pushes updated filter flags live to open YouTube tabs. */
    fun updateFilters(
        context: Context,
        state: ZenoMediaSettingsState,
    ) {
        lastRequestedState = state
        val engine = context.components.core.engine
        val payload = state.toYoutubeFiltersJson()

        if (!state.hasAnyYoutubeFilter && backgroundPort == null) {
            return
        }

        controller.install(
            engine,
            onSuccess = {
                val port = backgroundPort
                if (port != null) {
                    port.postMessage(payload)
                } else {
                    controller.sendBackgroundMessage(payload)
                }
            },
        )
    }
}
