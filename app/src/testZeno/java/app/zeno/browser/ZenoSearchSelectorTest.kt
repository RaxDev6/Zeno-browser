/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.zeno.browser.theme.ZenoTheme
import app.zeno.browser.ui.FieldController
import app.zeno.browser.ui.SearchOptions
import app.zeno.browser.ui.SearchPopup
import app.zeno.browser.ui.SearchRequest
import app.zeno.browser.ui.SidebarTestTag
import mozilla.components.browser.state.search.SearchEngine
import mozilla.components.browser.state.state.SearchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.fenix.R
import org.mozilla.fenix.utils.Settings
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1280dp-h800dp")
class ZenoSearchSelectorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val icon = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
    private val google = SearchEngine("google", "Google", icon, type = SearchEngine.Type.BUNDLED)
    private val bing = SearchEngine("bing", "Bing", icon, type = SearchEngine.Type.BUNDLED)
    private val ddg = SearchEngine("ddg", "DuckDuckGo", icon, type = SearchEngine.Type.BUNDLED)
    private val custom = SearchEngine("custom-wiki", "MyWiki", icon, type = SearchEngine.Type.CUSTOM)

    @Before
    fun clearPrefs() {
        Settings(context).preferences.edit().clear().commit()
    }

    @Test
    fun `showSearchEngineSelector defaults to true and persists across Settings instances`() {
        val settings = Settings(context)
        assertTrue(settings.showSearchEngineSelector)

        settings.showSearchEngineSelector = false
        val reloaded = Settings(context)
        assertFalse(reloaded.showSearchEngineSelector)
        assertFalse(
            reloaded.preferences.getBoolean(
                context.getString(R.string.pref_key_zeno_show_search_engine_selector),
                true,
            ),
        )

        reloaded.showSearchEngineSelector = true
        assertTrue(Settings(context).showSearchEngineSelector)
    }

    @Test
    fun `WHEN showEngineSelector is false THEN selector is hidden and search uses default engine`() {
        val submitted = mutableListOf<String>()
        var controller: FieldController? = null

        composeRule.setContent {
            ZenoTheme {
                SearchPopup(
                    request = SearchRequest(newTab = true),
                    providers = emptyList(),
                    onSubmit = { submitted += "default:$it" },
                    onSuggestion = {},
                    onDismiss = {},
                    options =
                        SearchOptions(
                            engines = listOf(google, bing, ddg, custom),
                            defaultEngine = google,
                            showEngineSelector = false,
                            onSubmitWith = { text, engine -> submitted += "${engine.id}:$text" },
                        ),
                    fieldController = { controller = it },
                )
            }
        }

        composeRule.onNodeWithTag(SidebarTestTag.SEARCH_ENGINE_CHIP).assertDoesNotExist()
        composeRule.runOnIdle { controller!!.edit!!.setText("kotlin") }
        composeRule.waitForIdle()
        composeRule.runOnIdle { controller!!.edit!!.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)) }

        assertEquals(listOf("default:kotlin"), submitted)
    }

    @Test
    fun `WHEN showEngineSelector is true THEN user can pick custom or bundled engines for one search without changing default`() {
        val submitted = mutableListOf<String>()
        var controller: FieldController? = null
        var requestKey = 0

        composeRule.setContent {
            ZenoTheme {
                SearchPopup(
                    request = SearchRequest(newTab = true, initialText = if (requestKey == 0) "" else " "),
                    providers = emptyList(),
                    onSubmit = { submitted += "default:$it" },
                    onSuggestion = {},
                    onDismiss = {},
                    options =
                        SearchOptions(
                            engines = listOf(google, bing, ddg, custom),
                            defaultEngine = google,
                            showEngineSelector = true,
                            onSubmitWith = { text, engine -> submitted += "${engine.id}:$text" },
                        ),
                    fieldController = { controller = it },
                )
            }
        }

        composeRule.onNodeWithTag(SidebarTestTag.SEARCH_ENGINE_CHIP).performClick()
        composeRule.onNodeWithText("MyWiki").performClick()
        composeRule.runOnIdle { controller!!.edit!!.setText("gecko") }
        composeRule.waitForIdle()
        composeRule.runOnIdle { controller!!.edit!!.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)) }

        assertEquals(listOf("custom-wiki:gecko"), submitted)
        assertEquals("google", google.id)
    }

    @Test
    fun `engineFor uses selected engine when provided and falls back to normal or private default`() {
        val searchState =
            SearchState(
                regionSearchEngines = listOf(google, bing),
                customSearchEngines = listOf(custom),
                userSelectedSearchEngineId = "google",
                userSelectedPrivateSearchEngineId = "bing",
            )

        assertEquals("custom-wiki", SidebarSearch.engineFor(custom, searchState, private = false)?.id)
        assertEquals("google", SidebarSearch.engineFor(null, searchState, private = false)?.id)
        assertEquals("bing", SidebarSearch.engineFor(null, searchState, private = true)?.id)
    }
}
