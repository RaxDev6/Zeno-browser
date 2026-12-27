/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.app.Activity
import app.zeno.browser.sync.withPendingSends

import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import android.content.res.Configuration
import android.view.Gravity
import kotlinx.coroutines.launch
import mozilla.components.browser.state.action.EngineAction
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.availableSearchEngines
import mozilla.components.browser.state.state.searchEngines
import mozilla.components.browser.state.state.selectedOrDefaultSearchEngine
import app.zeno.browser.ui.GoogleSorryFallbackBanner
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Toast
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import org.mozilla.fenix.ext.tabsClosedUndoMessage
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import mozilla.components.concept.engine.mediasession.MediaSession
import androidx.navigation.fragment.NavHostFragment
import mozilla.components.browser.icons.IconRequest
import mozilla.components.browser.state.action.LastAccessAction
import mozilla.components.browser.state.selector.findTab
import mozilla.components.lib.state.ext.observeAsComposableState
import org.mozilla.fenix.HomeActivity
import org.mozilla.fenix.NavGraphDirections
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.browsingmode.BrowsingMode
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.maxActiveTime
import org.mozilla.fenix.ext.openToBrowser
import org.mozilla.fenix.ext.tabClosedUndoMessage
import org.mozilla.fenix.utils.allowUndo
import app.zeno.browser.theme.ZenoTheme
import org.mozilla.fenix.compose.Favicon
import app.zeno.browser.ui.LocalFaviconLoader
import app.zeno.browser.ui.LocalMediaPosition
import app.zeno.browser.ui.SidebarContent

/**
 * Places the Sidebar to the left of Fenix's content. Called once from [HomeActivity] right
 * after its layout is inflated (a `ZENO-HOOK`).
 *
 * The nav host container (which holds each screen's toolbar and content) is moved into a frame
 * and inset from the left by the docked Sidebar width, so the toolbar spans only the Content
 * Area. The Sidebar draws over the content while its width animates; the inset changes once.
 *
 * While the Sidebar is shown, the frame takes the Sidebar's surface colour and the content sits
 * inside it as an inset, rounded panel (framed content); corners are painted by [CornerMaskView].
 */
/** Gutter between the frame and the content panel. */
private const val FRAME_GUTTER_DP = 6

/**
 * Everything the Sidebar's state is derived from besides the browser's tabs. One value, so a
 * change to any input recomputes the state (no input can be left out of the recompute keys).
 */
internal data class SidebarInputs(
    val isPrivate: Boolean,
    val tier: SidebarTier,
    val screen: SidebarScreen,
    val chosenMode: SidebarMode? = null,
    val isRevealed: Boolean = false,
    val swipeZoneEnabled: Boolean = true,
    val essentials: List<Essential> = emptyList(),
    val essentialLinks: Map<String, String> = emptyMap(),
    val essentialIcons: Map<String, Bitmap> = emptyMap(),
    val inactiveTabsEnabled: Boolean = false,
    val inactiveExpanded: Boolean = false,
    val maxActiveTime: Long = Long.MAX_VALUE,
    val flapEnabled: Boolean = true,
    val flapPosition: Float = 0.5f,
    val controlPlaces: ControlPlaces = ControlPlaces(),
    val arranging: Boolean = false,
    val arranged: ArrangedShares = ArrangedShares(),
    val spaces: SpacesData? = null,
    val addressBarLayout: AddressBarLayout = AddressBarLayout.Top,
    val sidebarWidth: SidebarWidth = SidebarWidth.Standard,
    val sidebarSide: SidebarSide = SidebarSide.Left,
    val sleepingTabIds: Set<String> = emptySet(),
    val mutedTabIds: Set<String> = emptySet(),
    val foldedSpaces: String = "",
    val pinnedLinks: Map<String, String> = emptyMap(),
    val pinnedIcons: Map<String, Bitmap> = emptyMap(),
    val desktopTabs: Map<String, List<app.zeno.browser.sync.DesktopTab>> = emptyMap(),
    val desktopTabsExpanded: Boolean = false,
    val desktopTabIcons: Map<String, Bitmap> = emptyMap(),
    val look: SidebarLook = SidebarLook(),
    val animateModeChanges: Boolean = true,
    val syncProblem: Boolean = false,
    val zenSyncOn: Boolean = false,
    val desktopSendingOn: Boolean = false,
    val essentialTap: PinTapAction = PinTapAction.Reopen,
    val pinnedTap: PinTapAction = PinTapAction.Resume,
    val splitTabActive: Boolean = false,
    val splitSecondaryTabId: String? = null,
    val tabGroups: List<ZenoTabGroup> = emptyList(),
    val workspaces: List<ZenoProfile> = emptyList(),
    val activeWorkspaceId: String = ZenoProfile.DEFAULT_ID,
    val containers: List<ZenoContainer> = emptyList(),
    val workspaceAssignments: Map<String, String> = emptyMap(),
)

/** The Sidebar's state, recomputed when the tabs, the selection or any [inputs] change. */
@Composable
internal fun rememberSidebarUiState(
    browserState: mozilla.components.browser.state.state.BrowserState,
    inputs: SidebarInputs,
): SidebarUiState =
    remember(browserState.tabs, browserState.selectedTabId, inputs) {
        with(inputs) {
            browserState.toSidebarUiState(
                isPrivate = isPrivate,
                tier = tier,
                screen = screen,
                chosenMode = chosenMode,
                isRevealed = isRevealed,
                swipeZoneEnabled = swipeZoneEnabled,
                essentials = essentials,
                essentialLinks = essentialLinks,
                essentialIcons = essentialIcons,
                inactiveTabsEnabled = inactiveTabsEnabled,
                inactiveExpanded = inactiveExpanded,
                maxActiveTime = maxActiveTime,
                flapEnabled = flapEnabled,
                flapPosition = flapPosition,
                controlPlaces = controlPlaces,
                arranging = arranging,
                arranged = arranged,
                spaces = spaces,
                addressBarLayout = addressBarLayout,
                sidebarWidth = sidebarWidth,
                sidebarSide = sidebarSide,
                sleepingTabIds = sleepingTabIds,
                mutedTabIds = mutedTabIds,
                foldedSpaces = foldedSpaces,
                pinnedLinks = pinnedLinks,
                pinnedIcons = pinnedIcons,
                desktopTabs = desktopTabs,
                desktopTabsExpanded = desktopTabsExpanded,
                desktopTabIcons = desktopTabIcons,
                look = look,
                workspaces = workspaces,
                activeWorkspaceId = activeWorkspaceId,
                containers = containers,
                workspaceAssignments = workspaceAssignments,
            ).copy(
                animateModeChanges = animateModeChanges,
                syncProblem = syncProblem,
                zenSyncOn = zenSyncOn,
                desktopSendingOn = desktopSendingOn,
                essentialTap = essentialTap,
                pinnedTap = pinnedTap,
                look = look,
                splitTabActive = splitTabActive,
                splitSecondaryTabId = splitSecondaryTabId,
                tabGroups = tabGroups,
            )
        }
    }

object SidebarHost {
    private val pipChromeListeners = java.util.WeakHashMap<Activity, (Boolean) -> Unit>()

    /** Synchronously hides or restores Sidebar chrome and frame margins during PiP transitions. */
    fun setPipChromeHidden(
        activity: android.app.Activity?,
        hidden: Boolean,
    ) {
        if (activity == null) return
        pipChromeListeners[activity]?.invoke(hidden)
    }

    fun install(
        activity: HomeActivity,
        contentContainer: View,
    ) {
        if (!SidebarGate.hostsSidebar(activity)) return
        SidebarFullScreen.follow(activity)
        val parent = contentContainer.parent as ViewGroup
        val index = parent.indexOfChild(contentContainer)
        val containerParams = contentContainer.layoutParams
        parent.removeViewAt(index)

        val frame = FrameLayout(activity).apply { layoutParams = containerParams }
        val contentParams =
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val maskParams =
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val density = activity.resources.displayMetrics.density
        val gutterPx = (FRAME_GUTTER_DP * density).toInt()
        val cornerMask = CornerMaskView(activity).apply { layoutParams = maskParams }
        var dockedWidthPx = 0
        var framed = false
        var landscapeFullScreen = SidebarFullScreen.landscapeFullScreen.value
        var pipChromeHidden = activity.isInPictureInPictureMode
        var lastFrameBackground: GradientDrawable? = null
        var side = SidebarSide.Left
        var cornerRadiusDp = PreferencesSidebarModeStore.get(activity).frameCornerRadius.value

        fun applyFrame() {
            val hideChrome = landscapeFullScreen || pipChromeHidden
            val effectiveDockedWidth = if (hideChrome) 0 else dockedWidthPx
            val insets = frameInsets(effectiveDockedWidth, gutterPx = 0, framed = false, side = side)
            if (contentParams.marginStart != insets.start || contentParams.topMargin != insets.top ||
                contentParams.marginEnd != insets.end || contentParams.bottomMargin != insets.bottom
            ) {
                listOf(contentParams, maskParams).forEach {
                    it.marginStart = insets.start
                    it.topMargin = insets.top
                    it.marginEnd = insets.end
                    it.bottomMargin = insets.bottom
                }
                contentContainer.layoutParams = contentParams
                cornerMask.layoutParams = maskParams
            }
            frame.background = if (framed && !hideChrome) lastFrameBackground else null
            cornerMask.radius = 0f
            cornerMask.visibility = View.GONE
            SidebarGate.frameLook.value = FrameLook(framed = false, color = cornerMask.frameColor, radiusPx = 0f)
        }

        val sidebar =
            ComposeView(activity).apply {
                setContent {
                    SidebarRoot(
                        activity = activity,
                        snackbarParent = contentContainer,
                        onDockedWidthChanged = { widthPx ->
                            dockedWidthPx = widthPx
                            applyFrame()
                        },
                        onFrameChanged = { active, top, bottom, radiusDp ->
                            framed = active
                            cornerRadiusDp = radiusDp
                            lastFrameBackground =
                                if (active) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)) else null
                            cornerMask.setFrameColors(top, bottom)
                            applyFrame()
                        },
                        // The revealed Auto-Hide Sidebar and its Scrim cover the whole content.
                        onOverlayActiveChanged = { active ->
                            val params = layoutParams
                            val width = if (active) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
                            if (params != null && params.width != width) {
                                params.width = width
                                layoutParams = params
                            }
                        },
                    )
                }
            }
        // Fallback search engine banner shown only when the active tab lands on Google's /sorry/ page.
        val dismissedSorryUrls = MutableStateFlow<Set<String>>(emptySet())
        val sorryBannerUrl = MutableStateFlow<String?>(null)
        val sorryBanner =
            ComposeView(activity).apply {
                visibility = View.GONE
                setContent {
                    val activeSorryUrl = sorryBannerUrl.collectAsState().value
                    if (activeSorryUrl != null) {
                        ZenoTheme {
                            GoogleSorryFallbackBanner(
                                onSelectProvider = { provider, setAsDefault ->
                                    val store = activity.components.core.store
                                    val activeTab = store.state.selectedTab
                                    val query = GoogleSearchSanitizer.extractGoogleSorryQuery(activeSorryUrl)
                                    val searchState = store.state.search
                                    val matchedEngine =
                                        (searchState.searchEngines + searchState.availableSearchEngines)
                                            .firstOrNull { provider.matches(it) }
                                    if (setAsDefault && matchedEngine != null) {
                                        if (activeTab?.content?.private == true) {
                                            activity.components.useCases.searchUseCases.selectPrivateSearchEngine(matchedEngine)
                                        } else {
                                            activity.components.useCases.searchUseCases.selectSearchEngine(matchedEngine)
                                        }
                                    }
                                    val targetUrl = provider.buildUrl(query)
                                    sorryBannerUrl.value = null
                                    visibility = View.GONE
                                    activity.components.useCases.sessionUseCases.loadUrl(targetUrl)
                                },
                                onDismiss = {
                                    dismissedSorryUrls.update { it + activeSorryUrl }
                                    sorryBannerUrl.value = null
                                    visibility = View.GONE
                                },
                            )
                        }
                    }
                }
            }
        frame.addView(contentContainer, contentParams)
        // Above the page (painted over its surface), below the Sidebar.
        frame.addView(cornerMask)
        val sorryBannerParams =
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            )
        frame.addView(sorryBanner, sorryBannerParams)
        val sidebarParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        frame.addView(sidebar, sidebarParams)
        parent.addView(frame, index)
        // Show the fallback banner when the selected tab is on Google's /sorry/ verification page.
        activity.lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(
                activity.components.core.store.stateFlow
                    .map { it.selectedTab?.content?.url }
                    .distinctUntilChanged(),
                dismissedSorryUrls,
                SidebarFullScreen.landscapeFullScreen,
                ZenoMediaPip.isInPipFlow,
            ) { url, dismissed, fullScreen, inPip ->
                if (!fullScreen && !inPip && url != null && url !in dismissed && GoogleSearchSanitizer.isGoogleSorryUrl(url)) {
                    url
                } else {
                    null
                }
            }.collect { visibleUrl ->
                sorryBannerUrl.value = visibleUrl
                sorryBanner.visibility = if (visibleUrl != null) View.VISIBLE else View.GONE
            }
        }
        // Register synchronous PiP chrome toggle so sidebar margins clear on the exact PiP entry frame.
        pipChromeListeners[activity] = { hidden ->
            pipChromeHidden = hidden
            sidebar.visibility = if (hidden || landscapeFullScreen) View.GONE else View.VISIBLE
            if (hidden) {
                sorryBanner.visibility = View.GONE
            }
            applyFrame()
        }
        // Hide the Sidebar and frame during landscape web/video fullscreen or Picture-in-Picture.
        activity.lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(
                SidebarFullScreen.landscapeFullScreen,
                ZenoMediaPip.isInPipFlow,
            ) { fullScreen, inPip -> fullScreen || inPip }
                .collect { active ->
                    landscapeFullScreen = active
                    sidebar.visibility = if (active || pipChromeHidden) View.GONE else View.VISIBLE
                    applyFrame()
                }
        }
        // The Sidebar's side (Zeno Settings): it docks there, and the content's frame leaves room.
        activity.lifecycleScope.launch {
            PreferencesSidebarModeStore.get(activity).sidebarSide.flow.collect { chosen ->
                side = chosen
                (sidebar.layoutParams as FrameLayout.LayoutParams).let { params ->
                    params.gravity = if (chosen == SidebarSide.Right) Gravity.END else Gravity.START
                    sidebar.layoutParams = params
                }
                applyFrame()
            }
        }
    }
}

@Composable
private fun SidebarRoot(
    activity: HomeActivity,
    snackbarParent: View,
    onDockedWidthChanged: (widthPx: Int) -> Unit,
    onOverlayActiveChanged: (Boolean) -> Unit,
    onFrameChanged: (active: Boolean, top: Int, bottom: Int, radiusDp: Float) -> Unit,
) {
    val components = activity.components
    val modeStore = remember(activity) { PreferencesSidebarModeStore.get(activity) }
    val phoneSidebar by modeStore.phoneSidebar.collectAsState()
    val tier = SidebarTier.from(LocalConfiguration.current, phoneSidebar)
    val screen by rememberCurrentScreen(activity)
    // Observe raw state and derive here: the store helper keeps its first mapping lambda, so
    // mapping inside it would never see new tier/screen/mode values.
    val isPrivate by components.appStore.observeAsComposableState { it.mode.isPrivate }
    // Only what the Sidebar shows: a loading page's progress, security and history leave this
    // unchanged, so they don't rebuild the Sidebar. The address bar follows the page alone.
    val browserState by components.core.store.observeAsComposableState { it.sidebarView() }
    val selectedPage by components.core.store.observeAsComposableState { it.selectedPageView() }
    val pendingNavigation by ZenoSearchTiming.pendingNavigation.collectAsState()
    val chosenMode by modeStore.chosenMode.collectAsState()
    val revealed by SidebarGate.revealed.collectAsState()
    val swipeZoneEnabled by modeStore.swipeZone(tier).collectAsState()
    val sidebarWidthChoice by modeStore.sidebarWidth.collectAsState()
    val sidebarSideChoice by modeStore.sidebarSide.collectAsState()
    val sleepingTabIds by SidebarGate.sleepingTabs.collectAsState()
    // Gecko never reports `muted` back after muteAudio, so the Sidebar keeps its own set: the mark
    // can flip back to unmute and the tab can be restored (ticket 31 rework).
    val mutedTabs = remember { MutableStateFlow<Set<String>>(emptySet()) }
    val mutedTabIds by mutedTabs.collectAsState()
    var animateModeChanges by remember { mutableStateOf(true) }
    val showInactiveSection by modeStore.showInactiveSection.collectAsState()
    val tabGroupingEnabled by modeStore.tabGrouping.collectAsState()
    val tabGroupsStore = remember(activity) { PreferencesZenoTabGroupsStore.get(activity) }
    val tabGroups by tabGroupsStore.groups.collectAsState()
    val splitState by ZenoSplitTab.state.collectAsState()
    LaunchedEffect(browserState.tabs) {
        if (browserState.tabs.isNotEmpty()) {
            tabGroupsStore.pruneClosedTabs(browserState.tabs.map { it.id }.toSet())
        }
    }
    val inactiveExpanded by modeStore.inactiveExpanded.collectAsState()
    val flapEnabled by modeStore.flapEnabled.collectAsState()
    val flapPosition by modeStore.flapPosition.collectAsState()
    val handleConfig = modeStore.collectHandleConfig()
    val sidebarAppearance by modeStore.sidebarAppearance.collectAsState()
    val hideSidebar by modeStore.hideSidebar.collectAsState()
    val customSidebarOpacity by modeStore.customSidebarOpacity.collectAsState()
    val customSidebarCornerRadius by modeStore.customSidebarCornerRadius.collectAsState()
    val controlPlaces = modeStore.collectControlPlaces()
    // Arrange Mode: on until Done, leaving Collapsed Mode, or the app going to the background.
    var arranging by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // The handler outlives rotations (the activity handles them), so it reads the orientation of the moment.
    val currentLandscape by rememberUpdatedState(landscape)
    val arranged = modeStore.collectArrangedShares(landscape)
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) arranging = false }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    val addressBarLayout by modeStore.addressBarLayout.collectAsState()
    val essentials = remember(activity) { Essentials(PreferencesEssentialsRepository.get(activity), Essentials.processLinks) }
    val essentialList by essentials.essentials.collectAsState()
    val essentialLinks by essentials.linkedTabs.collectAsState()
    val essentialIcons = rememberItemIcons(activity, essentialList.map { it.url })
    val spaces = remember(activity) { Spaces.get(activity) }
    val spacesData by spaces.flow.collectAsState()
    LaunchedEffect(activity) { ZenoProfiles.ensureLoaded(activity) }
    val workspaces by ZenoProfiles.workspacesFlow.collectAsState()
    val activeWorkspaceId by ZenoProfiles.activeWorkspaceIdFlow.collectAsState()
    val containers by ZenoProfiles.containersFlow.collectAsState()
    val workspaceAssignments by ZenoProfiles.assignmentsFlow.collectAsState()
    // Zen Sync: once at start, a few seconds after each change, and alongside Fenix's sync.
    val zenRunner = remember(activity) { app.zeno.browser.sync.ZenSyncRunners.get(activity) }
    val zenStatus by zenRunner.status.collectAsState()
    val desktopSends by zenRunner.sending.collectAsState()
    val zenSettings by remember(activity) { app.zeno.browser.sync.PreferencesZenSyncSettingsStore.get(activity) }.settings.collectAsState()
    // In front: sync now and every few minutes (Sync automatically); the start is covered too.
    DisposableEffect(activity) {
        app.zeno.browser.ui.ZenoAnimations.registerHostActivity(activity)
        onDispose { app.zeno.browser.ui.ZenoAnimations.unregisterHostActivity(activity) }
    }
    DisposableEffect(zenRunner) {
        val lifecycle = activity.lifecycle
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_START -> zenRunner.inForeground(true)
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> zenRunner.inForeground(false)
                    else -> Unit
                }
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            zenRunner.inForeground(false)
        }
    }
    LaunchedEffect(zenRunner) {
        kotlinx.coroutines.flow.combine(spaces.flow, essentials.essentials) { s, e -> app.zeno.browser.sync.SyncedView.of(s, e) }
            .distinctUntilChanged()
            .drop(1)
            .collect { zenRunner.localChanged() }
    }
    DisposableEffect(zenRunner) {
        val observer =
            object : mozilla.components.service.fxa.sync.SyncStatusObserver {
                override fun onStarted() = Unit

                override fun onIdle() {
                    zenRunner.autoSync()
                }

                override fun onError(error: Exception?) = Unit
            }
        components.backgroundServices.accountManager.registerForSyncEvents(observer, activity, autoPause = true)
        onDispose { components.backgroundServices.accountManager.unregisterForSyncEvents(observer) }
    }
    val pinnedLinks by spaces.pinnedLinks.collectAsState()
    val desktopView by remember(activity) { app.zeno.browser.sync.PreferencesDesktopViewStore.get(activity) }.view.collectAsState()
    val desktopTabsExpanded by modeStore.desktopTabsExpanded.collectAsState()
    val desktopTabIcons = rememberItemIcons(activity, desktopView.tabs.values.flatten().map { it.url })
    val tabRows by modeStore.tabRows.collectAsState()
    val closeButtons by modeStore.closeButtons.collectAsState()
    val swipeToClose by modeStore.swipeToClose.collectAsState()
    val addressSwipeNewTab by modeStore.addressSwipeNewTab.collectAsState()
    val tabListDirection by modeStore.tabListDirection.collectAsState()
    val addressSwipeTabs by modeStore.addressSwipeTabs.collectAsState()
    val addressBarShortcutsRaw by modeStore.addressBarShortcuts.collectAsState()
    val addressBarShortcuts = remember(addressBarShortcutsRaw) { AddressBarShortcut.fromIds(addressBarShortcutsRaw) }
    val spacesShown by modeStore.spacesShown.collectAsState()
    val essentialsPerRow by modeStore.essentialsPerRow.collectAsState()
    val newTabPosition by modeStore.newTabPosition.collectAsState()
    val hideButtonsOnScroll by modeStore.hideButtonsOnScroll.collectAsState()
    val essentialTap by modeStore.essentialTap.collectAsState()
    val pinnedTap by modeStore.pinnedTap.collectAsState()
    val haptics by modeStore.haptics.collectAsState()
    RunAutoSleep(activity)
    PruneSleepingTabs(activity)
    val foldedSpaces by modeStore.foldedSpaces.collectAsState()
    val animations by modeStore.animations.collectAsState()
    val roundedFrame by modeStore.roundedFrame.collectAsState()
    val frameCornerRadius by modeStore.frameCornerRadius.collectAsState()
    val pinnedIcons = rememberItemIcons(activity, spacesData?.pinned.orEmpty().map { it.url })
    // An open Essential or Pinned Tab's real icon is remembered for when its tab is closed or asleep.
    LaunchedEffect(browserState.tabs, essentialLinks, pinnedLinks) {
        val byId = browserState.tabs.associateBy { it.id }
        val pinUrls = spaces.data.pinned.associate { it.id to it.url }
        val suffixes = activity.components.publicSuffixList
        // Only while the tab is on the pin's site: browsed elsewhere, its icon is another site's.
        suspend fun iconAt(
            url: String,
            tabId: String,
        ) = byId[tabId]?.content?.takeIf { content ->
            content.icon != null &&
                SidebarIcons.onPinSite(url, content.url, atFirstPage = content.history.currentIndex == 0) { host -> suffixes.getPublicSuffixPlusOne(host).await() }
        }?.icon
        val seen =
            essentialLinks.mapNotNull { (url, tabId) -> iconAt(url, tabId)?.let { url to it } } +
                pinnedLinks.mapNotNull { (pinId, tabId) -> pinUrls[pinId]?.let { url -> iconAt(url, tabId)?.let { url to it } } }
        if (seen.isNotEmpty()) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val store = IconStore.get(activity)
                seen.forEach { (url, icon) -> store.put(url, icon) }
            }
        }
    }
    // After a restart, re-link restored tabs to Pinned Tabs by exact URL (once per process).
    LaunchedEffect(browserState.restoreComplete) {
        if (browserState.restoreComplete && !Spaces.restoreRelinked) {
            Spaces.restoreRelinked = true
            spaces.relinkPinned(components.core.store.state.tabs, excluded = essentials.linkedTabs.value.values.toSet())
        }
    }
    // After a restart, re-link restored tabs whose URL exactly matches an Essential (once per process).
    LaunchedEffect(browserState.restoreComplete) {
        if (browserState.restoreComplete && !Essentials.restoreRelinked) {
            Essentials.restoreRelinked = true
            essentials.relinkRestoredTabs(components.core.store.state.tabs)
        }
        if (browserState.restoreComplete) {
            ZenoProfiles.pruneAssignments(activity, components.core.store.state.tabs.map { it.id }.toSet())
        }
    }
    val listState =
        rememberSidebarUiState(
            browserState,
            SidebarInputs(
                isPrivate = isPrivate,
                tier = tier,
                screen = screen,
                chosenMode = chosenMode,
                isRevealed = revealed,
                swipeZoneEnabled = swipeZoneEnabled,
                essentials = essentialList,
                essentialLinks = essentialLinks,
                essentialIcons = essentialIcons.toMap(),
                inactiveTabsEnabled = components.settings.inactiveTabsAreEnabled && showInactiveSection,
                inactiveExpanded = inactiveExpanded,
                maxActiveTime = maxActiveTime,
                flapEnabled = flapEnabled,
                flapPosition = flapPosition,
                controlPlaces = controlPlaces,
                arranging = arranging,
                arranged = arranged,
                spaces = spaces.data,
                addressBarLayout = addressBarLayout,
                sidebarWidth = sidebarWidthChoice,
                sidebarSide = sidebarSideChoice,
                foldedSpaces = foldedSpaces,
                sleepingTabIds = sleepingTabIds,
                mutedTabIds = mutedTabIds,
                pinnedLinks = pinnedLinks,
                pinnedIcons = pinnedIcons.toMap(),
                desktopTabs = if (zenSettings.enabled && zenSettings.syncSpaces) desktopView.withPendingSends(desktopSends) else emptyMap(),
                desktopTabsExpanded = desktopTabsExpanded,
                desktopTabIcons = desktopTabIcons.toMap(),
                desktopSendingOn = app.zeno.browser.sync.desktopSendingEnabled(zenSettings, desktopView),
                look =
                    SidebarLook(
                        tabRows = tabRows,
                        closeButtons = closeButtons,
                        swipeToClose = swipeToClose,
                        tabListDirection = tabListDirection,
                        newTabPosition = newTabPosition,
                        hideButtonsOnScroll = hideButtonsOnScroll,
                        addressSwipeNewTab = addressSwipeNewTab,
                        addressSwipeTabs = addressSwipeTabs,
                        addressBarShortcuts = addressBarShortcuts,
                        essentialsPerRow = essentialsPerRow,
                        haptics = haptics,
                        animations = animations,
                        roundedFrame = roundedFrame,
                        spacesShown = spacesShown,
                        appearance = sidebarAppearance,
                        hideSidebar = hideSidebar,
                        customOpacity = customSidebarOpacity,
                        customCornerRadiusDp = customSidebarCornerRadius,
                        tabGrouping = tabGroupingEnabled,
                        handleConfig = handleConfig,
                    ),
                animateModeChanges = animateModeChanges,
                syncProblem = zenStatus.problem != null,
                zenSyncOn = zenSettings.enabled,
                essentialTap = essentialTap,
                pinnedTap = pinnedTap,
                splitTabActive = splitState.isActive,
                splitSecondaryTabId = splitState.secondaryTabId,
                tabGroups = tabGroups,
                workspaces = workspaces,
                activeWorkspaceId = activeWorkspaceId,
                containers = containers,
                workspaceAssignments = workspaceAssignments,
            ),
        )
    val live = remember(listState, selectedPage, screen, pendingNavigation) { listState.withLiveAddress(selectedPage, screen, pendingNavigation) }
    // A browsing mode switch: the Sidebar changes with the page when Fenix restarts the screen.
    val hold = remember(activity) { ModeSwitchHold<SidebarUiState>(activity.browsingModeManager.mode.isPrivate) }
    val switching = isPrivate != hold.drawnPrivate
    // The restarted Sidebar starts where this one is when the restart comes (a switch may go home first).
    LaunchedEffect(switching, screen) { if (switching) ModeSwitchHold.rememberScreenAtSwitch(screen) }
    LaunchedEffect(switching) {
        if (switching) {
            kotlinx.coroutines.delay(ModeSwitchHold.MAX_HOLD_MS)
            hold.giveUp()
        }
    }
    val state = hold.shown(live, isPrivate)
    // The media row's progress follows the playing tab's position. The row collects this flow, so
    // a position tick recomposes the row and not the whole Sidebar (ticket 56).
    val mediaPosition = remember { MutableStateFlow<MediaSession.PositionState?>(null) }
    val mediaTabId = state.media?.tabId
    LaunchedEffect(mediaTabId) {
        if (mediaTabId == null) {
            mediaPosition.value = null
            return@LaunchedEffect
        }
        components.core.store.stateFlow
            .map { browser -> browser.findTab(mediaTabId)?.mediaSessionState?.positionState }
            .distinctUntilChanged()
            .collect { mediaPosition.value = it }
    }
    // Fenix's toolbar hides while the Sidebar layout is in effect (hooks in the browser and home screens).
    LaunchedEffect(state.isVisible, state.layout) {
        SidebarGate.toolbarHidden.value = state.isVisible && state.layout == AddressBarLayout.Sidebar
    }
    DisposableEffect(Unit) {
        onDispose { SidebarGate.toolbarHidden.value = false }
    }
    // Leaving the overlay-capable modes or the browser/home screens closes a revealed Sidebar.
    LaunchedEffect(state.mode, state.isVisible) {
        if (!state.isVisible || state.mode == SidebarMode.Persistent) SidebarGate.revealed.value = false
    }
    val density = LocalDensity.current
    // The Search Pop-up, when open (from the Sidebar Address Bar or New Tab).
    var searchRequest by remember { mutableStateOf<app.zeno.browser.ui.SearchRequest?>(null) }
    // A new tab handed over for the Search Pop-up (SearchHandoff), possibly from before a mode switch's restart.
    LaunchedEffect(activity, isPrivate) {
        SearchHandoff.pending.collect { wanted ->
            if (wanted == isPrivate && SearchHandoff.take(isPrivate)) searchRequest = searchRequestFor(activity, newTab = true, fromHome = true)
        }
    }

    val currentScreen by rememberUpdatedState(screen)
    val handler =
        remember(activity) {
            SidebarIntentHandler(
                selectTab = { tabId ->
                    animateTabTransition(activity, TabTransitionKind.Switch)
                    components.useCases.tabsUseCases.selectTab(tabId)
                },
                openNewTab = { private -> openNewTab(activity, private) },
                openSpaceHome = { openNewTab(activity, private = false, focus = false) },
                closeTab = { tabId ->
                    val current = components.core.store.state
                    animateTabTransition(activity, TabTransitionKind.Close)
                    ZenoSplitTab.onTabClosed(tabId, current.tabs, current.selectedTabId, activity.browsingModeManager.mode.isPrivate)
                    components.useCases.tabsUseCases.removeTab(tabId)
                },
                onTabClosed = { private, wasLastTab ->
                    activity.lifecycleScope.allowUndo(
                        view = snackbarParent,
                        settings = components.settings,
                        message = activity.tabClosedUndoMessage(private),
                        undoActionTitle = activity.getString(R.string.snackbar_deleted_undo),
                        onCancel = { components.useCases.tabsUseCases.undo.invoke() },
                        operation = {},
                    )
                    if (wasLastTab && navController(activity)?.currentDestination?.id == R.id.browserFragment) {
                        // An Essential Tab selected as the emptied Space's fallback is a real page:
                        // stay on it instead of the homepage (ticket 49).
                        val selected = components.core.store.state.selectedTabId
                        val onEssential = selected != null && Essentials.processLinks.value.containsValue(selected)
                        if (!onEssential) runCatching { navController(activity)?.navigate(NavGraphDirections.actionGlobalHome()) }
                    }
                },
                setChosenMode = modeStore.chosenMode::set,
                newTabBehaviour = { modeStore.newTabBehaviour.value },
                setAddressBarLayout = modeStore.addressBarLayout::set,
                setRevealed = { SidebarGate.revealed.value = it },
                duplicateTab = { tabId ->
                    components.core.store.state.findTab(tabId)?.let { tab ->
                        components.useCases.tabsUseCases.duplicateTab.invoke(tab, selectNewTab = true)
                    }
                },
                pinTab = { tabId -> components.core.store.state.findTab(tabId)?.let { essentials.pin(it) } ?: PinResult.PrivateRefused },
                onPinRefused = { result ->
                    val message =
                        when (result) {
                            PinResult.Full -> activity.getString(R.string.zeno_essentials_full, ESSENTIALS_CAP)
                            PinResult.PrivateRefused -> activity.getString(R.string.zeno_essentials_private)
                            PinResult.AlreadyPinned -> activity.getString(R.string.zeno_essentials_already)
                            PinResult.Pinned -> null
                        }
                    message?.let { Toast.makeText(activity, it, Toast.LENGTH_SHORT).show() }
                },
                openEssential = { url, private ->
                    val tabId =
                        components.useCases.tabsUseCases.addTab(
                            url = url,
                            selectTab = true,
                            private = private,
                            contextId = if (private) null else ZenoProfiles.activeContextId(activity),
                        )
                    // Private tabs never become Essential Tabs; they stay in the private Tab List.
                    if (!private) essentials.link(url, tabId)
                },
                unpinEssential = essentials::unpin,
                loadUrlInTab = { url, tabId -> components.useCases.sessionUseCases.loadUrl(url, tabId) },
                sharePage = { SidebarPageActions.sharePage(activity) },
                triggerAddressShortcut = { shortcut -> SidebarPageActions.runAddressShortcut(activity, shortcut) },
                switchBrowsingMode = { toPrivate -> switchBrowsingMode(activity, toPrivate) },
                setBrowsingMode = { private -> activity.browsingModeManager.mode = BrowsingMode.fromBoolean(private) },
                moveTab = { tabId, targetTabId, placeAfter ->
                    components.useCases.tabsUseCases.moveTabs(listOf(tabId), targetTabId, placeAfter)
                },
                setAnimateModeChanges = { animateModeChanges = it },
                setInactiveExpanded = modeStore.inactiveExpanded::set,
                setDesktopTabsExpanded = modeStore.desktopTabsExpanded::set,
                sendToDesktop = { spaceId, url, title ->
                    modeStore.desktopTabsExpanded.set(true)
                    zenRunner.sendToDesktop(spaceId, url, title) { result ->
                        val message = when (result) {
                            app.zeno.browser.sync.DesktopSendResult.Uploaded -> R.string.zeno_send_to_desktop_uploaded
                            app.zeno.browser.sync.DesktopSendResult.Queued -> R.string.zeno_send_to_desktop_queued
                            app.zeno.browser.sync.DesktopSendResult.Unavailable -> R.string.zeno_send_to_desktop_unavailable
                        }
                        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
                    }
                },
                removeDesktopSend = { id -> zenRunner.removeDesktopSend(id) },
                toggleSplitTab = {
                    val current = components.core.store.state
                    val isPriv = activity.browsingModeManager.mode.isPrivate
                    ZenoSplitTab.toggle(
                        tabs = current.tabs,
                        selectedTabId = current.selectedTabId,
                        isPrivate = isPriv,
                        createFallbackTab = {
                            components.useCases.tabsUseCases.addTab(
                                url = "about:blank",
                                selectTab = false,
                                private = isPriv,
                                contextId = if (isPriv) null else ZenoProfiles.activeContextId(activity),
                            )
                        },
                    )
                    navController(activity)?.takeIf { it.currentDestination?.id == R.id.homeFragment }?.openToBrowser()
                },
                splitWithTab = { tabId ->
                    if (tabId != components.core.store.state.selectedTabId) {
                        ZenoSplitTab.open(tabId)
                        navController(activity)?.takeIf { it.currentDestination?.id == R.id.homeFragment }?.openToBrowser()
                    }
                },
                createTabGroup = { name, initialTabId -> tabGroupsStore.createGroup(name, initialTabId) },
                renameTabGroup = { groupId, name -> tabGroupsStore.renameGroup(groupId, name) },
                deleteTabGroup = { groupId -> tabGroupsStore.deleteGroup(groupId) },
                toggleTabGroup = { groupId -> tabGroupsStore.toggleExpanded(groupId) },
                moveTabToGroup = { tabId, groupId ->
                    if (groupId == null) {
                        tabGroupsStore.removeTabFromGroup(tabId)
                    } else {
                        tabGroupsStore.addTabToGroup(groupId, tabId)
                    }
                },
                setFlapPosition = { position ->
                    // Long-press dragging the handle directly switches to Custom position so the
                    // dragged coordinate is immediately preserved across restarts.
                    modeStore.handlePositionPreset.set(HandlePositionPreset.Custom)
                    modeStore.flapPosition.set(position)
                },
                setArranging = { arranging = it },
                setArrangedShare = { section, share -> modeStore.arrange(section, currentLandscape, share) },
                openUrl = { url ->
                    components.useCases.tabsUseCases.addTab(
                        url = url,
                        selectTab = true,
                        contextId = ZenoProfiles.activeContextId(activity),
                    )
                },
                // Fenix's home screen doesn't follow the selected tab: leave it for the browser.
                showBrowser = {
                    navController(activity)?.takeIf { it.currentDestination?.id == R.id.homeFragment }?.let {
                        it.openToBrowser()
                    }
                },
                closeTabs = { ids -> components.useCases.tabsUseCases.removeTabs(ids) },
                moveEssential = essentials::move,
                reactivateTab = { tabId -> components.core.store.dispatch(LastAccessAction.UpdateLastAccessAction(tabId)) },
                navigation =
                    AddressNavigation(
                        goBack = { components.useCases.sessionUseCases.goBack() },
                        goForward = { components.useCases.sessionUseCases.goForward() },
                        reload = { components.useCases.sessionUseCases.reload() },
                        stop = { components.useCases.sessionUseCases.stopLoading() },
                        showHistory = { runCatching { navController(activity)?.navigate(NavGraphDirections.actionGlobalTabHistoryDialogFragment(activeSessionId = null)) } },
                        openMenu = { onHome -> SidebarPageActions.openMenu(activity, onHome) },
                        openSitePanel = { SidebarPageActions.openSitePanel(activity) },
                        openSyncedTabs = { SidebarPageActions.openSyncedTabs(activity) },
                        openExtensions = { SidebarPageActions.openExtensions(activity) },
                        openNewTabGroup = { navController(activity)?.let { ZenoTabsMenu.openNewTabGroup(it, components.settings) } },
                        openSelectTabs = { isPrivate -> navController(activity)?.let { ZenoTabsMenu.openSelectTabs(it, isPrivate) } },
                        openDeleteBrowsingData = { navController(activity)?.let { ZenoTabsMenu.openDeleteBrowsingData(it) } },
                        openSettings = { navController(activity)?.let { ZenoTabsMenu.openSettings(it) } },
                        openBlank = { private ->
                            components.useCases.tabsUseCases.addTab(
                                url = "about:blank",
                                selectTab = true,
                                private = private,
                                contextId = if (private) null else ZenoProfiles.activeContextId(activity),
                            )
                            navController(activity)?.let { if (it.currentDestination?.id != R.id.browserFragment) runCatching { it.navigate(R.id.browserFragment) } }
                        },
                        openSearch = { newTab ->
                            SidebarSearch.preconnectDefaultSearchEngine(activity)
                            searchRequest = searchRequestFor(activity, newTab, fromHome = currentScreen == SidebarScreen.Home)
                        },
                    ),
                switchSpace = { spaceId ->
                    spaces.switchTo(spaceId)
                    // Essential Tabs are global: switching never lands on one.
                    spaces.data.switchTarget(spaceId, components.core.store.state.tabs, essentials.linkedTabs.value.values.toSet())
                },
                createSpace = { name, icon, accent, local -> spaces.create(name, icon, accent, local) },
                editSpace = spaces::edit,
                pinToSpace = { tabId -> components.core.store.state.findTab(tabId)?.let { spaces.pinToSpace(it) } ?: PinResult.PrivateRefused },
                onSpacePinRefused = { result ->
                    val message =
                        when (result) {
                            PinResult.PrivateRefused -> activity.getString(R.string.zeno_space_pin_private)
                            PinResult.AlreadyPinned -> activity.getString(R.string.zeno_space_pin_already)
                            // Full is the Essentials Cap; Pinned Tabs have none.
                            PinResult.Pinned, PinResult.Full -> null
                        }
                    message?.let { Toast.makeText(activity, it, Toast.LENGTH_SHORT).show() }
                },
                openPinnedTab = { pinId, url ->
                    val tabId =
                        components.useCases.tabsUseCases.addTab(
                            url = url,
                            selectTab = true,
                            private = false,
                            contextId = ZenoProfiles.activeContextId(activity),
                        )
                    spaces.linkPin(pinId, tabId)
                },
                unpinPinnedTab = spaces::unpinFromSpace,
                renameEssential = essentials::rename,
                renamePinnedTab = spaces::renamePin,
                folders = FolderActions.of(spaces),
                movePinnedTab = spaces::movePin,
                pinnedToEssentials = { pinId ->
                    val pin = spaces.data.pinned.firstOrNull { it.id == pinId }
                    if (pin == null) {
                        PinResult.PrivateRefused
                    } else {
                        val tabId = spaces.pinnedLinks.value[pinId]?.takeIf { components.core.store.state.findTab(it) != null }
                        essentials.pinUrl(pin.url, pin.title, tabId, pin.customName).also { if (it == PinResult.Pinned) spaces.unpinFromSpace(pinId) }
                    }
                },
                essentialToSpace = { url ->
                    val essential = essentials.essentials.value.firstOrNull { it.url == url }
                    if (essential == null) {
                        PinResult.PrivateRefused
                    } else {
                        val tabId = essentials.linkedTabId(url, components.core.store.state.tabs)
                        spaces.pinUrl(url, essential.title, tabId, essential.customName).also { if (it == PinResult.Pinned) essentials.unpin(url) }
                    }
                },
                sleepTabs = { ids -> sleepTabs(activity, ids) },
                closeAllTabs = { private -> ZenoTabsMenu.requestCloseAllTabs(private) },
                onTabsClosed = { private, count, wasLastTab ->
                    activity.lifecycleScope.allowUndo(
                        view = snackbarParent,
                        settings = components.settings,
                        message = activity.tabsClosedUndoMessage(count),
                        undoActionTitle = activity.getString(R.string.snackbar_deleted_undo),
                        onCancel = { components.useCases.tabsUseCases.undo.invoke() },
                        operation = {},
                    )
                    if (wasLastTab && navController(activity)?.currentDestination?.id == R.id.browserFragment) {
                        val selected = components.core.store.state.selectedTabId
                        val onEssential = selected != null && Essentials.processLinks.value.containsValue(selected)
                        if (!onEssential) runCatching { navController(activity)?.navigate(NavGraphDirections.actionGlobalHome()) }
                    }
                },
                closeUnpinnedTabs = { spaceId -> closeUnpinnedTabs(activity, snackbarParent, spaces, essentials, spaceId) },
                toggleFold = modeStore::toggleFold,
                unloadSpace = { spaceId ->
                    val browser = components.core.store.state
                    sleepTabs(activity, spaces.data.tabsIn(spaceId, browser.tabs, essentials.linkedTabs.value.values.toSet()).filter { it != browser.selectedTabId })
                },
                moveTabToSpace = { tabId, spaceId ->
                    val wasSelected = components.core.store.state.selectedTabId == tabId
                    spaces.moveTab(tabId, spaceId)
                    if (wasSelected) {
                        val now = spaces.data
                        now.switchTarget(now.currentSpaceId, components.core.store.state.tabs, essentials.linkedTabs.value.values.toSet())
                    } else {
                        null
                    }
                },
                moveSpace = spaces::move,
                setSpaceLocal = { id, local -> app.zeno.browser.sync.ZenSync.get(activity).markLocal(id, local) },
                deleteSpace = { spaceId -> deleteSpace(activity, snackbarParent, spaces, essentials, spaceId) },
                toggleMute = { tabId ->
                    components.core.store.state.findTab(tabId)?.mediaSessionState?.let { media ->
                        val muted = media.muted || tabId in mutedTabs.value
                        media.controller.muteAudio(!muted)
                        mutedTabs.update { it.toggledMute(tabId, muted) }
                    }
                },
                mediaPlayPause = { tabId ->
                    components.core.store.state.findTab(tabId)?.mediaSessionState?.togglePlayPause()
                },
                mediaNext = { tabId ->
                    components.core.store.state.findTab(tabId)?.mediaSessionState?.controller?.nextTrack()
                },
                mediaPrevious = { tabId ->
                    components.core.store.state.findTab(tabId)?.mediaSessionState?.controller?.previousTrack()
                },
                popPlayPip = {
                    ZenoMediaPip.enterPictureInPicture(
                        context = activity,
                        store = components.core.store,
                    )
                },
            )
        }

    // Keyboard shortcuts reach the Sidebar through SidebarKeyboard (hooked in HomeActivity).
    SidebarKeyboard.visibleEssentials = if (state.isVisible) state.essentials.size else -1
    val currentState by rememberUpdatedState(state)
    LaunchedEffect(handler) {
        SidebarKeyboard.shortcuts.collect { intent -> handler.handle(intent, currentState) }
    }
    // This window's Main Menu: it learns what the Sidebar offers, and its Zeno entries come back here.
    val menuLink = remember(activity) { SidebarMenu.of(activity) }
    val menuInfo =
        if (state.isVisible) {
            SidebarMenuInfo(
                nextMode = state.nextMode,
                layoutMovable = state.layoutMovable,
                chosenLayout = state.chosenLayout,
                mode = state.mode,
                arrangeable = state.essentials.isNotEmpty() || state.pinned.isNotEmpty() || state.folders.isNotEmpty(),
            )
        } else {
            null
        }
    // Leaving Collapsed Mode ends Arrange Mode, so it doesn't come back on its own later.
    LaunchedEffect(state.mode) { if (state.mode != SidebarMode.Collapsed) arranging = false }
    SideEffect { menuLink?.publish(menuInfo) }
    DisposableEffect(menuLink) { onDispose { menuLink?.publish(null) } }
    LaunchedEffect(handler, menuLink) {
        menuLink?.requests?.collect { intent -> handler.handle(intent, currentState) }
    }

    val chosenAccent by modeStore.accent.collectAsState()
    val spaceThemes by modeStore.spaceThemes.collectAsState()
    // Fenix's Darkest theme blackens the Sidebar too; the Space colour stays as the accent.
    val pureBlack by app.zeno.browser.theme.DarkestTheme.rememberIsOn(remember(activity) { activity.components.settings })
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    ZenoTheme(isPrivate = state.isPrivate, spaceAccent = app.zeno.browser.theme.effectiveAccent(state.currentSpace?.accent, chosenAccent), pureBlack = pureBlack) {
        // Space themes: the current Space's Zen gradient, or its accent, tints the frame. Not in Private
        // Mode (Fenix's private colours), nor with pure black, which keeps the frame black.
        val surface = MaterialTheme.colorScheme.surface
        val accent = MaterialTheme.colorScheme.primary
        val currentSpace = spacesData?.current
        val gradient =
            remember(currentSpace, zenSettings.shareColours) {
                currentSpace?.let { app.zeno.browser.sync.ZenColours.gradientOf(it, zenSettings.shareColours) }.orEmpty()
                    .mapNotNull { hex -> runCatching { androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(hex)) }.getOrNull() }
            }
        val tint =
            if (spaceThemes && !state.isPrivate && !(pureBlack && dark) && currentSpace != null) {
                app.zeno.browser.theme.SpaceThemes.tint(surface, accent, gradient, dark)
            } else {
                null
            }
        // Edge-to-edge webpages: keep the Sidebar/Space theme tint active on the frame, toolbar,
        // and system bars while keeping the content container unframed (zero margins, no corner mask).
        val frameTop = (tint?.top ?: surface).toArgb()
        val frameBottom = (tint?.bottom ?: surface).toArgb()
        val themeActive = state.isVisible
        LaunchedEffect(themeActive, frameTop, frameBottom) {
            onFrameChanged(themeActive, frameTop, frameBottom, 0f)
        }
        // Preserve Zeno's tinted system bars whenever the Sidebar theme is active.
        LaunchedEffect(themeActive, frameTop, frameBottom) {
            activity.themeManager.setFrameColors(activity, (frameTop to frameBottom).takeIf { themeActive })
        }
        // Fenix's toolbar keeps the Sidebar's pastel tinted surface color.
        LaunchedEffect(themeActive, frameTop) { SidebarGate.sidebarSurface.value = frameTop.takeIf { themeActive } }
        val workspaceActions =
            remember(activity) {
                app.zeno.browser.ui.WorkspaceActions(
                    onSwitchWorkspace = { workspaceId ->
                        ZenoProfiles.switchTo(activity, workspaceId)
                        navController(activity)?.takeIf { it.currentDestination?.id == R.id.homeFragment }?.openToBrowser()
                    },
                    onCreateWorkspace = { name, icon, accent ->
                        val created = ZenoProfiles.create(activity, name = name, icon = icon, accent = accent)
                        ZenoProfiles.switchTo(activity, created.id)
                    },
                    onUpdateWorkspace = { workspaceId, name, icon, accent ->
                        ZenoProfiles.update(activity, workspaceId, name, icon, accent)
                    },
                    onDeleteWorkspace = { workspaceId ->
                        ZenoProfiles.delete(activity, workspaceId)
                    },
                    onOpenTabInContainer = { containerId ->
                        ZenoProfiles.openTabInContainer(
                            context = activity,
                            url = "about:home",
                            containerId = containerId,
                        )
                        navController(activity)?.takeIf { it.currentDestination?.id == R.id.homeFragment }?.openToBrowser()
                    },
                    onAssignTabToContainer = { tabId, containerId ->
                        components.core.store.state.findTab(tabId)?.let { tab ->
                            ZenoProfiles.assignTabToContainer(activity, tab, containerId)
                        }
                    },
                    onCreateContainer = { name, icon, accent ->
                        ZenoProfiles.createContainer(activity, name, icon, accent)
                    },
                    onDeleteContainer = { containerId ->
                        ZenoProfiles.deleteContainer(activity, containerId)
                    },
                )
            }
        CompositionLocalProvider(
            app.zeno.browser.theme.LocalFrameTint provides tint,
            LocalFaviconLoader provides { url, size -> Favicon(url = url, size = size, isPrivate = state.isPrivate) },
            app.zeno.browser.ui.LocalWorkspaceActions provides workspaceActions,
        ) {
        // Fenix's toolbar address, tapped, opens the pop-up over the toolbar.
        // An opened tab is awake again.
        val selectedForWake = components.core.store.observeAsComposableState { it.selectedTabId }.value
        LaunchedEffect(selectedForWake) {
            val id = selectedForWake ?: return@LaunchedEffect
            if (id in SidebarGate.sleepingTabs.value) {
                val updated = SidebarGate.sleepingTabs.value - id
                SidebarGate.sleepingTabs.value = updated
                SleepingTabsStore.saveAsync(activity, updated)
            }
        }
        // Fenix's New tab opens the way New Tab Behaviour says, as the Sidebar's + does.
        val currentState by rememberUpdatedState(state)
        LaunchedEffect(activity) {
            ToolbarSearch.requests.collect { request ->
                when (request) {
                    is ToolbarSearch.Request.Search -> {
                        SidebarSearch.preconnectDefaultSearchEngine(activity)
                        searchRequest = searchRequestFor(activity, newTab = false, request.placement, request.fromHome)
                    }
                    is ToolbarSearch.Request.NewTab -> {
                        activity.browsingModeManager.mode = BrowsingMode.fromBoolean(request.private)
                        handler.handle(SidebarIntent.NewTab, currentState.copy(isPrivate = request.private))
                    }
                }
            }
        }
        searchRequest?.let { request ->
            val isPrivate = activity.browsingModeManager.mode.isPrivate
            val showSelector = components.settings.showSearchEngineSelector
            val searchState = components.core.store.observeAsComposableState { it.search }.value
            val defaultEngine = searchState.selectedOrDefaultSearchEngine(private = isPrivate)
            var clipboardLink by remember(request) { mutableStateOf<String?>(null) }
            LaunchedEffect(request, isPrivate, defaultEngine?.id) {
                val hasNoLiveSession =
                    components.core.store.state.selectedTab?.engineState?.engineSession == null
                if (request.newTab || hasNoLiveSession) {
                    components.core.engine.speculativeCreateSession(private = isPrivate)
                }
                if (!isPrivate) {
                    val searchOriginUrl = GoogleSearchSanitizer.originOf(defaultEngine?.resultUrls?.firstOrNull())
                    if (!searchOriginUrl.isNullOrBlank()) {
                        components.core.engine.speculativeConnect(searchOriginUrl)
                    }
                }
                // Move ClipboardManager IPC off the main thread so opening the search pop-up never janks.
                clipboardLink =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { components.clipboardHandler.extractURL() }.getOrNull()
                    }
            }
            // Allowing suggestions in private browsing rebuilds the sources with the engine's.
            var suggestionsAllowed by remember(request) { mutableStateOf(0) }
            val providers = remember(request, suggestionsAllowed) { SidebarSearch.providers(activity, request) { searchRequest = null } }
            val options =
                remember(request, showSelector, defaultEngine, searchState, clipboardLink) {
                    app.zeno.browser.ui.SearchOptions(
                        engines = if (showSelector) SidebarSearch.engines(activity) else emptyList(),
                        showEngineSelector = showSelector,
                        clipboardLink = clipboardLink,
                        extras = SearchExtrasFenix(activity),
                        privatePrompt = SidebarSearch.privatePrompt(activity, onAllowed = { suggestionsAllowed++ }, onLearnMore = { searchRequest = null }),
                        autocomplete = { text, engine -> SidebarSearch.autocomplete(activity, text, engine) },
                        onRemoveSuggestion = { item -> SidebarSearch.removeFromHistory(activity, item) },
                        closeOnKeyboardHide = modeStore.popupCloseOnKeyboardHide.value,
                        closeOnTapOutside = modeStore.popupCloseOnTapOutside.value,
                        defaultEngine = defaultEngine,
                        providersFor = { engine -> SidebarSearch.providers(activity, request, engine) { searchRequest = null } },
                        onSubmitWith = { text, engine ->
                            ZenoSearchTiming.onEnterTap(text, source = "sidebar_popup")
                            SidebarSearch.submit(activity, request, text, engine)
                            searchRequest = null
                        },
                        onSearchSettings = {
                            searchRequest = null
                            runCatching { sidebarNavController(activity)?.navigate(org.mozilla.fenix.NavGraphDirections.actionGlobalSearchEngineFragment()) }
                        },
                    )
                }
            // The pop-up lives outside the Sidebar's content: give it the Animations setting too.
            val effectiveLevel = app.zeno.browser.ui.effectiveAnimationLevel(activity, animations)
            CompositionLocalProvider(app.zeno.browser.ui.LocalSidebarMotion provides app.zeno.browser.ui.SidebarMotion(effectiveLevel)) {
            app.zeno.browser.ui.SearchPopup(
                request = request,
                providers = providers,
                onSubmit = { text ->
                    ZenoSearchTiming.onEnterTap(text, source = "sidebar_popup")
                    SidebarSearch.submit(activity, request, text)
                    searchRequest = null
                },
                onSuggestion = { item -> item.onSuggestionClicked?.invoke() },
                onDismiss = { searchRequest = null },
                options = options,
                onOpenHome =
                    if (request.newTab) {
                        {
                            searchRequest = null
                            openNewTab(activity, activity.browsingModeManager.mode.isPrivate)
                        }
                    } else {
                        null
                    },
            )
            }
        }
        var pendingCloseAllPrivate by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(activity) {
            ZenoTabsMenu.closeAllRequests.collect { request ->
                pendingCloseAllPrivate = request.private
            }
        }
        pendingCloseAllPrivate?.let { closePrivate ->
            AlertDialog(
                onDismissRequest = { pendingCloseAllPrivate = null },
                title = { Text(stringResource(R.string.tab_manager_close_all_tabs_dialog_title)) },
                text = { Text(stringResource(R.string.tab_manager_close_all_tabs_dialog_body)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingCloseAllPrivate = null
                            closeAllTabsInMode(activity, snackbarParent, closePrivate)
                        },
                    ) {
                        Text(stringResource(R.string.tab_manager_close_all_tabs_dialog_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingCloseAllPrivate = null }) {
                        Text(stringResource(R.string.tab_manager_close_all_tabs_dialog_cancel))
                    }
                },
            )
        }
        CompositionLocalProvider(LocalMediaPosition provides mediaPosition) {
            SidebarContent(
                state = state,
                onIntent = { handler.handle(it, state) },
                onDockedWidthChanged = { width -> onDockedWidthChanged(with(density) { width.roundToPx() }) },
                onOverlayActiveChanged = onOverlayActiveChanged,
            )
        }
        }
    }
}

/**
 * Closes all tabs in the given browsing mode ([private]), offers Undo, and returns to Home if
 * on the browser screen.
 */
private fun closeAllTabsInMode(
    activity: HomeActivity,
    snackbarParent: View,
    private: Boolean,
) {
    val components = activity.components
    val store = components.core.store
    val count = store.state.tabs.count { it.content.private == private }
    if (count == 0) {
        if (sidebarNavController(activity)?.currentDestination?.id == R.id.browserFragment) {
            runCatching { sidebarNavController(activity)?.navigate(NavGraphDirections.actionGlobalHome()) }
        }
        return
    }
    if (private) {
        components.useCases.tabsUseCases.removePrivateTabs()
    } else {
        components.useCases.tabsUseCases.removeNormalTabs()
    }
    activity.lifecycleScope.allowUndo(
        view = snackbarParent,
        settings = components.settings,
        message = activity.tabsClosedUndoMessage(count),
        undoActionTitle = activity.getString(R.string.snackbar_deleted_undo),
        onCancel = { components.useCases.tabsUseCases.undo.invoke() },
        operation = {},
    )
    if (sidebarNavController(activity)?.currentDestination?.id == R.id.browserFragment) {
        runCatching { sidebarNavController(activity)?.navigate(NavGraphDirections.actionGlobalHome()) }
    }
}

/**
 * Close unpinned tabs: closes a Space's Tab List, keeping its Pinned Tabs and the Essentials, and
 * offers Undo. If the tab on screen closed, lands on what's left of the Space.
 */
private fun closeUnpinnedTabs(
    activity: HomeActivity,
    snackbarParent: View,
    spaces: Spaces,
    essentials: Essentials,
    spaceId: String,
) {
    val components = activity.components
    val store = components.core.store
    val essentialTabs = essentials.linkedTabs.value.values.toSet()
    val tabIds = spaces.data.unpinnedTabsIn(spaceId, store.state.tabs, essentialTabs, spaces.pinnedLinks.value.values.toSet())
    if (tabIds.isEmpty()) return
    val snapshot = spaces.data
    val closedSelected = store.state.selectedTabId in tabIds
    components.useCases.tabsUseCases.removeTabs(tabIds)
    if (closedSelected && spaces.data.currentSpaceId == spaceId) {
        val target = spaces.data.switchTarget(spaceId, store.state.tabs, essentialTabs)
        if (target != null) components.useCases.tabsUseCases.selectTab(target) else openNewTab(activity, private = false, focus = false)
    }
    activity.lifecycleScope.allowUndo(
        view = snackbarParent,
        settings = components.settings,
        message = activity.resources.getQuantityString(R.plurals.zeno_closed_tabs, tabIds.size, tabIds.size),
        undoActionTitle = activity.getString(R.string.snackbar_deleted_undo),
        onCancel = {
            // The tabs come back in their Space.
            spaces.restore(snapshot)
            components.useCases.tabsUseCases.undo.invoke()
        },
        operation = {},
    )
}

/**
 * Deletes a Space: closes its tabs, lands on the neighbouring Space, and offers Undo (which brings
 * back the Space and its tabs).
 */
private fun deleteSpace(
    activity: HomeActivity,
    snackbarParent: View,
    spaces: Spaces,
    essentials: Essentials,
    spaceId: String,
) {
    val components = activity.components
    val store = components.core.store
    val tabIds = store.state.tabs.filter { !it.content.private && spaces.data.spaceOf(it.id) == spaceId }.map { it.id }
    val snapshot = spaces.delete(spaceId) ?: return
    if (tabIds.isNotEmpty()) components.useCases.tabsUseCases.removeTabs(tabIds)
    if (snapshot.currentSpaceId == spaceId) {
        val now = spaces.data
        val target = now.switchTarget(now.currentSpaceId, store.state.tabs, essentials.linkedTabs.value.values.toSet())
        if (target != null) components.useCases.tabsUseCases.selectTab(target) else openNewTab(activity, private = false)
    }
    val name = snapshot.spaces.firstOrNull { it.id == spaceId }?.name.orEmpty()
    activity.lifecycleScope.allowUndo(
        view = snackbarParent,
        settings = components.settings,
        message = activity.getString(R.string.zeno_space_deleted, name),
        undoActionTitle = activity.getString(R.string.snackbar_deleted_undo),
        onCancel = {
            spaces.restore(snapshot)
            if (tabIds.isNotEmpty()) components.useCases.tabsUseCases.undo.invoke()
        },
        operation = {},
    )
}

/**
 * The Browsing Mode Switch: switch Fenix's mode, then land on the newest tab of that mode, or a
 * new tab when there is none.
 */
private fun switchBrowsingMode(
    activity: HomeActivity,
    toPrivate: Boolean,
) {
    // Fenix restarts the screen for the new mode at once, as Iceraven does; the tab is chosen before then.
    activity.browsingModeManager.mode = BrowsingMode.fromBoolean(toPrivate)
    val newest = activity.components.core.store.state.tabs.lastOrNull { it.content.private == toPrivate }
    if (newest != null) {
        activity.components.useCases.tabsUseCases.selectTab(newest.id)
    } else {
        openNewTab(activity, toPrivate)
    }
}

private enum class TabTransitionKind { Open, Close, Switch }

/**
 * Plays a smooth, zero-flicker 200-280 ms transition on the browser content container when opening,
 * closing, or switching tabs. Never tears down GeckoView/SurfaceView and respects both Zeno's
 * animation setting and Android's system reduced-animation scale.
 */
private fun animateTabTransition(
    activity: HomeActivity,
    kind: TabTransitionKind,
) {
    val userLevel = PreferencesSidebarModeStore.get(activity).animations.value
    val level = app.zeno.browser.ui.effectiveAnimationLevel(activity, userLevel)
    if (level == AnimationLevel.Off) return

    val target = activity.findViewById<View>(R.id.container) ?: return
    target.animate().cancel()

    val density = activity.resources.displayMetrics.density
    val reduced = level == AnimationLevel.Reduced
    val durationMs =
        when (kind) {
            TabTransitionKind.Open -> if (reduced) 160L else 280L
            TabTransitionKind.Close -> if (reduced) 140L else 220L
            TabTransitionKind.Switch -> if (reduced) 140L else 210L
        }

    // Keep alpha well above 0 so no black/blank flash ever appears during GeckoView surface swaps.
    target.alpha = if (kind == TabTransitionKind.Open) 0.84f else 0.88f
    if (!reduced) {
        when (kind) {
            TabTransitionKind.Open -> {
                target.scaleX = 0.955f
                target.scaleY = 0.955f
                target.translationY = 18f * density
            }
            TabTransitionKind.Close -> {
                target.scaleX = 1.022f
                target.scaleY = 1.022f
                target.translationY = -10f * density
            }
            TabTransitionKind.Switch -> {
                target.scaleX = 0.985f
                target.scaleY = 0.985f
                target.translationY = 0f
            }
        }
    } else {
        target.scaleX = 1f
        target.scaleY = 1f
        target.translationY = 0f
    }

    target.animate()
        .alpha(1f)
        .scaleX(1f)
        .scaleY(1f)
        .translationY(0f)
        .setDuration(durationMs)
        .setInterpolator(app.zeno.browser.ui.ZenoAnimations.SettleInterpolator)
        .withEndAction {
            target.alpha = 1f
            target.scaleX = 1f
            target.scaleY = 1f
            target.translationY = 0f
        }
        .start()
}

/** Mirrors the Tab Strip's New Tab behaviour so both open tabs the same way. */
private fun openNewTab(
    activity: HomeActivity,
    private: Boolean,
    // Whether to start typing, as Fenix does for a new tab; not for an empty Space's home page.
    focus: Boolean = true,
) {
    app.zeno.browser.ui.ZenoAnimations.notifyNewTabOpened()
    app.zeno.browser.ui.ZenoAnimations.playNewTabReveal(activity, isPrivate = private)
    val settings = activity.components.settings
    if (settings.enableHomepageAsNewTab) {
        activity.components.useCases.fenixBrowserUseCases.addNewHomepageTab(private = private)
    } else {
        // In the Sidebar layout Fenix's toolbar is hidden: the Search Pop-up opens instead of a keyboard for it.
        val focus =
            SearchHandoff.focusFenixAddressBar(
                wants = focus && !settings.enableHomepageTrendingRecentSearch,
                toolbarHidden = SidebarGate.toolbarHidden.value,
                private = private,
            )
        runCatching { navController(activity)?.navigate(NavGraphDirections.actionGlobalHome(focusOnAddressBar = focus)) }
    }
}

private fun navController(activity: HomeActivity): NavController? = sidebarNavController(activity)

/** A Search Pop-up request: for the current tab, its search words or URL start the field; a new tab starts empty. */
private fun searchRequestFor(
    activity: HomeActivity,
    newTab: Boolean,
    placement: app.zeno.browser.ui.SearchPlacement = app.zeno.browser.ui.SearchPlacement.Centred,
    fromHome: Boolean = false,
): app.zeno.browser.ui.SearchRequest {
    val store = activity.components.core.store
    val selected = store.state.selectedTabId?.let { store.state.findTab(it) }
    val opensNewTab =
        ToolbarSearch.opensNewTab(
            asked = newTab,
            fromHome = fromHome,
            homeIsATab = activity.components.settings.enableHomepageAsNewTab,
            selectedPrivate = selected?.content?.private,
            private = activity.browsingModeManager.mode.isPrivate,
        )
    val current = selected?.takeUnless { opensNewTab }
    val text = app.zeno.browser.ui.searchStartingText(current?.content?.url, current?.content?.searchTerms)
    return app.zeno.browser.ui.SearchRequest(opensNewTab, text, placement)
}

/** Fenix's main navigation controller, for Zeno code that navigates. */
internal fun sidebarNavController(activity: HomeActivity): NavController? =
    (activity.supportFragmentManager.findFragmentById(R.id.container) as? NavHostFragment)?.navController

/**
 * Auto-Sleep, while the app is in the foreground: looks when it comes back and every minute after,
 * and puts to sleep the tabs unused for the Sleep Timer.
 */
@Composable
private fun RunAutoSleep(activity: HomeActivity) {
    val timer by PreferencesSidebarModeStore.get(activity).sleepTimer.collectAsState()
    LaunchedEffect(activity, timer) {
        if (timer == SleepTimer.Off) return@LaunchedEffect
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Sleep the completed restore, never a partial list: a cold start used to unload tabs
            // as they arrived (ticket 46).
            activity.components.core.store.stateFlow.first { it.restoreComplete }
            while (true) {
                val state = activity.components.core.store.state
                val due = AutoSleep.due(state.tabs, state.selectedTabId, SidebarGate.sleepingTabs.value, timer, System.currentTimeMillis())
                if (due.isNotEmpty()) sleepTabs(activity, due)
                kotlinx.coroutines.delay(AutoSleep.CHECK_EVERY_MS)
            }
        }
    }
}

/** Forgets sleeping ids of tabs the session restore no longer has (ticket 46). */
@Composable
private fun PruneSleepingTabs(activity: HomeActivity) {
    LaunchedEffect(activity) {
        val store = activity.components.core.store
        store.stateFlow.first { it.restoreComplete }
        val live = store.state.tabs.mapTo(HashSet()) { it.id }
        val kept = AutoSleep.pruned(SidebarGate.sleepingTabs.value, live)
        if (kept != SidebarGate.sleepingTabs.value) {
            SidebarGate.sleepingTabs.value = kept
            SleepingTabsStore.saveAsync(activity, kept)
        }
    }
}

/** Unload: the tabs sleep (their engine sessions are suspended); they reload when opened. */
private fun sleepTabs(
    activity: HomeActivity,
    tabIds: List<String>,
) {
    tabIds.forEach { activity.components.core.store.dispatch(EngineAction.SuspendEngineSessionAction(it)) }
    val updated = SidebarGate.sleepingTabs.value + tabIds
    SidebarGate.sleepingTabs.value = updated
    SleepingTabsStore.saveAsync(activity, updated)
}

/**
 * Icons for Sidebar items by address: the last real icon known on this device
 * (open tabs, earlier loads, desktop's from Zen Sync), else Fenix's loader, whose generated
 * letter icons are never kept as real ones.
 */
@Composable
private fun rememberItemIcons(
    activity: HomeActivity,
    urls: List<String>,
): SnapshotStateMap<String, Bitmap> {
    val icons = remember(activity) { mutableStateMapOf<String, Bitmap>() }
    val store = remember(activity) { IconStore.get(activity) }
    val version by store.version.collectAsState()
    // What the store knows, refreshed as it learns more.
    LaunchedEffect(urls, version) {
        val wanted = urls.distinct()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { wanted.associateWith { store.get(it) } }
            .forEach { (url, bitmap) -> if (bitmap != null && icons[url] !== bitmap) icons[url] = bitmap }
    }
    // Fenix's loader for addresses the store doesn't know (its own additions don't restart this).
    LaunchedEffect(urls) {
        val wanted = urls.distinct()
        val known = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { wanted.filter { store.get(it) != null }.toSet() }
        wanted.filter { it !in known && it !in icons }.forEach { url ->
            runCatching { activity.components.core.icons.loadIcon(IconRequest(url)).await() }
                .getOrNull()
                ?.let(SidebarIcons::realOrNull)
                ?.let { bitmap ->
                    icons[url] = bitmap
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { store.put(url, bitmap) }
                }
        }
    }
    return icons
}

/**
 * The screen Fenix's navigation is on. A screen restarted by a browsing mode switch starts on the
 * screen the switch left, so its Sidebar shows in the first frame instead of after navigation reports in.
 */
@Composable
private fun rememberCurrentScreen(activity: HomeActivity) =
    remember(activity) { mutableStateOf(ModeSwitchHold.takeScreenAtSwitch() ?: SidebarScreen.Other) }.also { screenState ->
        DisposableEffect(activity) {
            val controller = navController(activity)
            val listener =
                NavController.OnDestinationChangedListener { _, destination, _ ->
                    screenState.value =
                        SidebarScreen.after(
                            previous = screenState.value,
                            isHome = destination.id == R.id.homeFragment,
                            isBrowser = destination.id == R.id.browserFragment,
                            isDialog = destination.navigatorName == "dialog",
                        )
                }
            controller?.addOnDestinationChangedListener(listener)
            onDispose { controller?.removeOnDestinationChangedListener(listener) }
        }
    }
