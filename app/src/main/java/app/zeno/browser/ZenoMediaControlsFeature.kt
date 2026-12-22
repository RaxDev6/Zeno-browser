/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import kotlin.math.abs

/**
 * Snapshot of actual HTML5 video playback speed reported by the active tab's page/player.
 */
data class PlaybackSpeedStatus(
    val requestedSpeed: Float = 1.0f,
    val actualSpeed: Float = 1.0f,
    val supported: Boolean = true,
    val isDrm: Boolean = false,
    val reason: String = "",
)

/**
 * Built-in WebExtension controller managing browser-level HTML5 video playback speed
 * (0.25x..4x), persisted default speed preference, and actual-rate feedback for players
 * or Widevine DRM pipelines that restrict programmatic playbackRate changes.
 */
object ZenoMediaControlsFeature {
    private const val EXTENSION_ID = "media-controls@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-media-controls/"
    private const val PORT_NAME = "zenoMediaControls"

    private const val PREFS_NAME = "zeno_media_controls"
    private const val KEY_DEFAULT_SPEED = "default_playback_speed"

    const val MIN_SPEED = 0.25f
    const val MAX_SPEED = 4.0f

    val SUPPORTED_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

    private val logger = Logger("ZenoMediaControls")
    private val mainHandler = Handler(Looper.getMainLooper())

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

    private val _playbackStatus = MutableStateFlow(PlaybackSpeedStatus())
    val playbackStatus: StateFlow<PlaybackSpeedStatus> = _playbackStatus.asStateFlow()

    @Volatile
    private var backgroundPort: Port? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var pendingUserInitiated: Boolean = false

    @Volatile
    private var hasPendingSpeed: Boolean = false

    @Volatile
    private var loaded = false

    @Volatile
    private var lastUnsupportedToastAtMs = 0L

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        appContextRef = context.applicationContext
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val saved =
                        allowDiskReads {
                            prefs(context).getFloat(KEY_DEFAULT_SPEED, 1.0f).coerceIn(MIN_SPEED, MAX_SPEED)
                        }
                    _defaultSpeed.value = saved
                    _currentSpeed.value = saved
                    _playbackStatus.value = PlaybackSpeedStatus(requestedSpeed = saved, actualSpeed = saved)
                    loaded = true
                }
            }
        }
    }

    /** Formats a playback speed nicely (e.g. `1x`, `1.25x`, `1.5x`, `2.5x`). */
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
                    val speedToSend = _currentSpeed.value
                    val userInitiated = pendingUserInitiated && hasPendingSpeed
                    hasPendingSpeed = false
                    pendingUserInitiated = false
                    port.postMessage(
                        JSONObject()
                            .put("speed", speedToSend.toDouble())
                            .put("userInitiated", userInitiated),
                    )
                }

                override fun onPortMessage(
                    message: Any,
                    port: Port,
                ) {
                    handleExtensionMessage(message)
                }

                override fun onPortDisconnected(port: Port) {
                    if (backgroundPort === port) {
                        backgroundPort = null
                    }
                }
            },
        )
        // Lazy-install at startup: only inject content scripts into every frame when the user
        // has persisted a non-default playback speed. Otherwise setPlaybackSpeed() installs on demand.
        if (abs(_defaultSpeed.value - 1.0f) > 0.001f) {
            controller.install(
                engine,
                onError = { throwable ->
                    logger.error("Failed to install zeno-media-controls extension", throwable)
                },
            )
        }
    }

    private fun handleExtensionMessage(message: Any) {
        val json = message as? JSONObject ?: return
        if (json.optString("type") != "playbackStatus") return

        val requested = json.optDouble("requestedSpeed", _currentSpeed.value.toDouble()).toFloat().coerceIn(MIN_SPEED, MAX_SPEED)
        val actual = json.optDouble("actualSpeed", 1.0).toFloat().coerceIn(MIN_SPEED, MAX_SPEED)
        val supported = json.optBoolean("supported", true)
        val isDrm = json.optBoolean("isDrm", false)
        val userInitiated = json.optBoolean("userInitiated", false)
        val reason = json.optString("reason", "")

        _playbackStatus.value =
            PlaybackSpeedStatus(
                requestedSpeed = requested,
                actualSpeed = actual,
                supported = supported,
                isDrm = isDrm,
                reason = reason,
            )

        // Keep displayed speed synchronized with the actual HTMLMediaElement playbackRate.
        if (abs(_currentSpeed.value - actual) > 0.02f) {
            _currentSpeed.value = actual
        }

        if (!supported && (userInitiated || reason == "drm_rejected" || reason == "rate_rejected")) {
            val now = System.currentTimeMillis()
            if (now - lastUnsupportedToastAtMs > 1800L) {
                lastUnsupportedToastAtMs = now
                val ctx = appContextRef ?: return
                val resId =
                    if (isDrm || reason == "drm_rejected") {
                        R.string.zeno_playback_speed_drm_unsupported
                    } else {
                        R.string.zeno_playback_speed_unsupported
                    }
                mainHandler.post {
                    Toast.makeText(ctx, resId, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Re-applies the active custom speed silently (e.g. when entering fullscreen) without toast spam. */
    fun reapplyCurrentSpeed(context: Context) {
        ensureLoaded(context)
        val current = _currentSpeed.value
        if (abs(current - 1.0f) <= 0.001f) return
        val payload =
            JSONObject()
                .put("speed", current.toDouble())
                .put("userInitiated", false)
        backgroundPort?.let { port ->
            runCatching { port.postMessage(payload) }
        }
    }

    /** Sets the active video playback speed across open tabs; optionally persists as default. */
    fun setPlaybackSpeed(
        context: Context,
        speed: Float,
        saveAsDefault: Boolean = false,
    ) {
        ensureLoaded(context)
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        _currentSpeed.value = clamped
        _playbackStatus.value =
            _playbackStatus.value.copy(
                requestedSpeed = clamped,
                supported = true,
                reason = "",
            )
        if (saveAsDefault) {
            _defaultSpeed.value = clamped
            prefs(context).edit().putFloat(KEY_DEFAULT_SPEED, clamped).apply()
        }
        val engine = context.components.core.engine
        val payload =
            JSONObject()
                .put("speed", clamped.toDouble())
                .put("userInitiated", true)
        val activePort = backgroundPort
        if (activePort != null) {
            val sent =
                runCatching {
                    activePort.postMessage(payload)
                }.onFailure {
                    backgroundPort = null
                    logger.warn("Failed posting playback speed to active port; reinstalling", it)
                }.isSuccess
            if (sent) return
        }
        controller.install(
            engine,
            onSuccess = {
                val port = backgroundPort
                if (port != null) {
                    runCatching {
                        port.postMessage(payload)
                    }.onFailure {
                        hasPendingSpeed = true
                        pendingUserInitiated = true
                        logger.warn("Failed posting playback speed to port; queued for reconnect", it)
                    }
                } else {
                    hasPendingSpeed = true
                    pendingUserInitiated = true
                    controller.sendBackgroundMessage(payload)
                }
            },
            onError = { throwable ->
                hasPendingSpeed = true
                pendingUserInitiated = true
                logger.error("Failed to apply playback speed $clamped", throwable)
            },
        )
    }
}
