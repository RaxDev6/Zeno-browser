/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Visibility behaviour for the sidebar edge handle. */
enum class HandleVisibilityMode {
    /** Show on screen interaction, then smoothly fade out after [SidebarHandleConfig.autoHideTimeoutSeconds]. */
    AutoHide,

    /** Completely hide the visual handle while preserving the invisible edge swipe area. */
    Hidden,

    /** Keep the visual handle permanently visible on screen. */
    AlwaysVisible,
}

/** Shape presets for the sidebar edge handle. */
enum class HandleShapePreset {
    Pill,
    Capsule,
    Rectangle,
    RoundedRectangle,
}

/** Vertical position presets along the sidebar edge. */
enum class HandlePositionPreset(val position: Float?) {
    Top(0.15f),
    Center(0.5f),
    Bottom(0.85f),
    Custom(null),
}

/**
 * Complete customization state for the sidebar edge handle.
 *
 * Defaults intentionally match Zeno's original minimal edge grip appearance.
 */
data class SidebarHandleConfig(
    val visibilityMode: HandleVisibilityMode = HandleVisibilityMode.AlwaysVisible,
    val autoHideTimeoutSeconds: Float = DEFAULT_AUTO_HIDE_TIMEOUT_SECONDS,
    /** Empty string means "use theme default (onSurfaceVariant)"; otherwise `#RRGGBB` or `#AARRGGBB`. */
    val colorHex: String = DEFAULT_COLOR_HEX,
    val widthDp: Float = DEFAULT_WIDTH_DP,
    val heightDp: Float = DEFAULT_HEIGHT_DP,
    val opacity: Float = DEFAULT_OPACITY,
    val cornerRadiusDp: Float = DEFAULT_CORNER_RADIUS_DP,
    val shapePreset: HandleShapePreset = HandleShapePreset.Pill,
    val positionPreset: HandlePositionPreset = HandlePositionPreset.Custom,
    val borderEnabled: Boolean = false,
    val shadowEnabled: Boolean = false,
    val glassmorphismEnabled: Boolean = false,
    val accentGlowEnabled: Boolean = false,
) {
    /** Normalized vertical position (0 = top, 1 = bottom) taking [positionPreset] into account. */
    fun effectivePosition(customPosition: Float): Float =
        (positionPreset.position ?: customPosition).coerceIn(0f, 1f)

    /** Parses [colorHex] as an Android color int, or null to use the theme default. */
    fun parsedColorArgb(): Int? = parseHandleColorHex(colorHex)

    /** Visual corner radius in dp based on [shapePreset], [widthDp], [heightDp], and [cornerRadiusDp]. */
    fun effectiveCornerRadiusDp(): Float {
        val w = widthDp.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP)
        val h = heightDp.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)
        return when (shapePreset) {
            HandleShapePreset.Pill -> w / 2f
            HandleShapePreset.Capsule -> maxOf(w, h) / 2f
            HandleShapePreset.Rectangle -> 0f
            HandleShapePreset.RoundedRectangle -> cornerRadiusDp.coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP)
        }
    }

    /** Auto-hide delay in milliseconds, clamped to the supported range. */
    val autoHideTimeoutMs: Long
        get() = (autoHideTimeoutSeconds.coerceIn(MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS) * 1000f).toLong()

    companion object {
        const val DEFAULT_AUTO_HIDE_TIMEOUT_SECONDS = 3f
        const val MIN_TIMEOUT_SECONDS = 1f
        const val MAX_TIMEOUT_SECONDS = 10f

        const val DEFAULT_COLOR_HEX = ""
        const val DEFAULT_WIDTH_DP = 3f
        const val MIN_WIDTH_DP = 2f
        const val MAX_WIDTH_DP = 16f

        const val DEFAULT_HEIGHT_DP = 28f
        const val MIN_HEIGHT_DP = 16f
        const val MAX_HEIGHT_DP = 96f

        const val DEFAULT_OPACITY = 0.38f
        const val MIN_OPACITY = 0.10f
        const val MAX_OPACITY = 1.00f

        const val DEFAULT_CORNER_RADIUS_DP = 2f
        const val MIN_CORNER_RADIUS_DP = 0f
        const val MAX_CORNER_RADIUS_DP = 24f

        const val DEFAULT_CUSTOM_POSITION = 0.6f

        val Defaults = SidebarHandleConfig()
    }
}

/**
 * Parses a `#RRGGBB` or `#AARRGGBB` hex string (leading `#` optional).
 * Returns null if blank or invalid.
 */
fun parseHandleColorHex(raw: String): Int? {
    val trimmed = raw.trim().removePrefix("#")
    if (trimmed.length != 6 && trimmed.length != 8) return null
    return runCatching { Color.parseColor("#$trimmed") }.getOrNull()
}

/** Normalizes a color int to uppercase `#RRGGBB` format (opaque). */
fun formatHandleColorHex(argb: Int): String =
    String.format("#%06X", argb and 0xFFFFFF)

/**
 * Lightweight, zero-polling controller that signals user touch interactions to the sidebar
 * handle's Auto-hide visibility coroutine.
 */
object SidebarHandleVisibilityController {
    private val _interactionTick = MutableStateFlow(0L)
    val interactionTick: StateFlow<Long> = _interactionTick.asStateFlow()

    /** Called on user touch interaction (e.g. ACTION_DOWN) to reset the Auto-hide countdown. */
    fun onUserInteraction() {
        _interactionTick.value = _interactionTick.value + 1L
    }
}
