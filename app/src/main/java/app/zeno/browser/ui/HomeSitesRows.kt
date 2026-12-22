/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.findNavController
import kotlinx.coroutines.launch
import mozilla.components.browser.state.action.DownloadAction
import mozilla.components.browser.state.state.content.DownloadState
import mozilla.components.feature.tabgroups.storage.data.TabGroup
import mozilla.components.feature.top.sites.TopSite
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.browsingmode.BrowsingMode
import org.mozilla.fenix.components.appstate.AppAction
import org.mozilla.fenix.compose.Favicon
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.settings.downloads.DownloadLocationManager
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import app.zeno.browser.HomeSiteEntry
import app.zeno.browser.HomeSiteRowKind
import app.zeno.browser.HomeSitesStore
import app.zeno.browser.HomeSitesUiState
import mozilla.components.ui.icons.R as iconsR

/**
 * Renders the Favorites and Frequently Visited rows on the Homepage with the
 * long-press contextual menu for site actions and widget visibility toggles.
 */
@Composable
fun HomeSitesRows(
    frecentTopSites: List<TopSite> = emptyList(),
    onOpenHistory: () -> Unit = {},
    onHideWidget: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(context) {
        HomeSitesStore.ensureLoaded(context)
    }
    val uiState by HomeSitesStore.state.collectAsState()

    var addingForRow by remember { mutableStateOf<HomeSiteRowKind?>(null) }
    var editingTarget by remember { mutableStateOf<Pair<HomeSiteRowKind, HomeSiteEntry>?>(null) }
    var seeAllRow by remember { mutableStateOf<HomeSiteRowKind?>(null) }

    val mergedFrequentlyVisited =
        remember(uiState.frequentlyVisited, uiState.hiddenFrecentUrls, frecentTopSites) {
            val existingUrls = uiState.frequentlyVisited.map { normalizeHostUrl(it.url) }.toSet()
            val extraFrecent =
                frecentTopSites
                    .filterIsInstance<TopSite.Frecent>()
                    .filter { site ->
                        val norm = normalizeHostUrl(site.url)
                        norm !in existingUrls && site.url !in uiState.hiddenFrecentUrls
                    }
                    .map { site ->
                        HomeSiteEntry(
                            id = "frecent_${site.id ?: site.url}",
                            title = site.title?.takeIf { it.isNotBlank() } ?: site.url,
                            url = site.url,
                            isFromHistory = true,
                        )
                    }
            uiState.frequentlyVisited + extraFrecent
        }

    fun navigateToBrowser() {
        runCatching {
            view.findNavController().navigate(R.id.browserFragment)
        }
    }

    fun openUrl(url: String, newTab: Boolean, private: Boolean) {
        runCatching {
            val components = context.components
            if (private) {
                components.appStore.dispatch(AppAction.BrowsingModeManagerModeChanged(BrowsingMode.Private))
            }
            components.useCases.fenixBrowserUseCases.loadUrlOrSearch(
                searchTermOrURL = url,
                newTab = newTab,
                private = private,
            )
            navigateToBrowser()
        }
    }

    fun openInNewTabInGroup(entry: HomeSiteEntry) {
        scope.launch {
            runCatching {
                val components = context.components
                val tabId =
                    components.useCases.tabsUseCases.addTab(
                        url = entry.url,
                        selectTab = true,
                        startLoading = true,
                    )
                val tabGroup =
                    TabGroup(
                        title = entry.title,
                        theme = TabGroupTheme.default.name,
                        lastModified = System.currentTimeMillis(),
                        tabIds = listOf(tabId),
                    )
                components.core.tabGroupRepository.createTabGroupWithTabs(tabGroup = tabGroup)
                navigateToBrowser()
            }
        }
    }

    fun downloadLink(entry: HomeSiteEntry) {
        runCatching {
            val components = context.components
            val safeName = entry.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "page" }
            val download =
                DownloadState(
                    url = entry.url,
                    fileName = "$safeName.html",
                    contentType = "text/html",
                    directoryPath =
                        DownloadLocationManager(
                            components.settings,
                            context.contentResolver,
                        ).defaultLocation,
                    private = false,
                )
            components.core.store.dispatch(DownloadAction.AddDownloadAction(download))
            Toast.makeText(
                context,
                context.getString(R.string.zeno_home_download_started, entry.title),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun hideWidget() {
        runCatching {
            context.components.settings.showTopSitesFeature = false
        }
        Toast.makeText(
            context,
            context.getString(R.string.zeno_home_widget_hidden_toast),
            Toast.LENGTH_SHORT,
        ).show()
        onHideWidget()
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (uiState.showFavorites) {
            HomeSitesSectionCard(
                kind = HomeSiteRowKind.Favorites,
                title = stringResource(R.string.zeno_home_favorites),
                iconRes = R.drawable.zeno_zen_star,
                items = uiState.favorites,
                uiState = uiState,
                onSeeAll = { seeAllRow = HomeSiteRowKind.Favorites },
                onSiteClick = { entry -> openUrl(entry.url, newTab = false, private = false) },
                onAddClick = { addingForRow = HomeSiteRowKind.Favorites },
                onMenuAddSite = { addingForRow = HomeSiteRowKind.Favorites },
                onOpenNewTab = { entry -> openUrl(entry.url, newTab = true, private = false) },
                onOpenNewTabInGroup = ::openInNewTabInGroup,
                onOpenPrivateTab = { entry -> openUrl(entry.url, newTab = true, private = true) },
                onDownloadLink = ::downloadLink,
                onEditSite = { entry -> editingTarget = HomeSiteRowKind.Favorites to entry },
                onUnpinSite = { entry -> HomeSitesStore.unpinSite(context, HomeSiteRowKind.Favorites, entry) },
                onToggleFrequentlyVisited = { HomeSitesStore.toggleShowFrequentlyVisited(context) },
                onToggleFavorites = { HomeSitesStore.toggleShowFavorites(context) },
                onHideWidget = ::hideWidget,
            )
        }

        if (uiState.showFrequentlyVisited) {
            HomeSitesSectionCard(
                kind = HomeSiteRowKind.FrequentlyVisited,
                title = stringResource(R.string.zeno_home_frequently_visited),
                iconRes = iconsR.drawable.mozac_ic_history_24,
                items = mergedFrequentlyVisited,
                uiState = uiState,
                onSeeAll = { seeAllRow = HomeSiteRowKind.FrequentlyVisited },
                onSiteClick = { entry -> openUrl(entry.url, newTab = false, private = false) },
                onAddClick = { addingForRow = HomeSiteRowKind.FrequentlyVisited },
                onMenuAddSite = { addingForRow = HomeSiteRowKind.FrequentlyVisited },
                onOpenNewTab = { entry -> openUrl(entry.url, newTab = true, private = false) },
                onOpenNewTabInGroup = ::openInNewTabInGroup,
                onOpenPrivateTab = { entry -> openUrl(entry.url, newTab = true, private = true) },
                onDownloadLink = ::downloadLink,
                onEditSite = { entry -> editingTarget = HomeSiteRowKind.FrequentlyVisited to entry },
                onUnpinSite = { entry -> HomeSitesStore.unpinSite(context, HomeSiteRowKind.FrequentlyVisited, entry) },
                onToggleFrequentlyVisited = { HomeSitesStore.toggleShowFrequentlyVisited(context) },
                onToggleFavorites = { HomeSitesStore.toggleShowFavorites(context) },
                onHideWidget = ::hideWidget,
            )
        }

        if (!uiState.showFavorites && !uiState.showFrequentlyVisited) {
            Row(
                modifier =
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(CircleShape)
                        .background(if (isSystemInDarkTheme()) Color(0xFF181818) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                        .clickable { HomeSitesStore.setBothRowsVisible(context) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.zeno_home_restore_rows),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    addingForRow?.let { rowKind ->
        SiteEntryDialog(
            title =
                stringResource(
                    if (rowKind == HomeSiteRowKind.Favorites) R.string.zeno_home_add_favorite else R.string.zeno_home_add_site,
                ),
            confirmLabel = stringResource(R.string.zeno_home_add),
            initialTitle = "",
            initialUrl = "",
            onDismiss = { addingForRow = null },
            onConfirm = { title, url ->
                HomeSitesStore.addSite(context, rowKind, title, url)
                addingForRow = null
            },
        )
    }

    editingTarget?.let { (rowKind, entry) ->
        SiteEntryDialog(
            title =
                stringResource(
                    if (rowKind == HomeSiteRowKind.Favorites) R.string.zeno_home_menu_edit_favorite else R.string.zeno_home_menu_edit_site,
                ),
            confirmLabel = stringResource(R.string.top_sites_edit_dialog_save),
            initialTitle = entry.title,
            initialUrl = entry.url,
            onDismiss = { editingTarget = null },
            onConfirm = { title, url ->
                HomeSitesStore.editSite(context, rowKind, entry, title, url)
                editingTarget = null
            },
        )
    }

    seeAllRow?.let { rowKind ->
        val list = if (rowKind == HomeSiteRowKind.Favorites) uiState.favorites else mergedFrequentlyVisited
        val titleRes = if (rowKind == HomeSiteRowKind.Favorites) R.string.zeno_home_favorites else R.string.zeno_home_frequently_visited
        SeeAllSitesDialog(
            title = stringResource(titleRes),
            items = list,
            showHistoryButton = rowKind == HomeSiteRowKind.FrequentlyVisited,
            onOpenHistory = {
                seeAllRow = null
                onOpenHistory()
            },
            onSiteClick = { entry ->
                seeAllRow = null
                openUrl(entry.url, newTab = false, private = false)
            },
            onAddClick = {
                seeAllRow = null
                addingForRow = rowKind
            },
            onDismiss = { seeAllRow = null },
        )
    }
}

@Composable
private fun HomeSitesSectionCard(
    kind: HomeSiteRowKind,
    title: String,
    iconRes: Int,
    items: List<HomeSiteEntry>,
    uiState: HomeSitesUiState,
    onSeeAll: () -> Unit,
    onSiteClick: (HomeSiteEntry) -> Unit,
    onAddClick: () -> Unit,
    onMenuAddSite: () -> Unit,
    onOpenNewTab: (HomeSiteEntry) -> Unit,
    onOpenNewTabInGroup: (HomeSiteEntry) -> Unit,
    onOpenPrivateTab: (HomeSiteEntry) -> Unit,
    onDownloadLink: (HomeSiteEntry) -> Unit,
    onEditSite: (HomeSiteEntry) -> Unit,
    onUnpinSite: (HomeSiteEntry) -> Unit,
    onToggleFrequentlyVisited: () -> Unit,
    onToggleFavorites: () -> Unit,
    onHideWidget: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val cardFill = if (dark) Color(0xFF0E0E0E) else Color.Black.copy(alpha = 0.045f)
    val cardBorder = if (dark) Color(0xFF242426) else Color.Black.copy(alpha = 0.07f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Row(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onSeeAll)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.zeno_home_see_all),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_chevron_right_24),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardFill)
                    .border(1.dp, cardBorder, RoundedCornerShape(22.dp))
                    .padding(horizontal = 8.dp, vertical = 14.dp),
        ) {
            val slotWidth = (maxWidth / 5).coerceAtLeast(60.dp)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.Top,
            ) {
                items.forEach { entry ->
                    HomeSiteTile(
                        kind = kind,
                        entry = entry,
                        width = slotWidth,
                        uiState = uiState,
                        onClick = { onSiteClick(entry) },
                        onMenuAddSite = onMenuAddSite,
                        onOpenNewTab = { onOpenNewTab(entry) },
                        onOpenNewTabInGroup = { onOpenNewTabInGroup(entry) },
                        onOpenPrivateTab = { onOpenPrivateTab(entry) },
                        onDownloadLink = { onDownloadLink(entry) },
                        onEditSite = { onEditSite(entry) },
                        onUnpinSite = { onUnpinSite(entry) },
                        onToggleFrequentlyVisited = onToggleFrequentlyVisited,
                        onToggleFavorites = onToggleFavorites,
                        onHideWidget = onHideWidget,
                    )
                }
                AddSiteTile(
                    width = slotWidth,
                    onClick = onAddClick,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeSiteTile(
    kind: HomeSiteRowKind,
    entry: HomeSiteEntry,
    width: Dp,
    uiState: HomeSitesUiState,
    onClick: () -> Unit,
    onMenuAddSite: () -> Unit,
    onOpenNewTab: () -> Unit,
    onOpenNewTabInGroup: () -> Unit,
    onOpenPrivateTab: () -> Unit,
    onDownloadLink: () -> Unit,
    onEditSite: () -> Unit,
    onUnpinSite: () -> Unit,
    onToggleFrequentlyVisited: () -> Unit,
    onToggleFavorites: () -> Unit,
    onHideWidget: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.width(width), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuExpanded = true
                        },
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HomeSiteCircleBadge(entry = entry)
            Spacer(Modifier.height(7.dp))
            Text(
                text = entry.title,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }

        SiteLongPressMenu(
            expanded = menuExpanded,
            kind = kind,
            uiState = uiState,
            onDismiss = { menuExpanded = false },
            onAddSite = {
                menuExpanded = false
                onMenuAddSite()
            },
            onOpenNewTab = {
                menuExpanded = false
                onOpenNewTab()
            },
            onOpenNewTabInGroup = {
                menuExpanded = false
                onOpenNewTabInGroup()
            },
            onOpenPrivateTab = {
                menuExpanded = false
                onOpenPrivateTab()
            },
            onDownloadLink = {
                menuExpanded = false
                onDownloadLink()
            },
            onEdit = {
                menuExpanded = false
                onEditSite()
            },
            onUnpin = {
                menuExpanded = false
                onUnpinSite()
            },
            onToggleFrequentlyVisited = {
                menuExpanded = false
                onToggleFrequentlyVisited()
            },
            onToggleFavorites = {
                menuExpanded = false
                onToggleFavorites()
            },
            onHideWidget = {
                menuExpanded = false
                onHideWidget()
            },
        )
    }
}

@Composable
private fun AddSiteTile(
    width: Dp,
    onClick: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val circleBg = if (dark) Color(0xFF1C1C1E) else Color.Black.copy(alpha = 0.07f)

    Column(
        modifier =
            Modifier
                .width(width)
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(circleBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                contentDescription = stringResource(R.string.zeno_home_add),
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = stringResource(R.string.zeno_home_add),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HomeSiteCircleBadge(entry: HomeSiteEntry) {
    val dark = isSystemInDarkTheme()
    val circleBg = if (dark) Color(0xFF1A1B20) else Color.White.copy(alpha = 0.9f)
    val brandIconRes = remember(entry.url) { brandDrawableForUrl(entry.url) }

    Box(
        modifier =
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(circleBg),
        contentAlignment = Alignment.Center,
    ) {
        if (brandIconRes != null) {
            val isMonochromeWhite =
                brandIconRes == R.drawable.zeno_brand_wikipedia ||
                    brandIconRes == R.drawable.zeno_brand_chatgpt ||
                    brandIconRes == R.drawable.zeno_zen_logo_github
            Icon(
                painter = painterResource(brandIconRes),
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                tint = if (isMonochromeWhite) MaterialTheme.colorScheme.onSurface else Color.Unspecified,
            )
        } else {
            Favicon(
                url = entry.url,
                size = 26.dp,
            )
        }
    }
}

@Composable
private fun SiteLongPressMenu(
    expanded: Boolean,
    kind: HomeSiteRowKind,
    uiState: HomeSitesUiState,
    onDismiss: () -> Unit,
    onAddSite: () -> Unit,
    onOpenNewTab: () -> Unit,
    onOpenNewTabInGroup: () -> Unit,
    onOpenPrivateTab: () -> Unit,
    onDownloadLink: () -> Unit,
    onEdit: () -> Unit,
    onUnpin: () -> Unit,
    onToggleFrequentlyVisited: () -> Unit,
    onToggleFavorites: () -> Unit,
    onHideWidget: () -> Unit,
) {
    MaterialTheme(shapes = MaterialTheme.shapes.copy(medium = RoundedCornerShape(18.dp))) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier.width(260.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            SiteMenuActionRow(iconsR.drawable.mozac_ic_plus_24, R.string.zeno_home_menu_add_site, onAddSite)
            SiteMenuActionRow(iconsR.drawable.mozac_ic_tab_24, R.string.zeno_home_menu_open_new_tab, onOpenNewTab)
            SiteMenuActionRow(iconsR.drawable.mozac_ic_tab_group_24, R.string.zeno_home_menu_open_new_tab_group, onOpenNewTabInGroup)
            SiteMenuActionRow(iconsR.drawable.mozac_ic_private_mode_fill_24, R.string.zeno_home_menu_open_private_tab, onOpenPrivateTab)
            SiteMenuActionRow(iconsR.drawable.mozac_ic_download_24, R.string.zeno_home_menu_download_link, onDownloadLink)
            SiteMenuActionRow(
                iconsR.drawable.mozac_ic_edit_24,
                if (kind == HomeSiteRowKind.Favorites) R.string.zeno_home_menu_edit_favorite else R.string.zeno_home_menu_edit_site,
                onEdit,
            )
            SiteMenuActionRow(iconsR.drawable.mozac_ic_pin_slash_24, R.string.zeno_home_menu_unpin, onUnpin)

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            SiteMenuToggleRow(
                iconRes = iconsR.drawable.mozac_ic_history_24,
                labelRes = R.string.zeno_home_menu_show_frequently_visited,
                checked = uiState.showFrequentlyVisited,
                onClick = onToggleFrequentlyVisited,
            )
            SiteMenuToggleRow(
                iconRes = R.drawable.zeno_zen_star,
                labelRes = R.string.zeno_home_menu_show_favorites,
                checked = uiState.showFavorites,
                onClick = onToggleFavorites,
            )
            SiteMenuActionRow(iconsR.drawable.mozac_ic_eye_slash_24, R.string.zeno_home_menu_hide_widget, onHideWidget)
        }
    }
}

@Composable
private fun SiteMenuActionRow(
    iconRes: Int,
    labelRes: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        leadingIcon = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        text = {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun SiteMenuToggleRow(
    iconRes: Int,
    labelRes: Int,
    checked: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        leadingIcon = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        text = {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        trailingIcon =
            if (checked) {
                {
                    Box(
                        modifier =
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.surface,
                        )
                    }
                }
            } else {
                null
            },
        onClick = onClick,
    )
}

@Composable
private fun SiteEntryDialog(
    title: String,
    confirmLabel: String,
    initialTitle: String,
    initialUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, url: String) -> Unit,
) {
    var name by remember(initialTitle) { mutableStateOf(initialTitle) }
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.zeno_home_site_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.zeno_home_site_url_hint)) },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, url) },
                enabled = url.isNotBlank(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.zeno_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeeAllSitesDialog(
    title: String,
    items: List<HomeSiteEntry>,
    showHistoryButton: Boolean,
    onOpenHistory: () -> Unit,
    onSiteClick: (HomeSiteEntry) -> Unit,
    onAddClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items.forEach { entry ->
                        Column(
                            modifier =
                                Modifier
                                    .width(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSiteClick(entry) }
                                    .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            HomeSiteCircleBadge(entry)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    AddSiteTile(width = 64.dp, onClick = onAddClick)
                }
            }
        },
        dismissButton =
            if (showHistoryButton) {
                {
                    TextButton(onClick = onOpenHistory) {
                        Text(stringResource(R.string.library_history))
                    }
                }
            } else {
                null
            },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.zeno_updates_dismiss))
            }
        },
    )
}

internal fun brandDrawableForUrl(url: String): Int? {
    val host =
        runCatching { Uri.parse(url).host.orEmpty().lowercase() }
            .getOrDefault(url.lowercase())
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("open.")
    return when {
        host == "google.com" || host.startsWith("google.") -> R.drawable.ic_google_g
        host == "youtube.com" || host == "youtu.be" -> R.drawable.zeno_brand_youtube
        host == "github.com" -> R.drawable.zeno_zen_logo_github
        host == "reddit.com" || host.endsWith(".reddit.com") -> R.drawable.zeno_brand_reddit
        host == "wikipedia.org" || host.endsWith(".wikipedia.org") -> R.drawable.zeno_brand_wikipedia
        host == "discord.com" || host == "discord.gg" -> R.drawable.zeno_brand_discord
        host == "spotify.com" -> R.drawable.zeno_brand_spotify
        host == "chatgpt.com" || host == "chat.openai.com" -> R.drawable.zeno_brand_chatgpt
        host == "notion.so" || host == "notion.site" -> R.drawable.zeno_brand_notion
        host == "figma.com" -> R.drawable.zeno_brand_figma
        host == "slack.com" || host == "app.slack.com" -> R.drawable.zeno_brand_slack
        host == "calendar.google.com" -> R.drawable.zeno_brand_calendar
        host == "obsidian.md" -> R.drawable.zeno_brand_obsidian
        else -> null
    }
}

private fun normalizeHostUrl(url: String): String =
    runCatching { Uri.parse(url).host.orEmpty().lowercase().removePrefix("www.") }
        .getOrDefault(url.lowercase())
