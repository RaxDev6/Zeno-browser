/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import androidx.annotation.DrawableRes
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * The categories of Zeno Settings, in menu order, each its own screen.
 *
 * @property icon The row's icon, tinted by the settings theme.
 * @property needsSidebar Only shown where there is a Sidebar to configure.
 */
enum class SettingsCategory(
    val title: Int,
    val summary: Int,
    @DrawableRes val icon: Int,
    val needsSidebar: Boolean = true,
) {
    Sidebar(
        R.string.zeno_settings_sidebar,
        R.string.zeno_category_sidebar_summary,
        R.drawable.zeno_ic_settings_sidebar_24,
        needsSidebar = false,
    ),
    Tabs(
        R.string.zeno_category_tabs,
        R.string.zeno_category_tabs_summary,
        R.drawable.zeno_ic_settings_tabs_24,
    ),
    AddressBar(
        R.string.zeno_category_address,
        R.string.zeno_category_address_summary,
        R.drawable.zeno_ic_settings_address_24,
        needsSidebar = false,
    ),
    LookAndFeel(
        R.string.zeno_settings_look,
        R.string.zeno_category_look_summary,
        R.drawable.zeno_ic_settings_look_24,
    ),
    Themes(
        R.string.zeno_category_themes,
        R.string.zeno_category_themes_summary,
        R.drawable.zeno_ic_settings_look_24,
        needsSidebar = false,
    ),
    Fonts(
        R.string.zeno_category_fonts,
        R.string.zeno_category_fonts_summary,
        R.drawable.zeno_ic_settings_look_24,
        needsSidebar = false,
    ),
    ZenSync(
        R.string.zeno_zen_sync,
        R.string.zeno_category_zen_summary,
        R.drawable.zeno_ic_settings_sync_24,
        needsSidebar = false,
    ),
    Backup(
        R.string.zeno_group_backup,
        R.string.zeno_category_backup_summary,
        R.drawable.zeno_ic_settings_backup_24,
        needsSidebar = false,
    ),
    GoogleNews(
        R.string.zeno_google_news_title,
        R.string.zeno_google_news_settings_summary,
        R.drawable.zeno_ic_settings_google_news_24,
        needsSidebar = false,
    ),
    Media(
        R.string.zeno_media_settings_title,
        R.string.zeno_category_media_summary,
        iconsR.drawable.mozac_ic_play_fill_24,
        needsSidebar = false,
    ),
    IncognitoSecurity(
        R.string.zeno_settings_incognito_title,
        R.string.zeno_category_incognito_summary,
        iconsR.drawable.mozac_ic_private_mode_fill_24,
        needsSidebar = false,
    ),
}
