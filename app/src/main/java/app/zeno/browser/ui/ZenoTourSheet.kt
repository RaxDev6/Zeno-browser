/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.service.fxa.manager.SCOPE_PROFILE
import mozilla.components.service.fxa.manager.SCOPE_SYNC
import org.mozilla.fenix.R
import org.mozilla.fenix.components.accounts.FenixFxAEntryPoint
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.gecko.GeckoProvider
import org.mozilla.fenix.theme.FirefoxTheme
import app.zeno.browser.AnimationLevel
import app.zeno.browser.Essentials
import app.zeno.browser.PreferencesEssentialsRepository
import app.zeno.browser.PreferencesSidebarModeStore
import app.zeno.browser.SidebarMode
import app.zeno.browser.SidebarModeStore
import app.zeno.browser.SidebarTier
import app.zeno.browser.Spaces
import app.zeno.browser.ZenoTour
import app.zeno.browser.theme.SpaceAccents
import app.zeno.browser.theme.ZenoMotion
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.cos
import kotlin.math.sin
import mozilla.components.ui.icons.R as iconsR

private const val SETUP_PAGE_COUNT = 7

/**
 * Lightweight, GPU-friendly motion helper for the onboarding flow.
 * Respects Zeno's Animations setting (Full / Reduced / Off) and Android's system
 * reduced-motion accessibility scales — when off, every transition is instant.
 */
private data class OnboardingMotion(
    val level: AnimationLevel,
    val systemReduced: Boolean,
) {
    val isActive: Boolean
        get() = level != AnimationLevel.Off && !systemReduced

    val allowsMovement: Boolean
        get() = level == AnimationLevel.Full && !systemReduced

    fun <T> fadeSpec(durationMs: Int = 200): FiniteAnimationSpec<T> =
        when {
            !isActive -> snap()
            level == AnimationLevel.Reduced -> tween(minOf(durationMs, 140), easing = ZenoMotion.EaseOutStrong)
            else -> tween(durationMs, easing = ZenoMotion.EaseOutStrong)
        }

    fun <T> moveSpec(durationMs: Int = 260, delayMs: Int = 0): FiniteAnimationSpec<T> =
        if (allowsMovement) tween(durationMs, delayMillis = delayMs, easing = ZenoMotion.EaseOutStrong) else snap()

    fun <T> springSpec(
        dampingRatio: Float = Spring.DampingRatioNoBouncy,
        stiffness: Float = ZenoMotion.SETTLE_STIFFNESS,
    ): FiniteAnimationSpec<T> =
        if (allowsMovement) spring(dampingRatio = dampingRatio, stiffness = stiffness) else snap()
}

@Composable
private fun rememberOnboardingMotion(modeStore: SidebarModeStore): OnboardingMotion {
    val context = LocalContext.current
    val level by modeStore.animations.flow.collectAsState()
    val systemReduced =
        remember(context) {
            runCatching {
                val cr = context.contentResolver ?: return@runCatching false
                Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f ||
                    Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
                    Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 1f) == 0f
            }.getOrDefault(false)
        }
    return remember(level, systemReduced) { OnboardingMotion(level, systemReduced) }
}

@Composable
private fun Modifier.onboardingPressScale(
    interactionSource: MutableInteractionSource,
    motion: OnboardingMotion,
    pressedScale: Float = 0.96f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && motion.allowsMovement) pressedScale else 1f,
        animationSpec = motion.springSpec(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        label = "onboarding_press_scale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
private fun Modifier.onboardingEntrance(
    motion: OnboardingMotion,
    delayMs: Int = 0,
    liftPx: Float = 22f,
    durationMs: Int = 260,
): Modifier {
    val animate = motion.isActive
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate && progress.value < 1f) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = motion.moveSpec(durationMs = durationMs, delayMs = delayMs),
            )
        } else {
            progress.snapTo(1f)
        }
    }
    return graphicsLayer {
        alpha = progress.value
        if (motion.allowsMovement) {
            translationY = (1f - progress.value) * liftPx
        }
    }
}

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
    Removing,
    Removed,
    Failed,
    RemoveFailed,
}

private data class SidebarAppChoice(
    val id: String,
    val title: String,
    val url: String,
    val iconRes: Int,
)

private val SetupSidebarApps =
    listOf(
        SidebarAppChoice("youtube", "YouTube", "https://www.youtube.com", R.drawable.zeno_brand_youtube),
        SidebarAppChoice("instagram", "Instagram", "https://www.instagram.com", R.drawable.zeno_brand_instagram),
        SidebarAppChoice("yt_music", "YT Music", "https://music.youtube.com", R.drawable.zeno_brand_yt_music),
        SidebarAppChoice("github", "GitHub", "https://github.com", R.drawable.zeno_zen_logo_github),
        SidebarAppChoice("google_photos", "Google Photos", "https://photos.google.com", R.drawable.zeno_brand_google_photos),
        SidebarAppChoice("gemini", "Gemini", "https://gemini.google.com", R.drawable.zeno_brand_gemini),
        SidebarAppChoice("antigravity", "Antigravity", "https://antigravity.google", R.drawable.zeno_brand_antigravity),
        SidebarAppChoice("discord", "Discord", "https://discord.com/app", R.drawable.zeno_brand_discord),
        SidebarAppChoice("spotify", "Spotify", "https://open.spotify.com", R.drawable.zeno_brand_spotify),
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

    val modeStore = remember(hostContext) { PreferencesSidebarModeStore.get(hostContext) }
    val motion = rememberOnboardingMotion(modeStore)
    val initialStep =
        remember(hostContext) {
            ZenoTour.savedStep(hostContext).coerceIn(0, SETUP_PAGE_COUNT - 1)
        }
    val pagerState = rememberPagerState(initialPage = initialStep, pageCount = { SETUP_PAGE_COUNT })

    // Persist progress so setup resumes where the user left off if interrupted.
    LaunchedEffect(pagerState.currentPage) {
        ZenoTour.saveStep(hostContext, pagerState.currentPage)
    }

    // Track visited pages so navigating backward never restarts entrance animations.
    val visitedPages = remember { mutableStateListOf<Int>().apply { add(initialStep) } }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage !in visitedPages) {
            visitedPages.add(pagerState.currentPage)
        }
    }

    fun goToPage(target: Int) {
        val clamped = target.coerceIn(0, SETUP_PAGE_COUNT - 1)
        scope.launch {
            if (motion.isActive) {
                pagerState.animateScrollToPage(
                    page = clamped,
                    animationSpec = motion.springSpec(stiffness = ZenoMotion.SETTLE_STIFFNESS),
                )
            } else {
                pagerState.scrollToPage(clamped)
            }
        }
    }

    // Step 0: Space colors & theme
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

    // Step 2: Adblock (uBlock Origin — bundled for normal and private browsing)
    var adBlockInstallState by remember { mutableStateOf(AdBlockInstallState.Idle) }
    LaunchedEffect(components) {
        if (components != null) {
            val removedByUser =
                components.settings.preferences.getBoolean(GeckoProvider.PREF_UBLOCK_REMOVED_BY_USER, false)
            val existing =
                withContext(Dispatchers.IO) {
                    runCatching { components.addonManager.getAddonByID(GeckoProvider.UBLOCK_ORIGIN_ID) }.getOrNull()
                }
            adBlockInstallState =
                when {
                    removedByUser -> AdBlockInstallState.Removed
                    existing?.isInstalled() == true && existing.isEnabled() && existing.isAllowedInPrivateBrowsing() ->
                        AdBlockInstallState.Installed
                    else -> AdBlockInstallState.Idle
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
        animationSpec = motion.fadeSpec(320),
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

    fun ensureUBlockOriginEnabledAndProceed() {
        if (adBlockInstallState == AdBlockInstallState.Installing || adBlockInstallState == AdBlockInstallState.Removing) {
            return
        }
        val comps = components
        if (comps == null) {
            scope.launch { pagerState.animateScrollToPage(3) }
            return
        }
        comps.settings.preferences
            .edit()
            .putBoolean(GeckoProvider.PREF_UBLOCK_REMOVED_BY_USER, false)
            .apply()
            if (adBlockInstallState == AdBlockInstallState.Installed) {
                goToPage(3)
                return
            }
        adBlockInstallState = AdBlockInstallState.Installing
        scope.launch {
            runCatching {
                val addonManager = comps.addonManager
                val existing =
                    withContext(Dispatchers.IO) {
                        runCatching { addonManager.getAddonByID(GeckoProvider.UBLOCK_ORIGIN_ID) }.getOrNull()
                    }
                if (existing != null && existing.isInstalled()) {
                    if (!existing.isEnabled()) {
                        addonManager.enableAddon(
                            existing,
                            EnableSource.USER,
                            onSuccess = { enabled ->
                                addonManager.setAddonAllowedInPrivateBrowsing(
                                    enabled,
                                    true,
                                    onSuccess = {
                                        comps.settings.preferences
                                            .edit()
                                            .putBoolean(GeckoProvider.PREF_UBLOCK_PB_INITIALIZED, true)
                                            .apply()
                                        adBlockInstallState = AdBlockInstallState.Installed
                                        scope.launch { pagerState.animateScrollToPage(3) }
                                    },
                                    onError = { adBlockInstallState = AdBlockInstallState.Failed },
                                )
                            },
                            onError = { adBlockInstallState = AdBlockInstallState.Failed },
                        )
                    } else if (!existing.isAllowedInPrivateBrowsing()) {
                        addonManager.setAddonAllowedInPrivateBrowsing(
                            existing,
                            true,
                            onSuccess = {
                                comps.settings.preferences
                                    .edit()
                                    .putBoolean(GeckoProvider.PREF_UBLOCK_PB_INITIALIZED, true)
                                    .apply()
                                adBlockInstallState = AdBlockInstallState.Installed
                                scope.launch { pagerState.animateScrollToPage(3) }
                            },
                            onError = { adBlockInstallState = AdBlockInstallState.Failed },
                        )
                    } else {
                        comps.settings.preferences
                            .edit()
                            .putBoolean(GeckoProvider.PREF_UBLOCK_PB_INITIALIZED, true)
                            .apply()
                        adBlockInstallState = AdBlockInstallState.Installed
                        pagerState.animateScrollToPage(3)
                    }
                    return@runCatching
                }

                comps.core.engine.installBuiltInWebExtension(
                    id = GeckoProvider.UBLOCK_ORIGIN_ID,
                    url = GeckoProvider.UBLOCK_ORIGIN_ASSET_URL,
                    onSuccess = { ext ->
                        val finishAllowPb = { targetExt: mozilla.components.concept.engine.webextension.WebExtension ->
                            comps.core.engine.setAllowedInPrivateBrowsing(
                                targetExt,
                                true,
                                onSuccess = {
                                    comps.settings.preferences
                                        .edit()
                                        .putBoolean(GeckoProvider.PREF_UBLOCK_PB_INITIALIZED, true)
                                        .apply()
                                    adBlockInstallState = AdBlockInstallState.Installed
                                    scope.launch { pagerState.animateScrollToPage(3) }
                                },
                                onError = { adBlockInstallState = AdBlockInstallState.Failed },
                            )
                        }
                        if (!ext.isEnabled()) {
                            comps.core.engine.enableWebExtension(
                                ext,
                                EnableSource.USER,
                                onSuccess = { enabledExt -> finishAllowPb(enabledExt) },
                                onError = { finishAllowPb(ext) },
                            )
                        } else {
                            finishAllowPb(ext)
                        }
                    },
                    onError = { adBlockInstallState = AdBlockInstallState.Failed },
                )
            }.onFailure {
                adBlockInstallState = AdBlockInstallState.Failed
            }
        }
    }

    fun removeOrDisableUBlockOrigin() {
        if (adBlockInstallState == AdBlockInstallState.Installing || adBlockInstallState == AdBlockInstallState.Removing) {
            return
        }
        val comps = components ?: return
        adBlockInstallState = AdBlockInstallState.Removing
        comps.settings.preferences
            .edit()
            .putBoolean(GeckoProvider.PREF_UBLOCK_REMOVED_BY_USER, true)
            .apply()
        scope.launch {
            runCatching {
                val addonManager = comps.addonManager
                val existing =
                    withContext(Dispatchers.IO) {
                        runCatching { addonManager.getAddonByID(GeckoProvider.UBLOCK_ORIGIN_ID) }.getOrNull()
                    }
                if (existing == null || !existing.isInstalled()) {
                    adBlockInstallState = AdBlockInstallState.Removed
                    return@runCatching
                }

                val disableAfterPbUpdate = { target: mozilla.components.feature.addons.Addon ->
                    if (target.isEnabled()) {
                        addonManager.disableAddon(
                            target,
                            EnableSource.USER,
                            onSuccess = { adBlockInstallState = AdBlockInstallState.Removed },
                            onError = { adBlockInstallState = AdBlockInstallState.RemoveFailed },
                        )
                    } else {
                        adBlockInstallState = AdBlockInstallState.Removed
                    }
                }

                if (existing.isAllowedInPrivateBrowsing()) {
                    addonManager.setAddonAllowedInPrivateBrowsing(
                        existing,
                        false,
                        onSuccess = { updated -> disableAfterPbUpdate(updated) },
                        onError = { disableAfterPbUpdate(existing) },
                    )
                } else {
                    disableAfterPbUpdate(existing)
                }
            }.onFailure {
                adBlockInstallState = AdBlockInstallState.RemoveFailed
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
        if (modeStore.chosenMode.value == null) {
            modeStore.chosenMode.set(SidebarMode.AutoHide)
        }
        ZenoTour.markJustCompletedSetup(hostContext.applicationContext)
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
                goToPage(2)
            }
            2 -> {
                ensureUBlockOriginEnabledAndProceed()
            }
            3 -> {
                goToPage(4)
            }
            4 -> {
                saveSelectedSidebarApps()
                goToPage(5)
            }
            5 -> {
                goToPage(6)
            }
            6 -> {
                if (!fxaStartFresh && fxaAccount == null) {
                    launchFirefoxSignIn()
                } else {
                    if (modeStore.chosenMode.value == null) {
                        modeStore.chosenMode.set(SidebarMode.AutoHide)
                    }
                    ZenoTour.markJustCompletedSetup(hostContext.applicationContext)
                    ZenoTour.markSeen(hostContext.applicationContext)
                    onClose()
                }
            }
            else -> {
                goToPage(pagerState.currentPage + 1)
            }
        }
    }

    val isYouTubePage = pagerState.currentPage == 3
    val effectiveBgBase by animateColorAsState(
        targetValue =
            when {
                isYouTubePage && !isDarkSurface -> Color(0xFFFCF8F8)
                else -> bgBase
            },
        animationSpec = motion.fadeSpec(280),
        label = "setup_bg_base",
    )
    val effectiveBgTintTop by animateColorAsState(
        targetValue =
            when {
                isYouTubePage && !isDarkSurface -> Color(0xFFF6DCDD).copy(alpha = 0.55f)
                isYouTubePage && isDarkSurface -> Color(0xFF7A1C24).copy(alpha = 0.30f)
                else -> bgTintTop
            },
        animationSpec = motion.fadeSpec(280),
        label = "setup_bg_tint_top",
    )
    val effectiveBgTintBottom by animateColorAsState(
        targetValue =
            when {
                isYouTubePage && !isDarkSurface -> Color(0xFFF4D9DA).copy(alpha = 0.42f)
                isYouTubePage && isDarkSurface -> Color(0xFF5A161D).copy(alpha = 0.22f)
                else -> bgTintBottom
            },
        animationSpec = motion.fadeSpec(280),
        label = "setup_bg_tint_bottom",
    )

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(effectiveBgBase)
                .background(
                    Brush.radialGradient(
                        colors = listOf(effectiveBgTintTop, Color.Transparent),
                        center = Offset(200f, 300f),
                        radius = 1300f,
                    ),
                )
                .background(
                    Brush.radialGradient(
                        colors = listOf(effectiveBgTintBottom, Color.Transparent),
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
                val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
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
                                installState = adBlockInstallState,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                accentColor = animatedAccentColor,
                                onBg = onBg,
                                onBgMuted = onBgMuted,
                            )
                        3 ->
                            YouTubeFeaturesGrid(
                                isDark = isDarkSurface,
                                cardBg = if (isDarkSurface) cardBg else Color.White,
                                cardBorder = if (isDarkSurface) cardBorder else Color.Black.copy(alpha = 0.06f),
                                onBg = onBg,
                                motion = motion,
                            )
                        4 ->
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
                        5 ->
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
                                onBack = { goToPage(pageIndex - 1) },
                                onSkip = {
                                    ZenoTour.markJustCompletedSetup(hostContext.applicationContext)
                                    ZenoTour.markSeen(hostContext.applicationContext)
                                    onClose()
                                },
                                onBgMuted = if (pageIndex == 3) onBg else onBgMuted,
                                showBackLabel = pageIndex != 3,
                            )
                            Spacer(Modifier.height(16.dp))
                            if (pageIndex == 3) {
                                YouTubePremiumHeroHeader(
                                    onBg = onBg,
                                    onBgMuted = onBgMuted,
                                    motion = motion,
                                )
                            } else {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                    color = onBg,
                                    modifier =
                                        Modifier.graphicsLayer {
                                            if (motion.isActive) {
                                                alpha = 1f - pageOffset * 0.45f
                                            }
                                            if (motion.allowsMovement) {
                                                translationX = (pageIndex - pagerState.currentPage - pagerState.currentPageOffsetFraction) * 32f
                                            }
                                        },
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = body,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = onBgMuted,
                                    modifier =
                                        Modifier.graphicsLayer {
                                            if (motion.isActive) {
                                                alpha = 1f - pageOffset * 0.55f
                                            }
                                        },
                                )
                            }
                            Spacer(Modifier.height(28.dp))
                            if (pageIndex == 2) {
                                AdBlockActionButtons(
                                    installState = adBlockInstallState,
                                    accentColor = animatedAccentColor,
                                    onBgMuted = onBgMuted,
                                    onContinue = ::ensureUBlockOriginEnabledAndProceed,
                                    onRemoveOrNext = {
                                        if (adBlockInstallState == AdBlockInstallState.Removed) {
                                            goToPage(3)
                                        } else {
                                            removeOrDisableUBlockOrigin()
                                        }
                                    },
                                )
                            } else {
                                SetupPrimaryButton(
                                    label = primaryLabel,
                                    isDark = isDarkSurface,
                                    loading = pageIndex == SETUP_PAGE_COUNT - 1 && isLaunchingAuth,
                                    motion = motion,
                                    containerColor = if (pageIndex == 3) Color(0xFFEC1F2D) else null,
                                    contentColor = if (pageIndex == 3) Color.White else null,
                                    shape = if (pageIndex == 3) RoundedCornerShape(999.dp) else RoundedCornerShape(12.dp),
                                    height = if (pageIndex == 3) 54.dp else 50.dp,
                                    onClick = ::handleNextOrFinish,
                                )
                            }
                            if (pageIndex == 4) {
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = { goToPage(5) },
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                ) {
                                    Text(stringResource(R.string.zeno_setup_apps_skip), color = onBgMuted)
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                            SetupPageDots(
                                current = pageIndex,
                                count = SETUP_PAGE_COUNT,
                                activeColor = if (pageIndex == 3) Color(0xFFEB4132) else animatedAccentColor,
                                mutedColor = if (pageIndex == 3 && !isDarkSurface) Color(0xFFE7B6B1) else cardBorder,
                                motion = motion,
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
                            onBgMuted = if (pageIndex == 3) onBg else onBgMuted,
                            showBackLabel = pageIndex != 3,
                        )
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                        ) {
                        if (pageIndex == 3) {
                            Spacer(Modifier.height(28.dp))
                            YouTubePremiumHeroHeader(
                                onBg = onBg,
                                onBgMuted = onBgMuted,
                                motion = motion,
                            )
                            Spacer(Modifier.height(34.dp))
                        } else {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = onBg,
                                modifier =
                                    Modifier.graphicsLayer {
                                        if (motion.isActive) {
                                            alpha = 1f - pageOffset * 0.45f
                                        }
                                        if (motion.allowsMovement) {
                                            translationX = (pageIndex - pagerState.currentPage - pagerState.currentPageOffsetFraction) * 28f
                                        }
                                    },
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = onBgMuted,
                                modifier =
                                    Modifier.graphicsLayer {
                                        if (motion.isActive) {
                                            alpha = 1f - pageOffset * 0.55f
                                        }
                                    },
                            )
                            Spacer(Modifier.height(22.dp))
                        }
                        interactivePanel()
                        Spacer(Modifier.height(16.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    SetupPageDots(
                        current = pageIndex,
                        count = SETUP_PAGE_COUNT,
                        activeColor = if (pageIndex == 3) Color(0xFFEB4132) else animatedAccentColor,
                        mutedColor = if (pageIndex == 3 && !isDarkSurface) Color(0xFFE7B6B1) else cardBorder,
                        motion = motion,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Spacer(Modifier.height(if (pageIndex == 3) 18.dp else 12.dp))
                    if (pageIndex == 2) {
                        AdBlockActionButtons(
                            installState = adBlockInstallState,
                            accentColor = animatedAccentColor,
                            onBgMuted = onBgMuted,
                            onContinue = ::ensureUBlockOriginEnabledAndProceed,
                            onRemoveOrNext = {
                                if (adBlockInstallState == AdBlockInstallState.Removed) {
                                    goToPage(3)
                                } else {
                                    removeOrDisableUBlockOrigin()
                                }
                            },
                        )
                    } else {
                        SetupPrimaryButton(
                            label = primaryLabel,
                            isDark = isDarkSurface,
                            loading = pageIndex == SETUP_PAGE_COUNT - 1 && isLaunchingAuth,
                            motion = motion,
                            containerColor = if (pageIndex == 3) Color(0xFFEC1F2D) else null,
                            contentColor = if (pageIndex == 3) Color.White else null,
                            shape = if (pageIndex == 3) RoundedCornerShape(999.dp) else RoundedCornerShape(12.dp),
                            height = if (pageIndex == 3) 54.dp else 50.dp,
                            onClick = ::handleNextOrFinish,
                        )
                    }
                    if (pageIndex == 4) {
                        TextButton(
                            onClick = { goToPage(5) },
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
        3 -> stringResource(R.string.zeno_setup_youtube_title) to stringResource(R.string.zeno_setup_youtube_body)
        4 -> stringResource(R.string.zeno_setup_apps_title) to stringResource(R.string.zeno_setup_apps_body)
        5 -> stringResource(R.string.zeno_setup_vertical_tabs_title) to stringResource(R.string.zeno_setup_vertical_tabs_body)
        else -> stringResource(R.string.zeno_setup_fxa_title) to stringResource(R.string.zeno_setup_fxa_body)
    }

@Composable
private fun SetupHeaderRow(
    showBack: Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onBgMuted: Color,
    showBackLabel: Boolean = true,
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
                    modifier = Modifier.size(if (showBackLabel) 18.dp else 22.dp),
                    tint = onBgMuted,
                )
                if (showBackLabel) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.zeno_tour_back),
                        style = MaterialTheme.typography.labelLarge,
                        color = onBgMuted,
                    )
                }
            }
        } else {
            Spacer(Modifier.width(1.dp))
        }
        TextButton(onClick = onSkip) {
            Text(
                text = stringResource(R.string.zeno_tour_skip),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = onBgMuted,
            )
        }
    }
}

@Composable
private fun SetupPrimaryButton(
    label: String,
    isDark: Boolean,
    loading: Boolean = false,
    motion: OnboardingMotion = OnboardingMotion(AnimationLevel.Full, systemReduced = false),
    containerColor: Color? = null,
    contentColor: Color? = null,
    shape: Shape = RoundedCornerShape(12.dp),
    height: Dp = 50.dp,
    onClick: () -> Unit,
) {
    val resolvedContainerColor = containerColor ?: if (isDark) Color(0xFFEDEDEF) else Color(0xFF1C1B1F)
    val resolvedContentColor = contentColor ?: if (isDark) Color(0xFF161518) else Color.White
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = !loading,
        interactionSource = interactionSource,
        shape = shape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = resolvedContainerColor,
                contentColor = resolvedContentColor,
                disabledContainerColor = resolvedContainerColor.copy(alpha = 0.7f),
                disabledContentColor = resolvedContentColor,
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .onboardingPressScale(interactionSource, motion),
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = {
                if (!motion.isActive) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    fadeIn(motion.fadeSpec(150)) togetherWith fadeOut(motion.fadeSpec(120))
                }
            },
            label = "setup_primary_button_content",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = resolvedContentColor,
                )
            } else {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                )
            }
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
    motion: OnboardingMotion = OnboardingMotion(AnimationLevel.Full, systemReduced = false),
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { idx ->
            val isCurrent = idx == current
            val isCompleted = idx < current
            val width by animateDpAsState(
                targetValue = if (isCurrent) 22.dp else 7.dp,
                animationSpec = motion.springSpec(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
                label = "setup_dot_width",
            )
            val color by animateColorAsState(
                targetValue =
                    when {
                        isCurrent -> activeColor
                        isCompleted -> activeColor.copy(alpha = 0.45f)
                        else -> mutedColor
                    },
                animationSpec = motion.fadeSpec(200),
                label = "setup_dot_color",
            )
            Box(
                Modifier
                    .height(7.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(color),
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
    val targetBorderColor = if (selected) accentColor.copy(alpha = 0.85f) else cardBorder
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = tween(durationMillis = 160, easing = ZenoMotion.EaseOutStrong),
        label = "setup_radio_border",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 1.5.dp else 1.dp,
        animationSpec = tween(durationMillis = 160, easing = ZenoMotion.EaseOutStrong),
        label = "setup_radio_border_width",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "setup_radio_dot_scale",
    )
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
            if (dotScale > 0.01f) {
                Box(
                    Modifier
                        .size(10.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .clip(CircleShape)
                        .background(accentColor),
                )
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
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SpaceAccents.all.forEach { option ->
                val chosen = option.key == selectedAccentKey
                val color = if (isDark) option.dark else option.light
                val swatchScale by animateFloatAsState(
                    targetValue = if (chosen) 1.15f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                    label = "setup_swatch_scale",
                )
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .graphicsLayer {
                                scaleX = swatchScale
                                scaleY = swatchScale
                            }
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
    val bg by animateColorAsState(
        targetValue = if (selected) onBg.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(durationMillis = 160, easing = ZenoMotion.EaseOutStrong),
        label = "theme_chip_bg",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) onBg else onBg.copy(alpha = 0.55f),
        animationSpec = tween(durationMillis = 160, easing = ZenoMotion.EaseOutStrong),
        label = "theme_chip_tint",
    )
    Box(
        modifier =
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(bg)
                .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = tint,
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
    installState: AdBlockInstallState,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onBg: Color,
    onBgMuted: Color,
) {
    val isRemoved = installState == AdBlockInstallState.Removed
    val targetStatusDotColor =
        when (installState) {
            AdBlockInstallState.Removed -> onBgMuted.copy(alpha = 0.55f)
            AdBlockInstallState.Failed, AdBlockInstallState.RemoveFailed -> Color(0xFFF59E0B)
            else -> Color(0xFF22C55E)
        }
    val statusDotColor by animateColorAsState(
        targetValue = targetStatusDotColor,
        animationSpec = tween(durationMillis = 220, easing = ZenoMotion.EaseOutStrong),
        label = "adblock_status_color",
    )
    val statusText =
        when (installState) {
            AdBlockInstallState.Installing -> stringResource(R.string.zeno_setup_adblock_installing)
            AdBlockInstallState.Removing -> stringResource(R.string.zeno_setup_adblock_removing)
            AdBlockInstallState.Removed -> stringResource(R.string.zeno_setup_adblock_removed)
            AdBlockInstallState.Failed -> stringResource(R.string.zeno_setup_adblock_failed)
            AdBlockInstallState.RemoveFailed -> stringResource(R.string.zeno_setup_adblock_remove_failed)
            AdBlockInstallState.Installed, AdBlockInstallState.Idle ->
                stringResource(R.string.zeno_setup_adblock_enabled_badge)
        }
    val isBusy =
        installState == AdBlockInstallState.Installing || installState == AdBlockInstallState.Removing

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    (if (isRemoved) onBgMuted else accentColor).copy(alpha = 0.24f),
                                    Color.Transparent,
                                ),
                        ),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(onBg.copy(alpha = 0.08f))
                        .border(1.dp, cardBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.zeno_brand_ublock),
                    contentDescription = "uBlock Origin",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(38.dp),
                )
            }
        }

        Text(
            text = "uBlock Origin",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = onBg,
        )

        Row(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(statusDotColor.copy(alpha = 0.14f))
                    .border(1.dp, statusDotColor.copy(alpha = 0.32f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = accentColor,
                )
            } else {
                Box(
                    modifier =
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusDotColor),
                )
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = if (isRemoved) onBgMuted else onBg,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AdBlockActionButtons(
    installState: AdBlockInstallState,
    accentColor: Color,
    onBgMuted: Color,
    onContinue: () -> Unit,
    onRemoveOrNext: () -> Unit,
) {
    val isBusy =
        installState == AdBlockInstallState.Installing || installState == AdBlockInstallState.Removing
    val isRemoved = installState == AdBlockInstallState.Removed
    val gradientEnd = lerp(accentColor, Color(0xFF7C4DFF), 0.42f)
    val continueBrush =
        Brush.horizontalGradient(
            colors = listOf(accentColor, gradientEnd),
        )
    val continueContentColor =
        if (accentColor.luminance() > 0.65f && gradientEnd.luminance() > 0.65f) {
            Color(0xFF141316)
        } else {
            Color.White
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val continueShape = RoundedCornerShape(14.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(continueShape)
                    .background(
                        brush = continueBrush,
                        alpha = if (isBusy) 0.65f else 1f,
                    )
                    .clickable(
                        enabled = !isBusy,
                        role = Role.Button,
                        onClick = onContinue,
                    ),
        ) {
            if (installState == AdBlockInstallState.Installing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = continueContentColor,
                )
            } else {
                Text(
                    text = stringResource(R.string.zeno_setup_adblock_continue),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = continueContentColor,
                )
            }
        }

        OutlinedButton(
            onClick = onRemoveOrNext,
            enabled = !isBusy,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, onBgMuted.copy(alpha = 0.34f)),
            colors =
                ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = onBgMuted,
                    disabledContentColor = onBgMuted.copy(alpha = 0.5f),
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(48.dp),
        ) {
            if (installState == AdBlockInstallState.Removing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = onBgMuted,
                )
            } else {
                Text(
                    text =
                        stringResource(
                            if (isRemoved) R.string.zeno_tour_next else R.string.zeno_setup_adblock_remove,
                        ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                )
            }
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
                    val monochrome = app.iconRes == R.drawable.zeno_zen_logo_github
                    val tileScale by animateFloatAsState(
                        targetValue = if (selected) 1.04f else 1f,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
                        label = "sidebar_app_scale",
                    )
                    val tileBg by animateColorAsState(
                        targetValue = if (selected) accentColor.copy(alpha = 0.22f) else cardBg,
                        animationSpec = tween(durationMillis = 160, easing = ZenoMotion.EaseOutStrong),
                        label = "sidebar_app_bg",
                    )
                    val tileBorder by animateColorAsState(
                        targetValue = if (selected) accentColor else cardBorder,
                        animationSpec = tween(durationMillis = 160, easing = ZenoMotion.EaseOutStrong),
                        label = "sidebar_app_border",
                    )
                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(84.dp)
                                .graphicsLayer {
                                    scaleX = tileScale
                                    scaleY = tileScale
                                }
                                .clip(RoundedCornerShape(16.dp))
                                .background(tileBg)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = tileBorder,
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

private data class YouTubePerkItem(
    val titleRes: Int,
    val containerLight: Color,
    val containerDark: Color,
    val iconTintLight: Color,
    val iconTintDark: Color,
    val icon: @Composable (Color) -> Unit,
)

@Composable
private fun YouTubePremiumHeroHeader(
    onBg: Color,
    onBgMuted: Color,
    motion: OnboardingMotion,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .onboardingEntrance(motion = motion, delayMs = 0, liftPx = 18f),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // YouTube logo badge
            Box(
                modifier =
                    Modifier
                        .size(width = 50.dp, height = 35.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFF0000)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val path =
                        Path().apply {
                            moveTo(size.width * 0.22f, size.height * 0.08f)
                            lineTo(size.width * 0.92f, size.height * 0.5f)
                            lineTo(size.width * 0.22f, size.height * 0.92f)
                            close()
                        }
                    drawPath(path = path, color = Color.White)
                }
            }

            // "YouTube" wordmark
            Text(
                text = "YouTube",
                style =
                    MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-1.4).sp,
                        fontSize = 36.sp,
                    ),
                color = onBg,
                maxLines = 1,
            )

            // "Premium" gradient badge
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xFFF21B35), Color(0xFFC3102B)),
                            ),
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.zeno_setup_youtube_premium_badge),
                    style =
                        MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                        ),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }

        Text(
            text = stringResource(R.string.zeno_setup_youtube_addons_subtitle),
            style =
                MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 19.sp,
                    lineHeight = 26.sp,
                ),
            color = onBgMuted,
        )
    }
}

@Composable
private fun YouTubeFeaturesGrid(
    isDark: Boolean,
    cardBg: Color,
    cardBorder: Color,
    onBg: Color,
    motion: OnboardingMotion,
) {
    val perks =
        remember {
            listOf(
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_adfree,
                    containerLight = Color(0xFFFBE2E5),
                    containerDark = Color(0xFF4A2026),
                    iconTintLight = Color(0xFFD64556),
                    iconTintDark = Color(0xFFFF7A8A),
                    icon = { tint ->
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_sparkle_24),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(21.dp),
                        )
                    },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_bg,
                    containerLight = Color(0xFFFDE6DE),
                    containerDark = Color(0xFF4A271F),
                    iconTintLight = Color(0xFFD95A4E),
                    iconTintDark = Color(0xFFFF8C7F),
                    icon = { tint ->
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_play_fill_24),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_pip,
                    containerLight = Color(0xFFD8F5E6),
                    containerDark = Color(0xFF1B3E2E),
                    iconTintLight = Color(0xFF1E9B5B),
                    iconTintDark = Color(0xFF5AD793),
                    icon = { tint -> PipFeatureIcon(tint = tint) },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_shorts,
                    containerLight = Color(0xFFFCEFD2),
                    containerDark = Color(0xFF44361A),
                    iconTintLight = Color(0xFFD19628),
                    iconTintDark = Color(0xFFFFC857),
                    icon = { tint ->
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_eye_slash_24),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(21.dp),
                        )
                    },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_speed,
                    containerLight = Color(0xFFE7E4FD),
                    containerDark = Color(0xFF2B2752),
                    iconTintLight = Color(0xFF5A52C7),
                    iconTintDark = Color(0xFF9C95FF),
                    icon = { tint -> SpeedFeatureIcon(tint = tint) },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_sponsor,
                    containerLight = Color(0xFFDDF1F8),
                    containerDark = Color(0xFF1B3844),
                    iconTintLight = Color(0xFF278BA8),
                    iconTintDark = Color(0xFF63C5DF),
                    icon = { tint -> SponsorSkipFeatureIcon(tint = tint) },
                ),
            )
        }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val rows = perks.chunked(2)
        rows.forEachIndexed { rowIndex, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEachIndexed { colIndex, perk ->
                    val delay = 60 + (rowIndex * 2 + colIndex) * 45
                    val shape = RoundedCornerShape(22.dp)
                    val iconContainer = if (isDark) perk.containerDark else perk.containerLight
                    val iconTint = if (isDark) perk.iconTintDark else perk.iconTintLight
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(114.dp)
                                .onboardingEntrance(motion = motion, delayMs = delay, liftPx = 16f)
                                .shadow(
                                    elevation = if (isDark) 0.dp else 4.dp,
                                    shape = shape,
                                    ambientColor = Color.Black.copy(alpha = 0.06f),
                                    spotColor = Color.Black.copy(alpha = 0.06f),
                                )
                                .clip(shape)
                                .background(cardBg)
                                .border(1.dp, cardBorder, shape)
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(iconContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            perk.icon(iconTint)
                        }
                        Text(
                            text = stringResource(perk.titleRes),
                            style =
                                MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                ),
                            color = onBg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PipFeatureIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.9.dp.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.08f, size.height * 0.2f),
            size = Size(size.width * 0.84f, size.height * 0.6f),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = stroke, join = StrokeJoin.Round),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.48f, size.height * 0.48f),
            size = Size(size.width * 0.34f, size.height * 0.24f),
            cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx()),
        )
    }
}

@Composable
private fun SpeedFeatureIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.9.dp.toPx()
        drawArc(
            color = tint,
            startAngle = 150f,
            sweepAngle = 240f,
            useCenter = false,
            topLeft = Offset(size.width * 0.12f, size.height * 0.16f),
            size = Size(size.width * 0.76f, size.height * 0.76f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val center = Offset(size.width * 0.5f, size.height * 0.58f)
        val needleEnd = Offset(size.width * 0.68f, size.height * 0.34f)
        drawLine(
            color = tint,
            start = center,
            end = needleEnd,
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = tint,
            radius = 2.dp.toPx(),
            center = center,
        )
    }
}

@Composable
private fun SponsorSkipFeatureIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.75.dp.toPx()
        val w = size.width
        val h = size.height
        val shield =
            Path().apply {
                moveTo(w * 0.5f, h * 0.08f)
                lineTo(w * 0.86f, h * 0.22f)
                lineTo(w * 0.86f, h * 0.52f)
                cubicTo(w * 0.86f, h * 0.73f, w * 0.69f, h * 0.87f, w * 0.5f, h * 0.94f)
                cubicTo(w * 0.31f, h * 0.87f, w * 0.14f, h * 0.73f, w * 0.14f, h * 0.52f)
                lineTo(w * 0.14f, h * 0.22f)
                close()
            }
        drawPath(
            path = shield,
            color = tint,
            style = Stroke(width = stroke, join = StrokeJoin.Round),
        )
        // Small play triangle inside shield
        val play =
            Path().apply {
                moveTo(w * 0.36f, h * 0.36f)
                lineTo(w * 0.58f, h * 0.50f)
                lineTo(w * 0.36f, h * 0.64f)
                close()
            }
        drawPath(path = play, color = tint)
        // Vertical skip bar
        drawLine(
            color = tint,
            start = Offset(w * 0.64f, h * 0.37f),
            end = Offset(w * 0.64f, h * 0.63f),
            strokeWidth = 1.7.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
