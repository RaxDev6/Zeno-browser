/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.findNavController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zeno.browser.AnimationLevel
import app.zeno.browser.PreferencesSidebarModeStore
import app.zeno.browser.ZenoFavoriteSite
import app.zeno.browser.ZenoHomeSitesStore
import app.zeno.browser.ZenoHomeWidget
import app.zeno.browser.ZenoProfiles
import app.zeno.browser.ZenoTour
import app.zeno.browser.theme.ZenoMotion
import app.zeno.browser.news.GoogleNewsArticleCard
import app.zeno.browser.news.GoogleNewsEmptyCard
import app.zeno.browser.news.GoogleNewsErrorCard
import app.zeno.browser.news.GoogleNewsFeedHeader
import app.zeno.browser.news.GoogleNewsFeedState
import app.zeno.browser.news.GoogleNewsInterest
import app.zeno.browser.news.GoogleNewsLoadingCard
import app.zeno.browser.news.GoogleNewsPersonalizationDialog
import app.zeno.browser.news.GoogleNewsRepository
import app.zeno.browser.news.NewsProviderRegistry
import app.zeno.browser.news.ZenoNewsScreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.concept.storage.FrecencyThresholdOption
import mozilla.components.feature.tabgroups.storage.data.TabGroup
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.browsingmode.BrowsingMode
import org.mozilla.fenix.compose.Favicon
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import org.mozilla.fenix.widget.VoiceSearchActivity

private data class HomeShortcutUi(
    val id: String?,
    val title: String,
    val url: String,
    val isFavorite: Boolean,
)

private sealed interface SiteEditorState {
    data object Closed : SiteEditorState

    data class Add(
        val initialTitle: String = "",
        val initialUrl: String = "",
    ) : SiteEditorState

    data class Edit(
        val favorite: ZenoFavoriteSite,
    ) : SiteEditorState
}

/**
 * Minimal, serene Zen Desktop-inspired homepage: clock, Zeno mark, search/URL pill,
 * Favorites (first), and Frequently Visited (below) with independent show/hide toggles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZenMinimalHomepage(
    onSearchClicked: () -> Unit,
    onPrivateModeClicked: (BrowsingMode) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenUrlInNewTab: (url: String, private: Boolean) -> Unit = { url, private ->
        onOpenUrl(url)
    },
    onBookmarksClicked: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val settings = remember(context) { context.components.settings }
    var selectedWidgets by remember { mutableStateOf(ZenoHomeWidget.fromIds(settings.zenoHomeWidgets)) }
    var googleNewsEnabled by remember { mutableStateOf(settings.zenoGoogleNewsEnabled) }
    var googleNewsFeedVisible by remember { mutableStateOf(settings.zenoGoogleNewsFeedVisible) }
    var activeProviderId by remember { mutableStateOf(NewsProviderRegistry.getActiveProviderId(context)) }
    var availableProviders by remember { mutableStateOf(NewsProviderRegistry.allProviders(context)) }
    val activeProvider = remember(activeProviderId, availableProviders) {
        availableProviders.firstOrNull { it.id == activeProviderId } ?: availableProviders.first()
    }
    var selectedNewsTopicIds by remember { mutableStateOf(GoogleNewsRepository.getSelectedTopicIds(context)) }
    val selectedNewsInterests = remember(selectedNewsTopicIds) {
        selectedNewsTopicIds.map { GoogleNewsInterest.fromToken(it) }.distinctBy { it.id }
    }
    var activeNewsFilterId by remember { mutableStateOf<String?>(null) }
    var newsFeedState by remember { mutableStateOf<GoogleNewsFeedState>(GoogleNewsFeedState.Idle) }
    var newsRefreshTrigger by remember { mutableIntStateOf(0) }
    var newsForceRefresh by remember { mutableStateOf(false) }
    var showNewsSetupDialog by remember { mutableStateOf(false) }
    var showNewsEditTopicsDialog by remember { mutableStateOf(false) }

    var showNewsScreen by remember { mutableStateOf(false) }

    val isNewsShown = showNewsScreen

    DisposableEffect(lifecycleOwner, settings) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                selectedWidgets = ZenoHomeWidget.fromIds(settings.zenoHomeWidgets)
                googleNewsEnabled = settings.zenoGoogleNewsEnabled
                googleNewsFeedVisible = settings.zenoGoogleNewsFeedVisible
                availableProviders = NewsProviderRegistry.allProviders(context)
                activeProviderId = NewsProviderRegistry.getActiveProviderId(context)
                val updatedTopics = GoogleNewsRepository.getSelectedTopicIds(context)
                if (updatedTopics != selectedNewsTopicIds) {
                    selectedNewsTopicIds = updatedTopics
                    if (activeNewsFilterId != null && updatedTopics.none { it.equals(activeNewsFilterId, ignoreCase = true) }) {
                        activeNewsFilterId = null
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // News feed is hosted on its own dedicated screen (ZenoNewsScreen) instead of the homepage.
    if (showNewsScreen) {
        ZenoNewsScreen(
            onBack = { showNewsScreen = false },
            onOpenArticle = onOpenUrl,
            modifier = modifier,
        )
        return
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ZenoHomeSitesStore.ensureLoaded(context)
        }
    }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val timeText = remember(nowMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMillis))
    }
    val dateText = remember(nowMillis) {
        SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(Date(nowMillis))
    }

    val favorites by ZenoHomeSitesStore.favorites.collectAsState()
    val frequentVisitEntries by ZenoHomeSitesStore.frequentVisits.collectAsState()
    var showFavorites by remember { mutableStateOf(settings.showHomeFavorites) }
    var showFrequentlyVisited by remember { mutableStateOf(settings.showHomeFrequentlyVisited) }
    val frequentSites =
        remember(frequentVisitEntries, showFrequentlyVisited) {
            if (!showFrequentlyVisited) {
                emptyList()
            } else {
                frequentVisitEntries.map { entry ->
                    HomeShortcutUi(
                        id = null,
                        title = entry.title.ifBlank { ZenoHomeSitesStore.hostLabel(entry.url) },
                        url = entry.url,
                        isFavorite = false,
                    )
                }
            }
        }
    var editorState by remember { mutableStateOf<SiteEditorState>(SiteEditorState.Closed) }

    val activeWorkspaceId by ZenoProfiles.activeWorkspaceIdFlow.collectAsState()
    val allWorkspaces by ZenoProfiles.workspacesFlow.collectAsState()
    LaunchedEffect(context) { ZenoProfiles.ensureLoaded(context) }
    val activeProfile =
        remember(allWorkspaces, activeWorkspaceId) {
            allWorkspaces.firstOrNull { it.id == activeWorkspaceId } ?: ZenoProfiles.activeProfile(context)
        }
    val colors = MaterialTheme.colorScheme
    val isDark = colors.onSurface.luminance() > 0.5f

    // Staggered entrance right after first-installation setup completes or when opening a new tab.
    // Skips immediately when animations are off or reduced by system settings.
    val shouldAnimateFirstHome =
        remember(context) {
            val modeStore = PreferencesSidebarModeStore.get(context)
            val effectiveLevel = effectiveAnimationLevel(context, modeStore.animations.value)
            val firstSetup = ZenoTour.consumeJustCompletedSetup(context)
            val newTab = ZenoAnimations.consumeNewTabOpened()
            (firstSetup || newTab) && effectiveLevel == AnimationLevel.Full
        }
    val headerEntrance = remember { Animatable(if (shouldAnimateFirstHome) 0f else 1f) }
    val heroEntrance = remember { Animatable(if (shouldAnimateFirstHome) 0f else 1f) }
    val searchEntrance = remember { Animatable(if (shouldAnimateFirstHome) 0f else 1f) }
    val sitesEntrance = remember { Animatable(if (shouldAnimateFirstHome) 0f else 1f) }
    LaunchedEffect(shouldAnimateFirstHome) {
        if (shouldAnimateFirstHome) {
            launch { headerEntrance.animateTo(1f, tween(220, delayMillis = 0, easing = ZenoMotion.EaseOutStrong)) }
            launch { heroEntrance.animateTo(1f, tween(260, delayMillis = 45, easing = ZenoMotion.EaseOutStrong)) }
            launch { searchEntrance.animateTo(1f, tween(260, delayMillis = 90, easing = ZenoMotion.EaseOutStrong)) }
            launch { sitesEntrance.animateTo(1f, tween(280, delayMillis = 140, easing = ZenoMotion.EaseOutStrong)) }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "homepage_core") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = headerEntrance.value
                                translationY = (1f - headerEntrance.value) * 14f
                            },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (googleNewsEnabled) {
                        Surface(
                            shape = CircleShape,
                            color = if (isDark) Color(0xFF121212) else colors.surfaceContainerHigh.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF262628) else colors.outlineVariant.copy(alpha = 0.4f)),
                            modifier =
                                Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        if (!settings.zenoGoogleNewsSetupCompleted) {
                                            showNewsSetupDialog = true
                                        } else {
                                            showNewsScreen = true
                                        }
                                    },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.zeno_ic_news_24),
                                    contentDescription = stringResource(R.string.zeno_google_news_title),
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.zeno_google_news_title),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.size(1.dp))
                    }
                    IconButton(onClick = { onPrivateModeClicked(BrowsingMode.Private) }) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_private_mode_fill_24),
                            contentDescription = stringResource(R.string.zeno_switch_to_private),
                            tint = colors.onSurface,
                        )
                    }
                }

        Spacer(Modifier.height(4.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier.graphicsLayer {
                    alpha = heroEntrance.value
                    translationY = (1f - heroEntrance.value) * 18f
                },
        ) {
            Image(
                painter = painterResource(R.drawable.ic_wordmark_logo),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(12.dp))

            Text(
                text = timeText,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1).sp,
                ),
                color = colors.onSurface,
            )
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(24.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = searchEntrance.value
                        translationY = (1f - searchEntrance.value) * 20f
                    },
        ) {
            // Homepage widgets (Google Search bar replaces the legacy AI Mode pill)
            val hasGoogleSearchWidget = ZenoHomeWidget.GOOGLE_SEARCH in selectedWidgets
            val pillWidgets = selectedWidgets.filterNot { it == ZenoHomeWidget.GOOGLE_SEARCH }

            if (hasGoogleSearchWidget) {
            val canUseVoice = remember(context) {
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .resolveActivity(context.packageManager) != null
            }
            GoogleSearchWidgetBar(
                isDark = isDark,
                canUseVoice = canUseVoice,
                onGoogleLogoClicked = { onOpenUrl(ZenoHomeWidget.GOOGLE_HOMEPAGE_URL) },
                onSearchClicked = onSearchClicked,
                onAiModeClicked = { onOpenUrl(ZenoHomeWidget.GOOGLE_AI_MODE_URL) },
                onVoiceSearchClicked = { launchVoiceSearch(context) },
                onLensClicked = { launchGoogleLens(context) },
            )
            if (pillWidgets.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
            }
        }

        if (pillWidgets.isNotEmpty()) {
            Row(
                modifier =
                    Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pillWidgets.forEach { widget ->
                    Surface(
                        modifier =
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(28.dp))
                                .clickable {
                                    handleHomeWidgetClick(
                                        widget = widget,
                                        view = view,
                                        onSearchClicked = onSearchClicked,
                                        onPrivateModeClicked = onPrivateModeClicked,
                                        onBookmarksClicked = onBookmarksClicked,
                                    )
                                },
                        shape = RoundedCornerShape(28.dp),
                        color = if (isDark) Color(0xFF121212) else colors.surfaceContainerHigh,
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF262628) else colors.outlineVariant.copy(alpha = 0.6f)),
                        tonalElevation = if (isDark) 0.dp else 2.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(widget.iconRes),
                                contentDescription = null,
                                tint = colors.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(widget.titleRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (activeProfile.id != app.zeno.browser.ZenoProfile.DEFAULT_ID) {
            val wsAccent = ZenoProfiles.accentColorOf(activeProfile.effectiveAccentKey)
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = CircleShape,
                color = wsAccent.copy(alpha = 0.14f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(ZenoProfiles.iconResFor(activeProfile)),
                        contentDescription = null,
                        tint = wsAccent,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = activeProfile.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = wsAccent,
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        }

        // 1. Favorites Section (always FIRST)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = sitesEntrance.value
                        translationY = (1f - sitesEntrance.value) * 24f
                    },
        ) {
        AnimatedVisibility(
            visible = showFavorites,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            val favoriteShortcuts =
                remember(favorites) {
                    favorites.map { fav ->
                        HomeShortcutUi(
                            id = fav.id,
                            title = fav.title,
                            url = fav.url,
                            isFavorite = true,
                        )
                    }
                }
            HomeSitesSectionCard(
                title = stringResource(R.string.zeno_home_favorites),
                sites = favoriteShortcuts,
                showAddButton = true,
                emptyMessage = null,
                onHideSection = {
                    showFavorites = false
                    settings.showHomeFavorites = false
                },
                onAddClicked = { editorState = SiteEditorState.Add() },
                onOpenSite = onOpenUrl,
                onOpenNewTab = { url -> onOpenUrlInNewTab(url, false) },
                onOpenNewTabGroup = { site ->
                    scope.launch {
                        val tabId =
                            context.components.useCases.tabsUseCases.addTab(
                                url = site.url,
                                selectTab = true,
                                private = false,
                            )
                        val group =
                            TabGroup(
                                title = site.title,
                                theme = TabGroupTheme.entries.first().name,
                                closed = false,
                                lastModified = System.currentTimeMillis(),
                                tabIds = listOf(tabId),
                            )
                        context.components.core.tabGroupRepository.createTabGroupWithTabs(group)
                        runCatching { view.findNavController().navigate(R.id.action_global_browser) }
                    }
                },
                onOpenPrivateTab = { url ->
                    onPrivateModeClicked(BrowsingMode.Private)
                    onOpenUrlInNewTab(url, true)
                },
                onEditFavorite = { site ->
                    val fav = favorites.firstOrNull { it.id == site.id }
                    if (fav != null) editorState = SiteEditorState.Edit(fav)
                },
                onRemoveSite = { site ->
                    site.id?.let { ZenoHomeSitesStore.removeFavorite(context, it) }
                },
            )
        }

        if (showFavorites && showFrequentlyVisited) {
            Spacer(Modifier.height(14.dp))
        }

        // 2. Frequently Visited Section (always BELOW Favorites)
        AnimatedVisibility(
            visible = showFrequentlyVisited,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            HomeSitesSectionCard(
                title = stringResource(R.string.zeno_home_frequently_visited),
                sites = frequentSites,
                showAddButton = false,
                emptyMessage = stringResource(R.string.zeno_home_frequently_visited_empty),
                onHideSection = {
                    showFrequentlyVisited = false
                    settings.showHomeFrequentlyVisited = false
                },
                onAddClicked = { site ->
                    editorState =
                        SiteEditorState.Add(
                            initialTitle = site?.title.orEmpty(),
                            initialUrl = site?.url.orEmpty(),
                        )
                },
                onOpenSite = onOpenUrl,
                onOpenNewTab = { url -> onOpenUrlInNewTab(url, false) },
                onOpenNewTabGroup = { site ->
                    scope.launch {
                        val tabId =
                            context.components.useCases.tabsUseCases.addTab(
                                url = site.url,
                                selectTab = true,
                                private = false,
                            )
                        val group =
                            TabGroup(
                                title = site.title,
                                theme = TabGroupTheme.entries.first().name,
                                closed = false,
                                lastModified = System.currentTimeMillis(),
                                tabIds = listOf(tabId),
                            )
                        context.components.core.tabGroupRepository.createTabGroupWithTabs(group)
                        runCatching { view.findNavController().navigate(R.id.action_global_browser) }
                    }
                },
                onOpenPrivateTab = { url ->
                    onPrivateModeClicked(BrowsingMode.Private)
                    onOpenUrlInNewTab(url, true)
                },
                onEditFavorite = {},
                onRemoveSite = { site ->
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.components.core.historyStorage.deleteVisitsFor(site.url)
                            }
                            ZenoHomeSitesStore.hideFrequentUrl(context, site.url)
                        }
                    }
                },
            )
        }

        // Quick restore chips when either section is hidden
        if (!showFavorites || !showFrequentlyVisited) {
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!showFavorites) {
                    SectionRestoreChip(
                        label = "${stringResource(R.string.zeno_home_show_section)} ${stringResource(R.string.zeno_home_favorites)}",
                        onClick = {
                            showFavorites = true
                            settings.showHomeFavorites = true
                        },
                    )
                }
                if (!showFrequentlyVisited) {
                    SectionRestoreChip(
                        label = "${stringResource(R.string.zeno_home_show_section)} ${stringResource(R.string.zeno_home_frequently_visited)}",
                        onClick = {
                            showFrequentlyVisited = true
                            settings.showHomeFrequentlyVisited = true
                        },
                    )
                }
            }
        }

                Spacer(Modifier.height(24.dp))
            }
            }
        }
    }

    if (showNewsSetupDialog) {
        val initialLangs = GoogleNewsRepository.getSelectedLanguages(context)
        GoogleNewsPersonalizationDialog(
            initialSelectedIds = selectedNewsTopicIds,
            initialSelectedLanguages = initialLangs,
            initialSelectedProviderIds = GoogleNewsRepository.getSelectedProviderIds(context, initialLangs),
            isFirstTimeSetup = true,
            onContinue = { selected ->
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                settings.zenoGoogleNewsSetupCompleted = true
                settings.zenoGoogleNewsEnabled = true
                settings.zenoGoogleNewsFeedVisible = true
                selectedNewsTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                activeNewsFilterId = null
                googleNewsEnabled = true
                googleNewsFeedVisible = true
                showNewsSetupDialog = false
                showNewsScreen = true
            },
            onCompleteSetup = { languages, providerIds, selected ->
                GoogleNewsRepository.saveSelectedLanguages(context, languages)
                GoogleNewsRepository.saveSelectedProviderIds(context, providerIds)
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                settings.zenoGoogleNewsSetupCompleted = true
                settings.zenoGoogleNewsEnabled = true
                settings.zenoGoogleNewsFeedVisible = true
                selectedNewsTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                activeNewsFilterId = null
                googleNewsEnabled = true
                googleNewsFeedVisible = true
                showNewsSetupDialog = false
                showNewsScreen = true
            },
            onSkip = {
                settings.zenoGoogleNewsSetupCompleted = true
                settings.zenoGoogleNewsEnabled = true
                settings.zenoGoogleNewsFeedVisible = true
                activeNewsFilterId = null
                googleNewsEnabled = true
                googleNewsFeedVisible = true
                showNewsSetupDialog = false
                showNewsScreen = true
            },
            onDismiss = { showNewsSetupDialog = false },
        )
    }

    if (showNewsEditTopicsDialog) {
        val initialLangs = GoogleNewsRepository.getSelectedLanguages(context)
        GoogleNewsPersonalizationDialog(
            initialSelectedIds = selectedNewsTopicIds,
            initialSelectedLanguages = initialLangs,
            initialSelectedProviderIds = GoogleNewsRepository.getSelectedProviderIds(context, initialLangs),
            isFirstTimeSetup = false,
            onContinue = { selected ->
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                selectedNewsTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                if (activeNewsFilterId != null && selectedNewsTopicIds.none { it.equals(activeNewsFilterId, ignoreCase = true) }) {
                    activeNewsFilterId = null
                }
                showNewsEditTopicsDialog = false
            },
            onCompleteSetup = { languages, providerIds, selected ->
                GoogleNewsRepository.saveSelectedLanguages(context, languages)
                GoogleNewsRepository.saveSelectedProviderIds(context, providerIds)
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                selectedNewsTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                if (activeNewsFilterId != null && selectedNewsTopicIds.none { it.equals(activeNewsFilterId, ignoreCase = true) }) {
                    activeNewsFilterId = null
                }
                showNewsEditTopicsDialog = false
            },
            onSkip = { showNewsEditTopicsDialog = false },
            onDismiss = { showNewsEditTopicsDialog = false },
        )
    }

    when (val dialog = editorState) {
        SiteEditorState.Closed -> Unit
        is SiteEditorState.Add -> {
            FavoriteSiteDialog(
                dialogTitle = stringResource(R.string.zeno_home_add_site),
                initialTitle = dialog.initialTitle,
                initialUrl = dialog.initialUrl,
                onDismiss = { editorState = SiteEditorState.Closed },
                onConfirm = { title, url ->
                    ZenoHomeSitesStore.addFavorite(context, title, url)
                    editorState = SiteEditorState.Closed
                },
            )
        }
        is SiteEditorState.Edit -> {
            FavoriteSiteDialog(
                dialogTitle = stringResource(R.string.zeno_home_edit_favorite),
                initialTitle = dialog.favorite.title,
                initialUrl = dialog.favorite.url,
                onDismiss = { editorState = SiteEditorState.Closed },
                onConfirm = { title, url ->
                    ZenoHomeSitesStore.updateFavorite(context, dialog.favorite.id, title, url)
                    editorState = SiteEditorState.Closed
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeSitesSectionCard(
    title: String,
    sites: List<HomeShortcutUi>,
    showAddButton: Boolean,
    emptyMessage: String?,
    onHideSection: () -> Unit,
    onAddClicked: (HomeShortcutUi?) -> Unit,
    onOpenSite: (String) -> Unit,
    onOpenNewTab: (String) -> Unit,
    onOpenNewTabGroup: (HomeShortcutUi) -> Unit,
    onOpenPrivateTab: (String) -> Unit,
    onEditFavorite: (HomeShortcutUi) -> Unit,
    onRemoveSite: (HomeShortcutUi) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.onSurface.luminance() > 0.5f
    Surface(
        modifier =
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (isDark) Color(0xFF0E0E0E) else colors.surfaceContainerHigh.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, if (isDark) Color(0xFF242426) else colors.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.zeno_home_hide_section),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isDark) colors.primary else colors.onPrimaryContainer,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onHideSection)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }

            Spacer(Modifier.height(8.dp))

            if (sites.isEmpty() && !showAddButton) {
                if (!emptyMessage.isNullOrBlank()) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    sites.forEach { site ->
                        HomeSiteTile(
                            site = site,
                            onClick = { onOpenSite(site.url) },
                            onAddSite = { onAddClicked(if (site.isFavorite) null else site) },
                            onOpenNewTab = { onOpenNewTab(site.url) },
                            onOpenNewTabGroup = { onOpenNewTabGroup(site) },
                            onOpenPrivateTab = { onOpenPrivateTab(site.url) },
                            onEditFavorite = { onEditFavorite(site) },
                            onRemove = { onRemoveSite(site) },
                        )
                    }
                    if (showAddButton) {
                        AddSiteTile(onClick = { onAddClicked(null) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeSiteTile(
    site: HomeShortcutUi,
    onClick: () -> Unit,
    onAddSite: () -> Unit,
    onOpenNewTab: () -> Unit,
    onOpenNewTabGroup: () -> Unit,
    onOpenPrivateTab: () -> Unit,
    onEditFavorite: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.onSurface.luminance() > 0.5f
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.width(74.dp)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = { menuExpanded = true },
                    )
                    .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF1C1C1E) else colors.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Favicon(
                    url = site.url,
                    size = 30.dp,
                    shape = CircleShape,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = site.title,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.zeno_home_add_site)) },
                onClick = {
                    menuExpanded = false
                    onAddSite()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.zeno_home_open_new_tab)) },
                onClick = {
                    menuExpanded = false
                    onOpenNewTab()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.zeno_home_open_new_tab_group)) },
                onClick = {
                    menuExpanded = false
                    onOpenNewTabGroup()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.zeno_home_open_private_tab)) },
                onClick = {
                    menuExpanded = false
                    onOpenPrivateTab()
                },
            )
            if (site.isFavorite) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.zeno_home_edit_favorite)) },
                    onClick = {
                        menuExpanded = false
                        onEditFavorite()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.zeno_home_remove)) },
                onClick = {
                    menuExpanded = false
                    onRemove()
                },
            )
        }
    }
}

@Composable
private fun AddSiteTile(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.onSurface.luminance() > 0.5f
    Column(
        modifier =
            Modifier
                .width(74.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF1C1C1E) else colors.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                contentDescription = stringResource(R.string.zeno_home_add_new),
                tint = colors.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.zeno_home_add_new),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SectionRestoreChip(
    label: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.onSurface.luminance() > 0.5f
    Surface(
        shape = CircleShape,
        color = if (isDark) Color(0xFF181818) else colors.surfaceContainer,
        modifier =
            Modifier
                .clip(CircleShape)
                .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isDark) colors.primary else colors.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun FavoriteSiteDialog(
    dialogTitle: String,
    initialTitle: String,
    initialUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, url: String) -> Unit,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    val valid = ZenoHomeSitesStore.normalizeUrl(url) != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.zeno_home_site_title_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.zeno_home_site_url_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title, url) },
                enabled = valid,
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun GoogleSearchWidgetBar(
    isDark: Boolean,
    canUseVoice: Boolean,
    onGoogleLogoClicked: () -> Unit,
    onSearchClicked: () -> Unit,
    onAiModeClicked: () -> Unit,
    onVoiceSearchClicked: () -> Unit,
    onLensClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundColor = if (isDark) Color(0xFF1E1F20) else Color(0xFFF3F3F5)
    val borderColor = if (isDark) Color(0xFF333537) else Color(0xFFE0E0E4).copy(alpha = 0.7f)
    val iconTint = if (isDark) Color(0xFFE3E3E3) else Color(0xFF1F1F1F)
    val googleLogoDesc = stringResource(R.string.zeno_widget_google_logo_desc)
    val searchAreaDesc = stringResource(R.string.zeno_widget_google_search_desc)
    val aiModeDesc = stringResource(R.string.zeno_widget_google_ai_mode_desc)
    val voiceDesc = stringResource(R.string.zeno_widget_google_voice_desc)
    val lensDesc = stringResource(R.string.zeno_widget_google_lens_desc)

    Surface(
        modifier =
            modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .height(58.dp),
        shape = CircleShape,
        color = backgroundColor,
        border = BorderStroke(0.5.dp, borderColor),
        shadowElevation = if (isDark) 0.dp else 2.dp,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Google multicolour gradient 'G' logo
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = googleLogoDesc
                        }
                        .clickable(onClick = onGoogleLogoClicked),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.zeno_ic_google_g_gradient),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            }

            // Central search area opening Zeno's search interface
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            role = Role.Button
                            contentDescription = searchAreaDesc
                        }
                        .clickable(onClick = onSearchClicked),
            )

            // 1. Google AI Mode (sparkle magnifying glass)
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = aiModeDesc
                        }
                        .clickable(onClick = onAiModeClicked),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.zeno_ic_google_ai_24),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(23.dp),
                )
            }

            Spacer(Modifier.width(4.dp))

            // 2. Google Voice Search (microphone)
            if (canUseVoice) {
                Box(
                    modifier =
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .semantics {
                                role = Role.Button
                                contentDescription = voiceDesc
                            }
                            .clickable(onClick = onVoiceSearchClicked),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.zeno_ic_google_mic_24),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(23.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }

            // 3. Google Lens (camera + gallery image search)
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = lensDesc
                        }
                        .clickable(onClick = onLensClicked),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_logo_google_lens_24),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(23.dp),
                )
            }
        }
    }
}

private fun launchVoiceSearch(context: Context) {
    val voiceIntent =
        Intent(context, VoiceSearchActivity::class.java).apply {
            putExtra(VoiceSearchActivity.SPEECH_PROCESSING, true)
        }
    runCatching { context.startActivity(voiceIntent) }
}

private const val GOOGLE_LENS_PACKAGE = "com.google.ar.lens"
private const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"
private const val GOOGLE_APP_LENS_ACTIVITY = "com.google.android.apps.search.lens.LensActivity"

private fun launchGoogleLens(context: Context) {
    val packageManager = context.packageManager

    val candidateIntents =
        buildList {
            // 1. Standalone Google Lens app (opens the live Lens camera directly).
            runCatching { packageManager.getLaunchIntentForPackage(GOOGLE_LENS_PACKAGE) }
                .getOrNull()
                ?.let(::add)

            // 2. Google App deep link for Lens (primary path when Lens is bundled in the Google App).
            add(
                Intent(Intent.ACTION_VIEW, Uri.parse("googleapp://lens"))
                    .setPackage(GOOGLE_APP_PACKAGE),
            )

            // 3. Explicit Google App Lens activity fallback for builds where the deep link is not matched.
            add(
                Intent(Intent.ACTION_VIEW)
                    .setClassName(GOOGLE_APP_PACKAGE, GOOGLE_APP_LENS_ACTIVITY),
            )

            // 4. Legacy Google App Lens URI scheme.
            add(
                Intent(Intent.ACTION_VIEW, Uri.parse("google://lens"))
                    .setPackage(GOOGLE_APP_PACKAGE),
            )
        }

    for (intent in candidateIntents) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val canResolve =
            runCatching { intent.resolveActivity(packageManager) != null }
                .getOrDefault(false)
        if (!canResolve) continue

        val launched =
            runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        if (launched) return
    }

    Toast.makeText(
        context,
        R.string.zeno_widget_google_lens_unavailable,
        Toast.LENGTH_SHORT,
    ).show()
}

private fun handleHomeWidgetClick(
    widget: ZenoHomeWidget,
    view: android.view.View,
    onSearchClicked: () -> Unit,
    onPrivateModeClicked: (BrowsingMode) -> Unit,
    onBookmarksClicked: () -> Unit,
) {
    val navController = runCatching { view.findNavController() }.getOrNull()
    when (widget) {
        ZenoHomeWidget.GOOGLE_SEARCH,
        ZenoHomeWidget.QUICK_SEARCH,
        ZenoHomeWidget.NEW_TAB -> onSearchClicked()
        ZenoHomeWidget.BOOKMARKS -> onBookmarksClicked()
        ZenoHomeWidget.HISTORY -> runCatching { navController?.navigate(R.id.action_global_historyFragment) }
        ZenoHomeWidget.DOWNLOADS -> runCatching { navController?.navigate(R.id.action_global_downloadsFragment) }
        ZenoHomeWidget.TABS -> runCatching { navController?.navigate(R.id.action_global_tabManagementFragment) }
        ZenoHomeWidget.PRIVATE_MODE -> onPrivateModeClicked(BrowsingMode.Private)
        ZenoHomeWidget.PASSWORDS -> runCatching { navController?.navigate(R.id.action_global_savedLoginsAuthFragment) }
        ZenoHomeWidget.SETTINGS -> runCatching { navController?.navigate(R.id.action_global_settingsFragment) }
    }
}
