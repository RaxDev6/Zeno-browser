/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import app.zeno.browser.theme.ZenoBrowserFonts
import app.zeno.browser.theme.ZenoBrowserThemes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import app.zeno.browser.sync.PreferencesDesktopViewStore
import app.zeno.browser.sync.PreferencesSyncBaseRepository
import app.zeno.browser.sync.PreferencesZenSyncSettingsStore
import app.zeno.browser.sync.ZenBlobs

/**
 * Zeno's part of app startup. Its stores read their files from disk once; doing
 * that on a background thread as the process starts, alongside Gecko's own start-up, means the
 * Sidebar's first frame finds them loaded instead of reading on the main thread. A store asked
 * for while its preload is still running waits for it (each `get` is synchronised), never reading twice.
 */
object ZenoStartup {
    /** Starts loading every store on [dispatcher]; called once from the main process's start. */
    fun preload(
        context: Context,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job {
        val app = context.applicationContext
        return CoroutineScope(dispatcher).launch {
            // The sleeping marks load first, so the Sidebar's first frame still finds them in
            // place, but the read stays off the caller's thread (ticket 46's marks, 38's diet).
            SidebarGate.sleepingTabs.value = SleepingTabsStore.load(app)
            ZenBlobs.useFiles(app)
            ZenoGoogleAuth.preload(app)
            ZenoHomeSitesStore.ensureLoaded(app)
            ZenoTour.preload(app)
            ZenoBrowserThemes.ensureLoaded(app)
            ZenoBrowserFonts.ensureLoaded(app)
            ZenoMenuCustomization.ensureLoaded(app)
            // Preload media prefs and legacy sidebar prefs off the main thread before GeckoRuntime
            // creation and DarkestTheme migration touch them during cold start.
            ZenoMediaSettings.ensureLoaded(app)
            app.getSharedPreferences("zeno_sidebar", Context.MODE_PRIVATE)
            ZenoProfiles.activeContextId(app)
            stores(app)
        }
    }

    /** Every store the Sidebar opens on its first frame, loaded. */
    internal fun stores(context: Context): List<Any> =
        listOf(
            PreferencesSidebarModeStore.get(context),
            PreferencesEssentialsRepository.get(context),
            Spaces.get(context),
            PreferencesZenSyncSettingsStore.get(context),
            PreferencesSyncBaseRepository.get(context),
            PreferencesDesktopViewStore.get(context),
            IconStore.get(context),
        )
}
