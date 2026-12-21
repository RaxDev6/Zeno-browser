/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.mediaquery.PreferredColorScheme
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.ext.components

/**
 * Forces dark mode for web content using GeckoView's native [PreferredColorScheme.Dark]
 * paired with a built-in WebExtension fallback for light-only pages.
 */
object ZenoForcedDarkFeature {
    private const val EXTENSION_ID = "forced-dark@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-forced-dark/"
    private const val PORT_NAME = "zenoForcedDark"

    private val controller =
        BuiltInWebExtensionController(
            extensionId = EXTENSION_ID,
            extensionUrl = EXTENSION_URL,
            defaultPort = PORT_NAME,
        )

    @Volatile
    private var backgroundPort: Port? = null

    @Volatile
    private var lastRequestedEnabled: Boolean? = null

    /** Registers the built-in extension and syncs the persisted Night Mode state at startup. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        val enabled = context.components.settings.forcedDarkWebContent
        lastRequestedEnabled = enabled
        engine.settings.preferredColorScheme =
            if (enabled) PreferredColorScheme.Dark else context.components.core.getPreferredColorScheme()

        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    backgroundPort = port
                    val currentEnabled = lastRequestedEnabled ?: context.components.settings.forcedDarkWebContent
                    port.postMessage(JSONObject().put("enabled", currentEnabled))
                }

                override fun onPortDisconnected(port: Port) {
                    if (backgroundPort === port) {
                        backgroundPort = null
                    }
                }
            },
        )
        if (enabled) {
            controller.install(engine)
        }
    }

    /** Toggles Night Mode immediately across GeckoView and all open tabs. */
    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        lastRequestedEnabled = enabled
        val core = context.components.core
        core.engine.settings.preferredColorScheme =
            if (enabled) PreferredColorScheme.Dark else core.getPreferredColorScheme(ignoreForcedDark = true)

        if (!enabled && backgroundPort == null) {
            return
        }

        controller.install(
            core.engine,
            onSuccess = {
                val payload = JSONObject().put("enabled", enabled)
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
