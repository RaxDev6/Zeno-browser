/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import mozilla.components.browser.state.action.TabListAction
import mozilla.components.browser.state.state.createTab
import mozilla.components.browser.state.store.BrowserStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import app.zeno.browser.theme.ZenoTheme
import app.zeno.browser.ui.SidebarContent
import app.zeno.browser.ui.SidebarTestTag

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1280dp-h800dp")
class SidebarSelectAndCloseAllTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `THEN defaults keep bottom toolbar layout, left vertical sidebar, toolbar tab buttons, and close buttons on every tab`() {
        val store = InMemorySidebarModeStore()
        assertEquals(AddressBarLayout.Top, store.addressBarLayout.value)
        assertEquals(SidebarSide.Left, store.sidebarSide.value)
        assertTrue(store.toolbarTabButtons.value)
        assertEquals(CloseButtons.EveryTab, store.closeButtons.value)
        assertEquals(SidebarMode.Collapsed, SidebarMode.default(SidebarTier.Phone))
        assertEquals(SidebarMode.Persistent, SidebarMode.default(SidebarTier.Tablet))
    }

    @Test
    fun `WHEN CloseSelectedTabs and CloseAllTabs are handled THEN tabs close and host callbacks run`() {
        val store =
            BrowserStore().apply {
                dispatch(TabListAction.AddTabAction(createTab("https://one.example", id = "1"), select = true))
                dispatch(TabListAction.AddTabAction(createTab("https://two.example", id = "2")))
                dispatch(TabListAction.AddTabAction(createTab("https://three.example", id = "3")))
            }
        val batchClosed = mutableListOf<Triple<Boolean, Int, Boolean>>()
        val closeAllCalls = mutableListOf<Boolean>()
        val handler =
            SidebarIntentHandler(
                selectTab = {},
                openNewTab = {},
                closeTabs = { ids -> store.dispatch(TabListAction.RemoveTabsAction(ids)) },
                onTabsClosed = { private, count, wasLast -> batchClosed += Triple(private, count, wasLast) },
                closeAllTabs = { private -> closeAllCalls += private },
            )
        val state =
            store.state.toSidebarUiState(
                isPrivate = false,
                tier = SidebarTier.Tablet,
                screen = SidebarScreen.Browser,
            )

        handler.handle(SidebarIntent.CloseSelectedTabs(listOf("1", "3")), state)
        assertEquals(listOf("2"), store.state.tabs.map { it.id })
        assertEquals(listOf(Triple(false, 2, false)), batchClosed)

        handler.handle(SidebarIntent.CloseAllTabs, state)
        assertEquals(listOf(false), closeAllCalls)
    }

    @Test
    fun `WHEN Select tabs is chosen in Sidebar THEN user can select all and close selected tabs`() {
        val intents = mutableListOf<SidebarIntent>()
        val tabs =
            listOf(
                SidebarTab("1", "One", "https://one.example", icon = null, isSelected = true),
                SidebarTab("2", "Two", "https://two.example", icon = null, isSelected = false),
            )
        composeRule.setContent {
            ZenoTheme {
                SidebarContent(
                    state =
                        SidebarUiState(
                            isVisible = true,
                            isPrivate = false,
                            tabs = tabs,
                            mode = SidebarMode.Persistent,
                            look = SidebarLook(closeButtons = CloseButtons.EveryTab),
                        ),
                    onIntent = { intents += it },
                )
            }
        }

        // Every tab shows a close button by default
        composeRule.onAllNodesWithTag(SidebarTestTag.CLOSE_BUTTON, useUnmergedTree = true).assertCountEquals(2)

        // Long-press first tab to open context menu and tap Select tabs
        composeRule.onAllNodesWithTag(SidebarTestTag.TAB_ITEM)[0].performTouchInput { longClick() }
        composeRule.onNodeWithText("Select tabs").performClick()

        composeRule.onNodeWithTag(SidebarTestTag.SELECT_BAR).assertExists()
        composeRule.onAllNodesWithTag(SidebarTestTag.TAB_CHECKBOX, useUnmergedTree = true).assertCountEquals(2)

        // Select all tabs and close them
        composeRule.onNodeWithTag(SidebarTestTag.SELECT_ALL).performClick()
        composeRule.onNodeWithTag(SidebarTestTag.SELECT_CLOSE).assertIsEnabled().performClick()

        val closedIntent = intents.filterIsInstance<SidebarIntent.CloseSelectedTabs>().single()
        assertEquals(setOf("1", "2"), closedIntent.tabIds.toSet())
    }
}
