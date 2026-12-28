/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.theme

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import app.zeno.browser.allowDiskReads
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.fenix.R
import org.mozilla.fenix.utils.Settings

/** Palette definition for a Chrome-inspired immersive browser theme. */
data class ZenoThemePalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val background: Color,
    val surface: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val surfaceContainerLowest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outlineVariant: Color,
)

/** A selectable browser theme option under Settings → Zeno → Themes. */
data class ZenoBrowserTheme(
    val key: String,
    val nameRes: Int,
    val light: ZenoThemePalette? = null,
    val dark: ZenoThemePalette? = null,
    val previewColors: List<Color>,
)

/**
 * Optional Chrome-inspired browser themes.
 *
 * Defaults to [DEFAULT_THEME_KEY] so setup never overrides Zeno's original theme or accent color.
 * When a user selects a theme, it applies consistently across Compose screens via [FirefoxTheme]
 * and [ZenoTheme] (homepage, toolbar, address bar, menus, tabs, cards, and Settings) while keeping
 * Private Mode visually distinct.
 */
object ZenoBrowserThemes {
    const val DEFAULT_THEME_KEY = "default"
    private const val PREFS_NAME = "zeno_browser_themes"
    private const val KEY_SELECTED_THEME = "selected_theme_key"

    private val _selectedThemeKey = MutableStateFlow(DEFAULT_THEME_KEY)
    val selectedThemeKey: StateFlow<String> = _selectedThemeKey.asStateFlow()

    @Volatile
    private var loaded = false

    val all: List<ZenoBrowserTheme> =
        listOf(
            ZenoBrowserTheme(
                key = DEFAULT_THEME_KEY,
                nameRes = org.mozilla.fenix.R.string.zeno_theme_default,
                light = null,
                dark = null,
                previewColors = listOf(ZenoClaudeClayAccent, Color(0xFFEEEDF0), Color(0xFF121212)),
            ),
            ZenoBrowserTheme(
                key = "midnight_blue",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_midnight_blue,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFF1E40AF),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFDBEAFE),
                        onPrimaryContainer = Color(0xFF172554),
                        secondary = Color(0xFF3B82F6),
                        background = Color(0xFFF0F4FF),
                        surface = Color(0xFFE6ECF9),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFEEF2FC),
                        surfaceContainer = Color(0xFFE0E7F7),
                        surfaceContainerHigh = Color(0xFFD5DEF2),
                        surfaceContainerHighest = Color(0xFFC8D4EE),
                        onSurface = Color(0xFF0F172A),
                        onSurfaceVariant = Color(0xFF475569),
                        outlineVariant = Color(0xFFCBD5E1),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFF1E40AF),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF1E3A8A),
                        onPrimaryContainer = Color(0xFFDBEAFE),
                        secondary = Color(0xFF60A5FA),
                        background = Color(0xFF0B1120),
                        surface = Color(0xFF11192E),
                        surfaceContainerLowest = Color(0xFF080D1A),
                        surfaceContainerLow = Color(0xFF10182B),
                        surfaceContainer = Color(0xFF162038),
                        surfaceContainerHigh = Color(0xFF1D2A47),
                        surfaceContainerHighest = Color(0xFF243456),
                        onSurface = Color(0xFFE2E8F0),
                        onSurfaceVariant = Color(0xFF94A3B8),
                        outlineVariant = Color(0xFF24324D),
                    ),
                previewColors = listOf(Color(0xFF1E40AF), Color(0xFF60A5FA), Color(0xFF11192E)),
            ),
            ZenoBrowserTheme(
                key = "ocean_breeze",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_ocean_breeze,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFF0284C7),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFE0F2FE),
                        onPrimaryContainer = Color(0xFF082F49),
                        secondary = Color(0xFF06B6D4),
                        background = Color(0xFFF0F9FF),
                        surface = Color(0xFFE2F3FA),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFECF7FC),
                        surfaceContainer = Color(0xFFD9EEF7),
                        surfaceContainerHigh = Color(0xFFCDE6F2),
                        surfaceContainerHighest = Color(0xFFBFDEEC),
                        onSurface = Color(0xFF0C2331),
                        onSurfaceVariant = Color(0xFF3E6073),
                        outlineVariant = Color(0xFFBADAE8),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFF0284C7),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF075985),
                        onPrimaryContainer = Color(0xFFE0F2FE),
                        secondary = Color(0xFF22D3EE),
                        background = Color(0xFF071921),
                        surface = Color(0xFF0D232E),
                        surfaceContainerLowest = Color(0xFF051218),
                        surfaceContainerLow = Color(0xFF0B1E27),
                        surfaceContainer = Color(0xFF112A36),
                        surfaceContainerHigh = Color(0xFF173543),
                        surfaceContainerHighest = Color(0xFF1E4252),
                        onSurface = Color(0xFFE0F2F7),
                        onSurfaceVariant = Color(0xFF8BB7C9),
                        outlineVariant = Color(0xFF1D3E4D),
                    ),
                previewColors = listOf(Color(0xFF0284C7), Color(0xFF22D3EE), Color(0xFF0D232E)),
            ),
            ZenoBrowserTheme(
                key = "forest_green",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_forest_green,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFF2E6F40),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFD7F0DC),
                        onPrimaryContainer = Color(0xFF0F2E18),
                        secondary = Color(0xFF4F8F5F),
                        background = Color(0xFFF2F8F3),
                        surface = Color(0xFFE5F0E7),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFEDF5EE),
                        surfaceContainer = Color(0xFFDDEADF),
                        surfaceContainerHigh = Color(0xFFD2E2D5),
                        surfaceContainerHighest = Color(0xFFC5DAC9),
                        onSurface = Color(0xFF142419),
                        onSurfaceVariant = Color(0xFF475E4E),
                        outlineVariant = Color(0xFFC3D5C6),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFF2E6F40),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF1E4A2B),
                        onPrimaryContainer = Color(0xFFD7F0DC),
                        secondary = Color(0xFF68B07B),
                        background = Color(0xFF0C1710),
                        surface = Color(0xFF132218),
                        surfaceContainerLowest = Color(0xFF08100B),
                        surfaceContainerLow = Color(0xFF101D14),
                        surfaceContainer = Color(0xFF17291D),
                        surfaceContainerHigh = Color(0xFF1F3526),
                        surfaceContainerHighest = Color(0xFF274130),
                        onSurface = Color(0xFFE2F0E6),
                        onSurfaceVariant = Color(0xFF93B39D),
                        outlineVariant = Color(0xFF243B2B),
                    ),
                previewColors = listOf(Color(0xFF2E6F40), Color(0xFF68B07B), Color(0xFF132218)),
            ),
            ZenoBrowserTheme(
                key = "lavender",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_lavender,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFF6D28D9),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFEDE9FE),
                        onPrimaryContainer = Color(0xFF2E1065),
                        secondary = Color(0xFF8B5CF6),
                        background = Color(0xFFF6F3FF),
                        surface = Color(0xFFECE6FB),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFF2EDFD),
                        surfaceContainer = Color(0xFFE5DDF8),
                        surfaceContainerHigh = Color(0xFFDBD0F4),
                        surfaceContainerHighest = Color(0xFFD0C2EF),
                        onSurface = Color(0xFF1E1338),
                        onSurfaceVariant = Color(0xFF5B4D7A),
                        outlineVariant = Color(0xFFD0C5E8),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFF6D28D9),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF4C1D95),
                        onPrimaryContainer = Color(0xFFEDE9FE),
                        secondary = Color(0xFFA78BFA),
                        background = Color(0xFF140E24),
                        surface = Color(0xFF1C1530),
                        surfaceContainerLowest = Color(0xFF0E091A),
                        surfaceContainerLow = Color(0xFF181129),
                        surfaceContainer = Color(0xFF22193A),
                        surfaceContainerHigh = Color(0xFF2B2048),
                        surfaceContainerHighest = Color(0xFF352857),
                        onSurface = Color(0xFFEDE9FE),
                        onSurfaceVariant = Color(0xFFA89CC8),
                        outlineVariant = Color(0xFF32274D),
                    ),
                previewColors = listOf(Color(0xFF6D28D9), Color(0xFFA78BFA), Color(0xFF1C1530)),
            ),
            ZenoBrowserTheme(
                key = "rose_pink",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_rose_pink,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFFBE185D),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFFCE7F3),
                        onPrimaryContainer = Color(0xFF500724),
                        secondary = Color(0xFFEC4899),
                        background = Color(0xFFFFF5F8),
                        surface = Color(0xFFFCE8F0),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFFDF0F5),
                        surfaceContainer = Color(0xFFF8DFEA),
                        surfaceContainerHigh = Color(0xFFF3D2E1),
                        surfaceContainerHighest = Color(0xFFEDC4D7),
                        onSurface = Color(0xFF2E1220),
                        onSurfaceVariant = Color(0xFF704659),
                        outlineVariant = Color(0xFFE7C6D5),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFFBE185D),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF831843),
                        onPrimaryContainer = Color(0xFFFCE7F3),
                        secondary = Color(0xFFF472B6),
                        background = Color(0xFF1C0E15),
                        surface = Color(0xFF26141D),
                        surfaceContainerLowest = Color(0xFF14090E),
                        surfaceContainerLow = Color(0xFF201018),
                        surfaceContainer = Color(0xFF2E1823),
                        surfaceContainerHigh = Color(0xFF381F2B),
                        surfaceContainerHighest = Color(0xFF432634),
                        onSurface = Color(0xFFFCE7F3),
                        onSurfaceVariant = Color(0xFFC49AAF),
                        outlineVariant = Color(0xFF402533),
                    ),
                previewColors = listOf(Color(0xFFBE185D), Color(0xFFF472B6), Color(0xFFFCE8F0)),
            ),
            ZenoBrowserTheme(
                key = "sunset",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_sunset,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFFC2410C),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFFFEDD5),
                        onPrimaryContainer = Color(0xFF431407),
                        secondary = Color(0xFFF97316),
                        background = Color(0xFFFFF7ED),
                        surface = Color(0xFFFBECE0),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFFDF2E8),
                        surfaceContainer = Color(0xFFF6E3D3),
                        surfaceContainerHigh = Color(0xFFF0D7C2),
                        surfaceContainerHighest = Color(0xFFE9CAB1),
                        onSurface = Color(0xFF2D160B),
                        onSurfaceVariant = Color(0xFF714B36),
                        outlineVariant = Color(0xFFE6C8B0),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFFC2410C),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF7C2D12),
                        onPrimaryContainer = Color(0xFFFFEDD5),
                        secondary = Color(0xFFFB923C),
                        background = Color(0xFF1A100A),
                        surface = Color(0xFF24160F),
                        surfaceContainerLowest = Color(0xFF120B07),
                        surfaceContainerLow = Color(0xFF1E130C),
                        surfaceContainer = Color(0xFF2B1B12),
                        surfaceContainerHigh = Color(0xFF352217),
                        surfaceContainerHighest = Color(0xFF402A1D),
                        onSurface = Color(0xFFFFEDD5),
                        onSurfaceVariant = Color(0xFFC2A08C),
                        outlineVariant = Color(0xFF3D281C),
                    ),
                previewColors = listOf(Color(0xFFC2410C), Color(0xFFFB923C), Color(0xFF24160F)),
            ),
            ZenoBrowserTheme(
                key = "amoled_black",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_amoled_black,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFF111827),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFE5E7EB),
                        onPrimaryContainer = Color(0xFF030712),
                        secondary = Color(0xFF374151),
                        background = Color(0xFFF9FAFB),
                        surface = Color(0xFFF3F4F6),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFF9FAFB),
                        surfaceContainer = Color(0xFFECEEF1),
                        surfaceContainerHigh = Color(0xFFE5E7EB),
                        surfaceContainerHighest = Color(0xFFDDE0E5),
                        onSurface = Color(0xFF030712),
                        onSurfaceVariant = Color(0xFF4B5563),
                        outlineVariant = Color(0xFFD1D5DB),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFFA9502D),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF2C1B15),
                        onPrimaryContainer = Color(0xFFFFDBCB),
                        secondary = Color(0xFFD1D5DB),
                        background = Color(0xFF000000),
                        surface = Color(0xFF000000),
                        surfaceContainerLowest = Color(0xFF000000),
                        surfaceContainerLow = Color(0xFF080808),
                        surfaceContainer = Color(0xFF101012),
                        surfaceContainerHigh = Color(0xFF18181B),
                        surfaceContainerHighest = Color(0xFF222226),
                        onSurface = Color(0xFFF4F4F5),
                        onSurfaceVariant = Color(0xFFA1A1AA),
                        outlineVariant = Color(0xFF27272A),
                    ),
                previewColors = listOf(Color(0xFF000000), Color(0xFF18181B), Color(0xFFA9502D)),
            ),
            ZenoBrowserTheme(
                key = "chrome_classic",
                nameRes = org.mozilla.fenix.R.string.zeno_theme_chrome_classic,
                light =
                    ZenoThemePalette(
                        primary = Color(0xFF1A73E8),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFFD3E3FD),
                        onPrimaryContainer = Color(0xFF041E49),
                        secondary = Color(0xFF0B57D0),
                        background = Color(0xFFFFFFFF),
                        surface = Color(0xFFF2F6FC),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFF8FAFD),
                        surfaceContainer = Color(0xFFEEF2F8),
                        surfaceContainerHigh = Color(0xFFE7EDF6),
                        surfaceContainerHighest = Color(0xFFDCE5F2),
                        onSurface = Color(0xFF1F1F1F),
                        onSurfaceVariant = Color(0xFF444746),
                        outlineVariant = Color(0xFFC4C7C5),
                    ),
                dark =
                    ZenoThemePalette(
                        primary = Color(0xFF1A73E8),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xFF0842A0),
                        onPrimaryContainer = Color(0xFFD3E3FD),
                        secondary = Color(0xFF8AB4F8),
                        background = Color(0xFF1F1F1F),
                        surface = Color(0xFF28292C),
                        surfaceContainerLowest = Color(0xFF18191B),
                        surfaceContainerLow = Color(0xFF232427),
                        surfaceContainer = Color(0xFF2D2E31),
                        surfaceContainerHigh = Color(0xFF35363A),
                        surfaceContainerHighest = Color(0xFF3C4043),
                        onSurface = Color(0xFFE3E3E3),
                        onSurfaceVariant = Color(0xFFC4C7C5),
                        outlineVariant = Color(0xFF444746),
                    ),
                previewColors = listOf(Color(0xFF1A73E8), Color(0xFFD3E3FD), Color(0xFF28292C)),
            ),
        )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val saved = allowDiskReads {
                        prefs(context).getString(KEY_SELECTED_THEME, DEFAULT_THEME_KEY) ?: DEFAULT_THEME_KEY
                    }
                    _selectedThemeKey.value = if (all.any { it.key == saved }) saved else DEFAULT_THEME_KEY
                    loaded = true
                }
            }
        }
    }

    fun selectTheme(
        context: Context,
        key: String,
    ) {
        val validKey = if (all.any { it.key == key }) key else DEFAULT_THEME_KEY
        prefs(context).edit().putString(KEY_SELECTED_THEME, validKey).apply()
        _selectedThemeKey.value = validKey
        loaded = true
    }

    fun of(key: String): ZenoBrowserTheme = all.firstOrNull { it.key == key } ?: all.first()

    /**
     * Resolves the active opaque surface color (ARGB int) for View-layer covers, GeckoView clear
     * colors, and transition overlays so they always match the user's selected browser theme and
     * browsing mode instead of flashing hardcoded black.
     */
    fun resolveSurfaceColor(
        context: Context,
        settings: Settings?,
        isPrivate: Boolean,
    ): Int {
        if (isPrivate) {
            return ContextCompat.getColor(context, R.color.fx_mobile_private_surface)
        }
        ensureLoaded(context)
        val isNight =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val dark =
            when {
                settings?.shouldUseOledTheme == true -> true
                settings?.shouldUseDarkTheme == true -> true
                settings?.shouldUseLightTheme == true -> false
                else -> isNight
            }
        val themeKey = _selectedThemeKey.value
        if (themeKey != DEFAULT_THEME_KEY) {
            val palette = of(themeKey).let { if (dark) it.dark else it.light }
            if (palette != null) {
                return palette.surface.toArgb()
            }
        }
        return when {
            settings?.shouldUseOledTheme == true -> android.graphics.Color.BLACK
            dark -> 0xFF0A0A0A.toInt()
            else -> 0xFFEEEDF0.toInt()
        }
    }

    /**
     * Applies the selected optional theme to [base], preserving exact contrast.
     * For [DEFAULT_THEME_KEY], applies Zeno's cream accent identity consistently across
     * light and dark modes while preserving all existing light/dark surface colours.
     */
    fun applyToColorScheme(
        base: ColorScheme,
        themeKey: String,
        dark: Boolean,
    ): ColorScheme {
        if (themeKey == DEFAULT_THEME_KEY) {
            return if (dark) {
                base.copy(
                    primary = ZenoClaudeClayAccent,
                    onPrimary = ZenoOnClaudeClayAccent,
                    primaryContainer = ZenoClaudeClayContainerDark,
                    onPrimaryContainer = ZenoOnClaudeClayContainerDark,
                    inversePrimary = ZenoClaudeClayAccent,
                    surfaceTint = ZenoClaudeClayAccent,
                    background = Color(0xFF000000),
                    surface = Color(0xFF0A0A0A),
                    surfaceContainerLowest = Color(0xFF000000),
                    surfaceContainerLow = Color(0xFF0A0A0A),
                    surfaceContainer = Color(0xFF121212),
                    surfaceContainerHigh = Color(0xFF181818),
                    surfaceContainerHighest = Color(0xFF202020),
                    outlineVariant = Color(0xFF262628),
                )
            } else {
                base.copy(
                    primary = ZenoClaudeClayAccent,
                    onPrimary = ZenoOnClaudeClayAccent,
                    primaryContainer = ZenoClaudeClayContainerLight,
                    onPrimaryContainer = ZenoOnClaudeClayContainerLight,
                    inversePrimary = ZenoClaudeClayAccent,
                    surfaceTint = ZenoClaudeClayAccent,
                )
            }
        }
        val palette = of(themeKey).let { if (dark) it.dark else it.light } ?: return base
        return base.copy(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.secondary,
            background = palette.background,
            onBackground = palette.onSurface,
            surface = palette.surface,
            onSurface = palette.onSurface,
            surfaceVariant = palette.surfaceContainerHigh,
            onSurfaceVariant = palette.onSurfaceVariant,
            surfaceTint = palette.primary,
            outlineVariant = palette.outlineVariant,
            surfaceContainerLowest = palette.surfaceContainerLowest,
            surfaceContainerLow = palette.surfaceContainerLow,
            surfaceContainer = palette.surfaceContainer,
            surfaceContainerHigh = palette.surfaceContainerHigh,
            surfaceContainerHighest = palette.surfaceContainerHighest,
        )
    }
}
