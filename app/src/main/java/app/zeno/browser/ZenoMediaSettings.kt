/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.mediasession.MediaSession
import mozilla.components.support.base.log.logger.Logger
import org.json.JSONObject
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController

/** Persisted state for Zeno's Settings → Media page. */
data class ZenoMediaSettingsState(
    val widevineDrm: Boolean = true,
    val backgroundPlay: Boolean = true,
    val autoPip: Boolean = true,
    val openYoutubeLinksInZeno: Boolean = true,
    val blockYoutubeShorts: Boolean = false,
    val blockYoutubePlayables: Boolean = false,
    val blockYoutubeRecommendedContent: Boolean = false,
    val blockYoutubeDistractingElements: Boolean = false,
    val blockYoutubeThumbnails: Boolean = false,
    val blockYoutubeAutoDubbedVideos: Boolean = false,
    val blockYoutubeMembersOnlyVideos: Boolean = false,
) {
    fun toYoutubeFiltersJson(): JSONObject =
        JSONObject()
            .put("blockShorts", blockYoutubeShorts)
            .put("blockPlayables", blockYoutubePlayables)
            .put("blockRecommended", blockYoutubeRecommendedContent)
            .put("blockDistracting", blockYoutubeDistractingElements)
            .put("blockThumbnails", blockYoutubeThumbnails)
            .put("blockAutoDubbed", blockYoutubeAutoDubbedVideos)
            .put("blockMembersOnly", blockYoutubeMembersOnlyVideos)

    val hasAnyYoutubeFilter: Boolean
        get() =
            blockYoutubeShorts ||
                blockYoutubePlayables ||
                blockYoutubeRecommendedContent ||
                blockYoutubeDistractingElements ||
                blockYoutubeThumbnails ||
                blockYoutubeAutoDubbedVideos ||
                blockYoutubeMembersOnlyVideos
}

/**
 * Central persistence and runtime coordinator for Settings → Media.
 *
 * Connects toggles to GeckoView DRM/media prefs, background audio playback enforcement,
 * YouTube external-link interception, and the built-in YouTube content-filtering extension.
 */
object ZenoMediaSettings {
    private const val PREFS_NAME = "zeno_media_settings"

    private const val KEY_WIDEVINE_DRM = "widevine_drm"
    private const val KEY_BACKGROUND_PLAY = "background_play"
    private const val KEY_AUTO_PIP = "auto_pip"
    private const val KEY_OPEN_YOUTUBE_IN_ZENO = "open_youtube_links_in_zeno"
    private const val KEY_BLOCK_YT_SHORTS = "block_youtube_shorts"
    private const val KEY_BLOCK_YT_PLAYABLES = "block_youtube_playables"
    private const val KEY_BLOCK_YT_RECOMMENDED = "block_youtube_recommended_content"
    private const val KEY_BLOCK_YT_DISTRACTING = "block_youtube_distracting_elements"
    private const val KEY_BLOCK_YT_THUMBNAILS = "block_youtube_thumbnails"
    private const val KEY_BLOCK_YT_AUTO_DUBBED = "block_youtube_auto_dubbed_videos"
    private const val KEY_BLOCK_YT_MEMBERS_ONLY = "block_youtube_members_only_videos"

    private const val PREF_EME_ENABLED = "media.eme.enabled"
    private const val PREF_WIDEVINE_ENABLED = "media.gmp-widevinecdm.enabled"
    private const val PREF_SUSPEND_BG_VIDEO = "media.suspend-background-video.enabled"

    private val logger = Logger("ZenoMediaSettings")

    private val _state = MutableStateFlow(ZenoMediaSettingsState())
    val state: StateFlow<ZenoMediaSettingsState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    @Volatile
    private var backgroundObserverInstalled = false

    private var tabSwitchJob: Job? = null

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Loads persisted values once (safe to call from any thread). */
    fun ensureLoaded(context: Context): ZenoMediaSettingsState {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val p = prefs(context)
                    _state.value =
                        ZenoMediaSettingsState(
                            widevineDrm = p.getBoolean(KEY_WIDEVINE_DRM, true),
                            backgroundPlay = p.getBoolean(KEY_BACKGROUND_PLAY, true),
                            autoPip = p.getBoolean(KEY_AUTO_PIP, true),
                            openYoutubeLinksInZeno = p.getBoolean(KEY_OPEN_YOUTUBE_IN_ZENO, true),
                            blockYoutubeShorts = p.getBoolean(KEY_BLOCK_YT_SHORTS, false),
                            blockYoutubePlayables = p.getBoolean(KEY_BLOCK_YT_PLAYABLES, false),
                            blockYoutubeRecommendedContent = p.getBoolean(KEY_BLOCK_YT_RECOMMENDED, false),
                            blockYoutubeDistractingElements = p.getBoolean(KEY_BLOCK_YT_DISTRACTING, false),
                            blockYoutubeThumbnails = p.getBoolean(KEY_BLOCK_YT_THUMBNAILS, false),
                            blockYoutubeAutoDubbedVideos = p.getBoolean(KEY_BLOCK_YT_AUTO_DUBBED, false),
                            blockYoutubeMembersOnlyVideos = p.getBoolean(KEY_BLOCK_YT_MEMBERS_ONLY, false),
                        )
                    loaded = true
                }
            }
        }
        return _state.value
    }

    /** Returns whether YouTube URLs should stay inside Zeno instead of handing off to external apps. */
    fun shouldOpenYoutubeInZeno(context: Context): Boolean = ensureLoaded(context).openYoutubeLinksInZeno

    /** True if [uri] points to a YouTube page or short link. */
    fun isYoutubeUri(uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        val host = runCatching { uri.toUri().host?.lowercase() }.getOrNull() ?: return false
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtu.be" ||
            host.endsWith(".youtu.be")
    }

    /** Applies DRM and background-media preferences to the running GeckoView runtime. */
    @OptIn(ExperimentalGeckoViewApi::class)
    fun applyGeckoPrefs(context: Context) {
        val current = ensureLoaded(context)
        setBoolPref(PREF_EME_ENABLED, current.widevineDrm)
        setBoolPref(PREF_WIDEVINE_ENABLED, current.widevineDrm)
        setBoolPref(PREF_SUSPEND_BG_VIDEO, !current.backgroundPlay)
    }

    @OptIn(ExperimentalGeckoViewApi::class)
    private fun setBoolPref(
        pref: String,
        value: Boolean,
    ) {
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                pref,
                value,
                GeckoPreferenceController.PREF_BRANCH_DEFAULT,
            ).accept(
                {},
                { error -> logger.warn("Failed to set $pref=$value", error) },
            )
        }.onFailure { error ->
            logger.warn("Failed to apply Gecko pref $pref", error)
        }
    }

    private fun update(
        context: Context,
        key: String,
        value: Boolean,
        transform: (ZenoMediaSettingsState) -> ZenoMediaSettingsState,
    ): ZenoMediaSettingsState {
        ensureLoaded(context)
        prefs(context).edit().putBoolean(key, value).apply()
        val updated = transform(_state.value)
        _state.value = updated
        return updated
    }

    fun setWidevineDrm(
        context: Context,
        enabled: Boolean,
    ) {
        update(context, KEY_WIDEVINE_DRM, enabled) { it.copy(widevineDrm = enabled) }
        setBoolPref(PREF_EME_ENABLED, enabled)
        setBoolPref(PREF_WIDEVINE_ENABLED, enabled)
    }

    fun setBackgroundPlay(
        context: Context,
        enabled: Boolean,
    ) {
        update(context, KEY_BACKGROUND_PLAY, enabled) { it.copy(backgroundPlay = enabled) }
        setBoolPref(PREF_SUSPEND_BG_VIDEO, !enabled)
    }

    fun setAutoPip(
        context: Context,
        enabled: Boolean,
    ) {
        update(context, KEY_AUTO_PIP, enabled) { it.copy(autoPip = enabled) }
    }

    fun setOpenYoutubeLinksInZeno(
        context: Context,
        enabled: Boolean,
    ) {
        update(context, KEY_OPEN_YOUTUBE_IN_ZENO, enabled) { it.copy(openYoutubeLinksInZeno = enabled) }
    }

    fun setBlockYoutubeShorts(
        context: Context,
        enabled: Boolean,
    ) {
        val updated = update(context, KEY_BLOCK_YT_SHORTS, enabled) { it.copy(blockYoutubeShorts = enabled) }
        ZenoYoutubeFiltersFeature.updateFilters(context, updated)
    }

    fun setBlockYoutubePlayables(
        context: Context,
        enabled: Boolean,
    ) {
        val updated = update(context, KEY_BLOCK_YT_PLAYABLES, enabled) { it.copy(blockYoutubePlayables = enabled) }
        ZenoYoutubeFiltersFeature.updateFilters(context, updated)
    }

    fun setBlockYoutubeRecommendedContent(
        context: Context,
        enabled: Boolean,
    ) {
        val updated =
            update(context, KEY_BLOCK_YT_RECOMMENDED, enabled) {
                it.copy(blockYoutubeRecommendedContent = enabled)
            }
        ZenoYoutubeFiltersFeature.updateFilters(context, updated)
    }

    fun setBlockYoutubeDistractingElements(
        context: Context,
        enabled: Boolean,
    ) {
        val updated =
            update(context, KEY_BLOCK_YT_DISTRACTING, enabled) {
                it.copy(blockYoutubeDistractingElements = enabled)
            }
        ZenoYoutubeFiltersFeature.updateFilters(context, updated)
    }

    fun setBlockYoutubeThumbnails(
        context: Context,
        enabled: Boolean,
    ) {
        val updated = update(context, KEY_BLOCK_YT_THUMBNAILS, enabled) { it.copy(blockYoutubeThumbnails = enabled) }
        ZenoYoutubeFiltersFeature.updateFilters(context, updated)
    }

    fun setBlockYoutubeAutoDubbedVideos(
        context: Context,
        enabled: Boolean,
    ) {
        val updated =
            update(context, KEY_BLOCK_YT_AUTO_DUBBED, enabled) {
                it.copy(blockYoutubeAutoDubbedVideos = enabled)
            }
        ZenoYoutubeFiltersFeature.updateFilters(context, updated)
    }

    fun setBlockYoutubeMembersOnlyVideos(
        context: Context,
        enabled: Boolean,
    ) {
        val updated =
            update(context, KEY_BLOCK_YT_MEMBERS_ONLY, enabled) {
                it.copy(blockYoutubeMembersOnlyVideos = enabled)
            }
        ZenoYoutubeFiltersFeature.updateFilters(context, updated)
    }

    /**
     * Installs observers that enforce the "Background play" setting when turned OFF:
     * pauses active media sessions on tab switch, app backgrounding, or screen-off.
     */
    fun installBackgroundPlayObserver(
        context: Context,
        store: BrowserStore,
    ) {
        if (backgroundObserverInstalled) return
        synchronized(this) {
            if (backgroundObserverInstalled) return
            backgroundObserverInstalled = true
        }
        val appContext = context.applicationContext
        ensureLoaded(appContext)

        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    if (!ensureLoaded(appContext).backgroundPlay && !ZenoMediaPip.isInPictureInPicture) {
                        pauseAllPlayingTabs(store)
                    }
                }
            },
        )

        tabSwitchJob =
            CoroutineScope(Dispatchers.Main.immediate).launch {
                store.stateFlow
                    .map { it.selectedTabId }
                    .distinctUntilChanged()
                    .collect { selectedId ->
                        if (!ensureLoaded(appContext).backgroundPlay) {
                            pauseInactivePlayingTabs(store, selectedId)
                        }
                    }
            }
    }

    private fun pauseAllPlayingTabs(store: BrowserStore) {
        store.state.tabs.forEach { tab ->
            if (ZenoMediaPip.isPipTab(tab.id)) return@forEach
            val media = tab.mediaSessionState ?: return@forEach
            if (media.playbackState == MediaSession.PlaybackState.PLAYING) {
                media.controller.pause()
            }
        }
    }

    private fun pauseInactivePlayingTabs(
        store: BrowserStore,
        activeTabId: String?,
    ) {
        store.state.tabs.forEach { tab ->
            if (tab.id == activeTabId || ZenoMediaPip.isPipTab(tab.id)) return@forEach
            val media = tab.mediaSessionState ?: return@forEach
            if (media.playbackState == MediaSession.PlaybackState.PLAYING) {
                media.controller.pause()
            }
        }
    }
}
