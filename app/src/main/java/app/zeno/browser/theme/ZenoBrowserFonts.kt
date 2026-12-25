/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.Typography
import app.zeno.browser.allowDiskReads
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.compose.base.theme.AcornTypography
import org.mozilla.fenix.R

/** A selectable typeface preset under Settings → Zeno → Fonts. */
data class ZenoBrowserFont(
    val key: String,
    val nameRes: Int,
    val descriptionRes: Int,
    val sampleText: String,
)

/**
 * Bundled fonts for Zeno typography:
 * - SWISH (global default): bundled SWISH-Regular.ttf
 * - Literary Serif: Newsreader (weights 400–700 + italics)
 * - Optional preset support: Source Sans 3 (weights 400–600)
 */
@OptIn(ExperimentalTextApi::class)
object ZenoFontFamilies {
    val SWISH: FontFamily = SwishFontFamily

    val Newsreader: FontFamily = ZenoFontFamily

    val SourceSans3: FontFamily =
        FontFamily(
            Font(
                resId = R.font.source_sans_3,
                weight = FontWeight.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.source_sans_3,
                weight = FontWeight.Medium,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
            Font(
                resId = R.font.source_sans_3,
                weight = FontWeight.SemiBold,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
        )
}

/**
 * Browser typography manager for Zeno.
 *
 * Defaults to [DEFAULT_FONT_KEY] ("swish"), which globally applies the bundled
 * SWISH font ([SwishFontFamily]) across headings, body text, UI labels,
 * and typing inputs. Also manages a separate browsing font selection for websites.
 */
object ZenoBrowserFonts {
    const val KEY_SWISH = "swish"
    const val KEY_ANTHROPIC = "anthropic"
    const val DEFAULT_FONT_KEY = KEY_SWISH
    const val KEY_SYSTEM = "system"
    const val KEY_SERIF = "serif"
    const val KEY_SMALL_CAPS = "small_caps"

    private const val PREFS_NAME = "zeno_browser_fonts"
    private const val KEY_SELECTED_FONT = "selected_font_key"
    private const val KEY_SELECTED_BROWSING_FONT = "selected_browsing_font_key"

    private val _selectedFontKey = MutableStateFlow(DEFAULT_FONT_KEY)
    val selectedFontKey: StateFlow<String> = _selectedFontKey.asStateFlow()

    private val _selectedBrowsingFontKey = MutableStateFlow(DEFAULT_FONT_KEY)
    val selectedBrowsingFontKey: StateFlow<String> = _selectedBrowsingFontKey.asStateFlow()

    @Volatile
    private var loaded = false

    val all: List<ZenoBrowserFont> =
        listOf(
            ZenoBrowserFont(
                key = KEY_SWISH,
                nameRes = R.string.zeno_font_swish,
                descriptionRes = R.string.zeno_font_swish_desc,
                sampleText = "Aa Bb Cc — SWISH",
            ),
            ZenoBrowserFont(
                key = KEY_ANTHROPIC,
                nameRes = R.string.zeno_font_anthropic,
                descriptionRes = R.string.zeno_font_anthropic_desc,
                sampleText = "Aa Bb Cc — Newsreader Serif",
            ),
            ZenoBrowserFont(
                key = KEY_SYSTEM,
                nameRes = R.string.zeno_font_system,
                descriptionRes = R.string.zeno_font_system_desc,
                sampleText = "Aa Bb Cc — System Default",
            ),
            ZenoBrowserFont(
                key = KEY_SERIF,
                nameRes = R.string.zeno_font_serif,
                descriptionRes = R.string.zeno_font_serif_desc,
                sampleText = "Aa Bb Cc — Newsreader",
            ),
            ZenoBrowserFont(
                key = KEY_SMALL_CAPS,
                nameRes = R.string.zeno_font_small_caps,
                descriptionRes = R.string.zeno_font_small_caps_desc,
                sampleText = "Lᴀᴢʏ_Sʜʀᴇʏᴀs — Small Caps",
            ),
        )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val preferences = allowDiskReads { prefs(context) }
                    val savedApp = allowDiskReads {
                        preferences.getString(KEY_SELECTED_FONT, DEFAULT_FONT_KEY) ?: DEFAULT_FONT_KEY
                    }
                    val savedBrowsing = allowDiskReads {
                        preferences.getString(KEY_SELECTED_BROWSING_FONT, DEFAULT_FONT_KEY) ?: DEFAULT_FONT_KEY
                    }
                    _selectedFontKey.value = if (all.any { it.key == savedApp }) savedApp else DEFAULT_FONT_KEY
                    _selectedBrowsingFontKey.value = if (all.any { it.key == savedBrowsing }) savedBrowsing else DEFAULT_FONT_KEY
                    loaded = true
                }
            }
        }
    }

    fun selectFont(
        context: Context,
        key: String,
    ) {
        val validKey = if (all.any { it.key == key }) key else DEFAULT_FONT_KEY
        prefs(context).edit().putString(KEY_SELECTED_FONT, validKey).apply()
        _selectedFontKey.value = validKey
        loaded = true
    }

    fun selectBrowsingFont(
        context: Context,
        key: String,
    ) {
        val validKey = if (all.any { it.key == key }) key else DEFAULT_FONT_KEY
        prefs(context).edit().putString(KEY_SELECTED_BROWSING_FONT, validKey).apply()
        _selectedBrowsingFontKey.value = validKey
        loaded = true
    }

    fun of(key: String): ZenoBrowserFont = all.firstOrNull { it.key == key } ?: all.first()

    /** The UI / heading font family for [fontKey], used for previews and headings. */
    fun uiFontFamily(fontKey: String): FontFamily =
        when (fontKey) {
            KEY_SWISH -> ZenoFontFamilies.SWISH
            KEY_ANTHROPIC, KEY_SERIF -> ZenoFontFamilies.Newsreader
            KEY_SMALL_CAPS -> ZenoFontFamilies.SourceSans3
            else -> FontFamily.Default
        }

    /** The reading / body font family for [fontKey], used for body copy. */
    fun readingFontFamily(fontKey: String): FontFamily =
        when (fontKey) {
            KEY_SWISH -> ZenoFontFamilies.SWISH
            KEY_ANTHROPIC, KEY_SERIF -> ZenoFontFamilies.Newsreader
            KEY_SMALL_CAPS -> ZenoFontFamilies.SourceSans3
            else -> FontFamily.Default
        }

    /**
     * Applies the selected font preset to [base] Material 3 [Typography].
     * Returns [base] untouched for [KEY_SYSTEM].
     */
    fun applyToTypography(
        base: Typography,
        fontKey: String,
    ): Typography {
        if (fontKey == KEY_SYSTEM) return base

        if (fontKey == KEY_SWISH) {
            return SwishTypography
        }

        if (fontKey == KEY_ANTHROPIC) {
            return ZenoTypography
        }

        val uiFamily = uiFontFamily(fontKey)
        val readingFamily = readingFontFamily(fontKey)
        val uiFeatureSettings = if (fontKey == KEY_SMALL_CAPS) "smcp" else null

        fun TextStyle.withUi(): TextStyle =
            copy(
                fontFamily = uiFamily,
                fontFeatureSettings = uiFeatureSettings ?: fontFeatureSettings,
            )

        fun TextStyle.withReading(): TextStyle =
            copy(
                fontFamily = readingFamily,
            )

        return base.copy(
            displayLarge = base.displayLarge.withUi(),
            displayMedium = base.displayMedium.withUi(),
            displaySmall = base.displaySmall.withUi(),
            headlineLarge = base.headlineLarge.withUi(),
            headlineMedium = base.headlineMedium.withUi(),
            headlineSmall = base.headlineSmall.withUi(),
            titleLarge = base.titleLarge.withUi(),
            titleMedium = base.titleMedium.withUi(),
            titleSmall = base.titleSmall.withUi(),
            bodyLarge = base.bodyLarge.withReading(),
            bodyMedium = base.bodyMedium.withReading(),
            bodySmall = base.bodySmall.withReading(),
            labelLarge = base.labelLarge.withUi(),
            labelMedium = base.labelMedium.withUi(),
            labelSmall = base.labelSmall.withUi(),
        )
    }

    /**
     * Applies the selected font preset to Fenix's [AcornTypography] so screens using
     * `FirefoxTheme.typography.*` also render with Newsreader serif globally.
     */
    fun applyToAcornTypography(
        base: AcornTypography,
        fontKey: String,
    ): AcornTypography {
        if (fontKey == KEY_SYSTEM) return base

        val uiFamily = uiFontFamily(fontKey)
        val readingFamily = readingFontFamily(fontKey)
        val uiFeatureSettings = if (fontKey == KEY_SMALL_CAPS) "smcp" else null

        fun TextStyle.withUi(): TextStyle =
            copy(
                fontFamily = uiFamily,
                fontFeatureSettings = uiFeatureSettings ?: fontFeatureSettings,
            )

        fun TextStyle.withReading(): TextStyle =
            copy(
                fontFamily = readingFamily,
            )

        return AcornTypography(
            headline5 = base.headline5.withUi(),
            headline6 = base.headline6.withUi(),
            headline7 = base.headline7.withUi(),
            headline8 = base.headline8.withUi(),
            subtitle1 = base.subtitle1.withUi(),
            subtitle2 = base.subtitle2.withUi(),
            body1 = base.body1.withReading(),
            body2 = base.body2.withReading(),
            button = base.button.withUi(),
            caption = base.caption.withUi(),
            overline = base.overline.withUi(),
        )
    }
}
