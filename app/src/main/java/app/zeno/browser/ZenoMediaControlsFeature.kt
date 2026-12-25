/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Snapshot of actual HTMLMediaElement playback speed reported by the active tab's page/player.
 */
data class PlaybackSpeedStatus(
    val requestedSpeed: Float = 1.0f,
    val actualSpeed: Float = 1.0f,
    val supported: Boolean = true,
    val isDrm: Boolean = false,
    val reason: String = "",
)

/**
 * Built-in WebExtension controller managing browser-level HTML5 video and audio playback speed
 * (0.25x..4x) with per-tab isolation, persisted default speed preference, and actual-rate
 * feedback for players or Widevine DRM pipelines that restrict programmatic playbackRate changes.
 */
object ZenoMediaControlsFeature {
    private const val EXTENSION_ID = "media-controls@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-media-controls/"
    private const val PORT_NAME = "zenoMediaControls"

    private const val PREFS_NAME = "zeno_media_controls"
    private const val KEY_DEFAULT_SPEED = "default_playback_speed"

    const val MIN_SPEED = 0.25f
    const val MAX_SPEED = 4.0f

    val SUPPORTED_SPEEDS =
        listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f, 4.0f)

    private val logger = Logger("ZenoMediaControls")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val controller =
        BuiltInWebExtensionController(
            extensionId = EXTENSION_ID,
            extensionUrl = EXTENSION_URL,
            defaultPort = PORT_NAME,
        )

    // Per-tab speed state keyed by BrowserStore SessionState.id.
    private val tabSpeeds = ConcurrentHashMap<String, Float>()

    private val _currentSpeed = MutableStateFlow(1.0f)
    val currentSpeed: StateFlow<Float> = _currentSpeed.asStateFlow()

    private val _defaultSpeed = MutableStateFlow(1.0f)
    val defaultSpeed: StateFlow<Float> = _defaultSpeed.asStateFlow()

    private val _playbackStatus = MutableStateFlow(PlaybackSpeedStatus())
    val playbackStatus: StateFlow<PlaybackSpeedStatus> = _playbackStatus.asStateFlow()

    @Volatile
    private var activeTabId: String? = null

    @Volatile
    private var backgroundPort: Port? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var pendingPayload: JSONObject? = null

    @Volatile
    private var loaded = false

    @Volatile
    private var lastUnsupportedToastAtMs = 0L

    @Volatile
    private var storeObserverInstalled = false

    private var selectedTabJob: Job? = null
    private var tabCleanupJob: Job? = null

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

    /** Returns the speed currently associated with [tabId], falling back to the default speed. */
    fun getSpeedForTab(tabId: String?): Float {
        val key = tabId ?: activeTabId
        return if (key != null) tabSpeeds[key] ?: _defaultSpeed.value else _defaultSpeed.value
    }

    /** Formats a playback speed nicely (e.g. `1x`, `1.25x`, `1.5x`, `2.5x`, `4x`). */
    fun formatSpeed(speed: Float): String =
        when {
            speed % 1f == 0f -> "${speed.toInt()}x"
            (speed * 10f) % 1f == 0f -> "${"%.1f".format(speed)}x"
            else -> "${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x"
        }

    /** Registers and installs the built-in extension automatically when GeckoRuntime initializes. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        ensureLoaded(context)
        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    backgroundPort = port
                    val queued = pendingPayload
                    pendingPayload = null
                    val initialPayload =
                        queued ?: JSONObject()
                            .put("type", "setDefaultSpeed")
                            .put("speed", _defaultSpeed.value.toDouble())
                            .put("applyToActive", abs(_defaultSpeed.value - 1.0f) > 0.001f)
                            .put("userInitiated", false)
                    runCatching { port.postMessage(initialPayload) }
                        .onFailure { logger.warn("Failed sending initial message to media port", it) }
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
        // Always install at startup so the native messaging bridge and document_start content
        // script are ready before the user opens fullscreen video controls. At 1.0x the content
        // script stays completely idle (no observer, no prototype hooks, no timers).
        controller.install(
            engine,
            onError = { throwable ->
                logger.error("Failed to install zeno-media-controls extension", throwable)
            },
        )
    }

    /** Observes tab selection and closure to keep per-tab speeds isolated and leak-free. */
    fun observeStore(store: BrowserStore) {
        if (storeObserverInstalled) return
        synchronized(this) {
            if (storeObserverInstalled) return
            storeObserverInstalled = true
        }

        selectedTabJob?.cancel()
        selectedTabJob =
            scope.launch {
                store.stateFlow
                    .map { it.selectedTabId }
                    .distinctUntilChanged()
                    .collect { selectedId ->
                        activeTabId = selectedId
                        val tabSpeed = if (selectedId != null) tabSpeeds[selectedId] ?: _defaultSpeed.value else _defaultSpeed.value
                        if (abs(_currentSpeed.value - tabSpeed) > 0.001f) {
                            _currentSpeed.value = tabSpeed
                        }
                        _playbackStatus.value =
                            PlaybackSpeedStatus(
                                requestedSpeed = tabSpeed,
                                actualSpeed = tabSpeed,
                                supported = true,
                            )
                        if (selectedId != null) {
                            sendPayload(
                                JSONObject()
                                    .put("type", "syncActiveTab")
                                    .put("speed", tabSpeed.toDouble())
                                    .put("userInitiated", false),
                            )
                        }
                    }
            }

        tabCleanupJob?.cancel()
        tabCleanupJob =
            scope.launch {
                store.stateFlow
                    .map { state -> state.tabs.mapTo(HashSet()) { it.id } }
                    .distinctUntilChanged()
                    .collect { liveIds ->
                        val iterator = tabSpeeds.keys.iterator()
                        while (iterator.hasNext()) {
                            val id = iterator.next()
                            if (id !in liveIds) {
                                iterator.remove()
                            }
                        }
                    }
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
        val locked = json.optBoolean("locked", false)
        val reason = json.optString("reason", "")

        _playbackStatus.value =
            PlaybackSpeedStatus(
                requestedSpeed = requested,
                actualSpeed = actual,
                supported = supported,
                isDrm = isDrm,
                reason = reason,
            )

        // Only mirror website-initiated speed changes into _currentSpeed when Zeno does NOT have
        // an explicit custom speed locked on the active tab. Never let a transient 1.0x report
        // clobber the user's selected Zeno speed.
        val tabLocked = abs(getSpeedForTab(activeTabId) - 1.0f) > 0.001f
        if (!locked && !tabLocked && abs(_currentSpeed.value - actual) > 0.02f) {
            _currentSpeed.value = actual
            activeTabId?.let { id -> tabSpeeds[id] = actual }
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

    /** Re-applies the active tab's custom speed silently (e.g. when entering fullscreen). */
    fun reapplyCurrentSpeed(
        context: Context,
        tabId: String? = null,
    ) {
        ensureLoaded(context)
        val resolvedTabId = tabId ?: activeTabId
        if (resolvedTabId != null) {
            activeTabId = resolvedTabId
        }
        val current = getSpeedForTab(resolvedTabId)
        _currentSpeed.value = current
        if (abs(current - 1.0f) <= 0.001f) return
        sendPayload(
            JSONObject()
                .put("type", "syncActiveTab")
                .put("speed", current.toDouble())
                .put("userInitiated", false),
        )
    }

    /**
     * Sets playback speed for the active tab (or [tabId]). When [saveAsDefault] is true,
     * persists the value as the browser default for new tabs and restarts.
     */
    fun setPlaybackSpeed(
        context: Context,
        speed: Float,
        saveAsDefault: Boolean = false,
        tabId: String? = null,
    ) {
        ensureLoaded(context)
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val resolvedTabId = tabId ?: activeTabId
        if (resolvedTabId != null) {
            activeTabId = resolvedTabId
            tabSpeeds[resolvedTabId] = clamped
        }
        _currentSpeed.value = clamped
        _playbackStatus.value =
            _playbackStatus.value.copy(
                requestedSpeed = clamped,
                supported = true,
                reason = "",
            )

        val payload =
            if (saveAsDefault) {
                _defaultSpeed.value = clamped
                prefs(context).edit().putFloat(KEY_DEFAULT_SPEED, clamped).apply()
                JSONObject()
                    .put("type", "setDefaultSpeed")
                    .put("speed", clamped.toDouble())
                    .put("applyToActive", true)
                    .put("userInitiated", true)
            } else {
                JSONObject()
                    .put("type", "setSpeed")
                    .put("target", "activeTab")
                    .put("speed", clamped.toDouble())
                    .put("userInitiated", true)
            }

        sendPayloadOrInstall(context, payload)
    }

    private fun sendPayload(payload: JSONObject): Boolean {
        val activePort = backgroundPort
        if (activePort != null) {
            val sent =
                runCatching {
                    activePort.postMessage(payload)
                }.onFailure {
                    backgroundPort = null
                    logger.warn("Failed posting message to media port", it)
                }.isSuccess
            if (sent) return true
        }
        pendingPayload = payload
        return false
    }

    private fun sendPayloadOrInstall(
        context: Context,
        payload: JSONObject,
    ) {
        if (sendPayload(payload)) return
        val engine = context.components.core.engine
        controller.install(
            engine,
            onSuccess = {
                val port = backgroundPort
                if (port != null) {
                    val toSend = pendingPayload ?: payload
                    pendingPayload = null
                    runCatching {
                        port.postMessage(toSend)
                    }.onFailure {
                        pendingPayload = toSend
                        logger.warn("Failed posting playback speed to port; queued for reconnect", it)
                    }
                }
            },
            onError = { throwable ->
                logger.error("Failed to ensure zeno-media-controls extension installed", throwable)
            },
        )
    }
}
