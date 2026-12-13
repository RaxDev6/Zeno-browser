/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.content.Context
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import app.zeno.browser.AnimationLevel
import app.zeno.browser.InMemorySidebarModeStore
import app.zeno.browser.SidebarLook
import app.zeno.browser.SidebarMode
import app.zeno.browser.SidebarTab
import app.zeno.browser.SidebarUiState
import app.zeno.browser.settings.SidebarPreferences
import app.zeno.browser.theme.ZenoTheme

/** Animations Full, Reduced or Off. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1280dp-h800dp")
class AnimationLevelTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Where the revealed Auto-Hide panel's left edge is shortly after the reveal starts. */
    private fun panelLeftSoonAfterReveal(level: AnimationLevel): Float {
        composeRule.mainClock.autoAdvance = false
        val state =
            SidebarUiState(
                isVisible = true,
                isPrivate = false,
                tabs = listOf(SidebarTab("1", "One", "https://one.example", icon = null, isSelected = true)),
                mode = SidebarMode.AutoHide,
                isRevealed = true,
                look = SidebarLook(animations = level),
            )
        composeRule.setContent { ZenoTheme { SidebarContent(state = state, onIntent = {}) } }
        composeRule.mainClock.advanceTimeBy(64)
        return composeRule.onNodeWithTag(SidebarTestTag.OVERLAY_PANEL).getBoundsInRoot().left.value
    }

    @Test
    fun `GIVEN full animations THEN the revealed Sidebar is still sliding in`() {
        assertTrue(panelLeftSoonAfterReveal(AnimationLevel.Full) < -1f)
    }

    @Test
    fun `GIVEN reduced animations THEN it doesn't slide, it is in place at once and fades in`() {
        assertEquals(0f, panelLeftSoonAfterReveal(AnimationLevel.Reduced), 0.5f)
    }

    @Test
    fun `GIVEN no animations THEN it is in place at once`() {
        assertEquals(0f, panelLeftSoonAfterReveal(AnimationLevel.Off), 0.5f)
    }

    @Test
    fun `THEN it is a segmented choice writing the store`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val screen = PreferenceManager(context).createPreferenceScreen(context)
        val store = InMemorySidebarModeStore()

        SidebarPreferences.bindAnimations(context, screen, store).choose(AnimationLevel.Reduced)

        assertEquals(AnimationLevel.Reduced, store.animations.value)
    }
}
