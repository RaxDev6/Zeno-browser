/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mozilla.components.concept.fetch.Request
import mozilla.components.concept.fetch.isSuccess
import mozilla.components.feature.addons.Addon
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.ktx.kotlin.sanitizeURL
import org.mozilla.fenix.ext.components
import java.util.concurrent.ConcurrentHashMap

/**
 * Firefox for Android / GeckoView compatibility status derived from official AMO v5 metadata.
 */
enum class ExtensionCompatibility {
    /** AMO `current_version.compatibility.android` explicitly declares Android support. */
    COMPATIBLE,

    /** AMO does not declare Android compatibility (e.g., desktop-only listing); direct install disabled. */
    UNVERIFIED,

    /** Known incompatible with GeckoView / Firefox for Android; direct install disabled. */
    UNSUPPORTED,
}

enum class RecommendedExtensionCategory {
    YOUTUBE_AND_VIDEO,
}

/**
 * Immutable listing metadata for an optional third-party Firefox extension from addons.mozilla.org.
 * No third-party extension source code, XPI files, or icons are bundled or modified in Zeno.
 */
data class RecommendedExtensionEntry(
    val id: String,
    val slug: String,
    val name: String,
    val author: String,
    val authorUrl: String,
    val summary: String,
    val listingUrl: String,
    val iconUrl: String,
    val category: RecommendedExtensionCategory,
    val compatibility: ExtensionCompatibility,
    val androidMinVersion: String? = null,
    val firefoxMinVersion: String? = null,
    val isPlaybackSpeedExtension: Boolean = false,
) {
    val canDirectInstall: Boolean
        get() = compatibility == ExtensionCompatibility.COMPATIBLE
}

/**
 * Curated metadata for optional third-party extensions shown in Zeno's Recommended Extensions
 * section and Settings -> Media -> YouTube. Extension files are never bundled, modified, or
 * redistributed here; metadata reflects official addons.mozilla.org v5 API responses.
 */
object ZenoRecommendedExtensions {
    const val GLOBAL_SPEED_ID = "{f4961478-ac79-4a18-87e9-d2fb8c0442c4}"
    const val GLOBAL_SPEED_NAME = "Global Speed - Video Speed Control"
    const val GLOBAL_SPEED_AUTHOR = "POLYWOCK"
    const val GLOBAL_SPEED_AUTHOR_URL = "https://addons.mozilla.org/en-US/firefox/user/15135803/"
    const val GLOBAL_SPEED_SUMMARY = "Set a default speed for video and audio."
    const val GLOBAL_SPEED_LISTING_URL = "https://addons.mozilla.org/en-US/firefox/addon/global-speed/"
    const val GLOBAL_SPEED_ICON_URL =
        "https://addons.mozilla.org/user-media/addon_icons/2619/2619716-64.png?modified=2b9e5538"

    /**
     * Official Firefox extensions in the "YouTube & Video Experience" category.
     * Compatibility values match AMO v5 `current_version.compatibility` responses.
     */
    val youtubeAndVideoExtensions: List<RecommendedExtensionEntry> =
        listOf(
            RecommendedExtensionEntry(
                id = "sponsorBlocker@ajay.app",
                slug = "sponsorblock",
                name = "SponsorBlock - Skip Sponsorships on YouTube",
                author = "Ajay (SponsorBlock)",
                authorUrl = "https://addons.mozilla.org/en-US/firefox/user/13499177/",
                summary = "Easily skip YouTube video sponsors. Automatically skip known sponsor segments and report sponsors in videos.",
                listingUrl = "https://addons.mozilla.org/en-US/firefox/addon/sponsorblock/",
                iconUrl = "https://addons.mozilla.org/user-media/addon_icons/2590/2590937-64.png?modified=d215907f",
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.COMPATIBLE,
                androidMinVersion = "113.0",
                firefoxMinVersion = "102.0",
            ),
            RecommendedExtensionEntry(
                id = "enhancerforyoutube@maximerf.addons.mozilla.org",
                slug = "enhancer-for-youtube",
                name = "Enhancer for YouTube\u2122",
                author = "Max RF",
                authorUrl = "https://addons.mozilla.org/en-US/firefox/user/6294433/",
                summary = "Take control of YouTube and boost your user experience!",
                listingUrl = "https://addons.mozilla.org/en-US/firefox/addon/enhancer-for-youtube/",
                iconUrl = "https://addons.mozilla.org/user-media/addon_icons/700/700308-64.png?modified=4bc8e79f",
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.UNVERIFIED,
                androidMinVersion = null,
                firefoxMinVersion = "140.0",
            ),
            RecommendedExtensionEntry(
                id = "{762f9885-5a13-4abd-9c77-433dcd38b8fd}",
                slug = "return-youtube-dislikes",
                name = "Return YouTube Dislike",
                author = "Dmitry Selivanov",
                authorUrl = "https://addons.mozilla.org/en-US/firefox/user/17129231/",
                summary = "Returns ability to see dislike statistics on YouTube.",
                listingUrl = "https://addons.mozilla.org/en-US/firefox/addon/return-youtube-dislikes/",
                iconUrl = "https://addons.mozilla.org/user-media/addon_icons/2729/2729178-64.png?modified=aa0eaf60",
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.UNVERIFIED,
                androidMinVersion = null,
                firefoxMinVersion = "140.0",
            ),
            RecommendedExtensionEntry(
                id = "myallychou@gmail.com",
                slug = "youtube-recommended-videos",
                name = "Unhook: Remove YouTube Recommended Videos Comments",
                author = "Unhook",
                authorUrl = "https://addons.mozilla.org/en-US/firefox/user/15319027/",
                summary = "Hide YouTube related videos, comments, video suggestions wall, homepage recommendations, trending tab, and other distractions.",
                listingUrl = "https://addons.mozilla.org/en-US/firefox/addon/youtube-recommended-videos/",
                iconUrl = "https://addons.mozilla.org/user-media/addon_icons/2602/2602948-64.png?modified=07136808",
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.COMPATIBLE,
                androidMinVersion = "120.0",
                firefoxMinVersion = "109.0",
            ),
            RecommendedExtensionEntry(
                id = "deArrow@ajay.app",
                slug = "dearrow",
                name = "DeArrow - Better Titles and Thumbnails on YouTube",
                author = "Ajay (SponsorBlock)",
                authorUrl = "https://addons.mozilla.org/en-US/firefox/user/13499177/",
                summary = "Crowdsourcing titles and thumbnails to be descriptive and not sensational.",
                listingUrl = "https://addons.mozilla.org/en-US/firefox/addon/dearrow/",
                iconUrl = "https://addons.mozilla.org/user-media/addon_icons/2801/2801577-64.png?modified=4095f052",
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.COMPATIBLE,
                androidMinVersion = "120.0",
                firefoxMinVersion = "102.0",
            ),
            RecommendedExtensionEntry(
                id = GLOBAL_SPEED_ID,
                slug = "global-speed",
                name = GLOBAL_SPEED_NAME,
                author = GLOBAL_SPEED_AUTHOR,
                authorUrl = GLOBAL_SPEED_AUTHOR_URL,
                summary = GLOBAL_SPEED_SUMMARY,
                listingUrl = GLOBAL_SPEED_LISTING_URL,
                iconUrl = GLOBAL_SPEED_ICON_URL,
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.COMPATIBLE,
                androidMinVersion = "128.0",
                firefoxMinVersion = "128.0",
                isPlaybackSpeedExtension = true,
            ),
            RecommendedExtensionEntry(
                id = "{7b1bf0b6-a1b9-42b0-b75d-252036438bdc}",
                slug = "youtube-high-definition",
                name = "YouTube High Definition",
                author = "Baris Derin",
                authorUrl = "https://addons.mozilla.org/en-US/firefox/user/4010195/",
                summary = "Automatically plays YouTube videos in HD, changes video player size, offers auto-stop and mute, and more.",
                listingUrl = "https://addons.mozilla.org/en-US/firefox/addon/youtube-high-definition/",
                iconUrl = "https://addons.mozilla.org/user-media/addon_icons/328/328839-64.png?modified=mcrushed",
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.COMPATIBLE,
                androidMinVersion = "113.0",
                firefoxMinVersion = "113.0",
            ),
            RecommendedExtensionEntry(
                id = "video-bg-play@timdream.org",
                slug = "video-background-play-fix",
                name = "Video Background Play Fix",
                author = "JanH",
                authorUrl = "https://addons.mozilla.org/en-US/firefox/user/11797710/",
                summary = "Some sites may not work with Firefox for Android video background play feature. Provides a quick fix by blocking the Page Visibility API and Fullscreen API.",
                listingUrl = "https://addons.mozilla.org/en-US/firefox/addon/video-background-play-fix/",
                iconUrl = "https://addons.mozilla.org/user-media/addon_icons/811/811592-64.png?modified=c75499b8",
                category = RecommendedExtensionCategory.YOUTUBE_AND_VIDEO,
                compatibility = ExtensionCompatibility.COMPATIBLE,
                androidMinVersion = "55.0",
                firefoxMinVersion = "55.0",
            ),
        )

    private val logger = Logger("ZenoRecommendedExtensions")
    private val iconCache = ConcurrentHashMap<String, Bitmap>()

    /**
     * Tracks whether the user has actually installed and enabled the official Global Speed
     * extension so [ZenoMediaControlsFeature] can avoid conflicting automatic speed rules.
     */
    @Volatile
    var isGlobalSpeedActive: Boolean = false
        private set

    fun findById(id: String): RecommendedExtensionEntry? =
        youtubeAndVideoExtensions.firstOrNull { it.id == id }

    fun isGlobalSpeedAddon(addon: Addon): Boolean = addon.id == GLOBAL_SPEED_ID

    fun isGlobalSpeedInstalled(addons: List<Addon>): Boolean =
        addons.any { isGlobalSpeedAddon(it) && it.isInstalled() }

    fun isGlobalSpeedInstalledAndEnabled(addons: List<Addon>): Boolean =
        addons.any { isGlobalSpeedAddon(it) && it.isInstalled() && it.isEnabled() }

    fun updateGlobalSpeedInstalledState(addons: List<Addon>) {
        isGlobalSpeedActive = isGlobalSpeedInstalledAndEnabled(addons)
    }

    /**
     * Returns true when tapping/installing [addon] should open its official AMO listing page
     * instead of attempting a direct download (used for listing-only recommendation entries).
     */
    fun shouldOpenListingExternally(addon: Addon): Boolean =
        isGlobalSpeedAddon(addon) && !addon.isInstalled() && addon.downloadUrl.isBlank()

    fun matchesQuery(entry: RecommendedExtensionEntry, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return entry.name.lowercase().contains(q) ||
            entry.author.lowercase().contains(q) ||
            entry.summary.lowercase().contains(q) ||
            entry.slug.lowercase().contains(q) ||
            "youtube".contains(q) ||
            "video".contains(q)
    }

    fun filterYouTubeExtensions(query: String): List<RecommendedExtensionEntry> =
        youtubeAndVideoExtensions.filter { matchesQuery(it, query) }

    /**
     * Creates an uninstalled, listing-only [Addon] representing the official Global Speed
     * extension on AMO. [Addon.downloadUrl] is intentionally blank and [Addon.installedState] is
     * null so it is never treated as preinstalled or bundled.
     */
    fun createGlobalSpeedListingAddon(): Addon =
        Addon(
            id = GLOBAL_SPEED_ID,
            author = Addon.Author(
                name = GLOBAL_SPEED_AUTHOR,
                url = GLOBAL_SPEED_AUTHOR_URL,
            ),
            downloadUrl = "",
            version = "",
            permissions = emptyList(),
            translatableName = mapOf("en-us" to GLOBAL_SPEED_NAME),
            translatableDescription = mapOf("en-us" to GLOBAL_SPEED_SUMMARY),
            translatableSummary = mapOf("en-us" to GLOBAL_SPEED_SUMMARY),
            iconUrl = GLOBAL_SPEED_ICON_URL,
            homepageUrl = GLOBAL_SPEED_LISTING_URL,
            detailUrl = GLOBAL_SPEED_LISTING_URL,
            defaultLocale = "en-us",
            installedState = null,
        )

    /**
     * Inserts the listing-only Global Speed entry at the front of [recommendedAddons] when it is
     * not already present, capping the result to [maxItems].
     */
    fun prependGlobalSpeedIfMissing(
        recommendedAddons: List<Addon>,
        maxItems: Int,
    ): List<Addon> {
        if (maxItems <= 0) return emptyList()
        val existing = recommendedAddons.firstOrNull { isGlobalSpeedAddon(it) }
        val entry = existing ?: createGlobalSpeedListingAddon()
        val others = recommendedAddons.filterNot { isGlobalSpeedAddon(it) }
        return (listOf(entry) + others).take(maxItems)
    }

    /**
     * Fetches the official icon bitmap from AMO using the browser HTTP client and caches it in
     * memory. Returns null if the network request fails or cannot be decoded.
     */
    suspend fun loadIconBitmap(
        context: Context,
        url: String = GLOBAL_SPEED_ICON_URL,
    ): Bitmap? = withContext(Dispatchers.IO) {
        iconCache[url]?.let { return@withContext it }
        if (url.isBlank()) return@withContext null

        try {
            context.applicationContext.components.core.client
                .fetch(Request(url = url.sanitizeURL(), useCaches = true, conservative = true))
                .use { response ->
                    if (response.isSuccess) {
                        response.body.useStream { stream ->
                            BitmapFactory.decodeStream(stream)?.also { bitmap ->
                                iconCache[url] = bitmap
                            }
                        }
                    } else {
                        null
                    }
                }
        } catch (e: Exception) {
            logger.warn("Failed to load recommended extension icon from $url", e)
            null
        }
    }
}
