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

    val SWISHRegular: FontFamily = SwishRegularFontFamily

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
 * Manages two independent persistent font preferences:
 * - [PREF_KEY_APP_FONT] (`appFont`): controls Zeno app UI typography.
 * - [PREF_KEY_BROWSING_FONT] (`browsingFont`): controls website typography.
 *
 * Both default to [DEFAULT_FONT_KEY] ("swish"), using the bundled SWISH TTF asset.
 */
object ZenoBrowserFonts {
    const val KEY_SWISH = "swish"
    const val KEY_SWISH_REGULAR = "swish_regular"
    const val KEY_ANTHROPIC = "anthropic"
    const val DEFAULT_FONT_KEY = KEY_SWISH
    const val KEY_SYSTEM = "system"
    const val KEY_SERIF = "serif"

    private const val PREFS_NAME = "zeno_browser_fonts"
    const val PREF_KEY_APP_FONT = "appFont"
    const val PREF_KEY_BROWSING_FONT = "browsingFont"
    private const val LEGACY_KEY_SELECTED_FONT = "selected_font_key"
    private const val LEGACY_KEY_SELECTED_BROWSING_FONT = "selected_browsing_font_key"

    private val _selectedFontKey = MutableStateFlow(DEFAULT_FONT_KEY)
    val selectedFontKey: StateFlow<String> = _selectedFontKey.asStateFlow()
    val appFont: StateFlow<String> = selectedFontKey

    private val _selectedBrowsingFontKey = MutableStateFlow(DEFAULT_FONT_KEY)
    val selectedBrowsingFontKey: StateFlow<String> = _selectedBrowsingFontKey.asStateFlow()
    val browsingFont: StateFlow<String> = selectedBrowsingFontKey

    private val _customAppFonts = MutableStateFlow<List<CustomFontEntry>>(emptyList())
    val customAppFonts: StateFlow<List<CustomFontEntry>> = _customAppFonts.asStateFlow()

    private val _customBrowsingFonts = MutableStateFlow<List<CustomFontEntry>>(emptyList())
    val customBrowsingFonts: StateFlow<List<CustomFontEntry>> = _customBrowsingFonts.asStateFlow()

    @Volatile
    private var loaded = false

    val all: List<ZenoBrowserFont> =
        listOf(
            ZenoBrowserFont(
                key = KEY_SWISH,
                nameRes = R.string.zeno_font_swish,
                descriptionRes = R.string.zeno_font_swish_desc,
                sampleText = "Aa Bb Cc — SWISH Bold",
            ),
            ZenoBrowserFont(
                key = KEY_SWISH_REGULAR,
                nameRes = R.string.zeno_font_swish_regular,
                descriptionRes = R.string.zeno_font_swish_regular_desc,
                sampleText = "Aa Bb Cc — SWISH Regular",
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
        )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun isBundledKey(key: String?): Boolean = key != null && all.any { it.key == key }

    private fun sanitizeKey(
        key: String?,
        customEntries: List<CustomFontEntry>,
    ): String {
        if (key != null && (isBundledKey(key) || customEntries.any { it.key == key })) {
            return key
        }
        return DEFAULT_FONT_KEY
    }

    fun customFontForKey(key: String?): CustomFontEntry? {
        if (key == null) return null
        return _customAppFonts.value.firstOrNull { it.key == key }
            ?: _customBrowsingFonts.value.firstOrNull { it.key == key }
    }

    fun customFonts(scope: ZenoFontScope): List<CustomFontEntry> =
        when (scope) {
            ZenoFontScope.APP -> _customAppFonts.value
            ZenoFontScope.BROWSING -> _customBrowsingFonts.value
        }

    fun displayName(
        context: Context,
        key: String,
    ): String {
        customFontForKey(key)?.let { return it.name }
        return context.getString(of(key).nameRes)
    }

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val preferences = allowDiskReads { prefs(context) }
                    val appCustom = ZenoCustomFontStorage.loadEntries(context, ZenoFontScope.APP)
                    val browsingCustom = ZenoCustomFontStorage.loadEntries(context, ZenoFontScope.BROWSING)
                    appCustom.forEach { warmCustomFontFamily(context, it) }
                    browsingCustom.forEach { warmCustomFontFamily(context, it) }
                    _customAppFonts.value = appCustom
                    _customBrowsingFonts.value = browsingCustom

                    val savedApp = allowDiskReads {
                        if (preferences.contains(PREF_KEY_APP_FONT)) {
                            preferences.getString(PREF_KEY_APP_FONT, DEFAULT_FONT_KEY)
                        } else {
                            preferences.getString(LEGACY_KEY_SELECTED_FONT, DEFAULT_FONT_KEY)
                        }
                    }
                    val savedBrowsing = allowDiskReads {
                        if (preferences.contains(PREF_KEY_BROWSING_FONT)) {
                            preferences.getString(PREF_KEY_BROWSING_FONT, DEFAULT_FONT_KEY)
                        } else {
                            preferences.getString(LEGACY_KEY_SELECTED_BROWSING_FONT, DEFAULT_FONT_KEY)
                        }
                    }
                    val validApp = sanitizeKey(savedApp, appCustom)
                    val validBrowsing = sanitizeKey(savedBrowsing, browsingCustom)
                    _selectedFontKey.value = validApp
                    _selectedBrowsingFontKey.value = validBrowsing

                    if (!preferences.contains(PREF_KEY_APP_FONT) || !preferences.contains(PREF_KEY_BROWSING_FONT)) {
                        preferences.edit()
                            .putString(PREF_KEY_APP_FONT, validApp)
                            .putString(PREF_KEY_BROWSING_FONT, validBrowsing)
                            .apply()
                    }
                    loaded = true
                }
            }
        }
    }

    fun selectFont(
        context: Context,
        key: String,
    ) {
        ensureLoaded(context)
        val validKey = sanitizeKey(key, _customAppFonts.value)
        prefs(context).edit().putString(PREF_KEY_APP_FONT, validKey).apply()
        _selectedFontKey.value = validKey
        loaded = true
    }

    fun selectBrowsingFont(
        context: Context,
        key: String,
    ) {
        ensureLoaded(context)
        val validKey = sanitizeKey(key, _customBrowsingFonts.value)
        prefs(context).edit().putString(PREF_KEY_BROWSING_FONT, validKey).apply()
        _selectedBrowsingFontKey.value = validKey
        loaded = true
    }

    fun saveCustomFont(
        context: Context,
        scope: ZenoFontScope,
        candidate: ValidatedFontCandidate,
        customName: String,
        replaceEntryId: String? = null,
        applyImmediately: Boolean = true,
    ): CustomFontEntry {
        ensureLoaded(context)
        val saved =
            ZenoCustomFontStorage.commitImport(
                context = context,
                scope = scope,
                candidate = candidate,
                customName = customName,
                replaceEntryId = replaceEntryId,
            )
        synchronized(customFamilyMemo) {
            customFamilyMemo["${saved.key}:${saved.sha256}"] = candidate.fontFamily
        }
        val updatedList = ZenoCustomFontStorage.loadEntries(context, scope)
        when (scope) {
            ZenoFontScope.APP -> {
                _customAppFonts.value = updatedList
                if (applyImmediately || _selectedFontKey.value == saved.key) {
                    selectFont(context, saved.key)
                }
            }
            ZenoFontScope.BROWSING -> {
                _customBrowsingFonts.value = updatedList
                if (applyImmediately || _selectedBrowsingFontKey.value == saved.key) {
                    selectBrowsingFont(context, saved.key)
                }
            }
        }
        return saved
    }

    fun deleteCustomFont(
        context: Context,
        scope: ZenoFontScope,
        entry: CustomFontEntry,
    ): Boolean {
        ensureLoaded(context)
        ZenoCustomFontStorage.deleteEntry(context, scope, entry.id)
        val updatedList = ZenoCustomFontStorage.loadEntries(context, scope)
        var resetActive = false
        when (scope) {
            ZenoFontScope.APP -> {
                _customAppFonts.value = updatedList
                if (_selectedFontKey.value == entry.key) {
                    selectFont(context, DEFAULT_FONT_KEY)
                    resetActive = true
                }
            }
            ZenoFontScope.BROWSING -> {
                _customBrowsingFonts.value = updatedList
                if (_selectedBrowsingFontKey.value == entry.key) {
                    selectBrowsingFont(context, DEFAULT_FONT_KEY)
                    resetActive = true
                }
            }
        }
        return resetActive
    }

    fun of(key: String): ZenoBrowserFont = all.firstOrNull { it.key == key } ?: all.first()

    /** The UI / heading font family for [fontKey], used for previews and headings. */
    fun uiFontFamily(fontKey: String): FontFamily {
        customFontForKey(fontKey)?.let { entry ->
            return fontFamilyCacheLookup(entry)
        }
        return when (fontKey) {
            KEY_SWISH -> ZenoFontFamilies.SWISH
            KEY_SWISH_REGULAR -> ZenoFontFamilies.SWISHRegular
            KEY_ANTHROPIC, KEY_SERIF -> ZenoFontFamilies.Newsreader
            else -> FontFamily.Default
        }
    }

    /** The reading / body font family for [fontKey], used for body copy. */
    fun readingFontFamily(fontKey: String): FontFamily {
        customFontForKey(fontKey)?.let { entry ->
            return fontFamilyCacheLookup(entry)
        }
        return when (fontKey) {
            KEY_SWISH -> ZenoFontFamilies.SWISH
            KEY_SWISH_REGULAR -> ZenoFontFamilies.SWISHRegular
            KEY_ANTHROPIC, KEY_SERIF -> ZenoFontFamilies.Newsreader
            else -> FontFamily.Default
        }
    }

    private fun fontFamilyCacheLookup(entry: CustomFontEntry): FontFamily =
        // Safe to resolve without Context once loaded into ZenoCustomFontStorage.familyCache.
        cachedCustomFontFamily(entry) ?: FontFamily.Default

    private val customFamilyMemo = mutableMapOf<String, FontFamily>()

    private fun cachedCustomFontFamily(entry: CustomFontEntry): FontFamily? =
        customFamilyMemo["${entry.key}:${entry.sha256}"]

    fun warmCustomFontFamily(
        context: Context,
        entry: CustomFontEntry,
    ): FontFamily {
        val loadedFamily = ZenoCustomFontStorage.loadFontFamily(context, entry) ?: return FontFamily.Default
        synchronized(customFamilyMemo) {
            customFamilyMemo["${entry.key}:${entry.sha256}"] = loadedFamily
        }
        return loadedFamily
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

        if (fontKey == KEY_SWISH_REGULAR) {
            return SwishRegularTypography
        }

        if (fontKey == KEY_ANTHROPIC) {
            return ZenoTypography
        }

        val uiFamily = uiFontFamily(fontKey)
        val readingFamily = readingFontFamily(fontKey)

        fun TextStyle.withUi(): TextStyle = copy(fontFamily = uiFamily)

        fun TextStyle.withReading(): TextStyle = copy(fontFamily = readingFamily)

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
     * `FirefoxTheme.typography.*` also render with the selected app font.
     */
    fun applyToAcornTypography(
        base: AcornTypography,
        fontKey: String,
    ): AcornTypography {
        if (fontKey == KEY_SYSTEM) return base

        val uiFamily = uiFontFamily(fontKey)
        val readingFamily = readingFontFamily(fontKey)

        fun TextStyle.withUi(): TextStyle = copy(fontFamily = uiFamily)

        fun TextStyle.withReading(): TextStyle = copy(fontFamily = readingFamily)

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
