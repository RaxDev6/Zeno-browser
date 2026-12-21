/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.fenix.R

/** A selectable typeface preset under Settings → Zeno → Fonts. */
data class ZenoBrowserFont(
    val key: String,
    val nameRes: Int,
    val descriptionRes: Int,
    val sampleText: String,
)

/**
 * Bundled Google Fonts for the warm editorial typography system:
 * - Headings & Greetings: Newsreader (weights 300–500)
 * - UI, Body, Input & Buttons: Source Sans 3 (weights 400–600)
 * - Code / Monospace: JetBrains Mono (weights 400–500)
 */
@OptIn(ExperimentalTextApi::class)
object ZenoFontFamilies {
    val Newsreader: FontFamily =
        FontFamily(
            Font(
                resId = R.font.newsreader,
                weight = FontWeight.Light,
                variationSettings = FontVariation.Settings(FontVariation.weight(300)),
            ),
            Font(
                resId = R.font.newsreader,
                weight = FontWeight.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.newsreader,
                weight = FontWeight.Medium,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
        )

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

    val JetBrainsMono: FontFamily =
        FontFamily(
            Font(
                resId = R.font.jetbrains_mono,
                weight = FontWeight.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                resId = R.font.jetbrains_mono,
                weight = FontWeight.Medium,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
        )
}

/**
 * Browser typography manager for Zeno.
 *
 * Defaults to [DEFAULT_FONT_KEY] ("anthropic"), which uses the bundled warm editorial pairing
 * (Newsreader headings + Source Sans 3 UI/body + JetBrains Mono code).
 */
object ZenoBrowserFonts {
    const val DEFAULT_FONT_KEY = "anthropic"
    const val KEY_SYSTEM = "system"
    const val KEY_SERIF = "serif"
    const val KEY_MONOSPACE = "monospace"
    const val KEY_SMALL_CAPS = "small_caps"

    private const val PREFS_NAME = "zeno_browser_fonts"
    private const val KEY_SELECTED_FONT = "selected_font_key"

    private val _selectedFontKey = MutableStateFlow(DEFAULT_FONT_KEY)
    val selectedFontKey: StateFlow<String> = _selectedFontKey.asStateFlow()

    @Volatile
    private var loaded = false

    /** Reusable code snippet style using JetBrains Mono (13sp, 1.4x line-height). */
    val codeTextStyle: TextStyle =
        TextStyle(
            fontFamily = ZenoFontFamilies.JetBrainsMono,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 18.2.sp,
        )

    val all: List<ZenoBrowserFont> =
        listOf(
            ZenoBrowserFont(
                key = DEFAULT_FONT_KEY,
                nameRes = R.string.zeno_font_anthropic,
                descriptionRes = R.string.zeno_font_anthropic_desc,
                sampleText = "Aa Bb Cc — Newsreader & Source Sans 3",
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
            ZenoBrowserFont(
                key = KEY_MONOSPACE,
                nameRes = R.string.zeno_font_monospace,
                descriptionRes = R.string.zeno_font_monospace_desc,
                sampleText = "Aa Bb Cc — JetBrains Mono 0123",
            ),
        )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val saved = prefs(context).getString(KEY_SELECTED_FONT, DEFAULT_FONT_KEY) ?: DEFAULT_FONT_KEY
                    _selectedFontKey.value = if (all.any { it.key == saved }) saved else DEFAULT_FONT_KEY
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

    fun of(key: String): ZenoBrowserFont = all.firstOrNull { it.key == key } ?: all.first()

    /** The UI / heading font family for [fontKey], used for previews and headings. */
    fun uiFontFamily(fontKey: String): FontFamily =
        when (fontKey) {
            DEFAULT_FONT_KEY -> ZenoFontFamilies.Newsreader
            KEY_SERIF -> ZenoFontFamilies.Newsreader
            KEY_MONOSPACE -> ZenoFontFamilies.JetBrainsMono
            KEY_SMALL_CAPS -> ZenoFontFamilies.SourceSans3
            else -> FontFamily.Default
        }

    /** The reading / body font family for [fontKey], used for body copy. */
    fun readingFontFamily(fontKey: String): FontFamily =
        when (fontKey) {
            DEFAULT_FONT_KEY -> ZenoFontFamilies.SourceSans3
            KEY_SERIF -> ZenoFontFamilies.Newsreader
            KEY_MONOSPACE -> ZenoFontFamilies.JetBrainsMono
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

        if (fontKey == DEFAULT_FONT_KEY) {
            return base.copy(
                displayLarge =
                    base.displayLarge.copy(
                        fontFamily = ZenoFontFamilies.Newsreader,
                        fontWeight = FontWeight.Light,
                        fontSize = 32.sp,
                        lineHeight = 38.sp,
                        letterSpacing = (-0.01).em,
                    ),
                displayMedium =
                    base.displayMedium.copy(
                        fontFamily = ZenoFontFamilies.Newsreader,
                        fontWeight = FontWeight.Normal,
                        fontSize = 26.sp,
                        lineHeight = 31.sp,
                        letterSpacing = (-0.01).em,
                    ),
                displaySmall =
                    base.displaySmall.copy(
                        fontFamily = ZenoFontFamilies.Newsreader,
                        fontWeight = FontWeight.Normal,
                        fontSize = 22.sp,
                        lineHeight = 26.sp,
                        letterSpacing = (-0.01).em,
                    ),
                headlineLarge =
                    base.headlineLarge.copy(
                        fontFamily = ZenoFontFamilies.Newsreader,
                        fontWeight = FontWeight.Normal,
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        letterSpacing = (-0.01).em,
                    ),
                headlineMedium =
                    base.headlineMedium.copy(
                        fontFamily = ZenoFontFamilies.Newsreader,
                        fontWeight = FontWeight.Normal,
                        fontSize = 18.sp,
                        lineHeight = 21.6.sp,
                        letterSpacing = (-0.01).em,
                    ),
                headlineSmall =
                    base.headlineSmall.copy(
                        fontFamily = ZenoFontFamilies.Newsreader,
                        fontWeight = FontWeight.Normal,
                        fontSize = 16.sp,
                        lineHeight = 19.2.sp,
                        letterSpacing = (-0.01).em,
                    ),
                titleLarge =
                    base.titleLarge.copy(
                        fontFamily = ZenoFontFamilies.Newsreader,
                        fontWeight = FontWeight.Normal,
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        letterSpacing = (-0.01).em,
                    ),
                titleMedium =
                    base.titleMedium.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                    ),
                titleSmall =
                    base.titleSmall.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    ),
                bodyLarge =
                    base.bodyLarge.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Normal,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                    ),
                bodyMedium =
                    base.bodyMedium.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.sp,
                        lineHeight = 22.5.sp,
                    ),
                bodySmall =
                    base.bodySmall.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    ),
                labelLarge =
                    base.labelLarge.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    ),
                labelMedium =
                    base.labelMedium.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    ),
                labelSmall =
                    base.labelSmall.copy(
                        fontFamily = ZenoFontFamilies.SourceSans3,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
            )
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
}
