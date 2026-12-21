/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.ext.components

/**
 * Built-in WebExtension controller managing browser-level HTML5 video playback speed
 * (0.25x..2x) and persisted default speed preference.
 */
object ZenoMediaControlsFeature {
    private const val EXTENSION_ID = "media-controls@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-media-controls/"
    private const val PORT_NAME = "zenoMediaControls"

    private const val PREFS_NAME = "zeno_media_controls"
    private const val KEY_DEFAULT_SPEED = "default_playback_speed"

    val SUPPORTED_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    private val logger = Logger("ZenoMediaControls")

    private val controller =
        BuiltInWebExtensionController(
            extensionId = EXTENSION_ID,
            extensionUrl = EXTENSION_URL,
            defaultPort = PORT_NAME,
        )

    private val _currentSpeed = MutableStateFlow(1.0f)
    val currentSpeed: StateFlow<Float> = _currentSpeed.asStateFlow()

    private val _defaultSpeed = MutableStateFlow(1.0f)
    val defaultSpeed: StateFlow<Float> = _defaultSpeed.asStateFlow()

    @Volatile
    private var backgroundPort: Port? = null

    @Volatile
    private var loaded = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val saved = prefs(context).getFloat(KEY_DEFAULT_SPEED, 1.0f).coerceIn(0.25f, 2.0f)
                    _defaultSpeed.value = saved
                    _currentSpeed.value = saved
                    loaded = true
                }
            }
        }
    }

    /** Formats a playback speed nicely (e.g. `1x`, `1.25x`, `1.5x`). */
    fun formatSpeed(speed: Float): String =
        when {
            speed % 1f == 0f -> "${speed.toInt()}x"
            (speed * 10f) % 1f == 0f -> "${"%.1f".format(speed)}x"
            else -> "${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x"
        }

    /** Registers the built-in extension and applies the persisted default speed at startup. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        ensureLoaded(context)
        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    backgroundPort = port
                    port.postMessage(JSONObject().put("speed", _currentSpeed.value.toDouble()))
                }

                override fun onPortDisconnected(port: Port) {
                    if (backgroundPort === port) {
                        backgroundPort = null
                    }
                }
            },
        )
        // Always install at startup so content scripts are injected into every tab and frame
        // (including already-open videos like Zee5) for immediate fullscreen speed changes.
        controller.install(
            engine,
            onError = { throwable ->
                logger.error("Failed to install zeno-media-controls extension", throwable)
            },
        )
    }

    /** Sets the active video playback speed across open tabs; optionally persists as default. */
    fun setPlaybackSpeed(
        context: Context,
        speed: Float,
        saveAsDefault: Boolean = false,
    ) {
        ensureLoaded(context)
        val clamped = speed.coerceIn(0.25f, 2.0f)
        _currentSpeed.value = clamped
        if (saveAsDefault) {
            _defaultSpeed.value = clamped
            prefs(context).edit().putFloat(KEY_DEFAULT_SPEED, clamped).apply()
        }
        val engine = context.components.core.engine
        val payload = JSONObject().put("speed", clamped.toDouble())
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
            onError = { throwable ->
                logger.error("Failed to apply playback speed $clamped", throwable)
            },
        )
    }
}
