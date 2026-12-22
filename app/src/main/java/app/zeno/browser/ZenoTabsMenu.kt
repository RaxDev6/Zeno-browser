/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import mozilla.components.compose.browser.toolbar.concept.Action.ActionButtonRes
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent.Source
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarMenu
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem.BrowserToolbarMenuButton
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem.BrowserToolbarMenuButton.ContentDescription.StringResContentDescription
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem.BrowserToolbarMenuButton.Icon.DrawableResIcon
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem.BrowserToolbarMenuButton.Text.StringResText
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.NavGraphDirections
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.browsingmode.BrowsingModeManager
import org.mozilla.fenix.tabstray.redux.action.TabGroupAction
import org.mozilla.fenix.tabstray.redux.state.Page
import org.mozilla.fenix.tabstray.redux.store.TabsTrayStore
import org.mozilla.fenix.utils.Settings

/**
 * The dedicated Tabs 3-dots options button and popup menu placed to the right of the web address bar,
 * beside the Tabs counter button.
 */
object ZenoTabsMenu {
    /** URL for Google AI Mode. */
    const val GOOGLE_AI_MODE_URL = "https://www.google.com/search?udm=50"

    /** One-shot action consumed by `TabManagementFragment` when opened from the Tabs 3-dots menu. */
    enum class PendingTabTrayAction {
        NewTabGroup,
    }

    @Volatile
    private var pendingTabTrayAction: PendingTabTrayAction? = null

    /** Request emitted when the user chooses Close all tabs from the Tabs 3-dots menu or Sidebar. */
    data class CloseAllTabsRequest(val private: Boolean)

    private val _closeAllRequests = MutableSharedFlow<CloseAllTabsRequest>(extraBufferCapacity = 4)
    val closeAllRequests: SharedFlow<CloseAllTabsRequest> = _closeAllRequests.asSharedFlow()

    /** Toolbar events dispatched by the Tabs 3-dots menu items. */
    sealed class Event(override val source: Source) : BrowserToolbarEvent {
        data class NewTabGroup(override val source: Source) : Event(source)

        data class OpenGoogleAiMode(override val source: Source) : Event(source)

        data class CloseAllTabs(override val source: Source) : Event(source)

        data class SelectTabs(override val source: Source) : Event(source)

        data class DeleteBrowsingData(override val source: Source) : Event(source)

        data class OpenSettings(override val source: Source) : Event(source)
    }

    /** Builds the Tabs 3-dots toolbar action placed beside the Tabs button. */
    fun buildToolbarAction(
        source: Source,
        newTabEvent: BrowserToolbarEvent,
        newPrivateTabEvent: BrowserToolbarEvent,
    ): ActionButtonRes =
        ActionButtonRes(
            drawableResId = iconsR.drawable.mozac_ic_ellipsis_vertical_24,
            contentDescription = R.string.zeno_tab_options_menu,
            onClick =
                BrowserToolbarMenu {
                    buildMenuItems(
                        source = source,
                        newTabEvent = newTabEvent,
                        newPrivateTabEvent = newPrivateTabEvent,
                    )
                },
        )

    /** Builds the 7 items shown in the Tabs 3-dots menu. */
    fun buildMenuItems(
        source: Source,
        newTabEvent: BrowserToolbarEvent,
        newPrivateTabEvent: BrowserToolbarEvent,
    ): List<BrowserToolbarMenuItem> =
        listOf(
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_plus_24,
                labelRes = R.string.zeno_new_tab,
                event = newTabEvent,
            ),
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_private_mode_fill_24,
                labelRes = R.string.zeno_new_private_tab,
                event = newPrivateTabEvent,
            ),
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_search_24,
                labelRes = R.string.zeno_google_ai_mode,
                event = Event.OpenGoogleAiMode(source),
            ),
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_tab_group_24,
                labelRes = R.string.add_to_new_tab_group_title,
                event = Event.NewTabGroup(source),
            ),
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_cross_24,
                labelRes = R.string.tab_tray_menu_item_close,
                event = Event.CloseAllTabs(source),
            ),
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_checkmark_24,
                labelRes = R.string.tabs_tray_select_tabs,
                event = Event.SelectTabs(source),
            ),
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_delete_24,
                labelRes = R.string.preferences_delete_browsing_data,
                event = Event.DeleteBrowsingData(source),
            ),
            menuButton(
                iconRes = iconsR.drawable.mozac_ic_settings_24,
                labelRes = R.string.browser_menu_settings,
                event = Event.OpenSettings(source),
            ),
        )

    private fun menuButton(
        iconRes: Int,
        labelRes: Int,
        event: BrowserToolbarEvent,
    ): BrowserToolbarMenuButton =
        BrowserToolbarMenuButton(
            icon = DrawableResIcon(iconRes),
            text = StringResText(labelRes),
            contentDescription = StringResContentDescription(labelRes),
            onClick = event,
        )

    /** Handles Tabs 3-dots menu events in Fenix's browser and home toolbar middlewares. */
    fun handleEvent(
        action: Any,
        navController: NavController,
        browsingModeManager: BrowsingModeManager,
        settings: Settings,
    ): Boolean {
        if (action !is Event) return false
        val isPrivate = browsingModeManager.mode.isPrivate
        when (action) {
            is Event.NewTabGroup -> openNewTabGroup(navController, settings)
            is Event.OpenGoogleAiMode -> openGoogleAiMode(navController, isPrivate)
            is Event.CloseAllTabs -> requestCloseAllTabs(isPrivate)
            is Event.SelectTabs -> openSelectTabs(navController, isPrivate)
            is Event.DeleteBrowsingData -> openDeleteBrowsingData(navController)
            is Event.OpenSettings -> openSettings(navController)
        }
        return true
    }

    /** Opens Google AI Mode in a new tab for the current browsing mode. */
    @Suppress("DEPRECATION")
    fun openGoogleAiMode(
        navController: NavController,
        isPrivate: Boolean,
    ) {
        val activity = navController.context as? org.mozilla.fenix.HomeActivity
        if (activity != null) {
            activity.openToBrowserAndLoad(
                searchTermOrURL = GOOGLE_AI_MODE_URL,
                newTab = true,
                from = org.mozilla.fenix.BrowserDirection.FromGlobal,
            )
        }
    }

    /** Navigates to the Tab Tray to create a new tab group. */
    fun openNewTabGroup(
        navController: NavController,
        settings: Settings,
    ) {
        if (!settings.tabGroupsEnabled) settings.tabGroupsEnabled = true
        pendingTabTrayAction = PendingTabTrayAction.NewTabGroup
        runCatching {
            navController.navigate(NavGraphDirections.actionGlobalTabManagementFragment(page = Page.NormalTabs))
        }
    }

    /** Navigates to the Tab Tray in multiselect mode for the current browsing mode. */
    fun openSelectTabs(
        navController: NavController,
        isPrivate: Boolean,
    ) {
        runCatching {
            navController.navigate(
                NavGraphDirections.actionGlobalTabManagementFragment(
                    enterMultiselect = true,
                    page = if (isPrivate) Page.PrivateTabs else Page.NormalTabs,
                ),
            )
        }
    }

    /** Navigates to Delete Browsing Data. */
    fun openDeleteBrowsingData(navController: NavController) {
        runCatching {
            navController.navigate(NavGraphDirections.actionGlobalDeleteBrowsingDataFragment())
        }
    }

    /** Navigates to Settings. */
    fun openSettings(navController: NavController) {
        runCatching {
            navController.navigate(NavGraphDirections.actionGlobalSettingsFragment())
        }
    }

    /** Triggers the Close all tabs confirmation dialog in the host activity. */
    fun requestCloseAllTabs(private: Boolean) {
        _closeAllRequests.tryEmit(CloseAllTabsRequest(private))
    }

    /** Applies any pending Tabs 3-dots action once `TabManagementFragment` sets up its store. */
    fun consumePendingAction(tabsTrayStore: TabsTrayStore) {
        val pending = pendingTabTrayAction ?: return
        pendingTabTrayAction = null
        when (pending) {
            PendingTabTrayAction.NewTabGroup -> tabsTrayStore.dispatch(TabGroupAction.NewTabGroupMenuClicked)
        }
    }
}
