/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.zeno.browser.SidebarIntent
import app.zeno.browser.SidebarUiState
import app.zeno.browser.theme.ZenoTheme

/** The Browsing Mode Switch. */
@RunWith(AndroidJUnit4::class)
class PrivateSidebarUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val intents = mutableListOf<SidebarIntent>()

    private fun render(isPrivate: Boolean) {
        val state = SidebarUiState(isVisible = true, isPrivate = isPrivate, tabs = emptyList())
        composeRule.setContent {
            ZenoTheme(isPrivate = isPrivate) { SidebarContent(state = state, onIntent = { intents += it }) }
        }
    }

    @Test
    fun `GIVEN Normal Mode THEN the 3-dots menu opens New Private tab`() {
        render(isPrivate = false)

        composeRule.onNodeWithTag(SidebarTestTag.TABS_MENU).performClick()
        composeRule.onNodeWithText("New Private tab").performClick()

        assertEquals(listOf<SidebarIntent>(SidebarIntent.OpenNewTab(private = true)), intents)
    }

    @Test
    fun `GIVEN Private Mode THEN the 3-dots menu opens New tab`() {
        render(isPrivate = true)

        composeRule.onNodeWithTag(SidebarTestTag.TABS_MENU).performClick()
        composeRule.onNodeWithText("New tab").performClick()

        assertEquals(listOf<SidebarIntent>(SidebarIntent.OpenNewTab(private = false)), intents)
    }
}
