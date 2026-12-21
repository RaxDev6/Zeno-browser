/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * Customizable quick shortcuts that users can enable, disable, and arrange for the Address Bar.
 */
enum class AddressBarShortcut(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:DrawableRes val iconRes: Int,
    val requiresPage: Boolean = false,
) {
    WEATHER(
        id = "weather",
        titleRes = R.string.zeno_shortcut_weather,
        iconRes = iconsR.drawable.mozac_ic_sun_24,
    ),
    GOOGLE_SEARCH(
        id = "google_search",
        titleRes = R.string.zeno_shortcut_google_search,
        iconRes = iconsR.drawable.mozac_ic_search_24,
    ),
    GOOGLE_AI_MODE(
        id = "google_ai_mode",
        titleRes = R.string.zeno_shortcut_google_ai_mode,
        iconRes = iconsR.drawable.mozac_ic_sparkle_24,
    ),
    TRANSLATE_PAGE(
        id = "translate_page",
        titleRes = R.string.zeno_shortcut_translate_page,
        iconRes = iconsR.drawable.mozac_ic_translate_24,
        requiresPage = true,
    ),
    DESKTOP_SITE(
        id = "desktop_site",
        titleRes = R.string.zeno_shortcut_desktop_site,
        iconRes = iconsR.drawable.mozac_ic_device_desktop_24,
        requiresPage = true,
    ),
    FIND_IN_PAGE(
        id = "find_in_page",
        titleRes = R.string.zeno_shortcut_find_in_page,
        iconRes = iconsR.drawable.mozac_ic_find_in_page_24,
        requiresPage = true,
    ),
    DOWNLOADS(
        id = "downloads",
        titleRes = R.string.zeno_shortcut_downloads,
        iconRes = iconsR.drawable.mozac_ic_download_24,
    ),
    BOOKMARKS(
        id = "bookmarks",
        titleRes = R.string.zeno_shortcut_bookmarks,
        iconRes = iconsR.drawable.mozac_ic_bookmark_24,
    ),
    HISTORY(
        id = "history",
        titleRes = R.string.zeno_shortcut_history,
        iconRes = iconsR.drawable.mozac_ic_history_24,
    ),
    QR_SCANNER(
        id = "qr_scanner",
        titleRes = R.string.zeno_shortcut_qr_scanner,
        iconRes = iconsR.drawable.mozac_ic_qr_code_24,
    ),
    SHARE_PAGE(
        id = "share_page",
        titleRes = R.string.zeno_shortcut_share_page,
        iconRes = iconsR.drawable.mozac_ic_share_android_24,
        requiresPage = true,
    ),
    ;

    companion object {
        const val WEATHER_URL = "https://www.google.com/search?q=weather"
        const val GOOGLE_SEARCH_URL = "https://www.google.com"
        const val GOOGLE_AI_MODE_URL = ZenoHomeWidget.GOOGLE_AI_MODE_URL
        const val DEFAULT_SHORTCUT_IDS = "weather,google_ai_mode,translate_page,desktop_site,find_in_page,share_page"
        const val NONE_SENTINEL = "__none__"

        /**
         * Parses a stored comma-separated ordered list of shortcut IDs.
         * Uses [DEFAULT_SHORTCUT_IDS] only when [raw] is blank; [NONE_SENTINEL] represents all disabled.
         */
        fun fromIds(raw: String): List<AddressBarShortcut> {
            val trimmed = raw.trim()
            if (trimmed == NONE_SENTINEL) return emptyList()
            val source = if (trimmed.isEmpty()) DEFAULT_SHORTCUT_IDS else trimmed
            return source
                .split(',')
                .mapNotNull { token -> entries.firstOrNull { it.id == token.trim() } }
                .distinct()
        }

        fun toIds(shortcuts: List<AddressBarShortcut>): String {
            val distinct = shortcuts.distinct()
            return if (distinct.isEmpty()) NONE_SENTINEL else distinct.joinToString(",") { it.id }
        }

        fun orderedWithDisabled(enabled: List<AddressBarShortcut>): List<AddressBarShortcut> {
            val enabledSet = enabled.toSet()
            return enabled.distinct() + entries.filterNot { it in enabledSet }
        }
    }
}
