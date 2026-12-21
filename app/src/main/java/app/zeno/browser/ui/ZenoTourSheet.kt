/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.app.Activity
import android.app.Dialog
import android.content.DialogInterface
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.DialogFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.search.SearchEngine
import mozilla.components.browser.state.state.availableSearchEngines
import mozilla.components.browser.state.state.searchEngines
import mozilla.components.browser.state.state.selectedOrDefaultSearchEngine
import mozilla.components.compose.base.theme.Theme
import mozilla.components.concept.engine.webextension.EnableSource
import mozilla.components.concept.engine.webextension.InstallationMethod
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.service.fxa.manager.SCOPE_PROFILE
import mozilla.components.service.fxa.manager.SCOPE_SYNC
import org.mozilla.fenix.R
import org.mozilla.fenix.components.accounts.FenixFxAEntryPoint
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.theme.FirefoxTheme
import app.zeno.browser.Essentials
import app.zeno.browser.PreferencesEssentialsRepository
import app.zeno.browser.PreferencesSidebarModeStore
import app.zeno.browser.SidebarMode
import app.zeno.browser.SidebarTier
import app.zeno.browser.Spaces
import app.zeno.browser.ZenoTour
import app.zeno.browser.theme.SpaceAccents
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import mozilla.components.ui.icons.R as iconsR

private const val UBLOCK_ORIGIN_ID = "uBlock0@raymondhill.net"
private const val UBLOCK_ORIGIN_FALLBACK_URL =
    "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"
private const val SETUP_PAGE_COUNT = 6

/** Full-screen Zen-inspired setup experience shown on first launch or from Zeno Settings. */
class ZenoTourSheet : DialogFragment() {
    private var launchingAuth = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_FRAME, R.style.ZenoTourDialog)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        super.onCreateDialog(savedInstanceState).apply {
            setCanceledOnTouchOutside(false)
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setContent {
                FirefoxTheme(theme = tourTheme()) {
                    ZenoTourContent(
                        onClose = { dismissAllowingStateLoss() },
                        onAuthLaunchStarted = { launchingAuth = true },
                        activity = requireActivity(),
                    )
                }
            }
        }

    override fun onStop() {
        super.onStop()
        // Dismiss silently once AuthCustomTabActivity covers the host so the setup sheet
        // never lingers behind authentication or stacks on return.
        if (launchingAuth) {
            launchingAuth = false
            dismissAllowingStateLoss()
        }
    }

    private fun tourTheme(): Theme {
        val night =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        return when {
            requireComponents.appStore.state.mode.isPrivate -> Theme.Private
            night -> Theme.Dark
            else -> Theme.Light
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        context?.let { ctx ->
            val app = ctx.applicationContext
            CoroutineScope(Dispatchers.IO).launch { ZenoTour.markSeen(app) }
        }
        super.onDismiss(dialog)
    }
}

private enum class SetupThemeChoice {
    System,
    Light,
    Dark,
}

private enum class AdBlockInstallState {
    Idle,
    Installing,
    Installed,
    Failed,
}

private data class SidebarAppChoice(
    val id: String,
    val title: String,
    val url: String,
    val iconRes: Int,
)

private val SetupSidebarApps =
    listOf(
        SidebarAppChoice("obsidian", "Obsidian", "https://obsidian.md", R.drawable.zeno_brand_obsidian),
        SidebarAppChoice("discord", "Discord", "https://discord.com", R.drawable.zeno_brand_discord),
        SidebarAppChoice("github", "GitHub", "https://github.com", R.drawable.zeno_zen_logo_github),
        SidebarAppChoice("slack", "Slack", "https://app.slack.com", R.drawable.zeno_brand_slack),
        SidebarAppChoice("notion", "Notion", "https://www.notion.so", R.drawable.zeno_brand_notion),
        SidebarAppChoice("calendar", "Calendar", "https://calendar.google.com", R.drawable.zeno_brand_calendar),
        SidebarAppChoice("figma", "Figma", "https://www.figma.com", R.drawable.zeno_brand_figma),
        SidebarAppChoice("youtube", "YouTube", "https://www.youtube.com", R.drawable.zeno_brand_youtube),
        SidebarAppChoice("chatgpt", "ChatGPT", "https://chatgpt.com", R.drawable.zeno_brand_chatgpt),
    )

@Composable
internal fun ZenoTourContent(
    onClose: () -> Unit,
    onAuthLaunchStarted: () -> Unit = {},
    activity: Activity? = null,
) {
    val context = LocalContext.current
    val hostContext = activity ?: context
    val components = remember(hostContext) { runCatching { hostContext.components }.getOrNull() }
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(pageCount = { SETUP_PAGE_COUNT })

    // Step 0: Space colors & theme
    val modeStore = remember(hostContext) { PreferencesSidebarModeStore.get(hostContext) }
    var selectedAccentKey by remember { mutableStateOf(modeStore.accent.value) }
    var accentIntensity by remember { mutableFloatStateOf(0.55f) }
    var themeChoice by remember {
        mutableStateOf(
            runCatching {
                val settings = components?.settings
                when {
                    settings?.shouldUseLightTheme == true -> SetupThemeChoice.Light
                    settings?.shouldUseDarkTheme == true -> SetupThemeChoice.Dark
                    else -> SetupThemeChoice.System
                }
            }.getOrDefault(SetupThemeChoice.Dark),
        )
    }

    // Step 1: Search engines (exclude built-in application shortcuts like Bookmarks / History)
    val availableEngines =
        remember(components) {
            val searchState = components?.core?.store?.state?.search
            val all =
                (searchState?.searchEngines.orEmpty() + searchState?.availableSearchEngines.orEmpty())
                    .filter { it.type != SearchEngine.Type.APPLICATION }
                    .distinctBy { it.id }
            val priority = listOf("google", "bing", "duckduckgo")
            all.sortedWith(
                compareBy<SearchEngine> { engine ->
                    val idx = priority.indexOfFirst { engine.name.contains(it, ignoreCase = true) }
                    if (idx >= 0) idx else priority.size
                }.thenBy { it.name },
            )
        }
    val currentDefaultEngineId =
        components?.core?.store?.state?.search?.selectedOrDefaultSearchEngine?.id
    var selectedEngineId by remember(currentDefaultEngineId, availableEngines) {
        mutableStateOf(
            availableEngines.firstOrNull { it.id == currentDefaultEngineId }?.id
                ?: availableEngines.firstOrNull()?.id,
        )
    }

    // Step 2: Adblock (uBlock Origin)
    var blockAdsSelected by remember { mutableStateOf(true) }
    var adBlockInstallState by remember { mutableStateOf(AdBlockInstallState.Idle) }
    LaunchedEffect(components) {
        if (components != null) {
            val existing = runCatching { components.addonManager.getAddonByID(UBLOCK_ORIGIN_ID) }.getOrNull()
            if (existing?.isInstalled() == true && existing.isEnabled() && existing.isAllowedInPrivateBrowsing()) {
                adBlockInstallState = AdBlockInstallState.Installed
            }
        }
    }

    // Step 3: Sidebar apps
    val selectedAppIds = remember { mutableStateListOf<String>() }

    // Step 4 (Final step): Firefox Account sign-in
    val syncAccountState =
        components?.backgroundServices?.syncStore?.observeAsComposableState { it.account }
    val fxaAccount = syncAccountState?.value
    var fxaStartFresh by remember { mutableStateOf(false) }
    var isLaunchingAuth by remember { mutableStateOf(false) }
    LaunchedEffect(fxaAccount) {
        if (fxaAccount != null) {
            fxaStartFresh = false
            isLaunchingAuth = false
        }
    }
    LaunchedEffect(isLaunchingAuth) {
        if (isLaunchingAuth) {
            // Safety reset if authentication activity fails to stop this dialog.
            delay(3000L)
            isLaunchingAuth = false
        }
    }

    val activeAccent = SpaceAccents.of(selectedAccentKey)
    val isDarkSurface =
        when (themeChoice) {
            SetupThemeChoice.Dark -> true
            SetupThemeChoice.Light -> false
            SetupThemeChoice.System -> isSystemInDarkTheme()
        }
    val animatedAccentColor by animateColorAsState(
        targetValue = if (isDarkSurface) activeAccent.dark else activeAccent.light,
        animationSpec = tween(durationMillis = 350),
        label = "setup_accent",
    )

    val bgBase = if (isDarkSurface) Color(0xFF141316) else Color(0xFFF4F1EC)
    val bgTintTop = animatedAccentColor.copy(alpha = (if (isDarkSurface) 0.22f else 0.16f) * accentIntensity.coerceIn(0.25f, 1f))
    val bgTintBottom = animatedAccentColor.copy(alpha = (if (isDarkSurface) 0.14f else 0.10f) * accentIntensity.coerceIn(0.25f, 1f))
    val onBg = if (isDarkSurface) Color(0xFFF6F4F2) else Color(0xFF1A191B)
    val onBgMuted = if (isDarkSurface) Color(0xFFB5B0B8) else Color(0xFF5D5960)
    val cardBg = if (isDarkSurface) Color(0xFF212026).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.84f)
    val cardBorder = if (isDarkSurface) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.09f)

    fun applyThemeChoice(choice: SetupThemeChoice) {
        themeChoice = choice
        val settings = components?.settings ?: return
        when (choice) {
            SetupThemeChoice.System -> {
                settings.shouldFollowDeviceTheme = true
                settings.shouldUseLightTheme = false
                settings.shouldUseDarkTheme = false
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
            SetupThemeChoice.Light -> {
                settings.shouldFollowDeviceTheme = false
                settings.shouldUseLightTheme = true
                settings.shouldUseDarkTheme = false
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
            SetupThemeChoice.Dark -> {
                settings.shouldFollowDeviceTheme = false
                settings.shouldUseLightTheme = false
                settings.shouldUseDarkTheme = true
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            }
        }
    }

    fun applyAccentColor(key: String) {
        selectedAccentKey = key
        modeStore.accent.set(key)
        runCatching {
            val spaces = Spaces.get(hostContext)
            val current = spaces.data.current
            spaces.edit(current.id, current.name, current.icon, key)
        }
    }

    fun triggerUBlockOriginInstall() {
        if (components == null || adBlockInstallState == AdBlockInstallState.Installing) return
        adBlockInstallState = AdBlockInstallState.Installing
        scope.launch {
            runCatching {
                val addonManager = components.addonManager
                val existing = withContext(Dispatchers.IO) { addonManager.getAddonByID(UBLOCK_ORIGIN_ID) }
                if (existing != null && existing.isInstalled()) {
                    if (!existing.isEnabled()) {
                        addonManager.enableAddon(
                            existing,
                            EnableSource.USER,
                            onSuccess = { enabled ->
                                addonManager.setAddonAllowedInPrivateBrowsing(
                                    enabled,
                                    true,
                                    onSuccess = { adBlockInstallState = AdBlockInstallState.Installed },
                                    onError = { adBlockInstallState = AdBlockInstallState.Failed },
                                )
                            },
                            onError = { adBlockInstallState = AdBlockInstallState.Failed },
                        )
                    } else {
                        addonManager.setAddonAllowedInPrivateBrowsing(
                            existing,
                            true,
                            onSuccess = { adBlockInstallState = AdBlockInstallState.Installed },
                            onError = { adBlockInstallState = AdBlockInstallState.Failed },
                        )
                    }
                    return@runCatching
                }

                val remoteAddon =
                    withContext(Dispatchers.IO) {
                        runCatching { components.addonsProvider.getAddonByID(UBLOCK_ORIGIN_ID) }.getOrNull()
                    }
                val downloadUrl = remoteAddon?.downloadUrl ?: UBLOCK_ORIGIN_FALLBACK_URL
                addonManager.installAddon(
                    url = downloadUrl,
                    installationMethod = InstallationMethod.MANAGER,
                    onSuccess = { installed ->
                        addonManager.setAddonAllowedInPrivateBrowsing(
                            installed,
                            true,
                            onSuccess = { adBlockInstallState = AdBlockInstallState.Installed },
                            onError = { adBlockInstallState = AdBlockInstallState.Installed },
                        )
                    },
                    onError = { adBlockInstallState = AdBlockInstallState.Failed },
                )
            }.onFailure {
                adBlockInstallState = AdBlockInstallState.Failed
            }
        }
    }

    fun saveSelectedSidebarApps() {
        if (selectedAppIds.isEmpty()) return
        runCatching {
            val essentials = Essentials(PreferencesEssentialsRepository.get(hostContext))
            SetupSidebarApps.filter { it.id in selectedAppIds }.forEach { app ->
                essentials.pinUrl(url = app.url, title = app.title)
            }
        }
    }

    fun launchFirefoxSignIn() {
        if (isLaunchingAuth) return
        isLaunchingAuth = true
        ZenoTour.markSeen(hostContext.applicationContext)
        onAuthLaunchStarted()
        val authFeature = components?.services?.accountsAuthFeature
        if (authFeature == null) {
            isLaunchingAuth = false
            onClose()
            return
        }
        authFeature.beginAuthentication(
            hostContext,
            FenixFxAEntryPoint.NewUserOnboarding,
            setOf(SCOPE_PROFILE, SCOPE_SYNC),
        )
    }

    fun handleNextOrFinish() {
        when (pagerState.currentPage) {
            1 -> {
                val chosenEngine = availableEngines.firstOrNull { it.id == selectedEngineId }
                if (chosenEngine != null) {
                    components?.useCases?.searchUseCases?.selectSearchEngine?.invoke(chosenEngine)
                }
                scope.launch { pagerState.animateScrollToPage(2) }
            }
            2 -> {
                if (blockAdsSelected && adBlockInstallState == AdBlockInstallState.Idle) {
                    triggerUBlockOriginInstall()
                }
                scope.launch { pagerState.animateScrollToPage(3) }
            }
            3 -> {
                saveSelectedSidebarApps()
                scope.launch { pagerState.animateScrollToPage(4) }
            }
            4 -> {
                scope.launch { pagerState.animateScrollToPage(5) }
            }
            5 -> {
                if (!fxaStartFresh && fxaAccount == null) {
                    launchFirefoxSignIn()
                } else {
                    ZenoTour.markSeen(hostContext.applicationContext)
                    onClose()
                }
            }
            else -> {
                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
            }
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(bgBase)
                .background(
                    Brush.radialGradient(
                        colors = listOf(bgTintTop, Color.Transparent),
                        center = Offset(200f, 300f),
                        radius = 1300f,
                    ),
                )
                .background(
                    Brush.radialGradient(
                        colors = listOf(bgTintBottom, Color.Transparent),
                        center = Offset(1100f, 1500f),
                        radius = 1200f,
                    ),
                )
                .pointerInput(Unit) { detectTapGestures { } },
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
        ) {
            val wideLayout = maxWidth >= 640.dp

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                modifier = Modifier.fillMaxSize().clipToBounds(),
            ) { pageIndex ->
                val (title, body) = stepCopy(pageIndex)
                val primaryLabel =
                    when {
                        pageIndex < SETUP_PAGE_COUNT - 1 -> stringResource(R.string.zeno_tour_next)
                        !fxaStartFresh && fxaAccount == null -> stringResource(R.string.preferences_sign_in)
                        else -> stringResource(R.string.zeno_setup_finish)
                    }

                val interactivePanel: @Composable () -> Unit = {
                    when (pageIndex) {
                        0 ->
                            SpaceColorsSetupPanel(
                                themeChoice = themeChoice,
                                selectedAccentKey = selectedAccentKey,
                                intensity = accentIntensity,
                                isDark = isDarkSurface,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                onBg = onBg,
                                onBgMuted = onBgMuted,
                                onThemeChange = ::applyThemeChoice,
                                onAccentChange = ::applyAccentColor,
                                onIntensityChange = { accentIntensity = it },
                            )
                        1 ->
                            SearchEngineSetupPanel(
                                engines = availableEngines,
                                selectedEngineId = selectedEngineId,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                accentColor = animatedAccentColor,
                                onBg = onBg,
                                onSelect = { engine ->
                                    selectedEngineId = engine.id
                                    components?.useCases?.searchUseCases?.selectSearchEngine?.invoke(engine)
                                },
                            )
                        2 ->
                            AdBlockSetupPanel(
                                blockAdsSelected = blockAdsSelected,
                                installState = adBlockInstallState,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                accentColor = animatedAccentColor,
                                onBg = onBg,
                                onBgMuted = onBgMuted,
                                onSelectYes = {
                                    blockAdsSelected = true
                                    triggerUBlockOriginInstall()
                                },
                                onSelectNo = { blockAdsSelected = false },
                            )
                        3 ->
                            SidebarAppsSetupPanel(
                                selectedIds = selectedAppIds,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                accentColor = animatedAccentColor,
                                onToggleApp = { id ->
                                    if (id in selectedAppIds) {
                                        selectedAppIds.remove(id)
                                    } else {
                                        selectedAppIds.add(id)
                                    }
                                },
                            )
                        4 ->
                            VerticalTabsTutorialPanel(
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                accentColor = animatedAccentColor,
                                onBg = onBg,
                                onBgMuted = onBgMuted,
                            )
                        else ->
                            FxASignInSetupPanel(
                                signedInEmail = fxaAccount?.email,
                                startFreshSelected = fxaStartFresh,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                accentColor = animatedAccentColor,
                                onBg = onBg,
                                onBgMuted = onBgMuted,
                                onSelectSignIn = { fxaStartFresh = false },
                                onSelectStartFresh = { fxaStartFresh = true },
                            )
                    }
                }

                if (wideLayout) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 40.dp, vertical = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(0.42f).fillMaxHeight(),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            SetupHeaderRow(
                                showBack = pageIndex > 0,
                                onBack = { scope.launch { pagerState.animateScrollToPage(pageIndex - 1) } },
                                onSkip = {
                                    ZenoTour.markSeen(hostContext.applicationContext)
                                    onClose()
                                },
                                onBgMuted = onBgMuted,
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                color = onBg,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodyLarge,
                                color = onBgMuted,
                            )
                            Spacer(Modifier.height(28.dp))
                            SetupPrimaryButton(
                                label = primaryLabel,
                                isDark = isDarkSurface,
                                loading = pageIndex == SETUP_PAGE_COUNT - 1 && isLaunchingAuth,
                                onClick = ::handleNextOrFinish,
                            )
                            if (pageIndex == 3) {
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = { scope.launch { pagerState.animateScrollToPage(4) } },
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                ) {
                                    Text(stringResource(R.string.zeno_setup_apps_skip), color = onBgMuted)
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                            SetupPageDots(
                                current = pageIndex,
                                count = SETUP_PAGE_COUNT,
                                activeColor = animatedAccentColor,
                                mutedColor = cardBorder,
                            )
                        }
                        Box(
                            modifier = Modifier.weight(0.58f).fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            interactivePanel()
                        }
                    }
                } else {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 20.dp),
                    ) {
                        SetupHeaderRow(
                            showBack = pageIndex > 0,
                            onBack = { scope.launch { pagerState.animateScrollToPage(pageIndex - 1) } },
                            onSkip = {
                                ZenoTour.markSeen(hostContext.applicationContext)
                                onClose()
                            },
                            onBgMuted = onBgMuted,
                        )
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                        ) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = onBg,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = onBgMuted,
                            )
                            Spacer(Modifier.height(22.dp))
                            interactivePanel()
                            Spacer(Modifier.height(16.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        SetupPageDots(
                            current = pageIndex,
                            count = SETUP_PAGE_COUNT,
                            activeColor = animatedAccentColor,
                            mutedColor = cardBorder,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                        Spacer(Modifier.height(12.dp))
                        SetupPrimaryButton(
                            label = primaryLabel,
                            isDark = isDarkSurface,
                            loading = pageIndex == SETUP_PAGE_COUNT - 1 && isLaunchingAuth,
                            onClick = ::handleNextOrFinish,
                        )
                        if (pageIndex == 3) {
                            TextButton(
                                onClick = { scope.launch { pagerState.animateScrollToPage(4) } },
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            ) {
                                Text(stringResource(R.string.zeno_setup_apps_skip), color = onBgMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun stepCopy(index: Int): Pair<String, String> =
    when (index) {
        0 -> stringResource(R.string.zeno_setup_colors_title) to stringResource(R.string.zeno_setup_colors_body)
        1 -> stringResource(R.string.zeno_setup_search_title) to stringResource(R.string.zeno_setup_search_body)
        2 -> stringResource(R.string.zeno_setup_adblock_title) to stringResource(R.string.zeno_setup_adblock_body)
        3 -> stringResource(R.string.zeno_setup_apps_title) to stringResource(R.string.zeno_setup_apps_body)
        4 -> stringResource(R.string.zeno_setup_vertical_tabs_title) to stringResource(R.string.zeno_setup_vertical_tabs_body)
        else -> stringResource(R.string.zeno_setup_fxa_title) to stringResource(R.string.zeno_setup_fxa_body)
    }

@Composable
private fun SetupHeaderRow(
    showBack: Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onBgMuted: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            Row(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onBack)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                    contentDescription = stringResource(R.string.zeno_tour_back),
                    modifier = Modifier.size(18.dp),
                    tint = onBgMuted,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.zeno_tour_back),
                    style = MaterialTheme.typography.labelLarge,
                    color = onBgMuted,
                )
            }
        } else {
            Spacer(Modifier.width(1.dp))
        }
        TextButton(onClick = onSkip) {
            Text(text = stringResource(R.string.zeno_tour_skip), color = onBgMuted)
        }
    }
}

@Composable
private fun SetupPrimaryButton(
    label: String,
    isDark: Boolean,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (isDark) Color(0xFF161518) else Color.White
    Button(
        onClick = onClick,
        enabled = !loading,
        shape = RoundedCornerShape(12.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = if (isDark) Color(0xFFEDEDEF) else Color(0xFF1C1B1F),
                contentColor = contentColor,
                disabledContainerColor = if (isDark) Color(0xFFEDEDEF).copy(alpha = 0.7f) else Color(0xFF1C1B1F).copy(alpha = 0.7f),
                disabledContentColor = contentColor,
            ),
        modifier = Modifier.fillMaxWidth().height(50.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = contentColor,
            )
        } else {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
private fun SetupPageDots(
    current: Int,
    count: Int,
    activeColor: Color,
    mutedColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { idx ->
            Box(
                Modifier
                    .size(if (idx == current) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (idx == current) activeColor else mutedColor),
            )
        }
    }
}

@Composable
private fun SetupRadioCard(
    label: String,
    selected: Boolean,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onBg: Color,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val borderColor = if (selected) accentColor.copy(alpha = 0.85f) else cardBorder
    val borderWidth = if (selected) 1.5.dp else 1.dp
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
                .clickable(role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = if (trailingIcon != null) 10.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (selected) accentColor else cardBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(accentColor))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = onBg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(onBg.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                trailingIcon()
            }
        }
    }
}

@Composable
private fun FxASignInSetupPanel(
    signedInEmail: String?,
    startFreshSelected: Boolean,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onBg: Color,
    onBgMuted: Color,
    onSelectSignIn: () -> Unit,
    onSelectStartFresh: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SetupRadioCard(
            label = stringResource(R.string.zeno_setup_fxa_option_signin),
            subtitle = signedInEmail?.let { stringResource(R.string.zeno_setup_fxa_signed_in, it) },
            selected = !startFreshSelected,
            cardBg = cardBg,
            cardBorder = cardBorder,
            accentColor = accentColor,
            onBg = onBg,
            onClick = onSelectSignIn,
            trailingIcon = {
                Image(
                    painter = painterResource(R.drawable.ic_fx_accounts_avatar),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                )
            },
        )
        SetupRadioCard(
            label = stringResource(R.string.zeno_setup_fxa_option_fresh),
            selected = startFreshSelected,
            cardBg = cardBg,
            cardBorder = cardBorder,
            accentColor = accentColor,
            onBg = onBg,
            onClick = onSelectStartFresh,
        )
        if (signedInEmail == null && !startFreshSelected) {
            Text(
                text = stringResource(R.string.preferences_sign_in_description),
                style = MaterialTheme.typography.bodySmall,
                color = onBgMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SpaceColorsSetupPanel(
    themeChoice: SetupThemeChoice,
    selectedAccentKey: String,
    intensity: Float,
    isDark: Boolean,
    cardBg: Color,
    cardBorder: Color,
    onBg: Color,
    onBgMuted: Color,
    onThemeChange: (SetupThemeChoice) -> Unit,
    onAccentChange: (String) -> Unit,
    onIntensityChange: (Float) -> Unit,
) {
    val activeAccent = SpaceAccents.of(selectedAccentKey)
    val swatchColor = if (isDark) activeAccent.dark else activeAccent.light
    var dialAngle by remember { mutableFloatStateOf(40f) }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Theme mode segmented bar: System / Light / Dark
        Row(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(onBg.copy(alpha = 0.06f))
                    .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemeModeIconChip(
                iconRes = R.drawable.zeno_zen_star_1,
                selected = themeChoice == SetupThemeChoice.System,
                onBg = onBg,
                onClick = { onThemeChange(SetupThemeChoice.System) },
            )
            ThemeModeIconChip(
                iconRes = iconsR.drawable.mozac_ic_sun_24,
                selected = themeChoice == SetupThemeChoice.Light,
                onBg = onBg,
                onClick = { onThemeChange(SetupThemeChoice.Light) },
            )
            ThemeModeIconChip(
                iconRes = R.drawable.zeno_zen_moon,
                selected = themeChoice == SetupThemeChoice.Dark,
                onBg = onBg,
                onClick = { onThemeChange(SetupThemeChoice.Dark) },
            )
        }

        Spacer(Modifier.height(14.dp))

        // Gradient preview canvas
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    swatchColor.copy(alpha = 0.35f * intensity),
                                    onBg.copy(alpha = 0.04f),
                                ),
                        ),
                    )
                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp)),
        ) {
            Text(
                text = stringResource(R.string.zeno_setup_colors_hint),
                style = MaterialTheme.typography.labelMedium,
                color = onBgMuted,
                modifier = Modifier.align(Alignment.Center),
            )
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(
                    text = "+",
                    color = onBgMuted,
                    fontSize = 18.sp,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable { onIntensityChange((intensity + 0.15f).coerceAtMost(1f)) }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                Text(
                    text = "−",
                    color = onBgMuted,
                    fontSize = 18.sp,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable { onIntensityChange((intensity - 0.15f).coerceAtLeast(0.25f)) }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                Text(
                    text = "°°",
                    color = onBgMuted,
                    fontSize = 16.sp,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable {
                                val nextIdx = (SpaceAccents.all.indexOfFirst { it.key == selectedAccentKey } + 1) % SpaceAccents.all.size
                                onAccentChange(SpaceAccents.all[nextIdx].key)
                            }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Color swatches row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpaceAccents.all.forEach { option ->
                val chosen = option.key == selectedAccentKey
                val color = if (isDark) option.dark else option.light
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(color)
                            .then(
                                if (chosen) Modifier.border(2.5.dp, onBg, CircleShape) else Modifier,
                            )
                            .clickable(role = Role.RadioButton) { onAccentChange(option.key) },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Wavy line + dial matching Zen desktop page 6
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Canvas(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clickable {
                            val next = (intensity + 0.2f).let { if (it > 1f) 0.35f else it }
                            onIntensityChange(next)
                        },
            ) {
                val path = Path()
                val waves = 6.5f
                val amplitude = size.height * 0.35f * intensity
                val midY = size.height / 2f
                val steps = 120
                for (i in 0..steps) {
                    val t = i / steps.toFloat()
                    val x = t * size.width
                    val y = midY + sin(t * waves * 2f * PI.toFloat()) * amplitude
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = swatchColor.copy(alpha = 0.85f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(onBg.copy(alpha = 0.08f))
                        .border(1.dp, cardBorder, CircleShape)
                        .clickable { dialAngle = (dialAngle + 45f) % 360f },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val rad = Math.toRadians(dialAngle.toDouble())
                    val r = size.minDimension * 0.3f
                    val dotCenter =
                        Offset(
                            x = center.x + (r * cos(rad)).toFloat(),
                            y = center.y + (r * sin(rad)).toFloat(),
                        )
                    drawCircle(color = swatchColor, radius = 3.dp.toPx(), center = dotCenter)
                }
            }
        }
    }
}

@Composable
private fun ThemeModeIconChip(
    iconRes: Int,
    selected: Boolean,
    onBg: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (selected) onBg.copy(alpha = 0.14f) else Color.Transparent)
                .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = if (selected) onBg else onBg.copy(alpha = 0.55f),
        )
    }
}

@Composable
private fun SearchEngineSetupPanel(
    engines: List<SearchEngine>,
    selectedEngineId: String?,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onBg: Color,
    onSelect: (SearchEngine) -> Unit,
) {
    val shown = remember(engines) { engines.take(5) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        shown.forEach { engine ->
            val iconBitmap: Bitmap? = engine.icon
            SetupRadioCard(
                label = engine.name,
                selected = engine.id == selectedEngineId,
                cardBg = cardBg,
                cardBorder = cardBorder,
                accentColor = accentColor,
                onBg = onBg,
                onClick = { onSelect(engine) },
                trailingIcon = {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(30.dp).clip(CircleShape),
                        )
                    } else {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_search_24),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = onBg,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun AdBlockSetupPanel(
    blockAdsSelected: Boolean,
    installState: AdBlockInstallState,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onBg: Color,
    onBgMuted: Color,
    onSelectYes: () -> Unit,
    onSelectNo: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SetupRadioCard(
            label = stringResource(R.string.zeno_setup_adblock_yes),
            selected = blockAdsSelected,
            cardBg = cardBg,
            cardBorder = cardBorder,
            accentColor = accentColor,
            onBg = onBg,
            onClick = onSelectYes,
            trailingIcon = {
                Icon(
                    painter = painterResource(R.drawable.zeno_brand_ublock),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(30.dp),
                )
            },
        )
        SetupRadioCard(
            label = stringResource(R.string.zeno_setup_adblock_no),
            selected = !blockAdsSelected,
            cardBg = cardBg,
            cardBorder = cardBorder,
            accentColor = accentColor,
            onBg = onBg,
            onClick = onSelectNo,
        )
        when (installState) {
            AdBlockInstallState.Installing ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accentColor)
                    Text(
                        text = stringResource(R.string.zeno_setup_adblock_installing),
                        style = MaterialTheme.typography.bodySmall,
                        color = onBgMuted,
                    )
                }
            AdBlockInstallState.Installed ->
                Text(
                    text = stringResource(R.string.zeno_setup_adblock_installed),
                    style = MaterialTheme.typography.bodySmall,
                    color = accentColor,
                    textAlign = TextAlign.Center,
                )
            AdBlockInstallState.Failed ->
                Text(
                    text = stringResource(R.string.zeno_setup_adblock_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = onBgMuted,
                    textAlign = TextAlign.Center,
                )
            AdBlockInstallState.Idle -> Unit
        }
    }
}

@Composable
private fun SidebarAppsSetupPanel(
    selectedIds: List<String>,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onToggleApp: (String) -> Unit,
) {
    Column(
        modifier = Modifier.widthIn(max = 360.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SetupSidebarApps.chunked(3).forEach { rowApps ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                rowApps.forEach { app ->
                    val selected = app.id in selectedIds
                    val monochrome =
                        app.iconRes == R.drawable.zeno_zen_logo_github ||
                            app.iconRes == R.drawable.zeno_brand_notion ||
                            app.iconRes == R.drawable.zeno_brand_chatgpt
                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(84.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (selected) accentColor.copy(alpha = 0.22f) else cardBg,
                                )
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) accentColor else cardBorder,
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .clickable { onToggleApp(app.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(app.iconRes),
                            contentDescription = app.title,
                            modifier = Modifier.size(34.dp),
                            tint = if (monochrome) Color.White else Color.Unspecified,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The modes the tour draws: a tablet and a large phone show all three; a phone only the two it
 * offers (`SidebarMode.available`), Collapsed and Compact.
 */
internal fun tourModes(phone: Boolean): List<SidebarMode> =
    if (phone) {
        listOf(SidebarMode.Collapsed, SidebarMode.AutoHide)
    } else {
        SidebarMode.available(SidebarTier.Tablet)
    }

@Composable
private fun VerticalTabsTutorialPanel(
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onBg: Color,
    onBgMuted: Color,
) {
    var sidebarOpen by remember { mutableStateOf(false) }
    var hasTriedOpen by remember { mutableStateOf(false) }
    var hasTriedClose by remember { mutableStateOf(false) }

    val transition = rememberInfiniteTransition(label = "vertical_tabs_tutorial_arrow")
    val arrowProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "arrow_progress",
    )

    val drawerWidth = 112.dp
    val animatedDrawerOffset by animateDpAsState(
        targetValue = if (sidebarOpen) 0.dp else -drawerWidth,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
        label = "demo_drawer_offset",
    )

    val statusText =
        when {
            hasTriedOpen && hasTriedClose -> stringResource(R.string.zeno_setup_vertical_tabs_tried)
            sidebarOpen -> stringResource(R.string.zeno_setup_vertical_tabs_try_close_hint)
            else -> stringResource(R.string.zeno_setup_vertical_tabs_try_hint)
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Interactive phone browser screen illustration
        Box(
            modifier =
                Modifier
                    .width(216.dp)
                    .height(320.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(cardBg)
                    .border(2.dp, cardBorder, RoundedCornerShape(24.dp))
                    .pointerInput(sidebarOpen) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                            onDragEnd = {
                                if (!sidebarOpen && totalDrag > 32f) {
                                    sidebarOpen = true
                                    hasTriedOpen = true
                                } else if (sidebarOpen && totalDrag < -32f) {
                                    sidebarOpen = false
                                    hasTriedClose = true
                                }
                            },
                        )
                    },
        ) {
            // Mock webpage content lines
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(0.55f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(onBgMuted.copy(alpha = 0.22f)),
                )
                repeat(4) { idx ->
                    Box(
                        Modifier
                            .fillMaxWidth(if (idx == 3) 0.7f else 1f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(onBgMuted.copy(alpha = 0.14f)),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(onBgMuted.copy(alpha = 0.10f)),
                )
            }

            // Mock bottom address bar
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .fillMaxWidth()
                        .height(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(onBgMuted.copy(alpha = 0.16f)),
            )

            // Animated swipe hint arrow pointing from left handle to right when closed
            if (!sidebarOpen) {
                Canvas(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val y = size.height * 0.60f
                    val startX = 18.dp.toPx()
                    val endX = startX + 76.dp.toPx() * arrowProgress
                    val alpha = (1f - arrowProgress * 0.3f).coerceIn(0.25f, 1f)
                    val color = accentColor.copy(alpha = alpha)
                    drawLine(
                        color = color,
                        start = Offset(startX, y),
                        end = Offset(endX, y),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    if (endX - startX > 10.dp.toPx()) {
                        val head = 7.dp.toPx()
                        drawLine(
                            color = color,
                            start = Offset(endX, y),
                            end = Offset(endX - head, y - head),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = color,
                            start = Offset(endX, y),
                            end = Offset(endX - head, y + head),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            // Interactive mini sidebar drawer
            if (animatedDrawerOffset > -drawerWidth + 1.dp) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .width(drawerWidth)
                            .padding(end = 0.dp)
                            .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
                            .padding(horizontal = 10.dp, vertical = 22.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(5) { idx ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (idx == 0) accentColor.copy(alpha = 0.22f) else onBgMuted.copy(alpha = 0.1f),
                                        )
                                        .padding(horizontal = 8.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (idx == 0) accentColor else onBgMuted.copy(alpha = 0.4f)),
                                )
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(onBgMuted.copy(alpha = 0.35f)),
                                )
                            }
                        }
                    }
                }
            }

            // Highlighted pull-handle marker on the left edge at ~60% height
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 166.dp)
                        .size(width = 34.dp, height = 64.dp)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                if (sidebarOpen) {
                                    sidebarOpen = false
                                    hasTriedClose = true
                                } else {
                                    sidebarOpen = true
                                    hasTriedOpen = true
                                }
                            },
                        ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(width = 11.dp, height = 52.dp)
                            .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                            .background(accentColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 2.5.dp, height = 18.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.9f)),
                    )
                }
            }
        }

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (hasTriedOpen && hasTriedClose) accentColor else onBgMuted,
            textAlign = TextAlign.Center,
            fontWeight = if (hasTriedOpen && hasTriedClose) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
