/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent.Source
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarMenu
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem.BrowserToolbarMenuButton
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem.BrowserToolbarMenuButton.Text.StringResText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.fenix.R

@RunWith(AndroidJUnit4::class)
class ZenoTabsMenuTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `THEN the Tabs 3-dots menu offers all 7 expected options in order`() {
        val newTabEvent = object : BrowserToolbarEvent {
            override val source: Source = Source.AddressBar.BrowserEnd
        }
        val newPrivateEvent = object : BrowserToolbarEvent {
            override val source: Source = Source.AddressBar.BrowserEnd
        }

        val action =
            ZenoTabsMenu.buildToolbarAction(
                source = Source.AddressBar.BrowserEnd,
                newTabEvent = newTabEvent,
                newPrivateTabEvent = newPrivateEvent,
            )

        assertEquals(R.string.zeno_tab_options_menu, action.contentDescription)
        val menu = action.onClick as BrowserToolbarMenu
        val buttons = menu.items().filterIsInstance<BrowserToolbarMenuButton>()

        assertEquals(
            listOf(
                StringResText(R.string.zeno_new_tab),
                StringResText(R.string.zeno_new_private_tab),
                StringResText(R.string.add_to_new_tab_group_title),
                StringResText(R.string.tab_tray_menu_item_close),
                StringResText(R.string.tabs_tray_select_tabs),
                StringResText(R.string.preferences_delete_browsing_data),
                StringResText(R.string.browser_menu_settings),
            ),
            buttons.map { it.text },
        )
        assertEquals(
            listOf(
                "New tab",
                "New Private tab",
                "New tab group",
                "Close all tabs",
                "Select tabs",
                "Delete browsing data",
                "Settings",
            ),
            listOf(
                R.string.zeno_new_tab,
                R.string.zeno_new_private_tab,
                R.string.add_to_new_tab_group_title,
                R.string.tab_tray_menu_item_close,
                R.string.tabs_tray_select_tabs,
                R.string.preferences_delete_browsing_data,
                R.string.browser_menu_settings,
            ).map { context.getString(it) },
        )
        assertTrue(buttons[2].onClick is ZenoTabsMenu.Event.NewTabGroup)
        assertTrue(buttons[3].onClick is ZenoTabsMenu.Event.CloseAllTabs)
        assertTrue(buttons[4].onClick is ZenoTabsMenu.Event.SelectTabs)
        assertTrue(buttons[5].onClick is ZenoTabsMenu.Event.DeleteBrowsingData)
        assertTrue(buttons[6].onClick is ZenoTabsMenu.Event.OpenSettings)
    }

    @Test
    fun `WHEN close all tabs is requested THEN it emits a request for the browsing mode`() =
        runBlocking {
            val deferred = async(start = CoroutineStart.UNDISPATCHED) { ZenoTabsMenu.closeAllRequests.first() }
            ZenoTabsMenu.requestCloseAllTabs(private = true)
            assertEquals(ZenoTabsMenu.CloseAllTabsRequest(private = true), deferred.await())
        }
}
