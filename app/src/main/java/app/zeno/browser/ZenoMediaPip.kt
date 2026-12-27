/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.app.Activity
import android.app.AppOpsManager
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Rational
import android.widget.Toast
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.browser.state.selector.findTabOrCustomTabOrSelectedTab
import mozilla.components.browser.state.state.SessionState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.mediasession.MediaSession
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject
import org.mozilla.fenix.R

/**
 * Pop-Play (Picture-in-Picture) helper for manual address-bar/fullscreen PiP and automatic PiP
 * on Home / minimise / app switch when a video is actively playing.
 *
 * Uses a lightweight built-in WebExtension (`zeno-pip-fullscreen`) to enter real HTML5 video
 * fullscreen BEFORE calling [Activity.enterPictureInPictureMode], and exits fullscreen when
 * leaving PiP if Zeno initiated it. This ensures the PiP window displays only the video edge-to-edge
 * with no page UI, browser toolbars, or CSS visibility-hack compositing blocks.
 *
 * - Android 8.0+ (API 26): Native PiP with clamped aspect ratio.
 * - Android 11 (API 30): Explicit PiP entry & lifecycle guards.
 * - Android 12+ (API 31): `autoEnterEnabled` with `seamlessResizeEnabled = false` so SurfaceView
 *   uses a clean transition instead of white/grey stretched blocks during resize.
 */
object ZenoMediaPip {
    private const val EXTENSION_ID = "pip-fullscreen@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-pip-fullscreen/"
    private const val NATIVE_APP = "zenoPipFullscreen"
    private const val FULLSCREEN_ENTER_TIMEOUT_MS = 450L

    // Android enforces PiP aspect ratios within [0.418410, 2.390000].
    private const val MIN_ASPECT_RATIO = 0.42f
    private const val MAX_ASPECT_RATIO = 2.39f

    private val logger = Logger("ZenoMediaPip")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val requestIdCounter = AtomicInteger(1)

    private val extensionController =
        BuiltInWebExtensionController(
            extensionId = EXTENSION_ID,
            extensionUrl = EXTENSION_URL,
            defaultPort = NATIVE_APP,
        )

    private val videoHostPatterns =
        listOf(
            "youtube.com",
            "youtu.be",
            "vimeo.com",
            "twitch.tv",
            "dailymotion.com",
            "netflix.com",
            "primevideo.com",
            "hotstar.com",
            "zee5.com",
            "instagram.com",
            "tiktok.com",
            "kick.com",
            "bilibili.com",
        )

    private val portraitUrlPatterns =
        listOf(
            "/shorts/",
            "/reel/",
            "/reels/",
            "tiktok.com/",
        )

    private val pipActivitiesLock = Any()
    private val pipActivities: MutableSet<Activity> =
        Collections.newSetFromMap(WeakHashMap())

    @Volatile
    private var lastPipState = false

    @Volatile
    private var extensionPort: Port? = null

    @Volatile
    private var extensionInitialized = false

    /** Tracks whether Zeno automatically entered HTML5 video fullscreen solely for PiP. */
    @Volatile
    private var enteredFullscreenForPip = false

    /** Last detected active video aspect ratio from the PiP fullscreen extension. */
    @Volatile
    private var lastVideoAspectRatio: Rational? = null

    private data class PendingPipRequest(
        val activityRef: WeakReference<Activity>,
        val session: SessionState?,
        val requestId: Int,
        val showErrorToast: Boolean,
        val timeoutRunnable: Runnable,
    )

    @Volatile
    private var pendingPipRequest: PendingPipRequest? = null

    private val _isInPipFlow = MutableStateFlow(false)

    /** Observable Picture-in-Picture state so UI hosts (e.g. SidebarHost) hide chrome during PiP. */
    val isInPipFlow: StateFlow<Boolean> = _isInPipFlow.asStateFlow()

    /** True while any Zeno activity is currently displaying in Picture-in-Picture mode. */
    val isInPictureInPicture: Boolean
        get() =
            synchronized(pipActivitiesLock) {
                pipActivities.removeAll { it.isDestroyed || it.isFinishing }
                if (pipActivities.isNotEmpty()) {
                    true
                } else {
                    lastPipState
                }
            }

    /** Installs the lightweight `zeno-pip-fullscreen` built-in extension at app startup. */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        if (extensionInitialized) return
        extensionInitialized = true
        val appContext = context.applicationContext ?: context
        extensionController.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    extensionPort = port
                }

                override fun onPortDisconnected(port: Port) {
                    if (extensionPort === port) {
                        extensionPort = null
                    }
                }

                override fun onPortMessage(
                    message: Any,
                    port: Port,
                ) {
                    extensionPort = port
                    val json = message as? JSONObject ?: return
                    if (json.optString("type") == "enterVideoFullscreenResult") {
                        handleEnterFullscreenResult(json)
                    }
                }
            },
        )
        runCatching {
            extensionController.install(engine)
        }.onFailure {
            extensionInitialized = false
            logger.warn("Failed to install zeno-pip-fullscreen extension", it)
        }
        // Keep appContext referenced cleanly for future guards if needed.
        appContext.packageName
    }

    private fun handleEnterFullscreenResult(json: JSONObject) {
        val requestId = json.optInt("requestId", -1)
        val ok = json.optBoolean("ok", false)
        val alreadyFullscreen = json.optBoolean("alreadyFullscreen", false)
        val videoWidth = json.optInt("videoWidth", 0)
        val videoHeight = json.optInt("videoHeight", 0)
        if (videoWidth > 0 && videoHeight > 0) {
            lastVideoAspectRatio = clampAspectRatio(Rational(videoWidth, videoHeight))
        }

        mainHandler.post {
            val pending = pendingPipRequest ?: return@post
            if (pending.requestId != requestId) return@post
            pendingPipRequest = null
            mainHandler.removeCallbacks(pending.timeoutRunnable)

            val activity = pending.activityRef.get() ?: return@post
            if (activity.isFinishing || activity.isDestroyed || activity.isInPictureInPictureMode) {
                return@post
            }

            if (ok && !alreadyFullscreen) {
                enteredFullscreenForPip = true
                // Give GeckoView a short moment to commit the fullscreen video surface before PiP snapshot.
                mainHandler.postDelayed(
                    {
                        enterPipNow(activity, pending.session, pending.showErrorToast)
                    },
                    120L,
                )
            } else if (ok && alreadyFullscreen) {
                enterPipNow(activity, pending.session, pending.showErrorToast)
            } else {
                // Do NOT force a non-fullscreen webpage into PiP; GeckoView blocked or lacked fullscreen.
                if (pending.showErrorToast) {
                    Toast.makeText(activity, R.string.zeno_pip_fullscreen_required, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Records PiP transitions so background-play enforcement keeps PiP video/audio alive. */
    fun onPictureInPictureModeChanged(
        isInPipMode: Boolean,
        activity: Activity? = null,
    ) {
        val active =
            synchronized(pipActivitiesLock) {
                if (activity != null) {
                    if (isInPipMode && !activity.isDestroyed && !activity.isFinishing) {
                        pipActivities.add(activity)
                    } else {
                        pipActivities.remove(activity)
                    }
                    lastPipState = pipActivities.isNotEmpty()
                } else {
                    lastPipState = isInPipMode
                    if (!isInPipMode) {
                        pipActivities.clear()
                    }
                }
                lastPipState
            }
        _isInPipFlow.value = active
        if (!isInPipMode && enteredFullscreenForPip) {
            enteredFullscreenForPip = false
            exitVideoFullscreen()
        }
    }

    /** Clears tracking if an Activity is destroyed while in PiP. */
    fun onActivityDestroyed(activity: Activity) {
        val active =
            synchronized(pipActivitiesLock) {
                pipActivities.remove(activity)
                lastPipState = pipActivities.isNotEmpty()
                lastPipState
            }
        _isInPipFlow.value = active
    }

    /** True if Zeno initiated HTML5 video fullscreen specifically for the current PiP session. */
    fun shouldExitFullscreenOnPipExit(): Boolean = enteredFullscreenForPip

    /** Exits HTML5 video fullscreen via the `zeno-pip-fullscreen` extension. */
    fun exitVideoFullscreen() {
        val port = extensionPort ?: return
        runCatching {
            port.postMessage(JSONObject().put("type", "exitVideoFullscreen"))
        }.onFailure {
            logger.warn("Failed posting exitVideoFullscreen message", it)
        }
    }

    /** Returns true when the tab has active media or is on a supported video site. */
    fun isVideoSupported(tab: TabSessionState?): Boolean {
        if (tab == null) return false
        if (tab.mediaSessionState != null) return true
        val url = tab.content.url.lowercase()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        return videoHostPatterns.any { host -> url.contains(host) }
    }

    /** True when the device supports PiP and the user has not revoked Android's PiP app-op permission. */
    fun isPipAllowed(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            return false
        }
        val appOps = activity.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return true
        val mode =
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                    Process.myUid(),
                    activity.packageName,
                )
            } else {
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                    Process.myUid(),
                    activity.packageName,
                )
            }
        return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
    }

    /** True if [session] is currently actively playing media (video/audio via MediaSession). */
    fun isActivelyPlaying(session: SessionState?): Boolean =
        session?.mediaSessionState?.playbackState == MediaSession.PlaybackState.PLAYING

    /** Resolves an Android-valid PiP aspect ratio, adapting for vertical videos (Shorts, Reels, metadata). */
    fun resolveAspectRatio(session: SessionState?): Rational {
        val portraitFromMetadata = session?.mediaSessionState?.elementMetadata?.portrait
        val raw =
            when (portraitFromMetadata) {
                true -> Rational(9, 16)
                false -> lastVideoAspectRatio ?: Rational(16, 9)
                null -> {
                    val url = session?.content?.url?.lowercase().orEmpty()
                    if (portraitUrlPatterns.any { url.contains(it) }) {
                        Rational(9, 16)
                    } else {
                        lastVideoAspectRatio ?: Rational(16, 9)
                    }
                }
            }
        return clampAspectRatio(raw)
    }

    private fun clampAspectRatio(rational: Rational): Rational {
        val value = rational.toFloat()
        return when {
            !value.isFinite() || value <= 0f -> Rational(16, 9)
            value < MIN_ASPECT_RATIO -> Rational(42, 100)
            value > MAX_ASPECT_RATIO -> Rational(239, 100)
            else -> rational
        }
    }

    private fun buildPipParams(
        session: SessionState?,
        autoEnterEnabled: Boolean,
    ): PictureInPictureParams {
        val builder =
            PictureInPictureParams.Builder()
                .setAspectRatio(resolveAspectRatio(session))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            // Keep seamlessResizeEnabled false so GeckoView's SurfaceView uses a clean transition
            // instead of white/grey stretching artifacts while resizing into the PiP window.
            builder.setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    /** Keeps Android 12+ auto-enter PiP params synchronized with the active tab's playback state. */
    fun updateAutoEnterParams(
        activity: Activity,
        store: BrowserStore,
        customTabSessionId: String?,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (!isPipAllowed(activity)) return
        val session = store.state.findTabOrCustomTabOrSelectedTab(customTabSessionId)
        val shouldAutoEnter =
            ZenoMediaSettings.ensureLoaded(activity).autoPip &&
                isActivelyPlaying(session) &&
                session?.content?.fullScreen == true
        runCatching {
            activity.setPictureInPictureParams(buildPipParams(session, shouldAutoEnter))
        }
    }

    /**
     * Automatically enters Android PiP when the user leaves Zeno (Home, minimise, or app switch)
     * ONLY if **Automatic Pop-up Video (PiP)** is ON, the active tab is actively playing, and
     * the video is genuinely in fullscreen (matching Firefox for Android so PiP never crops a webpage).
     */
    fun tryEnterAutoPip(
        activity: Activity,
        store: BrowserStore,
        customTabSessionId: String?,
    ): Boolean {
        if (!ZenoMediaSettings.ensureLoaded(activity).autoPip) return false
        if (activity.isInPictureInPictureMode) return true
        if (!isPipAllowed(activity)) return false
        val session = store.state.findTabOrCustomTabOrSelectedTab(customTabSessionId) ?: return false
        if (!isActivelyPlaying(session)) return false
        if (session.content.fullScreen != true) return false
        return enterPipNow(activity, session, showErrorToast = false)
    }

    /**
     * Manual PiP entry from the address-bar, sidebar, or fullscreen Pop-Play action.
     * - If the video is already fullscreen, enters PiP cleanly right away.
     * - Otherwise requests HTML5 video fullscreen via `zeno-pip-fullscreen`; only enters PiP if
     *   fullscreen actually activates (never forces a cropped non-fullscreen webpage into PiP).
     */
    fun enterPictureInPicture(
        context: Context,
        store: BrowserStore? = null,
        customTabSessionId: String? = null,
    ): Boolean {
        val activity = context.findActivity() ?: return false
        if (activity.isInPictureInPictureMode) return true
        if (!isPipAllowed(activity)) {
            Toast.makeText(activity, R.string.zeno_pip_unavailable, Toast.LENGTH_SHORT).show()
            return false
        }
        val session = store?.state?.findTabOrCustomTabOrSelectedTab(customTabSessionId)
        val alreadyFullScreen = session?.content?.fullScreen == true
        val port = extensionPort

        if (alreadyFullScreen) {
            return enterPipNow(activity, session, showErrorToast = true)
        }

        if (port == null) {
            Toast.makeText(activity, R.string.zeno_pip_fullscreen_required, Toast.LENGTH_SHORT).show()
            return false
        }

        // Cancel any previous pending request before starting a new one.
        pendingPipRequest?.let { mainHandler.removeCallbacks(it.timeoutRunnable) }
        val requestId = requestIdCounter.getAndIncrement()
        val activityRef = WeakReference(activity)
        val timeoutRunnable =
            Runnable {
                val pending = pendingPipRequest ?: return@Runnable
                if (pending.requestId != requestId) return@Runnable
                pendingPipRequest = null
                val host = pending.activityRef.get() ?: return@Runnable
                if (!host.isFinishing && !host.isDestroyed && !host.isInPictureInPictureMode) {
                    Toast.makeText(host, R.string.zeno_pip_fullscreen_required, Toast.LENGTH_SHORT).show()
                }
            }

        pendingPipRequest =
            PendingPipRequest(
                activityRef = activityRef,
                session = session,
                requestId = requestId,
                showErrorToast = true,
                timeoutRunnable = timeoutRunnable,
            )
        mainHandler.postDelayed(timeoutRunnable, FULLSCREEN_ENTER_TIMEOUT_MS)

        val posted =
            runCatching {
                port.postMessage(
                    JSONObject()
                        .put("type", "enterVideoFullscreen")
                        .put("requestId", requestId),
                )
            }.isSuccess

        if (!posted) {
            mainHandler.removeCallbacks(timeoutRunnable)
            pendingPipRequest = null
            Toast.makeText(activity, R.string.zeno_pip_fullscreen_required, Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun enterPipNow(
        activity: Activity,
        session: SessionState?,
        showErrorToast: Boolean,
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (activity.isInPictureInPictureMode) return true
        // Synchronously strip Sidebar chrome and persistent system-bar insets before PiP snapshot.
        _isInPipFlow.value = true
        SidebarHost.setPipChromeHidden(activity, true)
        SidebarFullScreen.onPipModeChanged(activity, inPipMode = true, stillInFullScreen = session?.content?.fullScreen == true)
        val entered =
            runCatching {
                val params = buildPipParams(session, autoEnterEnabled = false)
                activity.enterPictureInPictureMode(params)
            }.getOrDefault(false)
        if (!entered) {
            _isInPipFlow.value = isInPictureInPicture
            SidebarHost.setPipChromeHidden(activity, false)
            SidebarFullScreen.onPipModeChanged(activity, inPipMode = false, stillInFullScreen = session?.content?.fullScreen == true)
            if (enteredFullscreenForPip) {
                enteredFullscreenForPip = false
                exitVideoFullscreen()
            }
            if (showErrorToast) {
                Toast.makeText(activity, R.string.zeno_pip_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
        return entered
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }
}
