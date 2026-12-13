/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import org.mozilla.fenix.settings.settingssearch.PreferenceFileInformation
import org.mozilla.fenix.settings.settingssearch.SettingsSearchItem
import org.mozilla.fenix.settings.settingssearch.SettingsSearchProvider
import app.zeno.browser.PreferencesSidebarModeStore
import app.zeno.browser.SidebarModeStore
import app.zeno.browser.SidebarTier

/**
 * Puts Zeno's settings into Fenix's own settings search (ticket 35). The category travels in
 * the preference key because Fenix's search passes only the key to the destination screen.
 *
 * @param tier The window's tier, or null to read it from [context]. Tests pin it.
 * @param store The Sidebar store, or null to use the app's. Tests pin it.
 */
class ZenoSettingsSearchProvider(
    private val tier: SidebarTier? = null,
    private val store: SidebarModeStore? = null,
) : SettingsSearchProvider {
    override fun getSearchItems(context: Context): List<SettingsSearchItem> {
        val entries =
            SettingsSearch.entries(
                context,
                tier ?: SidebarTier.from(context),
                store ?: PreferencesSidebarModeStore.get(context),
            )
        return entries.map { entry ->
            SettingsSearchItem(
                title = entry.title,
                summary = entry.summary ?: context.getString(entry.category.title),
                preferenceKey = ZenoSettings.searchKey(entry),
                categoryHeader = context.getString(entry.category.title),
                preferenceFileInformation = PreferenceFileInformation.ZenoPreferences,
                keywords = entry.keywords,
            )
        }
    }
}
