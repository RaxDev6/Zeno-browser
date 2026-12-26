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
import android.os.Process
import android.util.Rational
import android.widget.Toast
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.browser.state.selector.findTabOrCustomTabOrSelectedTab
import mozilla.components.browser.state.state.SessionState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.mediasession.MediaSession
import org.mozilla.fenix.R

/**
 * Pop-Play (Picture-in-Picture) helper for manual address-bar/fullscreen PiP and automatic PiP
 * on Home / minimise / app switch when a video is actively playing.
 *
 * - Android 8.0+ (API 26): Native PiP with clamped aspect ratio.
 * - Android 11 (API 30): Explicit PiP entry & lifecycle guards.
 * - Android 12+ (API 31): `autoEnterEnabled` and `seamlessResizeEnabled` for smooth transitions.
 */
object ZenoMediaPip {
    // Android enforces PiP aspect ratios within [0.418410, 2.390000].
    private const val MIN_ASPECT_RATIO = 0.42f
    private const val MAX_ASPECT_RATIO = 2.39f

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
        if (activity != null && !activity.isDestroyed) {
            ZenoMediaControlsFeature.setPipVideoMode(activity, isInPipMode)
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
        session: SessionState?,
        autoEnterEnabled: Boolean,
    ): PictureInPictureParams {
        val builder =
            PictureInPictureParams.Builder()
                .setAspectRatio(resolveAspectRatio(session))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            builder.setSeamlessResizeEnabled(true)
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
                isActivelyPlaying(session)
        runCatching {
            activity.setPictureInPictureParams(buildPipParams(session, shouldAutoEnter))
        }
    }

    /**
     * Automatically enters Android PiP when the user leaves Zeno (Home, minimise, or app switch)
     * if **Automatic Pop-up Video (PiP)** is ON and the currently active tab is actively playing.
     * Returns true if PiP entry was triggered or already active.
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
        _isInPipFlow.value = true
        ZenoMediaControlsFeature.setPipVideoMode(activity, true)
        val entered =
            runCatching {
                val params = buildPipParams(session, autoEnterEnabled = false)
                activity.enterPictureInPictureMode(params)
            }.getOrDefault(false)
        if (!entered) {
            _isInPipFlow.value = isInPictureInPicture
            ZenoMediaControlsFeature.setPipVideoMode(activity, false)
        }
        return entered
    }

    /** Manual PiP entry from the address-bar, sidebar, or fullscreen Pop-Play action. */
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
        _isInPipFlow.value = true
        ZenoMediaControlsFeature.setPipVideoMode(activity, true)
        val entered =
            runCatching {
                val params = buildPipParams(session, autoEnterEnabled = false)
                activity.enterPictureInPictureMode(params)
            }.getOrDefault(false)
        if (!entered) {
            _isInPipFlow.value = isInPictureInPicture
            ZenoMediaControlsFeature.setPipVideoMode(activity, false)
            Toast.makeText(activity, R.string.zeno_pip_unavailable, Toast.LENGTH_SHORT).show()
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
