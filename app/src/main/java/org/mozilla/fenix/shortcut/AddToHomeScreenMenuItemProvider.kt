/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.shortcut

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.compose.base.text.Text
import mozilla.components.compose.menu.data.MenuItem
import mozilla.components.compose.menu.data.StandardMenuItem
import mozilla.components.compose.menu.store.MenuEvent
import mozilla.components.compose.menu.ui.MenuItemIconRes
import mozilla.components.compose.menu.ui.MenuItemState
import mozilla.components.feature.pwa.WebAppUseCases
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.MenuFragmentDirections
import org.mozilla.fenix.components.menu.MenuHost
import org.mozilla.fenix.components.menu.MenuItemProvider
import org.mozilla.fenix.components.menu.MenuTarget
import org.mozilla.fenix.components.menu.store.MenuAction
import org.mozilla.fenix.utils.Settings

/**
 * [MenuItemProvider] for the menu item allowing to add the current webpage as a shortcut on the device's home screen.
 *
 * @param browserStore [BrowserStore] used to get information about the current webpage.
 * @param target [MenuTarget] for which this menu item would be shown for.
 * @param webAppUseCases [WebAppUseCases] used to know whether and how that webpage can be added to the home screen, and
 *   to add it.
 * @param settings [Settings] for remembering that the user added a page to the home screen.
 * @param scope [CoroutineScope] used to keep the item up to date for as long as it can be shown, and to add the page to
 *   the home screen.
 */
class AddToHomeScreenMenuItemProvider(
    private val browserStore: BrowserStore,
    private val target: MenuTarget,
    private val webAppUseCases: WebAppUseCases,
    private val settings: Settings,
    private val scope: CoroutineScope,
) : MenuItemProvider {
    // Whether the launcher accepts shortcuts at all is a property of the device, so it cannot change while the menu
    // is shown.
    private val isPinningSupported = webAppUseCases.isPinningSupported()

    override val itemFlow: StateFlow<MenuItem?> =
        browserStore.stateFlow
            .map { state ->
                val session = target.browserSessionFrom(state)
                addToHomeScreenItem(
                    hasPageShown = session != null,
                    isEnabled = session != null && !app.zeno.browser.webapp.WebAppRegistry.isDisabledPageUrl(session.content.url),
                )
            }
            .stateIn(
                scope = scope,
                started = SharingStarted.Eagerly,
                initialValue = run {
                    val session = target.browserSessionFrom(browserStore.state)
                    addToHomeScreenItem(
                        hasPageShown = session != null,
                        isEnabled = session != null && !app.zeno.browser.webapp.WebAppRegistry.isDisabledPageUrl(session.content.url),
                    )
                },
            )

    /**
     * The item to show, or `null` if there is no page to add or the device cannot show shortcuts.
     */
    private fun addToHomeScreenItem(hasPageShown: Boolean, isEnabled: Boolean): MenuItem? {
        if (!hasPageShown || !isPinningSupported) return null

        return StandardMenuItem(
            title =
                Text.Resource(
                    when (webAppUseCases.isInstallable()) {
                        true -> R.string.browser_menu_add_app_to_homescreen
                        else -> R.string.browser_menu_add_to_homescreen
                    }
                ),
            icon = MenuItemIconRes(iconsR.drawable.mozac_ic_add_to_homescreen_24),
            onClickEvent = MenuAction.Navigate.AddToHomeScreen,
            state = if (isEnabled) MenuItemState.DEFAULT else MenuItemState.DISABLED,
        )
    }

    override fun handles(event: MenuEvent) = event == MenuAction.Navigate.AddToHomeScreen

    /**
     * Opens the Install as app / Add shortcut bottom sheet for the current page.
     */
    override fun onEvent(event: MenuEvent, menu: MenuHost) {
        val session = target.browserSessionFrom(browserStore.state) ?: return
        if (app.zeno.browser.webapp.WebAppRegistry.isDisabledPageUrl(session.content.url)) return

        settings.installPwaOpened = true
        menu.showInstallWebAppSheet()
    }
}
