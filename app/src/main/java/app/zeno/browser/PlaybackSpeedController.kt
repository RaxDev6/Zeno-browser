/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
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
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.round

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
 * Built-in, Gecko-compatible playback-speed engine inspired by Global Speed (POLYWOCK).
 *
 * Manages:
 * - Speeds from [MIN_SPEED] (0.25x) to [MAX_SPEED] (4.0x) with instant selection.
 * - Customizable enabled speed presets (default: 0.5x, 1.0x, 1.25x, 1.5x, 2.0x) with add, remove,
 *   reorder, and reset-to-default. `1.0x` is always kept available as the default/reset speed.
 * - Persistent default speed and per-website speed preferences.
 * - Per-tab isolation with automatic cleanup of closed tabs.
 * - Respects Widevine DRM restrictions and never attempts to bypass DRM.
 * - Kept separate from the optional Global Speed extension (`ZenoRecommendedExtensions`).
 */
object PlaybackSpeedController {
    private const val EXTENSION_ID = "media-controls@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-media-controls/"
    private const val PORT_NAME = "zenoMediaControls"

    private const val PREFS_NAME = "zeno_media_controls"
    private const val KEY_DEFAULT_SPEED = "default_playback_speed"
    private const val KEY_ENABLED_SPEEDS = "enabled_playback_speeds"
    private const val KEY_SITE_SPEEDS = "per_website_playback_speeds"

    const val MIN_SPEED = 0.25f
    const val MAX_SPEED = 4.0f
    const val DEFAULT_BASE_SPEED = 1.0f

    /** Default customizable speed options shown in the fullscreen selector. */
    val DEFAULT_SPEED_OPTIONS = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)

    private val logger = Logger("PlaybackSpeedController")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val controller =
        BuiltInWebExtensionController(
            extensionId = EXTENSION_ID,
            extensionUrl = EXTENSION_URL,
            defaultPort = PORT_NAME,
        )

    // Per-tab speed overrides keyed by BrowserStore SessionState.id.
    private val tabSpeeds = ConcurrentHashMap<String, Float>()

    private val _currentSpeed = MutableStateFlow(DEFAULT_BASE_SPEED)
    val currentSpeed: StateFlow<Float> = _currentSpeed.asStateFlow()

    private val _defaultSpeed = MutableStateFlow(DEFAULT_BASE_SPEED)
    val defaultSpeed: StateFlow<Float> = _defaultSpeed.asStateFlow()

    private val _enabledSpeedOptions = MutableStateFlow(DEFAULT_SPEED_OPTIONS)
    val enabledSpeedOptions: StateFlow<List<Float>> = _enabledSpeedOptions.asStateFlow()

    private val _siteSpeeds = MutableStateFlow<Map<String, Float>>(emptyMap())
    val siteSpeeds: StateFlow<Map<String, Float>> = _siteSpeeds.asStateFlow()

    private val _playbackStatus = MutableStateFlow(PlaybackSpeedStatus())
    val playbackStatus: StateFlow<PlaybackSpeedStatus> = _playbackStatus.asStateFlow()

    @Volatile
    private var activeTabId: String? = null

    @Volatile
    private var activeTabUrl: String? = null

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
    private var activeUrlJob: Job? = null
    private var tabCleanupJob: Job? = null

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Normalizes a speed value to [MIN_SPEED]..[MAX_SPEED] rounded to 2 decimal places. */
    fun normalizeSpeed(speed: Float): Float =
        (round(speed * 100f) / 100f).coerceIn(MIN_SPEED, MAX_SPEED)

    /** Extracts a normalized lowercase hostname (stripping leading `www.` / `m.`) from a URL. */
    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val candidate = if (url.contains("://")) url else "https://$url"
        val host =
            runCatching { Uri.parse(candidate).host }
                .getOrNull()
                ?.lowercase()
                ?.trim()
                ?.removePrefix("www.")
                ?.removePrefix("m.")
        return host?.takeIf { it.isNotEmpty() && it.contains(".") }
    }

    /** Formats a playback speed nicely (e.g. `1.0x`, `1.25x`, `1.5x`, `2.0x`). */
    fun formatSpeed(speed: Float): String =
        when {
            abs(speed % 1f) < 0.001f -> "${speed.toInt()}.0x"
            abs((speed * 10f) % 1f) < 0.001f -> "${"%.1f".format(speed)}x"
            else -> "${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x"
        }

    fun ensureLoaded(context: Context) {
        appContextRef = context.applicationContext
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val sp = prefs(context)
                    allowDiskReads {
                        val savedDefault =
                            sp.getFloat(KEY_DEFAULT_SPEED, DEFAULT_BASE_SPEED)
                                .let(::normalizeSpeed)
                        val savedOptions = parseEnabledSpeeds(sp.getString(KEY_ENABLED_SPEEDS, null))
                        val savedSites = parseSiteSpeeds(sp.getString(KEY_SITE_SPEEDS, null))

                        _defaultSpeed.value = savedDefault
                        _currentSpeed.value = savedDefault
                        _enabledSpeedOptions.value = ensureContainsBaseSpeed(savedOptions)
                        _siteSpeeds.value = savedSites
                        _playbackStatus.value =
                            PlaybackSpeedStatus(
                                requestedSpeed = savedDefault,
                                actualSpeed = savedDefault,
                            )
                    }
                    loaded = true
                }
            }
        }
    }

    private fun parseEnabledSpeeds(raw: String?): List<Float> {
        if (raw.isNullOrBlank()) return DEFAULT_SPEED_OPTIONS
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<Float>()
            for (i in 0 until arr.length()) {
                val value = normalizeSpeed(arr.optDouble(i, Double.NaN).toFloat())
                if (!value.isNaN() && result.none { abs(it - value) < 0.001f }) {
                    result.add(value)
                }
            }
            if (result.isEmpty()) DEFAULT_SPEED_OPTIONS else result
        }.getOrDefault(DEFAULT_SPEED_OPTIONS)
    }

    private fun parseSiteSpeeds(raw: String?): Map<String, Float> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = linkedMapOf<String, Float>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val normalizedHost = extractHost(key) ?: continue
                val value = obj.optDouble(key, Double.NaN).toFloat()
                if (!value.isNaN()) {
                    result[normalizedHost] = normalizeSpeed(value)
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun ensureContainsBaseSpeed(list: List<Float>): List<Float> {
        if (list.any { abs(it - DEFAULT_BASE_SPEED) < 0.001f }) return list
        return list + DEFAULT_BASE_SPEED
    }

    private fun persistEnabledSpeeds(context: Context, list: List<Float>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toDouble()) }
        prefs(context).edit().putString(KEY_ENABLED_SPEEDS, arr.toString()).apply()
    }

    private fun persistSiteSpeeds(context: Context, map: Map<String, Float>) {
        val obj = JSONObject()
        map.forEach { (host, speed) -> obj.put(host, speed.toDouble()) }
        prefs(context).edit().putString(KEY_SITE_SPEEDS, obj.toString()).apply()
    }

    // --- Customizable speed presets ---

    /** Adds a custom speed option (`0.25x`–`4.0x`) if not already present. */
    fun addSpeedOption(context: Context, speed: Float): Boolean {
        ensureLoaded(context)
        val normalized = normalizeSpeed(speed)
        val current = _enabledSpeedOptions.value
        if (current.any { abs(it - normalized) < 0.001f }) return false
        val updated = current + normalized
        _enabledSpeedOptions.value = updated
        persistEnabledSpeeds(context, updated)
        return true
    }

    /** Removes a speed option. Keeps `1.0x` available as the default/reset speed. */
    fun removeSpeedOption(context: Context, speed: Float): Boolean {
        ensureLoaded(context)
        if (abs(speed - DEFAULT_BASE_SPEED) < 0.001f) return false
        val current = _enabledSpeedOptions.value
        val updated = current.filterNot { abs(it - speed) < 0.001f }
        if (updated.size == current.size) return false
        _enabledSpeedOptions.value = ensureContainsBaseSpeed(updated)
        persistEnabledSpeeds(context, _enabledSpeedOptions.value)
        return true
    }

    /** Reorders an enabled speed option from [fromIndex] to [toIndex]. */
    fun moveSpeedOption(context: Context, fromIndex: Int, toIndex: Int): Boolean {
        ensureLoaded(context)
        val current = _enabledSpeedOptions.value
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
            return false
        }
        val mutable = current.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        _enabledSpeedOptions.value = mutable
        persistEnabledSpeeds(context, mutable)
        return true
    }

    /** Resets enabled speed options back to `0.5x, 1.0x, 1.25x, 1.5x, 2.0x`. */
    fun resetSpeedOptions(context: Context) {
        ensureLoaded(context)
        _enabledSpeedOptions.value = DEFAULT_SPEED_OPTIONS
        persistEnabledSpeeds(context, DEFAULT_SPEED_OPTIONS)
    }

    // --- Per-website speed preferences ---

    /** Returns the saved preference for [url]'s host, or `null` if none is configured. */
    fun getSiteSpeedForUrl(url: String?): Float? {
        val host = extractHost(url) ?: return null
        return _siteSpeeds.value[host]
    }

    /** Saves a persistent playback speed preference for a website host (e.g. `youtube.com`). */
    fun setSiteSpeed(context: Context, hostOrUrl: String, speed: Float): Boolean {
        ensureLoaded(context)
        val host = extractHost(hostOrUrl) ?: return false
        val normalized = normalizeSpeed(speed)
        val updated = _siteSpeeds.value.toMutableMap().apply { put(host, normalized) }
        _siteSpeeds.value = updated
        persistSiteSpeeds(context, updated)

        // Apply immediately if the active tab matches this website.
        if (extractHost(activeTabUrl) == host) {
            activeTabId?.let { tabSpeeds.remove(it) }
            _currentSpeed.value = normalized
            sendPayloadOrInstall(
                context,
                JSONObject()
                    .put("type", "setSpeed")
                    .put("target", "activeTab")
                    .put("speed", normalized.toDouble())
                    .put("userInitiated", true),
            )
        }
        return true
    }

    /** Removes the persistent playback speed preference for [host]. */
    fun removeSiteSpeed(context: Context, host: String) {
        ensureLoaded(context)
        val normalizedHost = extractHost(host) ?: host.lowercase()
        val updated = _siteSpeeds.value.toMutableMap()
        if (updated.remove(normalizedHost) != null) {
            _siteSpeeds.value = updated
            persistSiteSpeeds(context, updated)
        }
    }

    /** Returns the current active tab host if available. */
    fun getActiveHost(): String? = extractHost(activeTabUrl)

    /**
     * Resolves the effective playback speed for [tabId] / [url]:
     * 1. Explicit per-tab override
     * 2. Per-website preference (if Global Speed extension is not active)
     * 3. Default speed (if Global Speed extension is not active)
     */
    fun getSpeedForTab(tabId: String?, url: String? = activeTabUrl): Float {
        val key = tabId ?: activeTabId
        if (key != null) {
            tabSpeeds[key]?.let { return it }
        }
        if (ZenoRecommendedExtensions.isGlobalSpeedActive) {
            return DEFAULT_BASE_SPEED
        }
        return getSiteSpeedForUrl(url) ?: _defaultSpeed.value
    }

    /** Registers and installs the built-in Gecko bridge when GeckoRuntime initializes. */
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
                            .put(
                                "applyToActive",
                                !ZenoRecommendedExtensions.isGlobalSpeedActive &&
                                    abs(_defaultSpeed.value - DEFAULT_BASE_SPEED) > 0.001f,
                            )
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
        controller.install(
            engine,
            onError = { throwable ->
                logger.error("Failed to install zeno-media-controls extension", throwable)
            },
        )
    }

    /** Observes tab selection, active URL changes, and tab closures to keep state leak-free. */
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
                        val selectedUrl =
                            store.state.tabs.firstOrNull { it.id == selectedId }?.content?.url
                        activeTabUrl = selectedUrl
                        syncActiveTabState(selectedId, selectedUrl)
                    }
            }

        activeUrlJob?.cancel()
        activeUrlJob =
            scope.launch {
                store.stateFlow
                    .map { state ->
                        val id = state.selectedTabId
                        id to state.tabs.firstOrNull { it.id == id }?.content?.url
                    }
                    .distinctUntilChanged()
                    .collect { (tabId, url) ->
                        if (tabId == null) return@collect
                        val prevHost = extractHost(activeTabUrl)
                        val newHost = extractHost(url)
                        activeTabUrl = url
                        // Re-sync when navigating to a different host that has a saved rule.
                        if (newHost != null && newHost != prevHost && _siteSpeeds.value.containsKey(newHost)) {
                            tabSpeeds.remove(tabId)
                            syncActiveTabState(tabId, url)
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

    private fun syncActiveTabState(selectedId: String?, url: String?) {
        val explicitTabSpeed = if (selectedId != null) tabSpeeds[selectedId] else null
        val globalSpeedActive = ZenoRecommendedExtensions.isGlobalSpeedActive
        val siteSpeed = if (!globalSpeedActive) getSiteSpeedForUrl(url) else null
        val tabSpeed = explicitTabSpeed ?: siteSpeed ?: if (globalSpeedActive) DEFAULT_BASE_SPEED else _defaultSpeed.value

        if (abs(_currentSpeed.value - tabSpeed) > 0.001f) {
            _currentSpeed.value = tabSpeed
        }
        _playbackStatus.value =
            PlaybackSpeedStatus(
                requestedSpeed = tabSpeed,
                actualSpeed = tabSpeed,
                supported = true,
            )

        if (selectedId != null && (!globalSpeedActive || explicitTabSpeed != null)) {
            sendPayload(
                JSONObject()
                    .put("type", "syncActiveTab")
                    .put("speed", tabSpeed.toDouble())
                    .put("userInitiated", false),
            )
        }
    }

    private fun handleExtensionMessage(message: Any) {
        val json = message as? JSONObject ?: return
        if (json.optString("type") != "playbackStatus") return

        val requested =
            json.optDouble("requestedSpeed", _currentSpeed.value.toDouble())
                .toFloat()
                .let(::normalizeSpeed)
        val actual =
            json.optDouble("actualSpeed", DEFAULT_BASE_SPEED.toDouble())
                .toFloat()
                .let(::normalizeSpeed)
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

        val tabLocked =
            activeTabId?.let { id -> tabSpeeds[id] != null && abs((tabSpeeds[id] ?: DEFAULT_BASE_SPEED) - DEFAULT_BASE_SPEED) > 0.001f }
                ?: (abs(getSpeedForTab(activeTabId) - DEFAULT_BASE_SPEED) > 0.001f)
        if (!locked && !tabLocked && abs(_currentSpeed.value - actual) > 0.02f) {
            _currentSpeed.value = actual
            if (!ZenoRecommendedExtensions.isGlobalSpeedActive) {
                activeTabId?.let { id -> tabSpeeds[id] = actual }
            }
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

    /** Re-applies the active tab's speed silently (e.g. when entering fullscreen). */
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
        if (abs(current - DEFAULT_BASE_SPEED) <= 0.001f) return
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
        val clamped = normalizeSpeed(speed)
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

    /** Isolates the active HTML5/Widevine video element to fill the viewport cleanly during PiP. */
    fun setPipVideoMode(
        context: Context,
        enabled: Boolean,
    ) {
        val payload =
            JSONObject()
                .put("type", "setPipVideoMode")
                .put("enabled", enabled)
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
