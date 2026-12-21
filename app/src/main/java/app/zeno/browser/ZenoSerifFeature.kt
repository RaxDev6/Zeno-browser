/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.ext.components

/**
 * Built-in WebExtension controller that applies Zeno's bundled Newsreader serif font
 * (`@font-face 'ZenoSerif'`) to webpage body text and typing inputs while leaving
 * monospace code blocks and icon fonts untouched.
 */
object ZenoSerifFeature {
    private const val EXTENSION_ID = "serif-font@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-serif/"
    private const val PORT_NAME = "zenoSerif"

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

    /** Registers the built-in extension and syncs the persisted website serif font preference. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        val enabled = context.components.settings.useZenoSerifOnWebsites
        lastRequestedEnabled = enabled

        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    backgroundPort = port
                    val currentEnabled = lastRequestedEnabled ?: context.components.settings.useZenoSerifOnWebsites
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

    /** Toggles the webpage serif font override immediately across all open tabs. */
    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        lastRequestedEnabled = enabled
        val engine = context.components.core.engine

        if (!enabled && backgroundPort == null) {
            return
        }

        controller.install(
            engine,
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
