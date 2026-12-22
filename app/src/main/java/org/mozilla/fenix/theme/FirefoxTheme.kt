/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import app.zeno.browser.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import app.zeno.browser.PreferencesSidebarModeStore
import app.zeno.browser.theme.ZenoBrowserFonts
import app.zeno.browser.theme.ZenoBrowserThemes
import app.zeno.browser.theme.withSpaceAccent
import mozilla.components.compose.base.theme.AcornColors
import mozilla.components.compose.base.theme.AcornGradientScheme
import mozilla.components.compose.base.theme.AcornTheme
import mozilla.components.compose.base.theme.AcornTypography
import mozilla.components.compose.base.theme.Theme
import mozilla.components.compose.base.theme.acornDarkColorScheme
import mozilla.components.compose.base.theme.acornLightColorScheme
import mozilla.components.compose.base.theme.acornOledColorScheme
import mozilla.components.compose.base.theme.acornPrivateColorScheme
import mozilla.components.compose.base.theme.darkAcornGradientScheme
import mozilla.components.compose.base.theme.darkColorPalette
import mozilla.components.compose.base.theme.layout.AcornLayout
import mozilla.components.compose.base.theme.layout.AcornWindowSize
import mozilla.components.compose.base.theme.lightAcornGradientScheme
import mozilla.components.compose.base.theme.lightColorPalette
import mozilla.components.compose.base.theme.oledAcornGradientScheme
import mozilla.components.compose.base.theme.oledColorPalette
import mozilla.components.compose.base.theme.privateAcornGradientScheme
import mozilla.components.compose.base.theme.privateColorPalette

/**
 * The theme for Mozilla Firefox for Android (Fenix).
 *
 * @param theme The current [Theme] that is displayed.
 * @param content The children composables to be laid out.
 */
@Composable
fun FirefoxTheme(
    theme: Theme = getThemeProvider().provideTheme(),
    content: @Composable () -> Unit,
) {
    val colors: AcornColors =
        when (theme) {
            Theme.Light -> lightColorPalette
            Theme.Dark -> darkColorPalette
            Theme.Oled -> oledColorPalette
            Theme.Private -> privateColorPalette
        }

    val context = LocalContext.current
    ZenoBrowserThemes.ensureLoaded(context)
    ZenoBrowserFonts.ensureLoaded(context)
    val selectedThemeKey by ZenoBrowserThemes.selectedThemeKey.collectAsState()
    val selectedFontKey by ZenoBrowserFonts.selectedFontKey.collectAsState()
    val chosenAccent by PreferencesSidebarModeStore.get(context).accent.collectAsState()
    val baseColorScheme: ColorScheme =
        when (theme) {
            Theme.Light -> acornLightColorScheme()
            Theme.Dark -> acornDarkColorScheme()
            Theme.Oled -> acornOledColorScheme()
            Theme.Private -> acornPrivateColorScheme()
        }
    val dark = theme == Theme.Dark || theme == Theme.Oled
    val colorScheme: ColorScheme =
        if (theme == Theme.Private) {
            baseColorScheme
        } else {
            val themed =
                ZenoBrowserThemes.applyToColorScheme(
                    base = baseColorScheme,
                    themeKey = selectedThemeKey,
                    dark = dark,
                )
            if (selectedThemeKey == ZenoBrowserThemes.DEFAULT_THEME_KEY) {
                themed.withSpaceAccent(chosenAccent, dark)
            } else {
                themed
            }
        }

    val gradients: AcornGradientScheme =
        when (theme) {
            Theme.Light -> lightAcornGradientScheme
            Theme.Dark -> darkAcornGradientScheme
            Theme.Oled -> oledAcornGradientScheme
            Theme.Private -> privateAcornGradientScheme
        }

    val tabGroupColors: TabGroupColorPalette =
        when (theme) {
            Theme.Light -> TabGroupColorPalette.lightPalette
            Theme.Dark -> TabGroupColorPalette.darkPalette
            Theme.Oled -> TabGroupColorPalette.oledPalette
            Theme.Private -> TabGroupColorPalette.privatePalette
        }

    ProvideFirefoxTokens(tabGroupColors = tabGroupColors) {
        AcornTheme(
            colors = colors,
            colorScheme = colorScheme,
            gradients = gradients,
        ) {
            val selectionColors = LocalTextSelectionColors.current
            val typography = ZenoBrowserFonts.applyToTypography(MaterialTheme.typography, selectedFontKey)
            val acornTypography = ZenoBrowserFonts.applyToAcornTypography(AcornTheme.typography, selectedFontKey)
            MaterialTheme(
                colorScheme = MaterialTheme.colorScheme,
                shapes = MaterialTheme.shapes,
                typography = typography,
            ) {
                CompositionLocalProvider(
                    LocalTextSelectionColors provides selectionColors,
                    localFirefoxTypography provides acornTypography,
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun ProvideFirefoxTokens(
    tabGroupColors: TabGroupColorPalette,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        localTabGroupColors provides tabGroupColors,
        content = content,
    )
}

private val localFirefoxTypography =
    staticCompositionLocalOf<AcornTypography> {
        AcornTheme.typography
    }

/** Provides access to the Firefox design system tokens. */
object FirefoxTheme {
    val colors: AcornColors
        @Composable @ReadOnlyComposable get() = AcornTheme.colors

    val typography: AcornTypography
        @Composable @ReadOnlyComposable get() = localFirefoxTypography.current

    val layout: AcornLayout
        @Composable @ReadOnlyComposable get() = AcornTheme.layout

    val windowSize: AcornWindowSize
        @Composable @ReadOnlyComposable get() = AcornTheme.windowSize

    val gradients: AcornGradientScheme
        @Composable @ReadOnlyComposable get() = AcornTheme.gradients

    val tabGroupColors: TabGroupColorPalette
        @Composable @ReadOnlyComposable get() = localTabGroupColors.current
}
