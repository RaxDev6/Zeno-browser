/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/**
 * A Space's accent colour, in a light- and a dark-theme variant. Each variant keeps 4.5:1 against
 * the Sidebar surface (so it works under text and as the Active Tab Indicator), and the light one
 * keeps 4.5:1 for white text on it.
 */
data class SpaceAccent(
    val key: String,
    val light: Color,
    val dark: Color,
)

object SpaceAccents {
    /**
     * The palette, in picker order. The first is the Zen accent and the default.
     * Dark Mode intentionally retains the exact same accent colour as Light Mode.
     */
    val all =
        listOf(
            SpaceAccent("ember", light = ZenoCreamAccent, dark = ZenoCreamAccent),
            SpaceAccent("rose", light = Color(0xFFA8325A), dark = Color(0xFFA8325A)),
            SpaceAccent("violet", light = Color(0xFF6A4FB8), dark = Color(0xFF6A4FB8)),
            SpaceAccent("blue", light = Color(0xFF2E5DAE), dark = Color(0xFF2E5DAE)),
            SpaceAccent("teal", light = Color(0xFF00676A), dark = Color(0xFF00676A)),
            SpaceAccent("green", light = Color(0xFF3A6B2D), dark = Color(0xFF3A6B2D)),
            SpaceAccent("amber", light = Color(0xFF835600), dark = Color(0xFF835600)),
            SpaceAccent("slate", light = Color(0xFF4D5965), dark = Color(0xFF4D5965)),
        )

    /** The accent for [key]; unknown keys (e.g. from a newer version) fall back to the default. */
    fun of(key: String?): SpaceAccent = all.firstOrNull { it.key == key } ?: all.first()
}

/**
 * The accent to theme with: the current Space's own colour, else the [chosen] accent (Zeno
 * Settings) for a Space on the default colour or no Space at all; null for the plain Zen scheme.
 */
fun effectiveAccent(
    spaceAccent: String?,
    chosen: String,
): String? =
    when {
        spaceAccent != null && spaceAccent != app.zeno.browser.DEFAULT_SPACE_ACCENT -> spaceAccent
        chosen != app.zeno.browser.DEFAULT_SPACE_ACCENT -> chosen
        else -> spaceAccent
    }

/** [scheme] with its accent replaced by the Space's, keeping the exact same accent in Light and Dark Mode. */
fun ColorScheme.withSpaceAccent(
    key: String?,
    dark: Boolean,
): ColorScheme {
    val accent = SpaceAccents.of(key).let { if (dark) it.dark else it.light }
    val onAccent = if (accent == ZenoCreamAccent) ZenoOnCreamAccent else Color.White
    return copy(primary = accent, onPrimary = onAccent, surfaceTint = accent)
}
