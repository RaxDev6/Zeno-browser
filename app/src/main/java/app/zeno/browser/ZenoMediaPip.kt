/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.app.Activity
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Rational
import android.view.View
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.browser.state.selector.findTab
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
import org.mozilla.fenix.ext.components

/**
 * Rebuilt native Android Picture-in-Picture (PiP) engine for Zeno Browser (API 30+).
 *
 * Architecture:
 * - Uses GeckoView's real HTML5 DOM fullscreen pipeline via the lightweight `zeno-pip-fullscreen`
 *   WebExtension bridge so PiP renders ONLY the live video surface (zero webpage UI, zero
 *   duplicated players, zero CSS overlay hacks).
 * - Maintains per-tab [VideoSnapshot] metadata (natural `videoWidth × videoHeight`, orientation,
 *   DRM/restriction flags, title, viewport rect) so multiple tabs never pollute each other's
 *   aspect ratio or orientation.
 * - Waits for BOTH extension confirmation AND real GeckoView fullscreen state confirmation
 *   before calling [Activity.enterPictureInPictureMode], eliminating black frames and toolbar flashes.
 * - Suppresses mid-transition Activity orientation locks so landscape/portrait videos never
 *   rotate sideways or glitch while shrinking into the PiP window.
 * - Provides native Android PiP [RemoteAction] controls (Play/Pause, Mute/Unmute, API 33+ Close
 *   action & title/subtitle, native resize/reposition, and exact return-to-tab restoration).
 * - Gracefully handles DRM-protected content, `disablePictureInPicture`, iframes lacking
 *   fullscreen permission, tab closes, SPA navigation (YouTube / Shorts), and app backgrounding.
 */
object ZenoMediaPip {
    private const val EXTENSION_ID = "pip-fullscreen@zeno.app"
    private const val EXTENSION_URL = "resource://android/assets/extensions/zeno-pip-fullscreen/"
    private const val NATIVE_APP = "zenoPipFullscreen"

    private const val MANUAL_FULLSCREEN_TIMEOUT_MS = 1_800L
    private const val AUTO_FULLSCREEN_TIMEOUT_MS = 180L
    private const val EXIT_DECISION_DELAY_MS = 260L
    private const val SNAPSHOT_TTL_MS = 10 * 60 * 1_000L

    // Android strictly enforces PiP aspect ratio in [0.418410, 2.390000].
    private const val MIN_ASPECT_RATIO = 0.42f
    private const val MAX_ASPECT_RATIO = 2.39f

    private const val ACTION_PLAY_PAUSE = "app.zeno.browser.pip.ACTION_PLAY_PAUSE"
    private const val ACTION_TOGGLE_MUTE = "app.zeno.browser.pip.ACTION_TOGGLE_MUTE"
    private const val ACTION_CLOSE = "app.zeno.browser.pip.ACTION_CLOSE"

    private const val REQUEST_CODE_PLAY_PAUSE = 4101
    private const val REQUEST_CODE_TOGGLE_MUTE = 4102
    private const val REQUEST_CODE_CLOSE = 4103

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
            "youtube-nocookie.com",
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
            "reddit.com",
            "x.com",
            "twitter.com",
        )

    private val portraitUrlPatterns =
        listOf(
            "/shorts/",
            "/reel/",
            "/reels/",
            "tiktok.com/",
        )

    /** Per-URL/tab snapshot reported by the event-driven WebExtension watcher. */
    private data class VideoSnapshot(
        val tabUrl: String,
        val hasVideo: Boolean,
        val videoWidth: Int,
        val videoHeight: Int,
        val isPortrait: Boolean,
        val isPlaying: Boolean,
        val isMuted: Boolean,
        val isLive: Boolean,
        val isFullscreen: Boolean,
        val isDrm: Boolean,
        val pipRestricted: Boolean,
        val isShorts: Boolean,
        val title: String,
        val rectLeft: Int,
        val rectTop: Int,
        val rectRight: Int,
        val rectBottom: Int,
        val viewportWidth: Int,
        val viewportHeight: Int,
        val updatedAtMs: Long,
    )

    private data class ActivePipSession(
        val activityRef: WeakReference<Activity>,
        val storeRef: WeakReference<BrowserStore>,
        val tabId: String,
        var tabUrl: String,
        val enteredFullscreenForPip: Boolean,
        val savedOrientation: Int,
        var aspectRatio: Rational,
        var isPlaying: Boolean,
        var isMuted: Boolean,
        var title: String,
        var closedByUser: Boolean = false,
        var pendingExitRunnable: Runnable? = null,
    )

    private data class PendingPipRequest(
        val activityRef: WeakReference<Activity>,
        val storeRef: WeakReference<BrowserStore>,
        val tabId: String,
        val tabUrl: String,
        val customTabSessionId: String?,
        val requestId: Int,
        val showErrorToast: Boolean,
        val isAutoPip: Boolean,
        val savedOrientation: Int,
        var extensionOk: Boolean = false,
        var alreadyFullscreen: Boolean = false,
        var geckoFullscreenConfirmed: Boolean = false,
        var enteringNow: Boolean = false,
        var snapshot: VideoSnapshot? = null,
        val timeoutRunnable: Runnable,
    )

    private val snapshotsByUrl = ConcurrentHashMap<String, VideoSnapshot>()
    private val observedUrlByTabId = ConcurrentHashMap<String, String>()
    private val pipActivitiesLock = Any()
    private val pipActivities: MutableSet<Activity> = Collections.newSetFromMap(WeakHashMap())

    @Volatile
    private var extensionPort: Port? = null

    @Volatile
    private var handlerRegistered = false

    @Volatile
    private var extensionInstalled = false

    @Volatile
    private var registeredEngine: Engine? = null

    @Volatile
    private var receiverRegistered = false

    @Volatile
    private var activeSession: ActivePipSession? = null

    @Volatile
    private var pendingRequest: PendingPipRequest? = null

    @Volatile
    private var lastPipState = false

    @Volatile
    private var lastSavedOrientationForExit: Int? = null

    @Volatile
    private var lastEnteredFullscreenForPip = false

    private val _isInPipFlow = MutableStateFlow(false)

    /** Observable Picture-in-Picture state so UI hosts (SidebarHost, banners, overlays) hide chrome cleanly. */
    val isInPipFlow: StateFlow<Boolean> = _isInPipFlow.asStateFlow()

    /** True while any Zeno Activity is currently in Picture-in-Picture mode. */
    val isInPictureInPicture: Boolean
        get() =
            synchronized(pipActivitiesLock) {
                pipActivities.removeAll { it.isDestroyed || it.isFinishing }
                if (pipActivities.isNotEmpty()) true else lastPipState
            }

    /** True while [activity] is actively in PiP OR mid-transition entering PiP. */
    fun isPipSessionActive(activity: Activity?): Boolean {
        if (activity != null && activity.isInPictureInPictureMode) return true
        val active = activeSession
        if (active != null && (activity == null || active.activityRef.get() === activity)) {
            return true
        }
        val pending = pendingRequest
        if (pending != null && (pending.extensionOk || pending.enteringNow)) {
            if (activity == null || pending.activityRef.get() === activity) return true
        }
        return false
    }

    /** True when background-play enforcement must NOT pause [tabId] because it owns the live PiP window. */
    fun isPipTab(tabId: String?): Boolean {
        if (tabId == null) return false
        return activeSession?.tabId == tabId && isInPictureInPicture
    }

    /** Returns the tab ID currently playing in PiP, if any. */
    fun activePipTabId(): String? = activeSession?.tabId?.takeIf { isInPictureInPicture }

    /** True if Zeno automatically entered HTML5 video fullscreen solely for the current PiP session. */
    fun shouldExitFullscreenOnPipExit(): Boolean =
        activeSession?.enteredFullscreenForPip ?: lastEnteredFullscreenForPip

    private val controlReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent?,
            ) {
                val action = intent?.action ?: return
                mainHandler.post {
                    when (action) {
                        ACTION_PLAY_PAUSE -> handleActionPlayPause()
                        ACTION_TOGGLE_MUTE -> handleActionToggleMute()
                        ACTION_CLOSE -> handleActionClose()
                    }
                }
            }
        }

    /**
     * Registers the PiP control receiver and background message handler at startup.
     * The `zeno-pip-fullscreen` WebExtension is installed lazily on the first video tab
     * via [ensureExtensionInstalled] to avoid adding extension IPC to cold start.
     */
    fun syncAtStartup(
        context: Context,
        engine: Engine,
    ) {
        val appContext = context.applicationContext ?: context
        ensureReceiverRegistered(appContext)
        registeredEngine = engine

        if (handlerRegistered) return
        handlerRegistered = true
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
                    when (json.optString("type")) {
                        "enterVideoFullscreenResult" -> handleEnterFullscreenResult(json)
                        "videoState", "probeVideoResult" -> handleVideoStateMessage(json)
                    }
                }
            },
        )
    }

    private fun ensureExtensionInstalled(engineOverride: Engine? = null) {
        if (extensionInstalled) return
        val engine = engineOverride ?: registeredEngine ?: return
        synchronized(this) {
            if (extensionInstalled) return
            extensionInstalled = true
            runCatching {
                extensionController.install(engine)
            }.onFailure {
                extensionInstalled = false
                logger.warn("Failed to install zeno-pip-fullscreen extension", it)
            }
        }
    }

    private fun ensureReceiverRegistered(appContext: Context) {
        if (receiverRegistered) return
        synchronized(this) {
            if (receiverRegistered) return
            val filter =
                IntentFilter().apply {
                    addAction(ACTION_PLAY_PAUSE)
                    addAction(ACTION_TOGGLE_MUTE)
                    addAction(ACTION_CLOSE)
                }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appContext.registerReceiver(controlReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    appContext.registerReceiver(controlReceiver, filter)
                }
                receiverRegistered = true
            }.onFailure {
                logger.warn("Failed to register PiP control BroadcastReceiver", it)
            }
        }
    }

    /**
     * Lightweight hook called from BrowserFragment when the selected tab changes URL or media state.
     * Only injects the event-driven watcher on video sites or tabs with an active MediaSession
     * (zero overhead on regular text websites).
     */
    fun observeTabIfVideo(tab: TabSessionState?) {
        if (tab == null) return
        val url = tab.content.url
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val shouldObserve = tab.mediaSessionState != null || isKnownVideoHost(url)
        if (!shouldObserve) return

        ensureExtensionInstalled()

        val key = normalizeUrlKey(url)
        val previousUrl = observedUrlByTabId.put(tab.id, key)
        if (previousUrl == key && snapshotsByUrl.containsKey(key)) {
            return
        }
        val port = extensionPort ?: return
        runCatching {
            port.postMessage(
                JSONObject()
                    .put("type", "observeVideo")
                    .put("tabUrl", url),
            )
        }
    }

    /** Returns true when [tab] has active media, an extension-detected video, or is on a video site. */
    fun isVideoSupported(tab: TabSessionState?): Boolean {
        if (tab == null) return false
        val url = tab.content.url
        if (tab.mediaSessionState != null) return true
        val snapshot = getFreshSnapshot(url)
        if (snapshot != null) {
            return snapshot.hasVideo && !snapshot.pipRestricted
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        return isKnownVideoHost(url)
    }

    private fun isKnownVideoHost(url: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        return videoHostPatterns.any { host -> lower.contains(host) }
    }

    /** True when the device supports PiP and Android's PiP app-op permission is allowed. */
    @Suppress("DEPRECATION")
    fun isPipAllowed(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            return false
        }
        val appOps = activity.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return true
        val mode =
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                Process.myUid(),
                activity.packageName,
            )
        return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
    }

    /** True if [session] is currently actively playing media via GeckoView MediaSession. */
    fun isActivelyPlaying(session: SessionState?): Boolean =
        session?.mediaSessionState?.playbackState == MediaSession.PlaybackState.PLAYING

    /** Resolves an Android-valid PiP aspect ratio strictly from the matching tab's metadata. */
    private fun resolveAspectRatio(
        session: SessionState?,
        snapshotOverride: VideoSnapshot? = null,
    ): Rational {
        val snapshot = snapshotOverride ?: session?.content?.url?.let(::getFreshSnapshot)
        if (snapshot != null && snapshot.videoWidth > 0 && snapshot.videoHeight > 0) {
            return clampAspectRatio(Rational(snapshot.videoWidth, snapshot.videoHeight))
        }
        val portraitFromMetadata = session?.mediaSessionState?.elementMetadata?.portrait
        val raw =
            when (portraitFromMetadata) {
                true -> Rational(9, 16)
                false -> Rational(16, 9)
                null -> {
                    val url = session?.content?.url?.lowercase().orEmpty()
                    if (portraitUrlPatterns.any { url.contains(it) }) {
                        Rational(9, 16)
                    } else {
                        Rational(16, 9)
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
        context: Context,
        aspectRatio: Rational,
        isPlaying: Boolean,
        isMuted: Boolean,
        title: String,
        autoEnterEnabled: Boolean,
        sourceRectHint: Rect? = null,
    ): PictureInPictureParams {
        val actions = ArrayList<RemoteAction>(2)
        actions.add(buildPlayPauseAction(context, isPlaying))
        actions.add(buildMuteAction(context, isMuted))

        val builder =
            PictureInPictureParams.Builder()
                .setAspectRatio(clampAspectRatio(aspectRatio))
                .setActions(actions)

        if (sourceRectHint != null && !sourceRectHint.isEmpty) {
            builder.setSourceRectHint(sourceRectHint)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            // Keep seamlessResizeEnabled false so GeckoView's SurfaceView cross-fades cleanly
            // instead of producing stretched white/grey compositor blocks during drag/resize.
            builder.setSeamlessResizeEnabled(false)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            builder.setCloseAction(buildCloseAction(context))
            if (title.isNotBlank()) {
                builder.setTitle(title.take(80))
            }
            builder.setSubtitle(context.getString(R.string.app_name))
        }

        return builder.build()
    }

    private fun buildPlayPauseAction(
        context: Context,
        isPlaying: Boolean,
    ): RemoteAction {
        val iconRes = if (isPlaying) R.drawable.ic_zeno_pip_pause_24 else R.drawable.ic_zeno_pip_play_24
        val label =
            context.getString(
                if (isPlaying) R.string.zeno_pip_action_pause else R.string.zeno_pip_action_play,
            )
        val pendingIntent = createControlPendingIntent(context, ACTION_PLAY_PAUSE, REQUEST_CODE_PLAY_PAUSE)
        return RemoteAction(Icon.createWithResource(context, iconRes), label, label, pendingIntent)
    }

    private fun buildMuteAction(
        context: Context,
        isMuted: Boolean,
    ): RemoteAction {
        val iconRes = if (isMuted) R.drawable.ic_zeno_pip_volume_off_24 else R.drawable.ic_zeno_pip_volume_on_24
        val label =
            context.getString(
                if (isMuted) R.string.zeno_pip_action_unmute else R.string.zeno_pip_action_mute,
            )
        val pendingIntent = createControlPendingIntent(context, ACTION_TOGGLE_MUTE, REQUEST_CODE_TOGGLE_MUTE)
        return RemoteAction(Icon.createWithResource(context, iconRes), label, label, pendingIntent)
    }

    private fun buildCloseAction(context: Context): RemoteAction {
        val label = context.getString(R.string.zeno_pip_action_close)
        val pendingIntent = createControlPendingIntent(context, ACTION_CLOSE, REQUEST_CODE_CLOSE)
        return RemoteAction(
            Icon.createWithResource(context, R.drawable.ic_zeno_pip_close_24),
            label,
            label,
            pendingIntent,
        )
    }

    private fun createControlPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(action).setPackage(context.packageName)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun handleActionPlayPause() {
        val session = activeSession ?: return
        val store = session.storeRef.get() ?: return
        val tab = store.state.findTab(session.tabId) ?: return
        val media = tab.mediaSessionState ?: return
        val willPlay = media.playbackState != MediaSession.PlaybackState.PLAYING
        if (willPlay) {
            media.controller.play()
        } else {
            media.controller.pause()
        }
        session.isPlaying = willPlay
        refreshActivePipParams()
    }

    private fun handleActionToggleMute() {
        val session = activeSession ?: return
        val store = session.storeRef.get() ?: return
        val tab = store.state.findTab(session.tabId) ?: return
        val media = tab.mediaSessionState ?: return
        val nextMuted = !session.isMuted
        media.controller.muteAudio(nextMuted)
        session.isMuted = nextMuted
        refreshActivePipParams()
    }

    private fun handleActionClose() {
        val session = activeSession ?: return
        session.closedByUser = true
        cancelPendingExitDecision(session)
        val store = session.storeRef.get()
        store?.state?.findTab(session.tabId)?.mediaSessionState?.controller?.pause()
        if (session.enteredFullscreenForPip) {
            lastEnteredFullscreenForPip = true
            exitVideoFullscreen(session.tabUrl)
        }
        val activity = session.activityRef.get()
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            runCatching { activity.moveTaskToBack(true) }
        }
    }

    /** Keeps Android 12+ auto-enter params AND active PiP controls/aspect-ratio live-synced with [store]. */
    fun updateAutoEnterParams(
        activity: Activity,
        store: BrowserStore,
        customTabSessionId: String?,
    ) {
        if (!isPipAllowed(activity)) return

        // If currently in PiP, sync the OWNED PiP tab (not necessarily selectedTabId).
        val active = activeSession
        if (active != null && active.activityRef.get() === activity && activity.isInPictureInPictureMode) {
            val pipTab = store.state.findTab(active.tabId)
            if (pipTab == null) {
                // Owned PiP tab was closed — exit PiP cleanly without crashing or leaving an orphan window.
                handleOwnedTabClosed(active)
                return
            }
            val snap = getFreshSnapshot(pipTab.content.url)
            val newUrl = pipTab.content.url
            if (newUrl != active.tabUrl) {
                active.tabUrl = newUrl
                observeTabIfVideo(pipTab)
            }
            active.isPlaying = isActivelyPlaying(pipTab)
            active.isMuted = pipTab.mediaSessionState?.muted ?: snap?.isMuted ?: active.isMuted
            active.title = resolveTitle(pipTab, snap)
            active.aspectRatio = resolveAspectRatio(pipTab, snap)
            refreshActivePipParams()
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val session = store.state.findTabOrCustomTabOrSelectedTab(customTabSessionId)
        val snap = session?.content?.url?.let(::getFreshSnapshot)
        val isRestricted = snap?.pipRestricted == true
        val shouldAutoEnter =
            ZenoMediaSettings.ensureLoaded(activity).autoPip &&
                isActivelyPlaying(session) &&
                isSessionFullscreen(session) &&
                !isRestricted
        val isPlaying = isActivelyPlaying(session)
        val isMuted = session?.mediaSessionState?.muted ?: snap?.isMuted ?: false
        val title = resolveTitle(session, snap)
        val aspectRatio = resolveAspectRatio(session, snap)
        val sourceRect = if (shouldAutoEnter) null else computeSourceRectHint(activity, snap)
        runCatching {
            activity.setPictureInPictureParams(
                buildPipParams(
                    context = activity,
                    aspectRatio = aspectRatio,
                    isPlaying = isPlaying,
                    isMuted = isMuted,
                    title = title,
                    autoEnterEnabled = shouldAutoEnter,
                    sourceRectHint = sourceRect,
                ),
            )
        }
    }

    private fun handleOwnedTabClosed(session: ActivePipSession) {
        session.closedByUser = true
        cancelPendingExitDecision(session)
        val activity = session.activityRef.get()
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            runCatching { activity.moveTaskToBack(true) }
        }
        activeSession = null
    }

    private fun refreshActivePipParams() {
        val session = activeSession ?: return
        val activity = session.activityRef.get() ?: return
        if (activity.isFinishing || activity.isDestroyed || !activity.isInPictureInPictureMode) return
        runCatching {
            activity.setPictureInPictureParams(
                buildPipParams(
                    context = activity,
                    aspectRatio = session.aspectRatio,
                    isPlaying = session.isPlaying,
                    isMuted = session.isMuted,
                    title = session.title,
                    autoEnterEnabled = false,
                ),
            )
        }
    }

    /** Called from `BaseBrowserFragment.fullScreenChanged(inFullScreen)` so transition waits for real GeckoView fullscreen. */
    fun onFullScreenStateChanged(
        activity: Activity,
        tabId: String?,
        inFullScreen: Boolean,
    ) {
        val pending = pendingRequest ?: return
        if (pending.activityRef.get() !== activity) return
        if (tabId != null && pending.tabId != tabId) return

        if (inFullScreen) {
            pending.geckoFullscreenConfirmed = true
            tryFinalizePendingEntry(pending)
        }
    }

    /** Called from `BaseBrowserFragment.onStop()` to cancel any incomplete inline auto-PiP transition cleanly. */
    fun onHostStopped(activity: Activity) {
        val pending = pendingRequest ?: return
        if (pending.activityRef.get() === activity && !activity.isInPictureInPictureMode) {
            val url = pending.tabUrl
            val shouldRevert = pending.extensionOk && !pending.alreadyFullscreen
            cancelPendingRequest(restoreOrientation = true)
            if (shouldRevert) {
                exitVideoFullscreen(url)
            }
        }
    }

    /** Called from `BaseBrowserFragment.onResume()` so returning to the app unambiguously routes to return-to-tab. */
    fun onHostResumed(activity: Activity) {
        val session = activeSession
        if (session != null && session.activityRef.get() === activity && session.pendingExitRunnable != null) {
            cancelPendingExitDecision(session)
            performReturnToTab(session)
        }
    }

    /**
     * Automatically enters Android PiP when the user leaves Zeno (Home / minimize / app switch).
     * - If video is already fullscreen & playing & allowed: enters native PiP synchronously.
     * - If video is inline & playing & allowed: attempts a fast, guarded fullscreen->PiP transition
     *   that cancels cleanly on `onStop()` if GeckoView cannot commit fullscreen in time (never
     *   snapshots a broken webpage). Background audio continues via `MediaSessionService`.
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

        val snap = getFreshSnapshot(session.content.url)
        if (snap?.pipRestricted == true) return false

        if (isSessionFullscreen(session)) {
            return enterPipNow(
                activity = activity,
                store = store,
                tabId = session.id,
                tabUrl = session.content.url,
                session = session,
                snapshot = snap,
                enteredFullscreenForPip = false,
                savedOrientation = activity.requestedOrientation,
                showErrorToast = false,
            )
        }

        // Only try fast inline auto-PiP when the host is genuinely alive and a video exists.
        if (snap != null && !snap.hasVideo) return false
        if (extensionPort == null) return false
        return requestFullscreenThenPip(
            activity = activity,
            store = store,
            session = session,
            customTabSessionId = customTabSessionId,
            showErrorToast = false,
            isAutoPip = true,
            timeoutMs = AUTO_FULLSCREEN_TIMEOUT_MS,
        )
    }

    /**
     * Manual PiP entry from address bar, sidebar, or fullscreen overlay.
     * - If video is already fullscreen: enters PiP cleanly right away.
     * - Otherwise requests HTML5 video fullscreen via the WebExtension bridge, waits for BOTH
     *   extension result AND GeckoView `fullScreen` confirmation, and enters PiP cleanly.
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
        val resolvedStore = store ?: activity.components.core.store
        val session = resolvedStore.state.findTabOrCustomTabOrSelectedTab(customTabSessionId)
        if (session == null) {
            Toast.makeText(activity, R.string.zeno_pip_no_video, Toast.LENGTH_SHORT).show()
            return false
        }

        val snap = getFreshSnapshot(session.content.url)
        if (snap?.pipRestricted == true) {
            Toast.makeText(activity, R.string.zeno_pip_restricted, Toast.LENGTH_SHORT).show()
            return false
        }

        if (isSessionFullscreen(session)) {
            return enterPipNow(
                activity = activity,
                store = resolvedStore,
                tabId = session.id,
                tabUrl = session.content.url,
                session = session,
                snapshot = snap,
                enteredFullscreenForPip = false,
                savedOrientation = activity.requestedOrientation,
                showErrorToast = true,
            )
        }

        if (extensionPort == null) {
            ensureExtensionInstalled(activity.components.core.engine)
            Toast.makeText(activity, R.string.zeno_pip_fullscreen_required, Toast.LENGTH_SHORT).show()
            return false
        }

        return requestFullscreenThenPip(
            activity = activity,
            store = resolvedStore,
            session = session,
            customTabSessionId = customTabSessionId,
            showErrorToast = true,
            isAutoPip = false,
            timeoutMs = MANUAL_FULLSCREEN_TIMEOUT_MS,
        )
    }

    private fun requestFullscreenThenPip(
        activity: Activity,
        store: BrowserStore,
        session: SessionState,
        customTabSessionId: String?,
        showErrorToast: Boolean,
        isAutoPip: Boolean,
        timeoutMs: Long,
    ): Boolean {
        cancelPendingRequest(restoreOrientation = true)
        val requestId = requestIdCounter.getAndIncrement()
        val savedOrientation = activity.requestedOrientation

        // Prevent ScreenOrientationFeature / YouTube orientation lock from rotating the Activity
        // mid-transition while shrinking into the PiP window.
        if (!isAutoPip) {
            runCatching {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
            }
        }

        val timeoutRunnable =
            Runnable {
                val pending = pendingRequest ?: return@Runnable
                if (pending.requestId != requestId) return@Runnable
                val shouldRevert = pending.extensionOk && !pending.alreadyFullscreen
                val url = pending.tabUrl
                val host = pending.activityRef.get()
                val shouldToast = pending.showErrorToast
                val snap = pending.snapshot
                cancelPendingRequest(restoreOrientation = true)
                if (shouldRevert) {
                    exitVideoFullscreen(url)
                }
                if (shouldToast && host != null && !host.isFinishing && !host.isDestroyed && !host.isInPictureInPictureMode) {
                    val msgRes =
                        when {
                            snap?.pipRestricted == true -> R.string.zeno_pip_restricted
                            snap?.isDrm == true -> R.string.zeno_pip_drm_protected
                            else -> R.string.zeno_pip_fullscreen_required
                        }
                    Toast.makeText(host, msgRes, Toast.LENGTH_SHORT).show()
                }
            }

        pendingRequest =
            PendingPipRequest(
                activityRef = WeakReference(activity),
                storeRef = WeakReference(store),
                tabId = session.id,
                tabUrl = session.content.url,
                customTabSessionId = customTabSessionId,
                requestId = requestId,
                showErrorToast = showErrorToast,
                isAutoPip = isAutoPip,
                savedOrientation = savedOrientation,
                timeoutRunnable = timeoutRunnable,
            )
        mainHandler.postDelayed(timeoutRunnable, timeoutMs)

        val posted =
            runCatching {
                extensionPort?.postMessage(
                    JSONObject()
                        .put("type", "enterVideoFullscreen")
                        .put("requestId", requestId)
                        .put("tabUrl", session.content.url),
                ) != null
            }.getOrDefault(false)

        if (!posted) {
            cancelPendingRequest(restoreOrientation = true)
            if (showErrorToast) {
                Toast.makeText(activity, R.string.zeno_pip_fullscreen_required, Toast.LENGTH_SHORT).show()
            }
            return false
        }
        return true
    }

    private fun handleVideoStateMessage(json: JSONObject) {
        val snapshot = parseSnapshot(json) ?: return
        pruneStaleSnapshotsIfNeeded()
        val key = normalizeUrlKey(snapshot.tabUrl)
        if (key.isNotEmpty()) {
            snapshotsByUrl[key] = snapshot
        }

        mainHandler.post {
            val active = activeSession ?: return@post
            val activity = active.activityRef.get() ?: return@post
            if (!activity.isInPictureInPictureMode) return@post
            if (normalizeUrlKey(active.tabUrl) != key) return@post
            if (snapshot.videoWidth > 0 && snapshot.videoHeight > 0) {
                active.aspectRatio = clampAspectRatio(Rational(snapshot.videoWidth, snapshot.videoHeight))
            }
            if (snapshot.title.isNotBlank()) {
                active.title = snapshot.title
            }
            active.isMuted = snapshot.isMuted
            refreshActivePipParams()
        }
    }

    private fun handleEnterFullscreenResult(json: JSONObject) {
        val requestId = json.optInt("requestId", -1)
        val ok = json.optBoolean("ok", false)
        val alreadyFullscreen = json.optBoolean("alreadyFullscreen", false)
        val reason = json.optString("reason", "")
        val snapshot = parseSnapshot(json)
        if (snapshot != null && snapshot.tabUrl.isNotBlank()) {
            snapshotsByUrl[normalizeUrlKey(snapshot.tabUrl)] = snapshot
        }

        mainHandler.post {
            val pending = pendingRequest ?: return@post
            if (pending.requestId != requestId) return@post

            val activity = pending.activityRef.get()
            if (activity == null || activity.isFinishing || activity.isDestroyed || activity.isInPictureInPictureMode) {
                cancelPendingRequest(restoreOrientation = true)
                return@post
            }

            if (!ok) {
                val showToast = pending.showErrorToast
                cancelPendingRequest(restoreOrientation = true)
                if (showToast) {
                    Toast.makeText(activity, fallbackStringForReason(reason, snapshot), Toast.LENGTH_SHORT).show()
                }
                return@post
            }

            pending.extensionOk = true
            pending.alreadyFullscreen = alreadyFullscreen
            pending.snapshot = snapshot

            val store = pending.storeRef.get()
            val tab = store?.state?.findTab(pending.tabId)
            if (alreadyFullscreen || isSessionFullscreen(tab)) {
                pending.geckoFullscreenConfirmed = true
            }
            tryFinalizePendingEntry(pending)
        }
    }

    private fun tryFinalizePendingEntry(pending: PendingPipRequest) {
        if (!pending.extensionOk || !pending.geckoFullscreenConfirmed || pending.enteringNow) return
        val activity = pending.activityRef.get()
        val store = pending.storeRef.get()
        if (activity == null || store == null || activity.isFinishing || activity.isDestroyed || activity.isInPictureInPictureMode) {
            cancelPendingRequest(restoreOrientation = true)
            return
        }
        // On auto-PiP, do not call enterPictureInPictureMode if the Activity already stopped.
        if (pending.isAutoPip && activity is LifecycleOwner &&
            !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        ) {
            val url = pending.tabUrl
            val shouldRevert = !pending.alreadyFullscreen
            cancelPendingRequest(restoreOrientation = true)
            if (shouldRevert) {
                exitVideoFullscreen(url)
            }
            return
        }

        pending.enteringNow = true
        mainHandler.removeCallbacks(pending.timeoutRunnable)

        // Post one frame after GeckoView confirms fullscreen so the compositor renders the
        // clean video-only frame before Android snapshots the PiP window.
        val decorView = activity.window?.decorView
        val launch = {
            if (pendingRequest === pending) {
                pendingRequest = null
                val tab = store.state.findTab(pending.tabId)
                val entered =
                    enterPipNow(
                        activity = activity,
                        store = store,
                        tabId = pending.tabId,
                        tabUrl = pending.tabUrl,
                        session = tab,
                        snapshot = pending.snapshot,
                        enteredFullscreenForPip = !pending.alreadyFullscreen,
                        savedOrientation = pending.savedOrientation,
                        showErrorToast = pending.showErrorToast,
                    )
                if (!entered) {
                    runCatching { activity.requestedOrientation = pending.savedOrientation }
                    if (!pending.alreadyFullscreen) {
                        exitVideoFullscreen(pending.tabUrl)
                    }
                }
            }
        }
        if (decorView != null) {
            decorView.post(launch)
        } else {
            mainHandler.post(launch)
        }
    }

    private fun enterPipNow(
        activity: Activity,
        store: BrowserStore,
        tabId: String,
        tabUrl: String,
        session: SessionState?,
        snapshot: VideoSnapshot?,
        enteredFullscreenForPip: Boolean,
        savedOrientation: Int,
        showErrorToast: Boolean,
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (activity.isInPictureInPictureMode) return true

        val aspectRatio = resolveAspectRatio(session, snapshot)
        val isPlaying = isActivelyPlaying(session) || snapshot?.isPlaying == true
        val isMuted = session?.mediaSessionState?.muted ?: snapshot?.isMuted ?: false
        val title = resolveTitle(session, snapshot)
        val sourceRect = computeSourceRectHint(activity, snapshot)

        val newSession =
            ActivePipSession(
                activityRef = WeakReference(activity),
                storeRef = WeakReference(store),
                tabId = tabId,
                tabUrl = tabUrl,
                enteredFullscreenForPip = enteredFullscreenForPip,
                savedOrientation = savedOrientation,
                aspectRatio = aspectRatio,
                isPlaying = isPlaying,
                isMuted = isMuted,
                title = title,
            )
        activeSession = newSession
        lastEnteredFullscreenForPip = enteredFullscreenForPip
        lastSavedOrientationForExit = savedOrientation

        // Synchronously strip Sidebar chrome, banners, overlays, and insets before PiP snapshot.
        _isInPipFlow.value = true
        FullscreenOrientationLockOverlay.setHiddenForPip(true)
        SidebarHost.setPipChromeHidden(activity, true)
        SidebarFullScreen.onPipModeChanged(
            activity = activity,
            inPipMode = true,
            stillInFullScreen = isSessionFullscreen(session) || enteredFullscreenForPip,
        )

        val entered =
            runCatching {
                val params =
                    buildPipParams(
                        context = activity,
                        aspectRatio = aspectRatio,
                        isPlaying = isPlaying,
                        isMuted = isMuted,
                        title = title,
                        autoEnterEnabled = false,
                        sourceRectHint = sourceRect,
                    )
                activity.enterPictureInPictureMode(params)
            }.getOrDefault(false)

        if (!entered) {
            activeSession = null
            lastEnteredFullscreenForPip = false
            lastSavedOrientationForExit = null
            _isInPipFlow.value = isInPictureInPicture
            FullscreenOrientationLockOverlay.setHiddenForPip(false)
            SidebarHost.setPipChromeHidden(activity, false)
            SidebarFullScreen.onPipModeChanged(
                activity = activity,
                inPipMode = false,
                stillInFullScreen = isSessionFullscreen(session) && !enteredFullscreenForPip,
            )
            if (showErrorToast) {
                val msgRes =
                    if (snapshot?.isDrm == true) {
                        R.string.zeno_pip_drm_protected
                    } else {
                        R.string.zeno_pip_unavailable
                    }
                Toast.makeText(activity, msgRes, Toast.LENGTH_SHORT).show()
            }
            return false
        }

        return true
    }

    /** Records PiP mode transitions, distinguishes Close vs Return-to-Tab, and restores state cleanly. */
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

        if (isInPipMode) {
            // If Android 12+ auto-enter fired directly (without enterPipNow), create tracking state now.
            if (activeSession == null && activity != null) {
                runCatching {
                    val store = activity.components.core.store
                    val tab = store.state.findTabOrCustomTabOrSelectedTab(null)
                    if (tab != null) {
                        val snap = getFreshSnapshot(tab.content.url)
                        activeSession =
                            ActivePipSession(
                                activityRef = WeakReference(activity),
                                storeRef = WeakReference(store),
                                tabId = tab.id,
                                tabUrl = tab.content.url,
                                enteredFullscreenForPip = false,
                                savedOrientation = activity.requestedOrientation,
                                aspectRatio = resolveAspectRatio(tab, snap),
                                isPlaying = isActivelyPlaying(tab),
                                isMuted = tab.mediaSessionState?.muted ?: snap?.isMuted ?: false,
                                title = resolveTitle(tab, snap),
                            )
                    }
                }
            }
            activeSession?.let(::cancelPendingExitDecision)
            return
        }

        // Exiting PiP.
        val exitingSession = activeSession
        val savedOrientation = exitingSession?.savedOrientation ?: lastSavedOrientationForExit
        val exitFullscreen = exitingSession?.enteredFullscreenForPip ?: lastEnteredFullscreenForPip
        lastSavedOrientationForExit = null
        lastEnteredFullscreenForPip = false

        if (exitingSession != null) {
            if (exitingSession.closedByUser) {
                exitingSession.storeRef.get()?.state?.findTab(exitingSession.tabId)?.mediaSessionState?.controller?.pause()
                if (exitFullscreen) {
                    exitVideoFullscreen(exitingSession.tabUrl)
                }
                restoreOrientation(activity, savedOrientation, exitFullscreen)
                activeSession = null
                return
            }

            // Distinguish user tapping Close (×) vs Expand (Return-to-tab) on API 30-32 (and OEMs
            // that bypass setCloseAction). On expand, onResume arrives quickly; on close, Activity stays stopped.
            val runnable =
                Runnable {
                    val current = activeSession
                    if (current !== exitingSession) return@Runnable
                    exitingSession.pendingExitRunnable = null
                    val host = exitingSession.activityRef.get()
                    val isResumedOrStarted =
                        host is LifecycleOwner &&
                            host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    if (isResumedOrStarted) {
                        performReturnToTab(exitingSession)
                    } else {
                        exitingSession.storeRef.get()?.state?.findTab(exitingSession.tabId)
                            ?.mediaSessionState?.controller?.pause()
                        if (exitingSession.enteredFullscreenForPip) {
                            exitVideoFullscreen(exitingSession.tabUrl)
                        }
                        restoreOrientation(host, exitingSession.savedOrientation, exitingSession.enteredFullscreenForPip)
                        activeSession = null
                    }
                }
            exitingSession.pendingExitRunnable = runnable
            mainHandler.postDelayed(runnable, EXIT_DECISION_DELAY_MS)
        } else if (exitFullscreen) {
            exitVideoFullscreen("")
            restoreOrientation(activity, savedOrientation, exitFullscreen = true)
        }
    }

    private fun performReturnToTab(session: ActivePipSession) {
        activeSession = null
        val host = session.activityRef.get()
        val store = session.storeRef.get()
        if (host != null && store != null && !host.isFinishing && !host.isDestroyed) {
            val selectedId = store.state.selectedTabId
            if (selectedId != session.tabId && store.state.findTab(session.tabId) != null) {
                runCatching {
                    host.components.useCases.tabsUseCases.selectTab(session.tabId)
                }
            }
        }
        if (session.enteredFullscreenForPip) {
            exitVideoFullscreen(session.tabUrl)
        }
        restoreOrientation(host, session.savedOrientation, session.enteredFullscreenForPip)
    }

    private fun restoreOrientation(
        activity: Activity?,
        savedOrientation: Int?,
        exitFullscreen: Boolean,
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        if (exitFullscreen && savedOrientation != null) {
            runCatching {
                activity.requestedOrientation = savedOrientation
            }
        }
    }

    private fun cancelPendingExitDecision(session: ActivePipSession) {
        session.pendingExitRunnable?.let(mainHandler::removeCallbacks)
        session.pendingExitRunnable = null
    }

    private fun cancelPendingRequest(restoreOrientation: Boolean) {
        val pending = pendingRequest ?: return
        pendingRequest = null
        mainHandler.removeCallbacks(pending.timeoutRunnable)
        if (restoreOrientation && !pending.isAutoPip) {
            val host = pending.activityRef.get()
            if (host != null && !host.isFinishing && !host.isDestroyed && !host.isInPictureInPictureMode) {
                runCatching { host.requestedOrientation = pending.savedOrientation }
            }
        }
    }

    /** Clears tracking if an Activity is destroyed while in or entering PiP. */
    fun onActivityDestroyed(activity: Activity) {
        if (pendingRequest?.activityRef?.get() === activity) {
            cancelPendingRequest(restoreOrientation = false)
        }
        activeSession?.let { session ->
            if (session.activityRef.get() === activity) {
                cancelPendingExitDecision(session)
                activeSession = null
            }
        }
        val active =
            synchronized(pipActivitiesLock) {
                pipActivities.remove(activity)
                lastPipState = pipActivities.isNotEmpty()
                lastPipState
            }
        _isInPipFlow.value = active
    }

    /** Exits HTML5 video fullscreen strictly on the PiP browser tab via the WebExtension bridge. */
    fun exitVideoFullscreen(tabUrl: String = "") {
        val port = extensionPort ?: return
        runCatching {
            port.postMessage(
                JSONObject()
                    .put("type", "exitVideoFullscreen")
                    .put("tabUrl", tabUrl),
            )
        }.onFailure {
            logger.warn("Failed posting exitVideoFullscreen message", it)
        }
    }

    private fun isSessionFullscreen(session: SessionState?): Boolean =
        session?.content?.fullScreen == true || session?.mediaSessionState?.fullscreen == true

    private fun resolveTitle(
        session: SessionState?,
        snapshot: VideoSnapshot?,
    ): String {
        val mediaTitle = session?.mediaSessionState?.metadata?.title?.trim().orEmpty()
        if (mediaTitle.isNotEmpty()) return mediaTitle
        val snapTitle = snapshot?.title?.trim().orEmpty()
        if (snapTitle.isNotEmpty()) return snapTitle
        return session?.content?.title?.trim().orEmpty()
    }

    private fun computeSourceRectHint(
        activity: Activity,
        snapshot: VideoSnapshot?,
    ): Rect? {
        if (snapshot == null || !snapshot.hasVideo) return null
        if (snapshot.viewportWidth <= 0 || snapshot.viewportHeight <= 0) return null
        val contentView = activity.findViewById<View>(android.R.id.content) ?: return null
        if (contentView.width <= 0 || contentView.height <= 0) return null
        val loc = IntArray(2)
        contentView.getLocationOnScreen(loc)
        val scaleX = contentView.width.toFloat() / snapshot.viewportWidth.toFloat()
        val scaleY = contentView.height.toFloat() / snapshot.viewportHeight.toFloat()
        val left = (loc[0] + snapshot.rectLeft * scaleX).toInt().coerceIn(loc[0], loc[0] + contentView.width)
        val top = (loc[1] + snapshot.rectTop * scaleY).toInt().coerceIn(loc[1], loc[1] + contentView.height)
        val right = (loc[0] + snapshot.rectRight * scaleX).toInt().coerceIn(left, loc[0] + contentView.width)
        val bottom = (loc[1] + snapshot.rectBottom * scaleY).toInt().coerceIn(top, loc[1] + contentView.height)
        if (right - left < 32 || bottom - top < 32) return null
        return Rect(left, top, right, bottom)
    }

    private fun parseSnapshot(json: JSONObject): VideoSnapshot? {
        val url = json.optString("tabUrl", "").ifBlank { json.optString("url", "") }
        if (url.isBlank()) return null
        return VideoSnapshot(
            tabUrl = url,
            hasVideo = json.optBoolean("hasVideo", json.optBoolean("ok", false)),
            videoWidth = json.optInt("videoWidth", 0),
            videoHeight = json.optInt("videoHeight", 0),
            isPortrait = json.optBoolean("isPortrait", false),
            isPlaying = json.optBoolean("isPlaying", false),
            isMuted = json.optBoolean("isMuted", false),
            isLive = json.optBoolean("isLive", false),
            isFullscreen = json.optBoolean("isFullscreen", false),
            isDrm = json.optBoolean("isDrm", false),
            pipRestricted = json.optBoolean("pipRestricted", false),
            isShorts = json.optBoolean("isShorts", false),
            title = json.optString("title", ""),
            rectLeft = json.optInt("rectLeft", 0),
            rectTop = json.optInt("rectTop", 0),
            rectRight = json.optInt("rectRight", 0),
            rectBottom = json.optInt("rectBottom", 0),
            viewportWidth = json.optInt("viewportWidth", 0),
            viewportHeight = json.optInt("viewportHeight", 0),
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    private fun fallbackStringForReason(
        reason: String,
        snapshot: VideoSnapshot?,
    ): Int =
        when {
            reason == "pip_restricted" || snapshot?.pipRestricted == true -> R.string.zeno_pip_restricted
            reason == "drm_protected" || snapshot?.isDrm == true -> R.string.zeno_pip_drm_protected
            reason == "no_video" -> R.string.zeno_pip_no_video
            else -> R.string.zeno_pip_fullscreen_required
        }

    private fun getFreshSnapshot(url: String?): VideoSnapshot? {
        if (url.isNullOrBlank()) return null
        val snap = snapshotsByUrl[normalizeUrlKey(url)] ?: return null
        if (System.currentTimeMillis() - snap.updatedAtMs > SNAPSHOT_TTL_MS) {
            snapshotsByUrl.remove(normalizeUrlKey(url))
            return null
        }
        return snap
    }

    private fun pruneStaleSnapshotsIfNeeded() {
        if (snapshotsByUrl.size < 40) return
        val now = System.currentTimeMillis()
        snapshotsByUrl.entries.removeIf { now - it.value.updatedAtMs > SNAPSHOT_TTL_MS }
    }

    private fun normalizeUrlKey(url: String): String {
        val trimmed = url.trim()
        val hashIdx = trimmed.indexOf('#')
        return if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }
}
