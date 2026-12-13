/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import app.zeno.browser.InMemorySidebarModeStore
import app.zeno.browser.SidebarTier

/** Ticket 35: the index Zeno contributes to Fenix's settings search. */
@RunWith(AndroidJUnit4::class)
class SettingsSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val entries = SettingsSearch.entries(context, SidebarTier.Tablet, InMemorySidebarModeStore())

    @Test
    fun `THEN the index holds every category, including Backup and Zen Sync`() {
        SettingsCategory.entries.forEach { category ->
            assertTrue("$category", entries.any { it.category == category })
        }
    }

    @Test
    fun `THEN the Auto-Sleep row is indexed with its synonyms`() {
        val sleep = entries.first { it.key == SidebarPreferences.SLEEP_TIMER_KEY }

        assertEquals(SettingsCategory.Tabs, sleep.category)
        assertTrue(sleep.keywords.contains("memory"))
    }

    @Test
    fun `THEN the corner radius row is indexed`() {
        assertTrue(entries.any { it.key == SidebarPreferences.CORNER_RADIUS_KEY })
    }

    @Test
    fun `GIVEN a phone without the Sidebar THEN only the phone switch, Zen Sync and Backup are indexed`() {
        val phone = SettingsSearch.entries(context, SidebarTier.None, InMemorySidebarModeStore())

        assertEquals(
            setOf(SettingsCategory.Sidebar, SettingsCategory.ZenSync, SettingsCategory.Backup),
            phone.map { it.category }.toSet(),
        )
        assertTrue(phone.any { it.key == SidebarPreferences.PHONE_SIDEBAR_KEY })
    }

    @Test
    fun `THEN headers and notes are not indexed`() {
        assertFalse(entries.any { it.title.startsWith("The sidebar is off") })
        assertFalse(entries.any { it.title.startsWith("A backup holds") })
        assertFalse(entries.any { it.title.startsWith("Send to desktop and Desktop Tabs") })
    }

    @Test
    fun `THEN a search key carries its category, and a category result has no row`() {
        val row = entries.first { it.key == SidebarPreferences.SLEEP_TIMER_KEY }
        assertEquals("Tabs:${SidebarPreferences.SLEEP_TIMER_KEY}", ZenoSettings.searchKey(row))
        assertEquals(SettingsCategory.Tabs, ZenoSettings.categoryOf(ZenoSettings.searchKey(row)))
        assertEquals(SidebarPreferences.SLEEP_TIMER_KEY, ZenoSettings.rowKeyOf(ZenoSettings.searchKey(row)))

        val category = entries.first { it.key == null && it.category == SettingsCategory.Backup }
        assertEquals("Backup:", ZenoSettings.searchKey(category))
        assertEquals(SettingsCategory.Backup, ZenoSettings.categoryOf("Backup:"))
        assertTrue(ZenoSettings.rowKeyOf("Backup:").isEmpty())
    }
}
