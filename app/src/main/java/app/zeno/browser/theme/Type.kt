/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.mozilla.fenix.R

/**
 * Bundled SWISH Bold custom font family (default global typeface).
 */
val SwishFontFamily: FontFamily =
    FontFamily(
        Font(
            resId = R.font.swish_bold,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.swish_bold,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.swish_bold,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.swish_bold,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
        ),
    )

/**
 * Bundled SWISH Regular custom font family (optional preset).
 */
val SwishRegularFontFamily: FontFamily =
    FontFamily(
        Font(
            resId = R.font.swish_regular,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.swish_regular,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.swish_regular,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.swish_regular,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
        ),
    )

/**
 * Bundled Newsreader literary serif family (static weights 400–700 + italics).
 */
val ZenoFontFamily: FontFamily =
    FontFamily(
        Font(
            resId = R.font.newsreader_regular,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.newsreader_italic,
            weight = FontWeight.Normal,
            style = FontStyle.Italic,
        ),
        Font(
            resId = R.font.newsreader_medium,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.newsreader_semibold,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.newsreader_bold,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
        ),
        Font(
            resId = R.font.newsreader_bold_italic,
            weight = FontWeight.Bold,
            style = FontStyle.Italic,
        ),
    )

/**
 * Global Material 3 typography overriding every slot (`displayLarge` through `labelSmall`,
 * including `bodyLarge` and `bodyMedium` used by `TextField`, `OutlinedTextField`, and
 * `BasicTextField`) with [fontFamily], comfortable line height, and slight letter-spacing
 * (`0.01.em` / `0.15.sp`) for readability when typing.
 */
fun zenoTypography(fontFamily: FontFamily): Typography =
    Typography(
        displayLarge =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 36.sp,
                lineHeight = 44.sp,
                letterSpacing = 0.01.em,
            ),
        displayMedium =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                letterSpacing = 0.01.em,
            ),
        displaySmall =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                letterSpacing = 0.01.em,
            ),
        headlineLarge =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 22.sp,
                lineHeight = 30.sp,
                letterSpacing = 0.01.em,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                letterSpacing = 0.01.em,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
                lineHeight = 26.sp,
                letterSpacing = 0.01.em,
            ),
        titleLarge =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                letterSpacing = 0.15.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.15.sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.15.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.15.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                letterSpacing = 0.15.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.15.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.15.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.15.sp,
            ),
        labelSmall =
            TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.15.sp,
            ),
    )

/** Global Material 3 typography using [SwishFontFamily]. */
val SwishTypography: Typography = zenoTypography(SwishFontFamily)

/** Global Material 3 typography using [SwishRegularFontFamily]. */
val SwishRegularTypography: Typography = zenoTypography(SwishRegularFontFamily)

/** Global Material 3 typography using [ZenoFontFamily] (Newsreader serif). */
val ZenoTypography: Typography = zenoTypography(ZenoFontFamily)
