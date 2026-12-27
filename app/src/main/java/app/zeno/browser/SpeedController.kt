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

/** Persists the selected speed and distributes it to every Gecko tab and frame. */
object SpeedController {
    private const val PREFS = "zeno_playback_speed"
    private const val KEY_SPEED = "speed"
    private const val KEY_SELECTED = "selected"
    const val EXTENSION_ID = "playback-speed@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-playback-speed/"
    private const val PORT_NAME = "zenoPlaybackSpeed"

    private val controller = BuiltInWebExtensionController(EXTENSION_ID, EXTENSION_URL, PORT_NAME)
    @Volatile private var port: Port? = null
    @Volatile private var latestPayload = JSONObject()

    fun speed(context: Context): Double = prefs(context).getFloat(KEY_SPEED, 1f).toDouble().coerceIn(0.1, 16.0)
    fun isSelected(context: Context): Boolean = prefs(context).getBoolean(KEY_SELECTED, false)

    fun syncAtStartup(context: Context, engine: Engine) {
        latestPayload = payload(context)
        controller.registerBackgroundMessageHandler(object : MessageHandler {
            override fun onPortConnected(port: Port) {
                this@SpeedController.port = port
                port.postMessage(latestPayload)
            }
            override fun onPortDisconnected(port: Port) {
                if (this@SpeedController.port === port) this@SpeedController.port = null
            }
        })
        controller.install(engine)
    }

    fun set(context: Context, value: Double) {
        val clamped = (kotlin.math.round(value.coerceIn(0.1, 16.0) * 10.0) / 10.0)
        prefs(context).edit().putFloat(KEY_SPEED, clamped.toFloat()).putBoolean(KEY_SELECTED, true).apply()
        FullscreenOrientationLockOverlay.refreshPlaybackSpeed()
        latestPayload = payload(context)
        val currentPort = port
        if (currentPort != null) currentPort.postMessage(latestPayload)
        else controller.install(context.applicationContext.components.core.engine, onSuccess = {
            controller.sendBackgroundMessage(latestPayload)
        })
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun payload(context: Context) = JSONObject().apply {
        put("type", "setPlaybackSpeed")
        put("selected", isSelected(context))
        put("speed", speed(context))
    }
}
