/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.zeno.browser.SidebarIntent
import app.zeno.browser.SidebarTab
import app.zeno.browser.SidebarUiState
import app.zeno.browser.theme.ZenoTheme

/** Seam 2: the Sidebar UI renders a fixed state and emits the right intents. */
@RunWith(AndroidJUnit4::class)
class SidebarContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val state =
        SidebarUiState(
            isVisible = true,
            isPrivate = false,
            tabs =
                listOf(
                    SidebarTab(id = "3", title = "Three", url = "https://three.example", icon = null, isSelected = false),
                    SidebarTab(id = "2", title = "Two", url = "https://two.example", icon = null, isSelected = true),
                ),
        )

    private fun render(
        state: SidebarUiState,
        intents: MutableList<SidebarIntent>,
    ) {
        composeRule.setContent {
            ZenoTheme { SidebarContent(state = state, onIntent = { intents += it }) }
        }
    }

    @Test
    fun `WHEN a tab is tapped THEN a select intent is emitted for it`() {
        val intents = mutableListOf<SidebarIntent>()
        render(state, intents)

        composeRule.onNodeWithContentDescription("Three").performClick()

        assertEquals(listOf<SidebarIntent>(SidebarIntent.SelectTab("3")), intents)
    }

    @Test
    fun `THEN the selected tab is announced as selected`() {
        render(state, mutableListOf())

        composeRule.onNodeWithContentDescription("Two").assertIsSelected()
        composeRule.onAllNodesWithTag(SidebarTestTag.TAB_ITEM).assertCountEquals(2)
    }

    @Test
    fun `WHEN Extensions is tapped THEN an open extensions intent is emitted`() {
        val intents = mutableListOf<SidebarIntent>()
        render(state, intents)

        composeRule.onNodeWithTag(SidebarTestTag.EXTENSIONS).performClick()

        assertEquals(listOf<SidebarIntent>(SidebarIntent.OpenExtensions), intents)
    }

    @Test
    fun `WHEN the 3-dots menu is tapped THEN all 7 tab options are shown and emit intents`() {
        val intents = mutableListOf<SidebarIntent>()
        render(state, intents)

        composeRule.onNodeWithTag(SidebarTestTag.TABS_MENU).performClick()

        composeRule.onNodeWithText("New tab").assertExists()
        composeRule.onNodeWithText("New Private tab").assertExists()
        composeRule.onNodeWithText("New tab group").assertExists()
        composeRule.onNodeWithText("Close all tabs").assertExists()
        composeRule.onNodeWithText("Select tabs").assertExists()
        composeRule.onNodeWithText("Delete browsing data").assertExists()
        composeRule.onNodeWithText("Settings").assertExists()

        composeRule.onNodeWithText("Settings").performClick()
        assertEquals(listOf<SidebarIntent>(SidebarIntent.OpenSettings), intents)
    }

    @Test
    fun `GIVEN a hidden state THEN nothing is rendered`() {
        render(SidebarUiState.Hidden, mutableListOf())

        composeRule.onAllNodesWithTag(SidebarTestTag.ROOT).assertCountEquals(0)
    }
}
