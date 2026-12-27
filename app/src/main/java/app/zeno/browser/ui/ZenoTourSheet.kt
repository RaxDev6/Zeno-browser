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
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.fragment.app.DialogFragment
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
import kotlin.math.absoluteValue
import mozilla.components.ui.icons.R as iconsR

private const val SETUP_PAGE_COUNT = 7

/**
 * Palette tokens dedicated to the first-launch setup surface so both Zeno's warm cream
 * light theme and pure-black OLED dark theme stay cohesive across every screen.
 */
private data class SetupPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val borderStrong: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkSubtle: Color,
    val accent: Color,
    val onAccent: Color,
)

private fun setupPalette(isDark: Boolean, accent: Color): SetupPalette {
    val onAccent = if (accent.luminance() > 0.58f) Color(0xFF141210) else Color.White
    return if (isDark) {
        SetupPalette(
            isDark = true,
            background = Color(0xFF000000),
            surface = Color(0xFF0E0E10),
            surfaceElevated = Color(0xFF161619),
            border = Color.White.copy(alpha = 0.08f),
            borderStrong = Color.White.copy(alpha = 0.16f),
            ink = Color(0xFFF6F3EF),
            inkMuted = Color(0xFF9A958E),
            inkSubtle = Color(0xFF5E5A55),
            accent = accent,
            onAccent = onAccent,
        )
    } else {
        SetupPalette(
            isDark = false,
            background = Color(0xFFF7F3EC),
            surface = Color(0xFFFFFDFA),
            surfaceElevated = Color(0xFFEFE9DF),
            border = Color(0xFF1F1B18).copy(alpha = 0.07f),
            borderStrong = Color(0xFF1F1B18).copy(alpha = 0.14f),
            ink = Color(0xFF1A1714),
            inkMuted = Color(0xFF6B655D),
            inkSubtle = Color(0xFFA0998F),
            accent = accent,
            onAccent = onAccent,
        )
    }
}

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

    fun <T> fadeSpec(durationMs: Int = 220): FiniteAnimationSpec<T> =
        when {
            !isActive -> snap()
            level == AnimationLevel.Reduced -> tween(minOf(durationMs, 140), easing = ZenoMotion.EaseOutStrong)
            else -> tween(durationMs, easing = ZenoMotion.EaseOutStrong)
        }

    fun <T> moveSpec(durationMs: Int = 280, delayMs: Int = 0): FiniteAnimationSpec<T> =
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
    pressedScale: Float = 0.965f,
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
    liftPx: Float = 20f,
    durationMs: Int = 280,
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

/** Full-screen minimal setup experience shown on first launch or from Zeno Settings. */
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

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    override fun onStop() {
        super.onStop()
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
        SidebarAppChoice("google_photos", "Photos", "https://photos.google.com", R.drawable.zeno_brand_google_photos),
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

    LaunchedEffect(pagerState.currentPage) {
        ZenoTour.saveStep(hostContext, pagerState.currentPage)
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

    // Step 0: Theme & space accent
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

    // Step 1: Search engines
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

    // Step 3: YouTube perks (display-only)
    // Step 4: Sidebar apps
    val selectedAppIds = remember { mutableStateListOf<String>() }

    // Step 6: Firefox Account sign-in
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

    // Sync system bar icon polarity with the live cream-light / pure-black theme toggle.
    SideEffect {
        activity?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !isDarkSurface
            controller.isAppearanceLightNavigationBars = !isDarkSurface
        }
    }

    val animatedAccentColor by animateColorAsState(
        targetValue = if (isDarkSurface) activeAccent.dark else activeAccent.light,
        animationSpec = motion.fadeSpec(300),
        label = "setup_accent",
    )
    val animatedBgBase by animateColorAsState(
        targetValue = if (isDarkSurface) Color(0xFF000000) else Color(0xFFF7F3EC),
        animationSpec = motion.fadeSpec(280),
        label = "setup_bg",
    )
    val palette = setupPalette(isDark = isDarkSurface, accent = animatedAccentColor)

    val glowScale = accentIntensity.coerceIn(0.15f, 1f)
    val bgTintTop =
        animatedAccentColor.copy(
            alpha = (if (isDarkSurface) 0.14f else 0.11f) * glowScale,
        )
    val bgTintBottom =
        animatedAccentColor.copy(
            alpha = (if (isDarkSurface) 0.08f else 0.07f) * glowScale,
        )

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
            goToPage(3)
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
                                        goToPage(3)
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
                                goToPage(3)
                            },
                            onError = { adBlockInstallState = AdBlockInstallState.Failed },
                        )
                    } else {
                        comps.settings.preferences
                            .edit()
                            .putBoolean(GeckoProvider.PREF_UBLOCK_PB_INITIALIZED, true)
                            .apply()
                        adBlockInstallState = AdBlockInstallState.Installed
                        goToPage(3)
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
                                    goToPage(3)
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

    fun completeSetup() {
        if (modeStore.chosenMode.value == null) {
            modeStore.chosenMode.set(SidebarMode.AutoHide)
        }
        ZenoTour.markJustCompletedSetup(hostContext.applicationContext)
        ZenoTour.markSeen(hostContext.applicationContext)
        onClose()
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
            2 -> ensureUBlockOriginEnabledAndProceed()
            4 -> {
                saveSelectedSidebarApps()
                goToPage(5)
            }
            6 -> {
                if (!fxaStartFresh && fxaAccount == null) {
                    launchFirefoxSignIn()
                } else {
                    completeSetup()
                }
            }
            else -> goToPage(pagerState.currentPage + 1)
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(animatedBgBase)
                .background(
                    Brush.radialGradient(
                        colors = listOf(bgTintTop, Color.Transparent),
                        center = Offset(180f, 160f),
                        radius = 1150f,
                    ),
                )
                .background(
                    Brush.radialGradient(
                        colors = listOf(bgTintBottom, Color.Transparent),
                        center = Offset(980f, 1650f),
                        radius = 1100f,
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

            Column(modifier = Modifier.fillMaxSize()) {
                // Single shared, stable top chrome across all 7 steps
                SetupTopBar(
                    currentStep = pagerState.currentPage,
                    stepCount = SETUP_PAGE_COUNT,
                    palette = palette,
                    motion = motion,
                    showBack = pagerState.currentPage > 0,
                    onBack = { goToPage(pagerState.currentPage - 1) },
                    onSkip = { completeSetup() },
                    modifier =
                        Modifier.padding(
                            horizontal = if (wideLayout) 36.dp else 20.dp,
                            vertical = 12.dp,
                        ),
                )

                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = false,
                    modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                ) { pageIndex ->
                    val pageOffset =
                        ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                            .absoluteValue
                            .coerceIn(0f, 1f)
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
                                    palette = palette,
                                    motion = motion,
                                    onThemeChange = ::applyThemeChoice,
                                    onAccentChange = ::applyAccentColor,
                                    onIntensityChange = { accentIntensity = it },
                                )
                            1 ->
                                SearchEngineSetupPanel(
                                    engines = availableEngines,
                                    selectedEngineId = selectedEngineId,
                                    palette = palette,
                                    motion = motion,
                                    onSelect = { engine ->
                                        selectedEngineId = engine.id
                                        components?.useCases?.searchUseCases?.selectSearchEngine?.invoke(engine)
                                    },
                                )
                            2 ->
                                AdBlockSetupPanel(
                                    installState = adBlockInstallState,
                                    palette = palette,
                                    motion = motion,
                                )
                            3 ->
                                YouTubeFeaturesGrid(
                                    palette = palette,
                                    motion = motion,
                                )
                            4 ->
                                SidebarAppsSetupPanel(
                                    selectedIds = selectedAppIds,
                                    palette = palette,
                                    motion = motion,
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
                                    palette = palette,
                                    motion = motion,
                                )
                            else ->
                                FxASignInSetupPanel(
                                    signedInEmail = fxaAccount?.email,
                                    startFreshSelected = fxaStartFresh,
                                    palette = palette,
                                    motion = motion,
                                    onSelectSignIn = { fxaStartFresh = false },
                                    onSelectStartFresh = { fxaStartFresh = true },
                                )
                        }
                    }

                    val footerActions: @Composable () -> Unit = {
                        if (pageIndex == 2) {
                            AdBlockActionButtons(
                                installState = adBlockInstallState,
                                palette = palette,
                                motion = motion,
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
                                palette = palette,
                                loading = pageIndex == SETUP_PAGE_COUNT - 1 && isLaunchingAuth,
                                motion = motion,
                                onClick = ::handleNextOrFinish,
                            )
                        }
                        if (pageIndex == 4) {
                            Spacer(Modifier.height(4.dp))
                            TextButton(
                                onClick = { goToPage(5) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.zeno_setup_apps_skip),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                    color = palette.inkMuted,
                                )
                            }
                        }
                    }

                    val headerModifier =
                        Modifier.graphicsLayer {
                            if (motion.isActive) {
                                alpha = 1f - pageOffset * 0.5f
                            }
                            if (motion.allowsMovement) {
                                translationX =
                                    (pageIndex - pagerState.currentPage - pagerState.currentPageOffsetFraction) * 32f
                                val s = 1f - pageOffset * 0.03f
                                scaleX = s
                                scaleY = s
                            }
                        }

                    if (wideLayout) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 44.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(48.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(0.42f).fillMaxHeight(),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                StepHeader(
                                    pageIndex = pageIndex,
                                    title = title,
                                    body = body,
                                    palette = palette,
                                    motion = motion,
                                    modifier = headerModifier,
                                )
                                Spacer(Modifier.height(32.dp))
                                footerActions()
                            }
                            Box(
                                modifier =
                                    Modifier
                                        .weight(0.58f)
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState()),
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
                                    .padding(horizontal = 24.dp),
                        ) {
                            Column(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                            ) {
                                Spacer(Modifier.height(20.dp))
                                StepHeader(
                                    pageIndex = pageIndex,
                                    title = title,
                                    body = body,
                                    palette = palette,
                                    motion = motion,
                                    modifier = headerModifier,
                                )
                                Spacer(Modifier.height(28.dp))
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    interactivePanel()
                                }
                                Spacer(Modifier.height(24.dp))
                            }
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                footerActions()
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
private fun SetupTopBar(
    currentStep: Int,
    stepCount: Int,
    palette: SetupPalette,
    motion: OnboardingMotion,
    showBack: Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(44.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(56.dp), contentAlignment = Alignment.CenterStart) {
            AnimatedVisibility(
                visible = showBack,
                enter = fadeIn(motion.fadeSpec(180)) + scaleIn(motion.fadeSpec(180), initialScale = 0.85f),
                exit = fadeOut(motion.fadeSpec(140)) + scaleOut(motion.fadeSpec(140), targetScale = 0.85f),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(palette.surface.copy(alpha = if (palette.isDark) 0.7f else 0.85f))
                            .border(1.dp, palette.border, CircleShape)
                            .clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                        contentDescription = stringResource(R.string.zeno_tour_back),
                        modifier = Modifier.size(18.dp),
                        tint = palette.ink,
                    )
                }
            }
        }

        SetupProgressPills(
            current = currentStep,
            count = stepCount,
            palette = palette,
            motion = motion,
        )

        Box(modifier = Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = stringResource(R.string.zeno_tour_skip),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = palette.inkMuted,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onSkip)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SetupProgressPills(
    current: Int,
    count: Int,
    palette: SetupPalette,
    motion: OnboardingMotion,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { idx ->
            val isCurrent = idx == current
            val isCompleted = idx < current
            val width by animateDpAsState(
                targetValue = if (isCurrent) 22.dp else 6.dp,
                animationSpec = motion.springSpec(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
                label = "setup_pill_width",
            )
            val color by animateColorAsState(
                targetValue =
                    when {
                        isCurrent -> palette.accent
                        isCompleted -> palette.accent.copy(alpha = 0.42f)
                        else -> palette.inkSubtle.copy(alpha = 0.35f)
                    },
                animationSpec = motion.fadeSpec(200),
                label = "setup_pill_color",
            )
            Box(
                Modifier
                    .height(5.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
private fun StepHeader(
    pageIndex: Int,
    title: String,
    body: String,
    palette: SetupPalette,
    motion: OnboardingMotion,
    modifier: Modifier = Modifier,
) {
    if (pageIndex == 3) {
        YouTubeEditorialHeader(
            title = title,
            body = body,
            palette = palette,
            motion = motion,
            modifier = modifier,
        )
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            Text(
                text = title,
                style =
                    MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.6).sp,
                    ),
                color = palette.ink,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = body,
                style =
                    MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                color = palette.inkMuted,
            )
        }
    }
}

@Composable
private fun SetupPrimaryButton(
    label: String,
    palette: SetupPalette,
    loading: Boolean = false,
    motion: OnboardingMotion = OnboardingMotion(AnimationLevel.Full, systemReduced = false),
    shape: Shape = RoundedCornerShape(999.dp),
    height: Dp = 54.dp,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = !loading,
        interactionSource = interactionSource,
        shape = shape,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                disabledContainerColor = palette.accent.copy(alpha = 0.65f),
                disabledContentColor = palette.onAccent,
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
                    fadeIn(motion.fadeSpec(160)) togetherWith fadeOut(motion.fadeSpec(120))
                }
            },
            label = "setup_primary_button_content",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = palette.onAccent,
                )
            } else {
                Text(
                    text = label,
                    style =
                        MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.sp,
                        ),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Step 0: Theme & Space Accent Palette
// ---------------------------------------------------------------------------

@Composable
private fun SpaceColorsSetupPanel(
    themeChoice: SetupThemeChoice,
    selectedAccentKey: String,
    intensity: Float,
    palette: SetupPalette,
    motion: OnboardingMotion,
    onThemeChange: (SetupThemeChoice) -> Unit,
    onAccentChange: (String) -> Unit,
    onIntensityChange: (Float) -> Unit,
) {
    val activeAccent = SpaceAccents.of(selectedAccentKey)
    val swatchColor = if (palette.isDark) activeAccent.dark else activeAccent.light

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Live mini-browser preview card
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surface)
                    .background(
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    swatchColor.copy(alpha = (if (palette.isDark) 0.34f else 0.24f) * intensity.coerceIn(0.15f, 1f)),
                                    Color.Transparent,
                                ),
                            center = Offset(140f, 100f),
                            radius = 580f,
                        ),
                    )
                    .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                    .padding(18.dp),
        ) {
            // Subtle top label
            Text(
                text = stringResource(R.string.zeno_setup_colors_hint),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
                color = palette.inkMuted,
                modifier = Modifier.align(Alignment.TopStart),
            )

            // Active accent dot in top-right
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(swatchColor),
            )

            // Mini mock browser address pill + accent tab bar
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(44.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(swatchColor.copy(alpha = 0.9f)),
                    )
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(palette.inkSubtle.copy(alpha = 0.25f)),
                    )
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(palette.inkSubtle.copy(alpha = 0.20f)),
                    )
                }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.background.copy(alpha = if (palette.isDark) 0.72f else 0.92f))
                            .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(swatchColor),
                    )
                    Box(
                        Modifier
                            .width(96.dp)
                            .height(7.dp)
                            .clip(CircleShape)
                            .background(palette.ink.copy(alpha = 0.22f)),
                    )
                }
            }
        }

        // Theme segmented pill: Auto / Light / Dark
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ThemeModeSegment(
                iconRes = R.drawable.zeno_zen_star_1,
                label = stringResource(R.string.zeno_setup_theme_auto),
                selected = themeChoice == SetupThemeChoice.System,
                palette = palette,
                motion = motion,
                modifier = Modifier.weight(1f),
                onClick = { onThemeChange(SetupThemeChoice.System) },
            )
            ThemeModeSegment(
                iconRes = iconsR.drawable.mozac_ic_sun_24,
                label = stringResource(R.string.zeno_setup_theme_light),
                selected = themeChoice == SetupThemeChoice.Light,
                palette = palette,
                motion = motion,
                modifier = Modifier.weight(1f),
                onClick = { onThemeChange(SetupThemeChoice.Light) },
            )
            ThemeModeSegment(
                iconRes = R.drawable.zeno_zen_moon,
                label = stringResource(R.string.zeno_setup_theme_dark),
                selected = themeChoice == SetupThemeChoice.Dark,
                palette = palette,
                motion = motion,
                modifier = Modifier.weight(1f),
                onClick = { onThemeChange(SetupThemeChoice.Dark) },
            )
        }

        // Refined 2-row accent color grid + subtle glow slider
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SpaceAccents.all.chunked(8).forEach { rowAccents ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        rowAccents.forEach { option ->
                            val chosen = option.key == selectedAccentKey
                            val color = if (palette.isDark) option.dark else option.light
                            val scale by animateFloatAsState(
                                targetValue = if (chosen) 1.14f else 1f,
                                animationSpec = motion.springSpec(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                label = "setup_swatch_scale",
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .size(32.dp)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                        .clip(CircleShape)
                                        .then(
                                            if (chosen) {
                                                Modifier.border(2.dp, palette.ink, CircleShape)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clickable(role = Role.RadioButton) { onAccentChange(option.key) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(if (chosen) 22.dp else 26.dp)
                                            .clip(CircleShape)
                                            .background(color),
                                )
                            }
                        }
                    }
                }
            }

            // Minimal ambient glow slider (preserves intensity control without clutter)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.zeno_setup_colors_glow),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.inkMuted,
                    )
                    Text(
                        text = "${(intensity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.inkSubtle,
                    )
                }
                Slider(
                    value = intensity,
                    onValueChange = onIntensityChange,
                    valueRange = 0.25f..1f,
                    colors =
                        SliderDefaults.colors(
                            thumbColor = swatchColor,
                            activeTrackColor = swatchColor,
                            inactiveTrackColor = palette.inkSubtle.copy(alpha = 0.22f),
                        ),
                    modifier = Modifier.fillMaxWidth().height(28.dp),
                )
            }
        }
    }
}

@Composable
private fun ThemeModeSegment(
    iconRes: Int,
    label: String,
    selected: Boolean,
    palette: SetupPalette,
    motion: OnboardingMotion,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) palette.surfaceElevated else Color.Transparent,
        animationSpec = motion.fadeSpec(180),
        label = "theme_seg_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) palette.ink else palette.inkMuted,
        animationSpec = motion.fadeSpec(180),
        label = "theme_seg_fg",
    )
    Row(
        modifier =
            modifier
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bg)
                .then(
                    if (selected) Modifier.border(1.dp, palette.border, RoundedCornerShape(12.dp)) else Modifier,
                )
                .clickable(role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = contentColor,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style =
                MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
            color = contentColor,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Step 1: Search Engine Selection
// ---------------------------------------------------------------------------

@Composable
private fun SearchEngineSetupPanel(
    engines: List<SearchEngine>,
    selectedEngineId: String?,
    palette: SetupPalette,
    motion: OnboardingMotion,
    onSelect: (SearchEngine) -> Unit,
) {
    val shown = remember(engines) { engines.take(5) }
    Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        shown.forEach { engine ->
            val selected = engine.id == selectedEngineId
            val iconBitmap: Bitmap? = engine.icon
            val interactionSource = remember { MutableInteractionSource() }
            val borderColor by animateColorAsState(
                targetValue = if (selected) palette.accent.copy(alpha = 0.85f) else palette.border,
                animationSpec = motion.fadeSpec(180),
                label = "engine_border",
            )
            val bgColor by animateColorAsState(
                targetValue = if (selected) palette.accent.copy(alpha = if (palette.isDark) 0.11f else 0.08f) else palette.surface,
                animationSpec = motion.fadeSpec(180),
                label = "engine_bg",
            )

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .onboardingPressScale(interactionSource, motion, pressedScale = 0.98f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(bgColor)
                        .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.RadioButton,
                            onClick = { onSelect(engine) },
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(palette.surfaceElevated)
                            .border(1.dp, palette.border, RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(26.dp).clip(CircleShape),
                        )
                    } else {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_search_24),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = palette.ink,
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = engine.name,
                    style =
                        MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    color = palette.ink,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SelectionCheckIndicator(
                    selected = selected,
                    palette = palette,
                    motion = motion,
                )
            }
        }
    }
}

@Composable
private fun SelectionCheckIndicator(
    selected: Boolean,
    palette: SetupPalette,
    motion: OnboardingMotion,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) palette.accent else Color.Transparent,
        animationSpec = motion.fadeSpec(180),
        label = "check_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.borderStrong,
        animationSpec = motion.fadeSpec(180),
        label = "check_border",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = motion.springSpec(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "check_scale",
    )
    Box(
        modifier =
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(bg)
                .border(1.5.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (iconScale > 0.01f) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                contentDescription = null,
                tint = palette.onAccent,
                modifier =
                    Modifier
                        .size(13.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Step 2: Built-in Ad Blocking (uBlock Origin)
// ---------------------------------------------------------------------------

@Composable
private fun AdBlockSetupPanel(
    installState: AdBlockInstallState,
    palette: SetupPalette,
    motion: OnboardingMotion,
) {
    val isRemoved = installState == AdBlockInstallState.Removed
    val isBusy =
        installState == AdBlockInstallState.Installing || installState == AdBlockInstallState.Removing
    val targetStatusColor =
        when (installState) {
            AdBlockInstallState.Removed -> palette.inkSubtle
            AdBlockInstallState.Failed, AdBlockInstallState.RemoveFailed -> Color(0xFFD99B26)
            else -> Color(0xFF22A06B)
        }
    val statusColor by animateColorAsState(
        targetValue = targetStatusColor,
        animationSpec = motion.fadeSpec(220),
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

    // Subtle breathing halo while active
    val infiniteTransition = rememberInfiniteTransition(label = "adblock_halo")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "adblock_pulse",
    )
    val effectivePulse = if (motion.allowsMovement && !isRemoved) pulseScale else 1f

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(palette.surface)
                .border(1.dp, palette.border, RoundedCornerShape(28.dp))
                .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            modifier = Modifier.size(116.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(112.dp)
                        .graphicsLayer {
                            scaleX = effectivePulse
                            scaleY = effectivePulse
                        }
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        (if (isRemoved) palette.inkSubtle else palette.accent).copy(alpha = 0.20f),
                                        Color.Transparent,
                                    ),
                            ),
                        ),
            )
            Box(
                modifier =
                    Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.borderStrong, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.zeno_brand_ublock),
                    contentDescription = "uBlock Origin",
                    tint = Color.Unspecified,
                    modifier =
                        Modifier
                            .size(40.dp)
                            .graphicsLayer { alpha = if (isRemoved) 0.4f else 1f },
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "uBlock Origin",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
                color = palette.ink,
            )

            Row(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusColor.copy(alpha = 0.12f))
                        .border(1.dp, statusColor.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = palette.accent,
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                    )
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (isRemoved) palette.inkMuted else palette.ink,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AdBlockScopeChip(
                label = stringResource(R.string.zeno_setup_adblock_normal_tabs),
                active = !isRemoved,
                palette = palette,
                modifier = Modifier.weight(1f),
            )
            AdBlockScopeChip(
                label = stringResource(R.string.zeno_setup_adblock_private_tabs),
                active = !isRemoved,
                palette = palette,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AdBlockScopeChip(
    label: String,
    active: Boolean,
    palette: SetupPalette,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceElevated.copy(alpha = 0.7f))
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
            contentDescription = null,
            tint = if (active) palette.accent else palette.inkSubtle.copy(alpha = 0.5f),
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = if (active) palette.ink else palette.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AdBlockActionButtons(
    installState: AdBlockInstallState,
    palette: SetupPalette,
    motion: OnboardingMotion,
    onContinue: () -> Unit,
    onRemoveOrNext: () -> Unit,
) {
    val isBusy =
        installState == AdBlockInstallState.Installing || installState == AdBlockInstallState.Removing
    val isRemoved = installState == AdBlockInstallState.Removed

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SetupPrimaryButton(
            label = stringResource(R.string.zeno_setup_adblock_continue),
            palette = palette,
            loading = installState == AdBlockInstallState.Installing,
            motion = motion,
            onClick = { if (!isBusy) onContinue() },
        )

        TextButton(
            onClick = onRemoveOrNext,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            if (installState == AdBlockInstallState.Removing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = palette.inkMuted,
                )
            } else {
                Text(
                    text =
                        stringResource(
                            if (isRemoved) R.string.zeno_tour_next else R.string.zeno_setup_adblock_remove,
                        ),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = palette.inkMuted,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Step 3: YouTube Enhancements Showcase
// ---------------------------------------------------------------------------

private data class YouTubePerkItem(
    val titleRes: Int,
    val subRes: Int,
    val tintLight: Color,
    val tintDark: Color,
    val icon: @Composable (Color) -> Unit,
)

@Composable
private fun YouTubeEditorialHeader(
    title: String,
    body: String,
    palette: SetupPalette,
    motion: OnboardingMotion,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .onboardingEntrance(motion = motion, delayMs = 0, liftPx = 16f),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Refined compact YouTube play mark
            Box(
                modifier =
                    Modifier
                        .size(width = 38.dp, height = 27.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFE52D27)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(12.dp)) {
                    val path =
                        Path().apply {
                            moveTo(size.width * 0.24f, size.height * 0.08f)
                            lineTo(size.width * 0.90f, size.height * 0.50f)
                            lineTo(size.width * 0.24f, size.height * 0.92f)
                            close()
                        }
                    drawPath(path = path, color = Color.White)
                }
            }

            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.zeno_setup_youtube_premium_badge),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
                    color = palette.inkMuted,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                style =
                    MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.6).sp,
                    ),
                color = palette.ink,
            )
            Text(
                text = body,
                style =
                    MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    ),
                color = palette.inkMuted,
            )
        }
    }
}

@Composable
private fun YouTubeFeaturesGrid(
    palette: SetupPalette,
    motion: OnboardingMotion,
) {
    val perks =
        remember {
            listOf(
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_adfree,
                    subRes = R.string.zeno_setup_youtube_feat_adfree_sub,
                    tintLight = Color(0xFFC84654),
                    tintDark = Color(0xFFF07B89),
                    icon = { tint ->
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_sparkle_24),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(19.dp),
                        )
                    },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_bg,
                    subRes = R.string.zeno_setup_youtube_feat_bg_sub,
                    tintLight = Color(0xFFC8623B),
                    tintDark = Color(0xFFF2936B),
                    icon = { tint ->
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_play_fill_24),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_pip,
                    subRes = R.string.zeno_setup_youtube_feat_pip_sub,
                    tintLight = Color(0xFF21875A),
                    tintDark = Color(0xFF5AD09A),
                    icon = { tint -> PipFeatureIcon(tint = tint) },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_shorts,
                    subRes = R.string.zeno_setup_youtube_feat_shorts_sub,
                    tintLight = Color(0xFFB58024),
                    tintDark = Color(0xFFE7BA62),
                    icon = { tint ->
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_eye_slash_24),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(19.dp),
                        )
                    },
                ),
                YouTubePerkItem(
                    titleRes = R.string.zeno_setup_youtube_feat_sponsor,
                    subRes = R.string.zeno_setup_youtube_feat_sponsor_sub,
                    tintLight = Color(0xFF267D98),
                    tintDark = Color(0xFF66C1DC),
                    icon = { tint -> SponsorSkipFeatureIcon(tint = tint) },
                ),
            )
        }

    Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val pairRows = perks.take(4).chunked(2)
        pairRows.forEachIndexed { rowIndex, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEachIndexed { colIndex, perk ->
                    val delay = 50 + (rowIndex * 2 + colIndex) * 40
                    val tint = if (palette.isDark) perk.tintDark else perk.tintLight
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(116.dp)
                                .onboardingEntrance(motion = motion, delayMs = delay, liftPx = 14f)
                                .clip(RoundedCornerShape(22.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                                .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(tint.copy(alpha = if (palette.isDark) 0.16f else 0.11f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            perk.icon(tint)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(perk.titleRes),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(perk.subRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Balanced full-width 5th card so there is no awkward orphan half-row
        val lastPerk = perks.last()
        val lastTint = if (palette.isDark) lastPerk.tintDark else lastPerk.tintLight
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onboardingEntrance(motion = motion, delayMs = 210, liftPx = 14f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(lastTint.copy(alpha = if (palette.isDark) 0.16f else 0.11f)),
                contentAlignment = Alignment.Center,
            ) {
                lastPerk.icon(lastTint)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(lastPerk.titleRes),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.ink,
                )
                Text(
                    text = stringResource(lastPerk.subRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.inkMuted,
                )
            }
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun PipFeatureIcon(tint: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val stroke = 1.75.dp.toPx()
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
private fun SponsorSkipFeatureIcon(tint: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val stroke = 1.65.dp.toPx()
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
        val play =
            Path().apply {
                moveTo(w * 0.36f, h * 0.36f)
                lineTo(w * 0.58f, h * 0.50f)
                lineTo(w * 0.36f, h * 0.64f)
                close()
            }
        drawPath(path = play, color = tint)
        drawLine(
            color = tint,
            start = Offset(w * 0.64f, h * 0.37f),
            end = Offset(w * 0.64f, h * 0.63f),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

// ---------------------------------------------------------------------------
// Step 4: Sidebar Quick-Access Apps
// ---------------------------------------------------------------------------

@Composable
private fun SidebarAppsSetupPanel(
    selectedIds: List<String>,
    palette: SetupPalette,
    motion: OnboardingMotion,
    onToggleApp: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SetupSidebarApps.chunked(3).forEach { rowApps ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowApps.forEach { app ->
                    val selected = app.id in selectedIds
                    val monochrome = app.iconRes == R.drawable.zeno_zen_logo_github
                    val interactionSource = remember { MutableInteractionSource() }
                    val tileBg by animateColorAsState(
                        targetValue =
                            if (selected) {
                                palette.accent.copy(alpha = if (palette.isDark) 0.16f else 0.12f)
                            } else {
                                palette.surface
                            },
                        animationSpec = motion.fadeSpec(170),
                        label = "app_tile_bg",
                    )
                    val tileBorder by animateColorAsState(
                        targetValue = if (selected) palette.accent else palette.border,
                        animationSpec = motion.fadeSpec(170),
                        label = "app_tile_border",
                    )

                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(98.dp)
                                .onboardingPressScale(interactionSource, motion, pressedScale = 0.94f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(tileBg)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = tileBorder,
                                    shape = RoundedCornerShape(20.dp),
                                )
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Checkbox,
                                    onClick = { onToggleApp(app.id) },
                                ),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(app.iconRes),
                                contentDescription = app.title,
                                modifier = Modifier.size(30.dp),
                                tint = if (monochrome) palette.ink else Color.Unspecified,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = app.title,
                                style =
                                    MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                color = if (selected) palette.ink else palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        AnimatedVisibility(
                            visible = selected,
                            enter = fadeIn(motion.fadeSpec(140)) + scaleIn(motion.springSpec(), initialScale = 0.5f),
                            exit = fadeOut(motion.fadeSpec(120)) + scaleOut(motion.fadeSpec(120), targetScale = 0.5f),
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                                    contentDescription = null,
                                    tint = palette.onAccent,
                                    modifier = Modifier.size(11.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedIds.isNotEmpty(),
            enter = fadeIn(motion.fadeSpec(180)),
            exit = fadeOut(motion.fadeSpec(140)),
        ) {
            Text(
                text = stringResource(R.string.zeno_setup_apps_selected_count, selectedIds.size),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = palette.accent,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Step 5: Vertical Tabs Interactive Gesture Demo
// ---------------------------------------------------------------------------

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
    palette: SetupPalette,
    motion: OnboardingMotion,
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
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "arrow_progress",
    )

    val drawerWidth = 118.dp
    val drawerWidthPx = with(LocalDensity.current) { drawerWidth.toPx() }
    val drawerFraction by animateFloatAsState(
        targetValue = if (sidebarOpen) 1f else 0f,
        animationSpec = motion.springSpec(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
        label = "demo_drawer_fraction",
    )

    val completedBoth = hasTriedOpen && hasTriedClose
    val statusText =
        when {
            completedBoth -> stringResource(R.string.zeno_setup_vertical_tabs_tried)
            sidebarOpen -> stringResource(R.string.zeno_setup_vertical_tabs_try_close_hint)
            else -> stringResource(R.string.zeno_setup_vertical_tabs_try_hint)
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Minimal phone frame mockup
        Box(
            modifier =
                Modifier
                    .width(220.dp)
                    .height(332.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(palette.surface)
                    .border(1.5.dp, palette.borderStrong, RoundedCornerShape(32.dp))
                    .pointerInput(sidebarOpen) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                            onDragEnd = {
                                if (!sidebarOpen && totalDrag > 28f) {
                                    sidebarOpen = true
                                    hasTriedOpen = true
                                } else if (sidebarOpen && totalDrag < -28f) {
                                    sidebarOpen = false
                                    hasTriedClose = true
                                }
                            },
                        )
                    },
        ) {
            // Subtle top camera pill notch
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .width(42.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(palette.inkSubtle.copy(alpha = 0.25f)),
            )

            // Mock webpage skeleton
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 38.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(0.50f)
                        .height(12.dp)
                        .clip(CircleShape)
                        .background(palette.ink.copy(alpha = 0.14f)),
                )
                repeat(4) { idx ->
                    Box(
                        Modifier
                            .fillMaxWidth(if (idx == 3) 0.65f else 1f)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(palette.inkMuted.copy(alpha = 0.16f)),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated),
                )
            }

            // Mock floating bottom address pill
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(999.dp)),
            )

            // Subtle dim scrim behind open drawer
            if (drawerFraction > 0.01f) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = drawerFraction * 0.22f }
                            .background(Color.Black),
                )
            }

            // Animated swipe hint line when closed
            if (!sidebarOpen && motion.isActive) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val y = size.height * 0.56f
                    val startX = 20.dp.toPx()
                    val endX = startX + 74.dp.toPx() * arrowProgress
                    val alpha = (1f - arrowProgress).coerceIn(0f, 1f) * 0.9f
                    val color = palette.accent.copy(alpha = alpha)
                    drawLine(
                        color = color,
                        start = Offset(startX, y),
                        end = Offset(endX, y),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    if (endX - startX > 12.dp.toPx()) {
                        val head = 6.dp.toPx()
                        drawLine(
                            color = color,
                            start = Offset(endX, y),
                            end = Offset(endX - head, y - head),
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = color,
                            start = Offset(endX, y),
                            end = Offset(endX - head, y + head),
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            // Smoothly sliding vertical tabs sidebar drawer
            if (drawerFraction > 0.005f) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .width(drawerWidth)
                            .graphicsLayer {
                                translationX = -(1f - drawerFraction) * drawerWidthPx
                            }
                            .background(palette.background.copy(alpha = 0.96f))
                            .border(1.dp, palette.border, RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                            .padding(horizontal = 10.dp, vertical = 32.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(5) { idx ->
                            val isActive = idx == 0
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            if (isActive) palette.accent.copy(alpha = 0.18f) else palette.surfaceElevated.copy(alpha = 0.7f),
                                        )
                                        .padding(horizontal = 8.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isActive) palette.accent else palette.inkSubtle.copy(alpha = 0.45f)),
                                )
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(palette.inkMuted.copy(alpha = if (isActive) 0.5f else 0.25f)),
                                )
                            }
                        }
                    }
                }
            }

            // Tappable edge handle on the left edge
            Box(
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(top = 36.dp)
                        .size(width = 36.dp, height = 68.dp)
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
                            .size(width = 9.dp, height = 48.dp)
                            .clip(RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp))
                            .background(palette.accent),
                )
            }
        }

        // Concise animated status pill
        Row(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (completedBoth) palette.accent.copy(alpha = 0.14f) else palette.surface)
                    .border(
                        1.dp,
                        if (completedBoth) palette.accent.copy(alpha = 0.35f) else palette.border,
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (completedBoth) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = statusText,
                style =
                    MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (completedBoth) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                color = if (completedBoth) palette.accent else palette.inkMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Step 6: Firefox Account Sync
// ---------------------------------------------------------------------------

@Composable
private fun FxASignInSetupPanel(
    signedInEmail: String?,
    startFreshSelected: Boolean,
    palette: SetupPalette,
    motion: OnboardingMotion,
    onSelectSignIn: () -> Unit,
    onSelectStartFresh: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Minimal avatar focal point
        Box(
            modifier =
                Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = 0.18f), Color.Transparent),
                        ),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .border(1.dp, palette.borderStrong, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_fx_accounts_avatar),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        SetupChoiceOptionCard(
            label = stringResource(R.string.zeno_setup_fxa_option_signin),
            subtitle =
                signedInEmail?.let { stringResource(R.string.zeno_setup_fxa_signed_in, it) }
                    ?: stringResource(R.string.zeno_setup_fxa_option_signin_sub),
            selected = !startFreshSelected,
            palette = palette,
            motion = motion,
            onClick = onSelectSignIn,
            leadingIcon = {
                Image(
                    painter = painterResource(R.drawable.ic_fx_accounts_avatar),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            },
        )

        SetupChoiceOptionCard(
            label = stringResource(R.string.zeno_setup_fxa_option_fresh),
            subtitle = stringResource(R.string.zeno_setup_fxa_option_fresh_sub),
            selected = startFreshSelected,
            palette = palette,
            motion = motion,
            onClick = onSelectStartFresh,
            leadingIcon = {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_sparkle_24),
                    contentDescription = null,
                    tint = palette.ink,
                    modifier = Modifier.size(20.dp),
                )
            },
        )
    }
}

@Composable
private fun SetupChoiceOptionCard(
    label: String,
    subtitle: String,
    selected: Boolean,
    palette: SetupPalette,
    motion: OnboardingMotion,
    onClick: () -> Unit,
    leadingIcon: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.accent.copy(alpha = 0.85f) else palette.border,
        animationSpec = motion.fadeSpec(180),
        label = "choice_border",
    )
    val bgColor by animateColorAsState(
        targetValue =
            if (selected) {
                palette.accent.copy(alpha = if (palette.isDark) 0.11f else 0.08f)
            } else {
                palette.surface
            },
        animationSpec = motion.fadeSpec(180),
        label = "choice_bg",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .onboardingPressScale(interactionSource, motion, pressedScale = 0.98f)
                .clip(RoundedCornerShape(20.dp))
                .background(bgColor)
                .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(20.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.RadioButton,
                    onClick = onClick,
                )
                .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            leadingIcon()
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style =
                    MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) palette.accent else palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        SelectionCheckIndicator(
            selected = selected,
            palette = palette,
            motion = motion,
        )
    }
}
