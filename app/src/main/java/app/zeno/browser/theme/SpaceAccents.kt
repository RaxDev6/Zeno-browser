/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * A Space's accent colour, kept identical across light and dark modes so the chosen
 * accent never shifts or darkens in dark mode while widgets/surfaces remain dark or light.
 */
data class SpaceAccent(
    val key: String,
    val light: Color,
    val dark: Color,
)

object SpaceAccents {
    /**
     * The palette, in picker order. The first is Claude Clay and the default.
     * Light and dark modes intentionally use the exact same accent colour value.
     */
    val all =
        listOf(
            SpaceAccent("claude_clay", light = Color(0xFFD97757), dark = Color(0xFFD97757)),
            SpaceAccent("chatgpt_emerald", light = Color(0xFF10A37F), dark = Color(0xFF10A37F)),
            SpaceAccent("spotify_green", light = Color(0xFF1DB954), dark = Color(0xFF1DB954)),
            SpaceAccent("soft_electric_violet", light = Color(0xFF8B5CF6), dark = Color(0xFF8B5CF6)),
            SpaceAccent("claude_sky_blue", light = Color(0xFF6A9BCC), dark = Color(0xFF6A9BCC)),
            SpaceAccent("lavender", light = Color(0xFFA78BFA), dark = Color(0xFFA78BFA)),
            SpaceAccent("mint_teal", light = Color(0xFF2DD4BF), dark = Color(0xFF2DD4BF)),
            SpaceAccent("soft_amber", light = Color(0xFFF59E0B), dark = Color(0xFFF59E0B)),
            SpaceAccent("arc_blue", light = Color(0xFF3B82F6), dark = Color(0xFF3B82F6)),
            SpaceAccent("peach_coral", light = Color(0xFFFF8C70), dark = Color(0xFFFF8C70)),
            SpaceAccent("sage_green", light = Color(0xFF7C9E87), dark = Color(0xFF7C9E87)),
            SpaceAccent("ocean_teal", light = Color(0xFF0E7490), dark = Color(0xFF0E7490)),
            SpaceAccent("midnight_indigo", light = Color(0xFF3730A3), dark = Color(0xFF3730A3)),
            SpaceAccent("rose_pink", light = Color(0xFFEC4899), dark = Color(0xFFEC4899)),
            SpaceAccent("neon_cyan", light = Color(0xFF06B6D4), dark = Color(0xFF06B6D4)),
            SpaceAccent("warm_terracotta", light = Color(0xFFC85A32), dark = Color(0xFFC85A32)),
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

/**
 * [scheme] with its accent replaced by the Space's, keeping the exact same accent colour in
 * Light and Dark Mode (never darkened in dark mode) while surfaces remain dark or light.
 */
fun ColorScheme.withSpaceAccent(
    key: String?,
    dark: Boolean,
): ColorScheme {
    val accent = SpaceAccents.of(key).light
    val onAccent = if (accent.luminance() > 0.4f) Color(0xFF141414) else Color.White
    return copy(
        primary = accent,
        onPrimary = onAccent,
        inversePrimary = accent,
        surfaceTint = accent,
    )
}
