/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.compose

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import mozilla.components.compose.base.theme.PreviewThemeProvider
import mozilla.components.compose.base.theme.Theme
import mozilla.components.compose.base.theme.ThemedValue
import mozilla.components.compose.base.theme.ThemedValueProvider
import mozilla.components.feature.addons.Addon
import mozilla.components.feature.addons.ui.displayName
import mozilla.components.feature.addons.ui.summary
import mozilla.components.service.fxa.manager.AccountState
import mozilla.components.service.fxa.manager.AccountState.AuthenticationProblem
import mozilla.components.service.fxa.store.Account
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.MenuAccessPoint
import org.mozilla.fenix.components.menu.MenuDialogTestTag.DESKTOP_SITE_OFF
import org.mozilla.fenix.components.menu.MenuDialogTestTag.DESKTOP_SITE_ON
import org.mozilla.fenix.components.menu.MenuDialogTestTag.MORE_OPTION_CHEVRON
import org.mozilla.fenix.components.menu.compose.header.MozillaAccountMenuItem
import org.mozilla.fenix.components.menu.store.IPProtectionMenuState
import org.mozilla.fenix.components.menu.store.WebExtensionMenuItem
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Wrapper column containing the main menu items.
 *
 * @param accessPoint The [MenuAccessPoint] that was used to navigate to the menu dialog.
 * @param account [Account] information available for a synced account.
 * @param accountState The [AccountState] of a Mozilla account.
 * @param showQuitMenu Whether or not the button to delete browsing data and quit should be visible.
 * @param isBottomToolbar Whether or not the browser toolbar is at the bottom.
 * @param isExpandedToolbarEnabled Whether or not the expanded toolbar layout is enabled.
 * @param isSiteLoading Whether or not the tab is loading.
 * @param isExtensionsExpanded Whether or not the extensions menu is expanded.
 * @param isMoreMenuExpanded Whether or not the more menu is expanded.
 * @param isBookmarked Whether or not the current tab is bookmarked.
 * @param isDesktopMode Whether or not the desktop mode is enabled.
 * @param isPdf Whether or not the current tab is a PDF.
 * @param isReaderViewActive Whether or not Reader View is active or not.
 * @param isExtensionsProcessDisabled Whether or not the extensions process is disabled due to extension errors.
 * @param isMoreMenuHighlighted Whether or not the more menu icon is highlighted.
 * @param isAllWebExtensionsDisabled Whether or not all web extensions are disabled.
 * @param canGoBack Whether or not the back button is enabled.
 * @param canGoForward Whether or not the forward button is enabled.
 * @param scrollState The [ScrollState] used for vertical scrolling.
 * @param showBanner Whether or not the default browser banner should be shown.
 * @param isDownloadHighlighted `true` if the downloads menu item should be visually highlighted.
 * @param webExtensionMenuCount The number of web extensions.
 * @param showIPProtection Whether to show the IP Protection menu item.
 * @param showPasswords Whether to show the passwords menu item.
 * @param ipProtectionMenuState The current [IPProtectionMenuState] for the IP protection item.
 * @param onMoreMenuClick Invoked when the user clicks on the more menu item.
 * @param onCustomizeReaderViewMenuClick Invoked when the user clicks on the Customize Reader View button.
 * @param onMozillaAccountButtonClick Invoked when the user clicks on Mozilla account button.
 * @param onSettingsButtonClick Invoked when the user clicks on the settings button.
 * @param onCustomizeHomepageButtonClick Invoked when the user clicks on the customize homepage button.
 * @param onBookmarkPageMenuClick Invoked when the user clicks on the bookmark page menu item.
 * @param onEditBookmarkButtonClick Invoked when the user clicks on the edit bookmark button.
 * @param onSwitchToDesktopSiteMenuClick Invoked when the user clicks on the switch to desktop site menu toggle.
 * @param onFindInPageMenuClick Invoked when the user clicks on the find in page menu item.
 * @param onBannerClick Invoked when the user clicks on the banner.
 * @param onBannerDismiss Invoked when the user clicks on the dismiss button.
 * @param onExtensionsMenuClick Invoked when the user clicks on the extensions menu item.
 * @param onBookmarksMenuClick Invoked when the user clicks on the bookmarks menu item.
 * @param onHistoryMenuClick Invoked when the user clicks on the history menu item.
 * @param onDownloadsMenuClick Invoked when the user clicks on the downloads menu item.
 * @param onPasswordsMenuClick Invoked when the user clicks on the passwords menu item.
 * @param onQuitMenuClick Invoked when the user clicks on the quit menu item.
 * @param onBackButtonClick Invoked when the user clicks on the back button.
 * @param onForwardButtonClick Invoked when the user clicks on the forward button.
 * @param onRefreshButtonClick Invoked when the user clicks on the refresh button.
 * @param onStopButtonClick Invoked when the user clicks on the stop button.
 * @param onIPProtectionClick Invoked when the user taps the IP Protection toggle.
 * @param onIPProtectionNavigate Invoked when the user taps the chevron to open IP Protection settings.
 * @param onShareButtonClick Invoked when the user clicks on the share button.
 * @param extensionsMenuItemDescription The label of extensions menu item description.
 * @param moreSettingsSubmenu The content of more menu item.
 * @param extensionSubmenu The content of extensions menu item to avoid configuration during animation.
 */
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod", "CognitiveComplexMethod")
@Composable
fun MainMenu(
    accessPoint: MenuAccessPoint,
    account: Account?,
    accountState: AccountState,
    showQuitMenu: Boolean,
    isBottomToolbar: Boolean,
    isExpandedToolbarEnabled: Boolean,
    isSiteLoading: Boolean,
    isExtensionsExpanded: Boolean,
    isMoreMenuExpanded: Boolean,
    isBookmarked: Boolean,
    isDesktopMode: Boolean,
    isPdf: Boolean,
    isReaderViewActive: Boolean,
    isExtensionsProcessDisabled: Boolean,
    isMoreMenuHighlighted: Boolean,
    isAllWebExtensionsDisabled: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    scrollState: ScrollState,
    showBanner: Boolean,
    isDownloadHighlighted: Boolean,
    webExtensionMenuCount: Int,
    showIPProtection: Boolean,
    showPasswords: Boolean,
    ipProtectionMenuState: IPProtectionMenuState,
    onMoreMenuClick: () -> Unit,
    onCustomizeReaderViewMenuClick: () -> Unit,
    onMozillaAccountButtonClick: () -> Unit,
    onSettingsButtonClick: () -> Unit,
    onCustomizeHomepageButtonClick: () -> Unit,
    onBookmarkPageMenuClick: () -> Unit,
    onEditBookmarkButtonClick: () -> Unit,
    onSwitchToDesktopSiteMenuClick: () -> Unit,
    onFindInPageMenuClick: () -> Unit,
    onBannerClick: () -> Unit,
    onBannerDismiss: () -> Unit,
    onExtensionsMenuClick: () -> Unit,
    onBookmarksMenuClick: () -> Unit,
    onHistoryMenuClick: () -> Unit,
    onDownloadsMenuClick: () -> Unit,
    onPasswordsMenuClick: () -> Unit,
    onQuitMenuClick: () -> Unit,
    onBackButtonClick: (longPress: Boolean) -> Unit,
    onForwardButtonClick: (longPress: Boolean) -> Unit,
    onRefreshButtonClick: (longPress: Boolean) -> Unit,
    onStopButtonClick: () -> Unit,
    onIPProtectionClick: () -> Unit,
    onIPProtectionNavigate: () -> Unit,
    onShareButtonClick: () -> Unit,
    extensionsMenuItemDescription: String?,
    moreSettingsSubmenu: @Composable () -> Unit,
    extensionSubmenu: @Composable () -> Unit,
    // ZENO-HOOK: closes the menu after one of Zeno's entries is chosen.
    onZenoEntryChosen: () -> Unit = {},
    onZenoMediaSettingsClick: () -> Unit = {},
    onCustomizeMenuClick: () -> Unit = {},
    isCustomizing: Boolean = false,
    onExitCustomizeMenu: () -> Unit = {},
    onOpenGoogleAiModeClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val inInspection = LocalInspectionMode.current
    if (!inInspection) {
        LaunchedEffect(context) {
            app.zeno.browser.ZenoMenuCustomization.ensureLoaded(context)
        }
    }
    val customization =
        if (inInspection) {
            app.zeno.browser.ZenoMenuCustomizationState()
        } else {
            app.zeno.browser.ZenoMenuCustomization.state.collectAsState().value
        }

    var draggedItemId by remember { mutableStateOf<app.zeno.browser.ZenoMenuItemId?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeights = remember { mutableStateMapOf<app.zeno.browser.ZenoMenuItemId, Int>() }
    var showPlaybackSpeedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isCustomizing) {
        if (!isCustomizing) {
            draggedItemId = null
            dragOffsetY = 0f
        }
    }
    MenuFrame(
        contentModifier =
            Modifier.padding(
                start = 8.dp,
                top =
                    if (accessPoint != MenuAccessPoint.Home && (isBottomToolbar || isExpandedToolbarEnabled)) {
                        0.dp
                    } else {
                        8.dp
                    },
                end = 8.dp,
                bottom =
                    if (accessPoint != MenuAccessPoint.Home && (isBottomToolbar || isExpandedToolbarEnabled)) {
                        84.dp
                    } else {
                        16.dp
                    },
            ),
        scrollState = scrollState,
        header = {
            if (accessPoint != MenuAccessPoint.Home && !isBottomToolbar && !isExpandedToolbarEnabled) {
                MenuNavigation(
                    isSiteLoading = isSiteLoading,
                    isExtensionsExpanded = isExtensionsExpanded,
                    isMoreMenuExpanded = isMoreMenuExpanded,
                    onBackButtonClick = onBackButtonClick,
                    onForwardButtonClick = onForwardButtonClick,
                    onRefreshButtonClick = onRefreshButtonClick,
                    onStopButtonClick = onStopButtonClick,
                    onShareButtonClick = onShareButtonClick,
                    goBackState = if (canGoBack) MenuItemState.ENABLED else MenuItemState.DISABLED,
                    goForwardState = if (canGoForward) MenuItemState.ENABLED else MenuItemState.DISABLED,
                )

                if (scrollState.canScrollBackward) {
                    HorizontalDivider()
                }
            }
        },
        footer = {
            if (accessPoint != MenuAccessPoint.Home && (isBottomToolbar || isExpandedToolbarEnabled)) {
                if (scrollState.canScrollBackward) {
                    HorizontalDivider()
                }

                MenuNavigation(
                    isSiteLoading = isSiteLoading,
                    isExtensionsExpanded = isExtensionsExpanded,
                    isMoreMenuExpanded = isMoreMenuExpanded,
                    onBackButtonClick = onBackButtonClick,
                    onForwardButtonClick = onForwardButtonClick,
                    onRefreshButtonClick = onRefreshButtonClick,
                    onStopButtonClick = onStopButtonClick,
                    onShareButtonClick = onShareButtonClick,
                    goBackState = if (canGoBack) MenuItemState.ENABLED else MenuItemState.DISABLED,
                    goForwardState = if (canGoForward) MenuItemState.ENABLED else MenuItemState.DISABLED,
                )
            }
        },
    ) {
        if (isReaderViewActive && accessPoint != MenuAccessPoint.Home) {
            MenuGroup {
                MenuItem(
                    label = stringResource(id = R.string.browser_menu_customize_reader_view_2),
                    beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_tool_24),
                    onClick = onCustomizeReaderViewMenuClick,
                )
            }
        }

        if (accessPoint == MenuAccessPoint.Home && showBanner) {
            MenuBanner(
                onDismiss = {
                    onBannerDismiss()
                },
                onClick = {
                    onBannerClick()
                },
            )
        }

        if (showIPProtection) {
            MenuGroup {
                IPProtectionMenuItem(
                    state = ipProtectionMenuState,
                    onToggle = onIPProtectionClick,
                    onNavigate = onIPProtectionNavigate,
                )
            }
        }

        val isItemAvailableOnAccessPoint: (app.zeno.browser.ZenoMenuItemId) -> Boolean = { id ->
            when (id) {
                app.zeno.browser.ZenoMenuItemId.BOOKMARK,
                app.zeno.browser.ZenoMenuItemId.FIND_IN_PAGE,
                app.zeno.browser.ZenoMenuItemId.DESKTOP_SITE,
                app.zeno.browser.ZenoMenuItemId.MORE,
                -> accessPoint == MenuAccessPoint.Browser
                app.zeno.browser.ZenoMenuItemId.GOOGLE_AI_MODE,
                app.zeno.browser.ZenoMenuItemId.CUSTOMIZE_HOMEPAGE,
                -> accessPoint == MenuAccessPoint.Home
                app.zeno.browser.ZenoMenuItemId.EXTENSIONS,
                app.zeno.browser.ZenoMenuItemId.LIBRARY,
                app.zeno.browser.ZenoMenuItemId.ZENO_CONTROLS,
                app.zeno.browser.ZenoMenuItemId.MEDIA,
                app.zeno.browser.ZenoMenuItemId.PLAYBACK_SPEED,
                app.zeno.browser.ZenoMenuItemId.ACCOUNT,
                app.zeno.browser.ZenoMenuItemId.SETTINGS,
                -> true
            }
        }

        val isGroupedRow: (app.zeno.browser.ZenoMenuItemId) -> Boolean = { id ->
            when (id) {
                app.zeno.browser.ZenoMenuItemId.BOOKMARK,
                app.zeno.browser.ZenoMenuItemId.FIND_IN_PAGE,
                app.zeno.browser.ZenoMenuItemId.DESKTOP_SITE,
                app.zeno.browser.ZenoMenuItemId.MORE,
                -> accessPoint == MenuAccessPoint.Browser
                app.zeno.browser.ZenoMenuItemId.EXTENSIONS -> accessPoint == MenuAccessPoint.Browser
                app.zeno.browser.ZenoMenuItemId.ACCOUNT,
                app.zeno.browser.ZenoMenuItemId.GOOGLE_AI_MODE,
                app.zeno.browser.ZenoMenuItemId.CUSTOMIZE_HOMEPAGE,
                app.zeno.browser.ZenoMenuItemId.SETTINGS,
                -> true
                app.zeno.browser.ZenoMenuItemId.LIBRARY,
                app.zeno.browser.ZenoMenuItemId.ZENO_CONTROLS,
                app.zeno.browser.ZenoMenuItemId.MEDIA,
                app.zeno.browser.ZenoMenuItemId.PLAYBACK_SPEED,
                -> false
            }
        }

        val visibleOrder =
            customization.order.filter { id ->
                customization.isVisible(id) && isItemAvailableOnAccessPoint(id)
            }
        val latestVisibleOrder by rememberUpdatedState(visibleOrder)
        val groupGapPx = with(density) { 2.dp.toPx() }
        val sectionGapPx = with(density) { 12.dp.toPx() }

        val largeShape = MaterialTheme.shapes.extraLarge
        val smallShape = MaterialTheme.shapes.extraSmall
        val topGroupShape =
            largeShape.copy(
                bottomStart = smallShape.bottomStart,
                bottomEnd = smallShape.bottomEnd,
            )
        val bottomGroupShape =
            largeShape.copy(
                topStart = smallShape.topStart,
                topEnd = smallShape.topEnd,
            )

        val handleSectionDragStart: (app.zeno.browser.ZenoMenuItemId) -> Unit = { id ->
            draggedItemId = id
            dragOffsetY = 0f
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        val handleSectionDragEnd: () -> Unit = {
            draggedItemId = null
            dragOffsetY = 0f
        }
        val handleSectionDrag: (app.zeno.browser.ZenoMenuItemId, Float) -> Unit = { id, deltaY ->
            dragOffsetY += deltaY
            val currentList = latestVisibleOrder
            val currentIndex = currentList.indexOf(id)
            if (currentIndex != -1) {
                val currentHeight = (itemHeights[id] ?: 120).toFloat()
                if (dragOffsetY > 0f && currentIndex < currentList.lastIndex) {
                    val neighborId = currentList[currentIndex + 1]
                    val neighborHeight = (itemHeights[neighborId] ?: currentHeight.toInt()).toFloat()
                    val gapPx = if (isGroupedRow(id) && isGroupedRow(neighborId)) groupGapPx else sectionGapPx
                    val threshold = (neighborHeight * 0.5f + gapPx * 0.5f).coerceAtLeast(currentHeight * 0.35f)
                    if (dragOffsetY > threshold) {
                        app.zeno.browser.ZenoMenuCustomization.moveItemToTarget(context, id, neighborId)
                        dragOffsetY -= (neighborHeight + gapPx)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                } else if (dragOffsetY < 0f && currentIndex > 0) {
                    val neighborId = currentList[currentIndex - 1]
                    val neighborHeight = (itemHeights[neighborId] ?: currentHeight.toInt()).toFloat()
                    val gapPx = if (isGroupedRow(id) && isGroupedRow(neighborId)) groupGapPx else sectionGapPx
                    val threshold = (neighborHeight * 0.5f + gapPx * 0.5f).coerceAtLeast(currentHeight * 0.35f)
                    if (dragOffsetY < -threshold) {
                        app.zeno.browser.ZenoMenuCustomization.moveItemToTarget(context, id, neighborId)
                        dragOffsetY += (neighborHeight + gapPx)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
        }

        // Single flat Column so moving any item (even across group boundaries) never cancels its drag gesture.
        Column(modifier = Modifier.fillMaxWidth()) {
            visibleOrder.forEachIndexed { idx, rowId ->
                key(rowId) {
                    val grouped = isGroupedRow(rowId)
                    val prevGrouped = idx > 0 && isGroupedRow(visibleOrder[idx - 1])
                    val nextGrouped = idx < visibleOrder.lastIndex && isGroupedRow(visibleOrder[idx + 1])

                    val itemShape: Shape =
                        when {
                            !grouped -> largeShape
                            !prevGrouped && !nextGrouped -> largeShape
                            !prevGrouped && nextGrouped -> topGroupShape
                            prevGrouped && !nextGrouped -> bottomGroupShape
                            else -> smallShape
                        }

                    val topSpace =
                        when {
                            idx == 0 -> 0.dp
                            grouped && prevGrouped -> 2.dp
                            else -> 12.dp
                        }

                    val isDragging = draggedItemId == rowId
                    val dragScale by
                        animateFloatAsState(
                            targetValue = if (isDragging) 1.025f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "menuDragScale",
                        )
                    val dragElevation by
                        animateDpAsState(
                            targetValue = if (isDragging) 8.dp else 0.dp,
                            label = "menuDragElevation",
                        )

                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = topSpace)
                                .zIndex(if (isDragging) 10f else 0f)
                                .onSizeChanged { size ->
                                    itemHeights[rowId] = size.height
                                }
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffsetY else 0f
                                    scaleX = dragScale
                                    scaleY = dragScale
                                    shadowElevation = dragElevation.toPx()
                                    shape = itemShape
                                    clip = true
                                    alpha = if (isDragging) 0.96f else 1f
                                }
                                .then(
                                    if (isDragging) {
                                        Modifier.border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                            shape = itemShape,
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                    ) {
                        when (rowId) {
                            app.zeno.browser.ZenoMenuItemId.BOOKMARK -> {
                                if (isBookmarked) {
                                    MenuItem(
                                        label = stringResource(id = R.string.browser_menu_edit_bookmark),
                                        beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_bookmark_fill_24),
                                        state = MenuItemState.ACTIVE,
                                        onClick = onEditBookmarkButtonClick,
                                    )
                                } else {
                                    MenuItem(
                                        label = stringResource(id = R.string.browser_menu_bookmark_this_page_2),
                                        beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_bookmark_24),
                                        onClick = onBookmarkPageMenuClick,
                                    )
                                }
                            }
                            app.zeno.browser.ZenoMenuItemId.FIND_IN_PAGE -> {
                                MenuItem(
                                    label = stringResource(id = R.string.browser_menu_find_in_page),
                                    beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_search_24),
                                    onClick = onFindInPageMenuClick,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.DESKTOP_SITE -> {
                                val labelId = R.string.browser_menu_desktop_site
                                val badgeText: String
                                val menuItemState: MenuItemState
                                if (isDesktopMode) {
                                    badgeText = stringResource(id = R.string.browser_feature_desktop_site_on)
                                    menuItemState = if (isPdf) MenuItemState.DISABLED else MenuItemState.ACTIVE
                                } else {
                                    badgeText = stringResource(id = R.string.browser_feature_desktop_site_off)
                                    menuItemState = if (isPdf) MenuItemState.DISABLED else MenuItemState.ENABLED
                                }
                                MenuItem(
                                    modifier =
                                        Modifier.semantics {
                                            testTagsAsResourceId = true
                                            testTag =
                                                when (menuItemState) {
                                                    MenuItemState.ACTIVE -> DESKTOP_SITE_ON
                                                    else -> DESKTOP_SITE_OFF
                                                }
                                        },
                                    label = stringResource(id = labelId),
                                    stateDescription = badgeText,
                                    beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_device_desktop_24),
                                    state = menuItemState,
                                    onClick = onSwitchToDesktopSiteMenuClick,
                                ) {
                                    if (menuItemState != MenuItemState.DISABLED) {
                                        Badge(
                                            badgeText = badgeText,
                                            state = menuItemState,
                                        )
                                    }
                                }
                            }
                            app.zeno.browser.ZenoMenuItemId.EXTENSIONS -> {
                                ExtensionsMenuItem(
                                    inCustomTab = false,
                                    isExtensionsProcessDisabled = isExtensionsProcessDisabled,
                                    isExtensionsExpanded = isExtensionsExpanded,
                                    isAllWebExtensionsDisabled = isAllWebExtensionsDisabled,
                                    webExtensionMenuCount = webExtensionMenuCount,
                                    extensionsMenuItemDescription = extensionsMenuItemDescription,
                                    onExtensionsMenuClick = onExtensionsMenuClick,
                                    extensionSubmenu = extensionSubmenu,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.MORE -> {
                                if (!isMoreMenuExpanded) {
                                    MoreMenuButtonGroup(
                                        isMoreMenuHighlighted = isMoreMenuHighlighted,
                                        onMoreMenuClick = onMoreMenuClick,
                                    )
                                }
                                ExpandableMenuItemAnimation(
                                    isExpanded = isMoreMenuExpanded,
                                    content = moreSettingsSubmenu,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.LIBRARY -> {
                                LibraryMenuGroup(
                                    libraryOrder = customization.libraryOrder,
                                    isCustomizing = isCustomizing,
                                    isDownloadHighlighted = isDownloadHighlighted,
                                    showPasswords = showPasswords,
                                    onBookmarksMenuClick = onBookmarksMenuClick,
                                    onHistoryMenuClick = onHistoryMenuClick,
                                    onDownloadsMenuClick = onDownloadsMenuClick,
                                    onPasswordsMenuClick = onPasswordsMenuClick,
                                    onSwapLibraryItems = { first, second ->
                                        app.zeno.browser.ZenoMenuCustomization.swapLibraryItems(
                                            context = context,
                                            first = first,
                                            second = second,
                                        )
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                    onTileDragStart = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onSectionDragStart = { handleSectionDragStart(rowId) },
                                    onSectionDrag = { dy -> handleSectionDrag(rowId, dy) },
                                    onSectionDragEnd = handleSectionDragEnd,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.ZENO_CONTROLS -> {
                                // ZENO-HOOK: Zeno's Optional Controls in the menu.
                                app.zeno.browser.ui.ZenoMenuGroup(onChosen = onZenoEntryChosen)
                            }
                            app.zeno.browser.ZenoMenuItemId.MEDIA -> {
                                // ZENO-HOOK: Dedicated Media settings card opening ZenoMediaSettingsFragment directly.
                                app.zeno.browser.ui.ZenoMediaSettingsCard(
                                    onClick = onZenoMediaSettingsClick,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.PLAYBACK_SPEED -> {
                                MenuItem(
                                    label = stringResource(R.string.zeno_playback_speed_title),
                                    beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_play_fill_24),
                                    onClick = { showPlaybackSpeedDialog = true },
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.ACCOUNT -> {
                                MozillaAccountMenuItem(
                                    account = account,
                                    accountState = accountState,
                                    onClick = onMozillaAccountButtonClick,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.GOOGLE_AI_MODE -> {
                                // ZENO-HOOK: Opens Google AI Mode directly from the homepage 3-dot menu.
                                MenuItem(
                                    label = stringResource(id = R.string.zeno_google_ai_mode),
                                    beforeIconPainter = painterResource(id = R.drawable.zeno_ic_google_ai_24),
                                    onClick = onOpenGoogleAiModeClick,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.CUSTOMIZE_HOMEPAGE -> {
                                MenuItem(
                                    label = stringResource(id = R.string.browser_menu_customize_homepage),
                                    beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_home_24),
                                    onClick = onCustomizeHomepageButtonClick,
                                )
                            }
                            app.zeno.browser.ZenoMenuItemId.SETTINGS -> {
                                MenuItem(
                                    label = stringResource(id = R.string.browser_menu_settings),
                                    beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_settings_24),
                                    onClick = onSettingsButtonClick,
                                )
                            }
                        }

                        // In customize mode, intercept touch gestures over non-Library cards for long-press drag reordering
                        // while leaving the rendered card UI pixel-identical to the real menu.
                        if (isCustomizing && rowId != app.zeno.browser.ZenoMenuItemId.LIBRARY) {
                            Box(
                                modifier =
                                    Modifier
                                        .matchParentSize()
                                        .pointerInput(rowId) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { handleSectionDragStart(rowId) },
                                                onDragCancel = handleSectionDragEnd,
                                                onDragEnd = handleSectionDragEnd,
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    handleSectionDrag(rowId, dragAmount.y)
                                                },
                                            )
                                        },
                            )
                        }
                    }
                }
            }
        }

        // ZENO-HOOK: Always keep "Customize menu" reachable so users can reorder or restore defaults.
        if (!inInspection) {
            if (isCustomizing) {
                MenuGroup {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceBright)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                app.zeno.browser.ZenoMenuCustomization.restoreDefaults(context)
                            },
                        ) {
                            Icon(
                                painter = painterResource(id = iconsR.drawable.mozac_ic_arrow_clockwise_24),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.zeno_settings_address_shortcuts_reset),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        TextButton(onClick = onExitCustomizeMenu) {
                            Text(
                                text = stringResource(id = R.string.zeno_arrange_done),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            } else {
                MenuGroup {
                    MenuItem(
                        label = stringResource(id = R.string.zeno_customize_menu_title),
                        beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_edit_24),
                        onClick = onCustomizeMenuClick,
                    )
                }
            }
        }

        if (showQuitMenu) {
            QuitMenuGroup(onQuitMenuClick = onQuitMenuClick)
        }
        if (showPlaybackSpeedDialog) {
            app.zeno.browser.ui.PlaybackSpeedDialog(onDismiss = { showPlaybackSpeedDialog = false })
        }
    }
}

@Composable
private fun QuitMenuGroup(onQuitMenuClick: () -> Unit) {
    MenuGroup {
        MenuItem(
            label =
                stringResource(
                    id = R.string.browser_menu_delete_browsing_data_on_quit,
                    stringResource(id = R.string.app_name),
                ),
            beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_cross_circle_fill_24),
            state = MenuItemState.WARNING,
            onClick = onQuitMenuClick,
        )
    }
}

@Suppress("LongParameterList", "LongMethod", "CognitiveComplexMethod")
@Composable
private fun ToolsAndActionsMenuGroup(
    isBookmarked: Boolean,
    isDesktopMode: Boolean,
    isPdf: Boolean,
    isExtensionsProcessDisabled: Boolean,
    isExtensionsExpanded: Boolean,
    isMoreMenuHighlighted: Boolean,
    moreMenuExpanded: Boolean,
    webExtensionMenuCount: Int,
    isAllWebExtensionsDisabled: Boolean,
    onExtensionsMenuClick: () -> Unit,
    onBookmarkPageMenuClick: () -> Unit,
    onEditBookmarkButtonClick: () -> Unit,
    onSwitchToDesktopSiteMenuClick: () -> Unit,
    onFindInPageMenuClick: () -> Unit,
    onMoreMenuClick: () -> Unit,
    extensionsMenuItemDescription: String?,
    moreSettingsSubmenu: @Composable () -> Unit,
    extensionSubmenu: @Composable () -> Unit,
) {
    MenuGroup {
        val labelId = R.string.browser_menu_desktop_site
        val badgeText: String
        val menuItemState: MenuItemState

        if (isDesktopMode) {
            badgeText = stringResource(id = R.string.browser_feature_desktop_site_on)
            menuItemState = if (isPdf) MenuItemState.DISABLED else MenuItemState.ACTIVE
        } else {
            badgeText = stringResource(id = R.string.browser_feature_desktop_site_off)
            menuItemState = if (isPdf) MenuItemState.DISABLED else MenuItemState.ENABLED
        }

        if (isBookmarked) {
            MenuItem(
                label = stringResource(id = R.string.browser_menu_edit_bookmark),
                beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_bookmark_fill_24),
                state = MenuItemState.ACTIVE,
                onClick = onEditBookmarkButtonClick,
            )
        } else {
            MenuItem(
                label = stringResource(id = R.string.browser_menu_bookmark_this_page_2),
                beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_bookmark_24),
                onClick = onBookmarkPageMenuClick,
            )
        }

        MenuItem(
            label = stringResource(id = R.string.browser_menu_find_in_page),
            beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_search_24),
            onClick = onFindInPageMenuClick,
        )

        MenuItem(
            modifier =
                Modifier.semantics {
                    testTagsAsResourceId = true
                    testTag =
                        when (menuItemState) {
                            MenuItemState.ACTIVE -> DESKTOP_SITE_ON
                            else -> DESKTOP_SITE_OFF
                        }
                },
            label = stringResource(id = labelId),
            stateDescription = badgeText,
            beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_device_desktop_24),
            state = menuItemState,
            onClick = onSwitchToDesktopSiteMenuClick,
        ) {
            if (menuItemState == MenuItemState.DISABLED) {
                return@MenuItem
            }

            Badge(
                badgeText = badgeText,
                state = menuItemState,
            )
        }

        ExtensionsMenuItem(
            inCustomTab = false,
            isExtensionsProcessDisabled = isExtensionsProcessDisabled,
            isExtensionsExpanded = isExtensionsExpanded,
            isAllWebExtensionsDisabled = isAllWebExtensionsDisabled,
            webExtensionMenuCount = webExtensionMenuCount,
            extensionsMenuItemDescription = extensionsMenuItemDescription,
            onExtensionsMenuClick = onExtensionsMenuClick,
            extensionSubmenu = extensionSubmenu,
        )

        if (!moreMenuExpanded) {
            MoreMenuButtonGroup(
                isMoreMenuHighlighted = isMoreMenuHighlighted,
                onMoreMenuClick = onMoreMenuClick,
            )
        }

        ExpandableMenuItemAnimation(
            isExpanded = moreMenuExpanded,
            content = moreSettingsSubmenu,
        )
    }
}

@Composable
private fun MoreMenuButtonGroup(
    isMoreMenuHighlighted: Boolean,
    onMoreMenuClick: () -> Unit,
) {
    MenuItem(
        label = stringResource(id = R.string.browser_menu_more_settings),
        stateDescription = "Collapsed",
        beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_ellipsis_horizontal_24),
        isBeforeIconHighlighted = isMoreMenuHighlighted,
        onClick = onMoreMenuClick,
    ) {
        Row(
            modifier =
                Modifier.background(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.large,
                    )
                    .padding(2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(id = iconsR.drawable.mozac_ic_chevron_down_20),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier.semantics {
                        testTagsAsResourceId = true
                        testTag = MORE_OPTION_CHEVRON
                    },
            )
        }
    }
}

@Composable
@Suppress("LongMethod", "LongParameterList")
private fun LibraryMenuGroup(
    libraryOrder: List<app.zeno.browser.ZenoLibraryItemId> = app.zeno.browser.ZenoMenuCustomization.DEFAULT_LIBRARY_ORDER,
    isCustomizing: Boolean = false,
    showPasswords: Boolean,
    isDownloadHighlighted: Boolean = false,
    onBookmarksMenuClick: () -> Unit,
    onHistoryMenuClick: () -> Unit,
    onDownloadsMenuClick: () -> Unit,
    onPasswordsMenuClick: () -> Unit,
    onSwapLibraryItems: (app.zeno.browser.ZenoLibraryItemId, app.zeno.browser.ZenoLibraryItemId) -> Unit = { _, _ -> },
    onTileDragStart: () -> Unit = {},
    onSectionDragStart: () -> Unit = {},
    onSectionDrag: (Float) -> Unit = {},
    onSectionDragEnd: () -> Unit = {},
) {
    val spacerWidth = 2.dp
    val density = LocalDensity.current
    val spacerWidthPx = with(density) { spacerWidth.toPx() }

    val leftShape =
        MaterialTheme.shapes.extraLarge.copy(
            topEnd = MaterialTheme.shapes.extraSmall.topEnd,
            bottomEnd = MaterialTheme.shapes.extraSmall.bottomEnd,
        )
    val middleShape = MaterialTheme.shapes.extraSmall
    val rightShape =
        MaterialTheme.shapes.extraLarge.copy(
            topStart = MaterialTheme.shapes.extraSmall.topStart,
            bottomStart = MaterialTheme.shapes.extraSmall.bottomStart,
        )

    val displayedTiles =
        libraryOrder.filter { it != app.zeno.browser.ZenoLibraryItemId.PASSWORDS || showPasswords }
    val latestDisplayedTiles by rememberUpdatedState(displayedTiles)

    var draggedTileId by remember { mutableStateOf<app.zeno.browser.ZenoLibraryItemId?>(null) }
    var tileDragOffsetX by remember { mutableFloatStateOf(0f) }
    val tileWidths = remember { mutableStateMapOf<app.zeno.browser.ZenoLibraryItemId, Int>() }
    var dragAxis by remember { mutableStateOf<Int?>(null) } // 0 = horizontal (tile), 1 = vertical (section)
    var axisAccumX by remember { mutableFloatStateOf(0f) }
    var axisAccumY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isCustomizing) {
        if (!isCustomizing) {
            draggedTileId = null
            tileDragOffsetX = 0f
            dragAxis = null
            axisAccumX = 0f
            axisAccumY = 0f
        }
    }

    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics {
            this.collectionInfo =
                CollectionInfo(
                    rowCount = 1,
                    columnCount = displayedTiles.size,
                )
        },
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        displayedTiles.forEachIndexed { index, tileId ->
            if (index > 0) {
                Spacer(Modifier.width(spacerWidth))
            }
            key(tileId) {
                val shape =
                    when {
                        displayedTiles.size <= 1 -> MaterialTheme.shapes.extraLarge
                        index == 0 -> leftShape
                        index == displayedTiles.lastIndex -> rightShape
                        else -> middleShape
                    }
                val isTileDragging = draggedTileId == tileId
                val tileScale by
                    animateFloatAsState(
                        targetValue = if (isTileDragging) 1.04f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "libraryTileScale",
                    )
                val tileElevation by
                    animateDpAsState(
                        targetValue = if (isTileDragging) 6.dp else 0.dp,
                        label = "libraryTileElevation",
                    )

                val iconRes: Int
                val labelRes: Int
                val highlighted: Boolean
                val clickAction: () -> Unit
                when (tileId) {
                    app.zeno.browser.ZenoLibraryItemId.HISTORY -> {
                        iconRes = iconsR.drawable.mozac_ic_history_24
                        labelRes = R.string.library_history
                        highlighted = false
                        clickAction = onHistoryMenuClick
                    }
                    app.zeno.browser.ZenoLibraryItemId.BOOKMARKS -> {
                        iconRes = iconsR.drawable.mozac_ic_bookmark_tray_fill_24
                        labelRes = R.string.library_bookmarks
                        highlighted = false
                        clickAction = onBookmarksMenuClick
                    }
                    app.zeno.browser.ZenoLibraryItemId.DOWNLOADS -> {
                        iconRes = iconsR.drawable.mozac_ic_download_24
                        labelRes = R.string.library_downloads
                        highlighted = isDownloadHighlighted
                        clickAction = onDownloadsMenuClick
                    }
                    app.zeno.browser.ZenoLibraryItemId.PASSWORDS -> {
                        iconRes = iconsR.drawable.mozac_ic_login_24
                        labelRes = R.string.browser_menu_passwords
                        highlighted = false
                        clickAction = onPasswordsMenuClick
                    }
                }

                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .zIndex(if (isTileDragging) 5f else 0f)
                            .onSizeChanged { size -> tileWidths[tileId] = size.width }
                            .graphicsLayer {
                                translationX = if (isTileDragging) tileDragOffsetX else 0f
                                scaleX = tileScale
                                scaleY = tileScale
                                shadowElevation = tileElevation.toPx()
                                this.shape = shape
                                clip = true
                                alpha = if (isTileDragging) 0.96f else 1f
                            }
                            .then(
                                if (isTileDragging) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                        shape = shape,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                ) {
                    LibraryMenuItem(
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        isHighlighted = highlighted,
                        iconRes = iconRes,
                        labelRes = labelRes,
                        shape = shape,
                        index = index,
                        onClick = clickAction,
                    )

                    if (isCustomizing) {
                        Box(
                            modifier =
                                Modifier
                                    .matchParentSize()
                                    .pointerInput(tileId) {
                                        val axisSlopPx = 8.dp.toPx()
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                dragAxis = null
                                                axisAccumX = 0f
                                                axisAccumY = 0f
                                                tileDragOffsetX = 0f
                                                onTileDragStart()
                                            },
                                            onDragCancel = {
                                                if (dragAxis == 1) onSectionDragEnd()
                                                draggedTileId = null
                                                tileDragOffsetX = 0f
                                                dragAxis = null
                                            },
                                            onDragEnd = {
                                                if (dragAxis == 1) onSectionDragEnd()
                                                draggedTileId = null
                                                tileDragOffsetX = 0f
                                                dragAxis = null
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                if (dragAxis == null) {
                                                    axisAccumX += dragAmount.x
                                                    axisAccumY += dragAmount.y
                                                    if (abs(axisAccumX) > axisSlopPx || abs(axisAccumY) > axisSlopPx) {
                                                        if (abs(axisAccumX) >= abs(axisAccumY)) {
                                                            dragAxis = 0
                                                            draggedTileId = tileId
                                                            tileDragOffsetX = axisAccumX
                                                        } else {
                                                            dragAxis = 1
                                                            onSectionDragStart()
                                                            onSectionDrag(axisAccumY)
                                                        }
                                                    }
                                                } else if (dragAxis == 1) {
                                                    onSectionDrag(dragAmount.y)
                                                } else {
                                                    tileDragOffsetX += dragAmount.x
                                                    val currentList = latestDisplayedTiles
                                                    val currentIndex = currentList.indexOf(tileId)
                                                    if (currentIndex != -1) {
                                                        val currentWidth = (tileWidths[tileId] ?: 100).toFloat()
                                                        if (tileDragOffsetX > 0f && currentIndex < currentList.lastIndex) {
                                                            val neighborId = currentList[currentIndex + 1]
                                                            val neighborWidth =
                                                                (tileWidths[neighborId] ?: currentWidth.toInt()).toFloat()
                                                            if (tileDragOffsetX > neighborWidth * 0.5f) {
                                                                onSwapLibraryItems(tileId, neighborId)
                                                                tileDragOffsetX -= (neighborWidth + spacerWidthPx)
                                                            }
                                                        } else if (tileDragOffsetX < 0f && currentIndex > 0) {
                                                            val neighborId = currentList[currentIndex - 1]
                                                            val neighborWidth =
                                                                (tileWidths[neighborId] ?: currentWidth.toInt()).toFloat()
                                                            if (tileDragOffsetX < -neighborWidth * 0.5f) {
                                                                onSwapLibraryItems(tileId, neighborId)
                                                                tileDragOffsetX += (neighborWidth + spacerWidthPx)
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                        )
                                    },
                        )
                    }
                }
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
internal fun Addons(
    accessPoint: MenuAccessPoint,
    availableAddons: List<Addon>,
    webExtensionMenuItems: Map<WebExtensionMenuItem, Addon?>,
    addonInstallationInProgress: Addon?,
    recommendedAddons: List<Addon>,
    onAddonSettingsClick: (Addon) -> Unit,
    onAddonClick: (Addon) -> Unit,
    onInstallAddonClick: (Addon) -> Unit,
    onToggleAddon: (Addon, Boolean) -> Unit = { _, _ -> },
    onManageExtensionsMenuClick: () -> Unit,
    onDiscoverMoreExtensionsMenuClick: () -> Unit,
    onWebExtensionMenuItemClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (availableAddons.isNotEmpty()) {
            InstalledExtensionsToggleList(
                accessPoint = accessPoint,
                availableAddons = availableAddons,
                webExtensionMenuItems = webExtensionMenuItems,
                onAddonClick = { addon, actionItem ->
                    if (accessPoint == MenuAccessPoint.Browser && addon.isEnabled() && actionItem != null) {
                        onWebExtensionMenuItemClick()
                        actionItem.onClick()
                    } else {
                        onAddonSettingsClick(addon)
                    }
                },
                onToggleAddon = onToggleAddon,
            )
        } else if (accessPoint == MenuAccessPoint.Browser && webExtensionMenuItems.isNotEmpty()) {
            WebExtensionMenuItems(
                accessPoint = accessPoint,
                webExtensionMenuItems = webExtensionMenuItems,
                onWebExtensionMenuItemClick = onWebExtensionMenuItemClick,
                onWebExtensionMenuItemSettingsClick = onAddonSettingsClick,
            )
        } else if (recommendedAddons.isNotEmpty()) {
            AddonsMenuItems(
                availableAddons = recommendedAddons,
                addonInstallationInProgress = addonInstallationInProgress,
                onClick = {
                    onWebExtensionMenuItemClick()
                    onAddonClick(it)
                },
                onIconClick = { onInstallAddonClick(it) },
            )
        }

        if (availableAddons.isNotEmpty()) {
            MoreExtensionsMenuItem(
                onManageExtensionsMenuClick,
                stringResource(id = R.string.browser_menu_manage_extensions),
            )
        } else {
            MoreExtensionsMenuItem(
                onDiscoverMoreExtensionsMenuClick,
                stringResource(id = R.string.browser_menu_discover_more_extensions),
            )
        }
    }
}

@Composable
private fun InstalledExtensionsToggleList(
    accessPoint: MenuAccessPoint,
    availableAddons: List<Addon>,
    webExtensionMenuItems: Map<WebExtensionMenuItem, Addon?>,
    onAddonClick: (Addon, WebExtensionMenuItem?) -> Unit,
    onToggleAddon: (Addon, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val activeColor = Color(0xFF2E9E5B)
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val activeLabel = stringResource(id = R.string.zeno_extension_active)
    val inactiveLabel = stringResource(id = R.string.zeno_extension_inactive)

    Column(
        modifier =
            Modifier.padding(top = 2.dp).semantics {
                collectionInfo =
                    CollectionInfo(
                        rowCount = availableAddons.size,
                        columnCount = 1,
                    )
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (addon in availableAddons) {
            val isEnabled = addon.isEnabled()
            val actionItem =
                if (accessPoint == MenuAccessPoint.Browser) {
                    webExtensionMenuItems.entries.firstOrNull { it.value?.id == addon.id }?.key
                } else {
                    null
                }
            val iconPainter =
                actionItem?.icon?.let { BitmapPainter(image = it.asImageBitmap()) }
                    ?: painterResource(id = iconsR.drawable.mozac_ic_extension_fill_24)
            val iconTint =
                if (actionItem?.icon != null) {
                    Color.Unspecified
                } else if (isEnabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    inactiveColor
                }
            val statusColor = if (isEnabled) activeColor else inactiveColor
            val statusText = if (isEnabled) activeLabel else inactiveLabel
            val name = addon.displayName(context)

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(shape = MaterialTheme.shapes.extraSmall)
                        .background(color = MaterialTheme.colorScheme.surfaceBright)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = LocalIndication.current,
                        ) {
                            onAddonClick(addon, actionItem)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyLarge,
                        color =
                            if (isEnabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            maxLines = 1,
                        )
                    }
                }
                Switch(
                    checked = isEnabled,
                    onCheckedChange = { checked -> onToggleAddon(addon, checked) },
                    modifier = Modifier.scale(0.85f),
                )
            }
        }
    }
}

@Composable
private fun AddonsMenuItems(
    availableAddons: List<Addon>,
    addonInstallationInProgress: Addon? = null,
    iconPainter: Painter? = null,
    onClick: (Addon) -> Unit,
    onIconClick: (Addon) -> Unit,
) {
    Column(
        modifier =
            Modifier.padding(top = 2.dp).semantics {
                collectionInfo =
                    CollectionInfo(
                        rowCount = availableAddons.size,
                        columnCount = 1,
                    )
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((index, addon) in availableAddons.withIndex()) {
            val description =
                stringResource(
                    R.string.browser_menu_extension_plus_icon_content_description_2,
                    addon.displayName(LocalContext.current),
                )

            AddonMenuItem(
                addon = addon,
                addonInstallationInProgress = addonInstallationInProgress,
                iconPainter = iconPainter ?: painterResource(id = iconsR.drawable.mozac_ic_plus_24),
                iconDescription = if (iconPainter != null) addon.summary(LocalContext.current) else description,
                showDivider = true,
                index = index,
                onClick = { onClick(addon) },
                onIconClick = { onIconClick(addon) },
            )
        }
    }
}

@Composable
private fun MoreExtensionsMenuItem(
    onClick: () -> Unit,
    label: String,
) {
    Column(
        modifier =
            Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = LocalIndication.current,
                ) {
                    onClick.invoke()
                }
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = label
                }
                .wrapContentSize()
                .clip(shape = MaterialTheme.shapes.extraSmall)
                .background(color = MaterialTheme.colorScheme.surfaceBright)
    ) {
        MenuTextItem(
            label = label,
            iconPainter = painterResource(id = iconsR.drawable.mozac_ic_external_link_24),
            modifier = Modifier.padding(start = 40.dp),
        )
    }
}

@Preview
@Composable
private fun MenuDialogPreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        Column(modifier = Modifier.background(color = MaterialTheme.colorScheme.surface)) {
            MainMenu(
                accessPoint = MenuAccessPoint.Browser,
                account = null,
                accountState = AuthenticationProblem,
                showQuitMenu = true,
                isBottomToolbar = false,
                isExpandedToolbarEnabled = false,
                isSiteLoading = false,
                isExtensionsExpanded = false,
                isMoreMenuExpanded = true,
                isBookmarked = false,
                isDesktopMode = false,
                isPdf = false,
                isReaderViewActive = false,
                isExtensionsProcessDisabled = true,
                isMoreMenuHighlighted = false,
                isAllWebExtensionsDisabled = false,
                canGoBack = true,
                canGoForward = true,
                extensionsMenuItemDescription = "No extensions enabled",
                scrollState = ScrollState(0),
                showBanner = true,
                isDownloadHighlighted = true,
                webExtensionMenuCount = 1,
                showIPProtection = true,
                showPasswords = true,
                ipProtectionMenuState = IPProtectionMenuState(),
                onMoreMenuClick = {},
                onCustomizeReaderViewMenuClick = {},
                onMozillaAccountButtonClick = {},
                onSettingsButtonClick = {},
                onCustomizeHomepageButtonClick = {},
                onBookmarkPageMenuClick = {},
                onEditBookmarkButtonClick = {},
                onSwitchToDesktopSiteMenuClick = {},
                onFindInPageMenuClick = {},
                onBannerClick = {},
                onBannerDismiss = {},
                onExtensionsMenuClick = {},
                onBookmarksMenuClick = {},
                onHistoryMenuClick = {},
                onDownloadsMenuClick = {},
                onPasswordsMenuClick = {},
                onQuitMenuClick = {},
                onBackButtonClick = {},
                onForwardButtonClick = {},
                onRefreshButtonClick = {},
                onStopButtonClick = {},
                onShareButtonClick = {},
                onIPProtectionClick = {},
                onIPProtectionNavigate = {},
                moreSettingsSubmenu = {},
                extensionSubmenu = {},
            )
        }
    }
}

@Suppress("LongMethod")
@Preview
@Composable
private fun MenuDialogPrivatePreview(
    @PreviewParameter(SiteLoadingPreviewParameterProvider::class) state: ThemedValue<Boolean>
) {
    FirefoxTheme(theme = state.theme) {
        Column(modifier = Modifier.background(color = MaterialTheme.colorScheme.surface)) {
            MainMenu(
                accessPoint = MenuAccessPoint.Home,
                account = null,
                accountState = AuthenticationProblem,
                showQuitMenu = true,
                isBottomToolbar = true,
                isExpandedToolbarEnabled = false,
                isSiteLoading = state.value,
                isExtensionsExpanded = true,
                isMoreMenuExpanded = true,
                isBookmarked = false,
                isDesktopMode = false,
                isPdf = false,
                isReaderViewActive = false,
                isExtensionsProcessDisabled = false,
                isMoreMenuHighlighted = false,
                canGoBack = true,
                canGoForward = true,
                isAllWebExtensionsDisabled = false,
                extensionsMenuItemDescription = "No extensions enabled",
                scrollState = ScrollState(0),
                showBanner = true,
                isDownloadHighlighted = true,
                webExtensionMenuCount = 0,
                onMoreMenuClick = {},
                onCustomizeReaderViewMenuClick = {},
                onMozillaAccountButtonClick = {},
                onSettingsButtonClick = {},
                onCustomizeHomepageButtonClick = {},
                onBookmarkPageMenuClick = {},
                onEditBookmarkButtonClick = {},
                onSwitchToDesktopSiteMenuClick = {},
                onFindInPageMenuClick = {},
                onBannerClick = {},
                onBannerDismiss = {},
                onExtensionsMenuClick = {},
                onBookmarksMenuClick = {},
                onHistoryMenuClick = {},
                onDownloadsMenuClick = {},
                onPasswordsMenuClick = {},
                onQuitMenuClick = {},
                onBackButtonClick = {},
                onForwardButtonClick = {},
                onRefreshButtonClick = {},
                onStopButtonClick = {},
                onShareButtonClick = {},
                showIPProtection = false,
                showPasswords = true,
                ipProtectionMenuState = IPProtectionMenuState(),
                onIPProtectionClick = {},
                onIPProtectionNavigate = {},
                moreSettingsSubmenu = {},
                extensionSubmenu = {
                    Addons(
                        accessPoint = MenuAccessPoint.Home,
                        availableAddons = listOf(),
                        webExtensionMenuItems = mapOf(),
                        addonInstallationInProgress = null,
                        recommendedAddons =
                            listOf(
                                Addon(
                                    id = "id",
                                    translatableName = mapOf(Addon.DEFAULT_LOCALE to "name"),
                                    translatableSummary = mapOf(Addon.DEFAULT_LOCALE to "summary"),
                                ),
                                Addon(
                                    id = "id",
                                    translatableName = mapOf(Addon.DEFAULT_LOCALE to "name"),
                                    translatableSummary = mapOf(Addon.DEFAULT_LOCALE to "summary"),
                                ),
                            ),
                        onAddonSettingsClick = {},
                        onAddonClick = {},
                        onInstallAddonClick = {},
                        onManageExtensionsMenuClick = {},
                        onDiscoverMoreExtensionsMenuClick = {},
                        onWebExtensionMenuItemClick = {},
                    )
                },
            )
        }
    }
}

/**
 * A [PreviewParameterProvider] implementation that provides boolean values representing the loading state of a site.
 */
class SiteLoadingPreviewParameterProvider : ThemedValueProvider<Boolean>(sequenceOf(true, false))
