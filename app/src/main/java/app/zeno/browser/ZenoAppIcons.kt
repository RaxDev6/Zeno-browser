/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import androidx.annotation.DrawableRes
import org.mozilla.fenix.R

/**
 * Zeno's Zen concentric-rings mark in the app icon picker. Every Solid and Gradient icon uses
 * Zen's concentric rings: cream on dark backgrounds, dark obsidian on light backgrounds.
 */
object ZenoAppIcons {
    /** The Solid and Gradient icons (by alias suffix) whose background is dark enough for cream rings. */
    val lightRings =
        setOf(
            "AppSolidDark",
            "AppSolidRed",
            "AppSolidGreen",
            "AppSolidBlue",
            "AppSolidPurple",
            "AppSolidPurpleDark",
            "AppGradientTwilight",
            "AppGradientMidnight",
        )

    /** The picker's preview over an icon's background, for icons that don't name their own. */
    @DrawableRes
    fun previewForeground(aliasSuffix: String): Int =
        when (aliasSuffix) {
            "App" -> R.drawable.ic_wordmark_logo
            in lightRings -> R.drawable.zeno_ic_icon_preview_cream
            else -> R.drawable.zeno_ic_icon_preview_dark
        }
}
