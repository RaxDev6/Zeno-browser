/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import app.zeno.browser.theme.ZenoBrowserFonts
import app.zeno.browser.theme.ZenoCustomFontStorage
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.ext.components

/**
 * Built-in WebExtension controller that applies Zeno's selected browsing font
 * (`browsingFont`: `'ZenoSwish'`, `'ZenoSerif'`, user-imported custom font, or disabled for `'system'`)
 * to webpage body text and typing inputs while preserving icons, images,
 * monospace code blocks, mathematical notation, and layout.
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
    private var lastRequestedFont: String? = null

    private fun buildPayload(
        context: Context,
        fontKey: String,
    ): JSONObject {
        val enabled = fontKey != ZenoBrowserFonts.KEY_SYSTEM
        val payload =
            JSONObject()
                .put("enabled", enabled)
                .put("font", fontKey)
        if (enabled) {
            val customEntry = ZenoBrowserFonts.customFontForKey(fontKey)
            if (customEntry != null) {
                val dataUrlAndFormat = ZenoCustomFontStorage.buildDataUrl(context, customEntry)
                if (dataUrlAndFormat != null) {
                    payload.put("customFontDataUrl", dataUrlAndFormat.first)
                    payload.put("customFontFormat", dataUrlAndFormat.second)
                }
            }
        }
        return payload
    }

    /** Registers the built-in extension and syncs the persisted browsing font preference. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        ZenoBrowserFonts.ensureLoaded(context)
        val appContext = context.applicationContext
        val fontKey = ZenoBrowserFonts.selectedBrowsingFontKey.value
        lastRequestedFont = fontKey

        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    backgroundPort = port
                    val currentFont = lastRequestedFont ?: ZenoBrowserFonts.selectedBrowsingFontKey.value
                    port.postMessage(buildPayload(appContext, currentFont))
                }

                override fun onPortDisconnected(port: Port) {
                    if (backgroundPort === port) {
                        backgroundPort = null
                    }
                }
            },
        )

        if (fontKey != ZenoBrowserFonts.KEY_SYSTEM) {
            controller.install(engine)
        }
    }

    /** Updates the browsing font family immediately across all open tabs. */
    fun setFont(
        context: Context,
        fontKey: String,
    ) {
        ZenoBrowserFonts.ensureLoaded(context)
        val appContext = context.applicationContext
        lastRequestedFont = fontKey
        val engine = context.components.core.engine

        if (fontKey == ZenoBrowserFonts.KEY_SYSTEM && backgroundPort == null) {
            return
        }

        controller.install(
            engine,
            onSuccess = {
                val payload = buildPayload(appContext, fontKey)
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
