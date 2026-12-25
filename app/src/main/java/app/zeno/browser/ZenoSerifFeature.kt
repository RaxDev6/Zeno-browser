/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import app.zeno.browser.theme.ZenoBrowserFonts
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.ext.components

/**
 * Built-in WebExtension controller that applies Zeno's bundled custom fonts
 * (`@font-face 'ZenoSwish'` or `'ZenoSerif'`) to webpage body text and typing inputs
 * while leaving monospace code blocks and icon fonts untouched.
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

    @Volatile
    private var lastRequestedFont: String? = null

    private fun buildPayload(
        enabled: Boolean,
        fontKey: String,
    ): JSONObject =
        JSONObject()
            .put("enabled", enabled)
            .put("font", fontKey)

    /** Registers the built-in extension and syncs the persisted website font preferences. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        ZenoBrowserFonts.ensureLoaded(context)
        val enabled = context.components.settings.useZenoSerifOnWebsites
        val fontKey = ZenoBrowserFonts.selectedBrowsingFontKey.value
        lastRequestedEnabled = enabled
        lastRequestedFont = fontKey

        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    backgroundPort = port
                    val currentEnabled = lastRequestedEnabled ?: context.components.settings.useZenoSerifOnWebsites
                    val currentFont = lastRequestedFont ?: ZenoBrowserFonts.selectedBrowsingFontKey.value
                    port.postMessage(buildPayload(currentEnabled, currentFont))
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

    /** Toggles the webpage font override immediately across all open tabs. */
    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        ZenoBrowserFonts.ensureLoaded(context)
        val fontKey = lastRequestedFont ?: ZenoBrowserFonts.selectedBrowsingFontKey.value
        sync(context, enabled, fontKey)
    }

    /** Updates the browsing font family immediately across all open tabs. */
    fun setFont(
        context: Context,
        fontKey: String,
    ) {
        val enabled = lastRequestedEnabled ?: context.components.settings.useZenoSerifOnWebsites
        sync(context, enabled, fontKey)
    }

    private fun sync(
        context: Context,
        enabled: Boolean,
        fontKey: String,
    ) {
        lastRequestedEnabled = enabled
        lastRequestedFont = fontKey
        val engine = context.components.core.engine

        if (!enabled && backgroundPort == null) {
            return
        }

        controller.install(
            engine,
            onSuccess = {
                val payload = buildPayload(enabled, fontKey)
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
