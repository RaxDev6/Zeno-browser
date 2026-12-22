/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * Useful quick-action widgets that users can place in the homepage widget row
 * (up to [MAX_SELECTED_WIDGETS] at a time, configured in Home settings).
 */
enum class ZenoHomeWidget(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:DrawableRes val iconRes: Int,
) {
    GOOGLE_SEARCH(
        id = "google_search",
        titleRes = R.string.zeno_widget_google_search,
        iconRes = R.drawable.ic_google_g,
    ),
    QUICK_SEARCH(
        id = "quick_search",
        titleRes = R.string.zeno_widget_quick_search,
        iconRes = iconsR.drawable.mozac_ic_search_24,
    ),
    BOOKMARKS(
        id = "bookmarks",
        titleRes = R.string.zeno_widget_bookmarks,
        iconRes = iconsR.drawable.mozac_ic_bookmark_24,
    ),
    HISTORY(
        id = "history",
        titleRes = R.string.zeno_widget_history,
        iconRes = iconsR.drawable.mozac_ic_history_24,
    ),
    DOWNLOADS(
        id = "downloads",
        titleRes = R.string.zeno_widget_downloads,
        iconRes = iconsR.drawable.mozac_ic_download_24,
    ),
    TABS(
        id = "tabs",
        titleRes = R.string.zeno_widget_tabs,
        iconRes = iconsR.drawable.mozac_ic_tab_tray_24,
    ),
    PRIVATE_MODE(
        id = "private_mode",
        titleRes = R.string.zeno_widget_private_mode,
        iconRes = iconsR.drawable.mozac_ic_private_mode_fill_24,
    ),
    PASSWORDS(
        id = "passwords",
        titleRes = R.string.zeno_widget_passwords,
        iconRes = iconsR.drawable.mozac_ic_login_24,
    ),
    SETTINGS(
        id = "settings",
        titleRes = R.string.zeno_widget_settings,
        iconRes = iconsR.drawable.mozac_ic_settings_24,
    ),
    NEW_TAB(
        id = "new_tab",
        titleRes = R.string.zeno_widget_new_tab,
        iconRes = iconsR.drawable.mozac_ic_plus_24,
    ),
    ;

    companion object {
        const val MAX_SELECTED_WIDGETS = 3
        const val DEFAULT_WIDGET_IDS = "google_search"
        const val GOOGLE_HOMEPAGE_URL = "https://www.google.com"
        const val GOOGLE_LENS_URL = "https://lens.google.com/"
        const val GOOGLE_AI_MODE_URL = "https://www.google.com/search?udm=50"

        fun fromIds(raw: String): List<ZenoHomeWidget> =
            raw.split(',')
                .mapNotNull { token ->
                    val id = token.trim()
                    if (id == "ai_mode") {
                        GOOGLE_SEARCH
                    } else {
                        entries.firstOrNull { it.id == id }
                    }
                }
                .distinct()
                .take(MAX_SELECTED_WIDGETS)

        fun toIds(widgets: List<ZenoHomeWidget>): String =
            widgets.distinct().take(MAX_SELECTED_WIDGETS).joinToString(",") { it.id }
    }
}
