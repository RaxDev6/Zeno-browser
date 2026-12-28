/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.zeno.browser.HandlePositionPreset
import app.zeno.browser.HandleShapePreset
import app.zeno.browser.HandleVisibilityMode
import app.zeno.browser.SidebarHandleConfig
import app.zeno.browser.SidebarModeStore
import app.zeno.browser.SidebarSide
import app.zeno.browser.collectAsState
import app.zeno.browser.collectHandleConfig
import app.zeno.browser.formatHandleColorHex
import app.zeno.browser.parseHandleColorHex
import app.zeno.browser.theme.ZenoMotion
import app.zeno.browser.ui.SidebarHandleVisual
import kotlinx.coroutines.delay
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.settings.ComposePreference
import kotlin.math.roundToInt

/** Curated handle colour presets (empty string = follow active Material theme). */
private val HANDLE_COLOR_SWATCHES =
    listOf(
        "",
        "#FFFFFF",
        "#1F2937",
        "#6366F1",
        "#3B82F6",
        "#06B6D4",
        "#10B981",
        "#F59E0B",
        "#EF4444",
        "#EC4899",
    )

/**
 * Full Sidebar Handle Customization UI embedded inside Zeno Settings → Sidebar.
 *
 * Provides visibility-mode selection cards, a live interactive handle preview powered by the
 * same [SidebarHandleVisual] composable as the browser, context-aware appearance controls,
 * and a Reset to defaults action.
 */
class SidebarHandleCustomizerPreference(
    context: Context,
    private val store: SidebarModeStore,
) : ComposePreference(context) {
    init {
        key = SidebarPreferences.HANDLE_CUSTOMIZER_KEY
        title = context.getString(R.string.zeno_handle_section_title)
        isSelectable = false
        isPersistent = false
        isIconSpaceReserved = false
    }

    @Composable
    override fun Content() {
        val config = store.collectHandleConfig()
        val side by store.sidebarSide.collectAsState()
        val customPosition by store.flapPosition.collectAsState()

        SidebarHandleCustomizerScreen(
            config = config,
            side = side,
            customPosition = customPosition,
            onVisibilityModeChange = store.handleVisibilityMode::set,
            onTimeoutChange = store.handleAutoHideTimeout::set,
            onColorHexChange = store.handleColorHex::set,
            onWidthChange = store.handleWidthDp::set,
            onHeightChange = store.handleHeightDp::set,
            onOpacityChange = store.handleOpacity::set,
            onCornerRadiusChange = store.handleCornerRadiusDp::set,
            onShapePresetChange = store.handleShapePreset::set,
            onPositionPresetChange = store.handlePositionPreset::set,
            onCustomPositionChange = store.flapPosition::set,
            onSideChange = store.sidebarSide::set,
            onBorderChange = store.handleBorderEnabled::set,
            onShadowChange = store.handleShadowEnabled::set,
            onGlassmorphismChange = store.handleGlassmorphismEnabled::set,
            onAccentGlowChange = store.handleAccentGlowEnabled::set,
            onReset = store::resetHandleCustomization,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SidebarHandleCustomizerScreen(
    config: SidebarHandleConfig,
    side: SidebarSide,
    customPosition: Float,
    onVisibilityModeChange: (HandleVisibilityMode) -> Unit,
    onTimeoutChange: (Float) -> Unit,
    onColorHexChange: (String) -> Unit,
    onWidthChange: (Float) -> Unit,
    onHeightChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onCornerRadiusChange: (Float) -> Unit,
    onShapePresetChange: (HandleShapePreset) -> Unit,
    onPositionPresetChange: (HandlePositionPreset) -> Unit,
    onCustomPositionChange: (Float) -> Unit,
    onSideChange: (SidebarSide) -> Unit,
    onBorderChange: (Boolean) -> Unit,
    onShadowChange: (Boolean) -> Unit,
    onGlassmorphismChange: (Boolean) -> Unit,
    onAccentGlowChange: (Boolean) -> Unit,
    onReset: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val showAppearanceControls = config.visibilityMode != HandleVisibilityMode.Hidden

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Visibility Mode Selection Cards
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.zeno_handle_visibility_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HandleVisibilityMode.entries.forEach { mode ->
                    VisibilityModeCard(
                        mode = mode,
                        selected = config.visibilityMode == mode,
                        onClick = { onVisibilityModeChange(mode) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 2. Live Interactive Preview
        LiveHandlePreview(
            config = config,
            side = side,
            effectivePosition = config.effectivePosition(customPosition),
        )

        // 3. Auto-hide inactivity delay (only shown in Auto-hide mode)
        AnimatedVisibility(
            visible = config.visibilityMode == HandleVisibilityMode.AutoHide,
            enter =
                fadeIn(tween(ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.FadeRevealEasing)) +
                    expandVertically(tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.EaseOutStrong)),
            exit =
                fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)) +
                    shrinkVertically(tween(ZenoMotion.DISMISS_MS, easing = ZenoMotion.ExpandEasing)),
        ) {
            CustomizerCard {
                LabeledSliderRow(
                    label = stringResource(R.string.zeno_handle_autohide_delay),
                    valueLabel = String.format("%.1fs", config.autoHideTimeoutSeconds),
                    value = config.autoHideTimeoutSeconds,
                    valueRange = SidebarHandleConfig.MIN_TIMEOUT_SECONDS..SidebarHandleConfig.MAX_TIMEOUT_SECONDS,
                    steps = 17,
                    onValueChange = { onTimeoutChange((it * 2f).roundToInt() / 2f) },
                )
            }
        }

        // 4. Edge & Position (relevant for ALL modes including Hidden edge access)
        CustomizerCard {
            Text(
                text = stringResource(R.string.zeno_handle_placement_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Spacer(Modifier.height(10.dp))

            // Edge selection: Left or Right
            Text(
                text = stringResource(R.string.zeno_handle_edge_label),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SidebarSide.entries.forEach { option ->
                    FilterChip(
                        selected = side == option,
                        onClick = { onSideChange(option) },
                        label = {
                            Text(
                                stringResource(
                                    if (option == SidebarSide.Left) R.string.zeno_side_left else R.string.zeno_side_right,
                                ),
                            )
                        },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Position presets
            Text(
                text = stringResource(R.string.zeno_handle_position_label),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HandlePositionPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = config.positionPreset == preset,
                        onClick = { onPositionPresetChange(preset) },
                        label = { Text(stringResource(positionLabelRes(preset))) },
                    )
                }
            }

            AnimatedVisibility(
                visible = config.positionPreset == HandlePositionPreset.Custom,
                enter =
                    fadeIn(tween(ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.FadeRevealEasing)) +
                        expandVertically(tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.EaseOutStrong)),
                exit =
                    fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)) +
                        shrinkVertically(tween(ZenoMotion.DISMISS_MS, easing = ZenoMotion.ExpandEasing)),
            ) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    LabeledSliderRow(
                        label = stringResource(R.string.zeno_handle_custom_position),
                        valueLabel = "${(customPosition * 100f).roundToInt()}%",
                        value = customPosition,
                        valueRange = 0f..1f,
                        onValueChange = onCustomPositionChange,
                    )
                }
            }
        }

        // 5. Visual Appearance Controls (hidden when mode is Hidden / Edge access)
        AnimatedVisibility(
            visible = showAppearanceControls,
            enter =
                fadeIn(tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.FadeRevealEasing)) +
                    expandVertically(tween(ZenoMotion.MODE_CHANGE_MS, easing = ZenoMotion.EaseOutStrong)),
            exit =
                fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)) +
                    shrinkVertically(tween(ZenoMotion.DISMISS_MS, easing = ZenoMotion.ExpandEasing)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Colour Picker & HEX Input
                CustomizerCard {
                    HandleColorPickerSection(
                        colorHex = config.colorHex,
                        onColorHexChange = onColorHexChange,
                    )
                }

                // Size, Opacity, Shape & Corner Radius
                CustomizerCard {
                    Text(
                        text = stringResource(R.string.zeno_handle_dimensions_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))

                    LabeledSliderRow(
                        label = stringResource(R.string.zeno_handle_width),
                        valueLabel = "${config.widthDp.roundToInt()} dp",
                        value = config.widthDp,
                        valueRange = SidebarHandleConfig.MIN_WIDTH_DP..SidebarHandleConfig.MAX_WIDTH_DP,
                        onValueChange = { onWidthChange(it.roundToInt().toFloat()) },
                    )
                    Spacer(Modifier.height(6.dp))

                    LabeledSliderRow(
                        label = stringResource(R.string.zeno_handle_height),
                        valueLabel = "${config.heightDp.roundToInt()} dp",
                        value = config.heightDp,
                        valueRange = SidebarHandleConfig.MIN_HEIGHT_DP..SidebarHandleConfig.MAX_HEIGHT_DP,
                        onValueChange = { onHeightChange(it.roundToInt().toFloat()) },
                    )
                    Spacer(Modifier.height(6.dp))

                    LabeledSliderRow(
                        label = stringResource(R.string.zeno_handle_opacity),
                        valueLabel = "${(config.opacity * 100f).roundToInt()}%",
                        value = config.opacity,
                        valueRange = SidebarHandleConfig.MIN_OPACITY..SidebarHandleConfig.MAX_OPACITY,
                        onValueChange = onOpacityChange,
                    )

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.zeno_handle_shape_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        HandleShapePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = config.shapePreset == preset,
                                onClick = { onShapePresetChange(preset) },
                                label = { Text(stringResource(shapeLabelRes(preset))) },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = config.shapePreset == HandleShapePreset.RoundedRectangle,
                        enter =
                            fadeIn(tween(ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.FadeRevealEasing)) +
                                expandVertically(tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.EaseOutStrong)),
                        exit =
                            fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)) +
                                shrinkVertically(tween(ZenoMotion.DISMISS_MS, easing = ZenoMotion.ExpandEasing)),
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            LabeledSliderRow(
                                label = stringResource(R.string.zeno_handle_corner_radius),
                                valueLabel = "${config.cornerRadiusDp.roundToInt()} dp",
                                value = config.cornerRadiusDp,
                                valueRange = SidebarHandleConfig.MIN_CORNER_RADIUS_DP..SidebarHandleConfig.MAX_CORNER_RADIUS_DP,
                                onValueChange = { onCornerRadiusChange(it.roundToInt().toFloat()) },
                            )
                        }
                    }
                }

                // Visual Effects
                CustomizerCard {
                    Text(
                        text = stringResource(R.string.zeno_handle_effects_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    EffectToggleRow(
                        title = stringResource(R.string.zeno_handle_border),
                        checked = config.borderEnabled,
                        onCheckedChange = onBorderChange,
                    )
                    EffectToggleRow(
                        title = stringResource(R.string.zeno_handle_shadow),
                        checked = config.shadowEnabled,
                        onCheckedChange = onShadowChange,
                    )
                    EffectToggleRow(
                        title = stringResource(R.string.zeno_handle_glassmorphism),
                        checked = config.glassmorphismEnabled,
                        onCheckedChange = onGlassmorphismChange,
                    )
                    EffectToggleRow(
                        title = stringResource(R.string.zeno_handle_accent_glow),
                        checked = config.accentGlowEnabled,
                        onCheckedChange = onAccentGlowChange,
                    )
                }
            }
        }

        // 6. Reset to defaults button
        OutlinedButton(
            onClick = onReset,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_arrow_clockwise_24),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.zeno_handle_reset))
        }
    }
}

@Composable
private fun VisibilityModeCard(
    mode: HandleVisibilityMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant,
        animationSpec = tween(ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "handleModeBorder",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = tween(ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "handleModeBorderWidth",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer.copy(alpha = 0.34f) else colors.surfaceContainerLow,
        animationSpec = tween(ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "handleModeContainer",
    )

    Column(
        modifier =
            modifier
                .clip(shape)
                .border(borderWidth, borderColor, shape)
                .background(containerColor)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.primary.copy(alpha = 0.16f) else colors.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(visibilityIconRes(mode)),
                    contentDescription = null,
                    tint = if (selected) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            this@Column.AnimatedVisibility(
                visible = selected,
                enter =
                    fadeIn(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.FadeRevealEasing)) +
                        scaleIn(initialScale = 0.85f, animationSpec = tween(ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.EaseOutStrong)),
                exit =
                    fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)) +
                        scaleOut(targetScale = 0.85f, animationSpec = tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)),
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(9.dp),
                    )
                }
            }
        }
        Text(
            text = stringResource(visibilityLabelRes(mode)),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(visibilityCaptionRes(mode)),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LiveHandlePreview(
    config: SidebarHandleConfig,
    side: SidebarSide,
    effectivePosition: Float,
) {
    val colors = MaterialTheme.colorScheme
    var tapCount by remember { mutableIntStateOf(0) }
    var previewVisible by remember(config.visibilityMode) {
        mutableStateOf(config.visibilityMode != HandleVisibilityMode.Hidden)
    }
    var previewHeld by remember { mutableStateOf(false) }

    LaunchedEffect(config.visibilityMode, config.autoHideTimeoutMs, tapCount) {
        when (config.visibilityMode) {
            HandleVisibilityMode.AlwaysVisible -> previewVisible = true
            HandleVisibilityMode.Hidden -> previewVisible = false
            HandleVisibilityMode.AutoHide -> {
                previewVisible = true
                delay(config.autoHideTimeoutMs)
                previewVisible = false
            }
        }
    }

    val previewAlpha by animateFloatAsState(
        targetValue = if (previewVisible) 1f else 0f,
        animationSpec =
            tween(
                durationMillis = if (previewVisible) ZenoMotion.CHIP_STATE_MS else ZenoMotion.REVEAL_MS,
                easing = if (previewVisible) ZenoMotion.FadeRevealEasing else ZenoMotion.ExpandEasing,
            ),
        label = "previewHandleAlpha",
    )
    val previewScale by animateFloatAsState(
        targetValue = if (previewVisible) 1f else 0.90f,
        animationSpec = tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.EaseOutStrong),
        label = "previewHandleScale",
    )
    val right = side == SidebarSide.Right
    val edgeAlignment = if (right) Alignment.TopEnd else Alignment.TopStart

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.zeno_handle_preview_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Text(
                text =
                    stringResource(
                        when (config.visibilityMode) {
                            HandleVisibilityMode.AutoHide -> R.string.zeno_handle_preview_hint_autohide
                            HandleVisibilityMode.Hidden -> R.string.zeno_handle_preview_hint_hidden
                            HandleVisibilityMode.AlwaysVisible -> R.string.zeno_handle_preview_hint_always
                        },
                    ),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }

        val viewportShape = RoundedCornerShape(16.dp)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(viewportShape)
                    .background(colors.surfaceContainerLowest)
                    .border(1.dp, colors.outlineVariant, viewportShape)
                    .clickable {
                        tapCount++
                        previewHeld = true
                    },
        ) {
            LaunchedEffect(tapCount) {
                if (tapCount > 0) {
                    delay(260)
                    previewHeld = false
                }
            }

            // Miniature webpage content
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(0.72f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.surfaceContainerHigh),
                )
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceContainerLow),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) {
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.surfaceContainerHigh.copy(alpha = 0.7f)),
                        )
                    }
                }
            }

            // Subtle dashed swipe-zone indicator in Hidden mode so the user sees the active edge area
            if (config.visibilityMode == HandleVisibilityMode.Hidden) {
                val dashColor = colors.primary.copy(alpha = 0.45f)
                Box(
                    modifier =
                        Modifier
                            .align(if (right) Alignment.CenterEnd else Alignment.CenterStart)
                            .fillMaxHeight(0.56f)
                            .width(12.dp)
                            .drawBehind {
                                val x = if (right) size.width - 2.dp.toPx() else 2.dp.toPx()
                                drawLine(
                                    color = dashColor,
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = 2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                                )
                            },
                )
            }

            // Live edge handle rendered with the exact SidebarHandleVisual composable
            val previewTopFraction = (0.08f + effectivePosition.coerceIn(0f, 1f) * 0.84f)
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .align(edgeAlignment)
                            .fillMaxHeight()
                            .padding(vertical = 8.dp),
                    contentAlignment = if (right) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    Column(modifier = Modifier.fillMaxHeight()) {
                        if (previewTopFraction > 0.01f) {
                            Spacer(modifier = Modifier.weight(previewTopFraction.coerceAtLeast(0.01f)))
                        }
                        SidebarHandleVisual(
                            config = config,
                            held = previewHeld,
                            modifier =
                                Modifier.graphicsLayer {
                                    alpha = previewAlpha
                                    scaleX = previewScale
                                    scaleY = previewScale
                                },
                        )
                        val bottomWeight = (1f - previewTopFraction).coerceAtLeast(0.01f)
                        Spacer(modifier = Modifier.weight(bottomWeight))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HandleColorPickerSection(
    colorHex: String,
    onColorHexChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    var hexInput by remember(colorHex) { mutableStateOf(colorHex) }
    var hexError by remember { mutableStateOf(false) }
    var showRgbSliders by remember { mutableStateOf(false) }

    val parsedColor = parseHandleColorHex(colorHex)?.let { Color(it) } ?: colors.onSurfaceVariant
    val r = parsedColor.red
    val g = parsedColor.green
    val b = parsedColor.blue

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.zeno_handle_color_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            TextButton(onClick = { showRgbSliders = !showRgbSliders }) {
                Text(
                    stringResource(
                        if (showRgbSliders) R.string.zeno_handle_color_hide_sliders else R.string.zeno_handle_color_custom_sliders,
                    ),
                )
            }
        }

        // Swatches
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HANDLE_COLOR_SWATCHES.forEach { swatchHex ->
                val isThemeDefault = swatchHex.isEmpty()
                val isSelected =
                    if (isThemeDefault) {
                        colorHex.isBlank()
                    } else {
                        colorHex.equals(swatchHex, ignoreCase = true)
                    }
                val fill = if (isThemeDefault) colors.onSurfaceVariant else Color(parseHandleColorHex(swatchHex) ?: 0xFF888888.toInt())
                Box(
                    modifier =
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(fill)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) colors.primary else colors.outlineVariant,
                                shape = CircleShape,
                            )
                            .clickable {
                                hexError = false
                                onColorHexChange(swatchHex)
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        val luminance = (fill.red * 0.299f + fill.green * 0.587f + fill.blue * 0.114f)
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                            contentDescription = null,
                            tint = if (luminance > 0.6f) Color.Black else Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    } else if (isThemeDefault) {
                        Text(
                            text = "A",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.surface,
                        )
                    }
                }
            }
        }

        // HEX input field
        OutlinedTextField(
            value = hexInput,
            onValueChange = { raw ->
                hexInput = raw.take(9)
                if (raw.isBlank()) {
                    hexError = false
                    onColorHexChange("")
                } else {
                    val parsed = parseHandleColorHex(raw)
                    hexError = parsed == null
                    if (parsed != null) {
                        onColorHexChange(formatHandleColorHex(parsed))
                    }
                }
            },
            label = { Text(stringResource(R.string.zeno_handle_hex_label)) },
            placeholder = { Text("#RRGGBB") },
            singleLine = true,
            isError = hexError,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            leadingIcon = {
                Box(
                    modifier =
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(parsedColor)
                            .border(1.dp, colors.outlineVariant, CircleShape),
                )
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )

        // Optional RGB sliders
        AnimatedVisibility(
            visible = showRgbSliders,
            enter = fadeIn(tween(180)) + expandVertically(),
            exit = fadeOut(tween(150)) + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledSliderRow(
                    label = "R",
                    valueLabel = (r * 255f).roundToInt().toString(),
                    value = r,
                    valueRange = 0f..1f,
                    onValueChange = { onColorHexChange(formatHandleColorHex(Color(it, g, b).toArgb())) },
                )
                LabeledSliderRow(
                    label = "G",
                    valueLabel = (g * 255f).roundToInt().toString(),
                    value = g,
                    valueRange = 0f..1f,
                    onValueChange = { onColorHexChange(formatHandleColorHex(Color(r, it, b).toArgb())) },
                )
                LabeledSliderRow(
                    label = "B",
                    valueLabel = (b * 255f).roundToInt().toString(),
                    value = b,
                    valueRange = 0f..1f,
                    onValueChange = { onColorHexChange(formatHandleColorHex(Color(r, g, it).toArgb())) },
                )
            }
        }
    }
}

@Composable
private fun CustomizerCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
private fun LabeledSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    steps: Int = 0,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
        )
    }
}

@Composable
private fun EffectToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onCheckedChange(!checked) }
                .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

private fun visibilityLabelRes(mode: HandleVisibilityMode): Int =
    when (mode) {
        HandleVisibilityMode.AutoHide -> R.string.zeno_handle_mode_autohide
        HandleVisibilityMode.Hidden -> R.string.zeno_handle_mode_hidden
        HandleVisibilityMode.AlwaysVisible -> R.string.zeno_handle_mode_always
    }

private fun visibilityCaptionRes(mode: HandleVisibilityMode): Int =
    when (mode) {
        HandleVisibilityMode.AutoHide -> R.string.zeno_handle_mode_autohide_caption
        HandleVisibilityMode.Hidden -> R.string.zeno_handle_mode_hidden_caption
        HandleVisibilityMode.AlwaysVisible -> R.string.zeno_handle_mode_always_caption
    }

private fun visibilityIconRes(mode: HandleVisibilityMode): Int =
    when (mode) {
        HandleVisibilityMode.AutoHide -> iconsR.drawable.mozac_ic_history_24
        HandleVisibilityMode.Hidden -> iconsR.drawable.mozac_ic_eye_slash_24
        HandleVisibilityMode.AlwaysVisible -> iconsR.drawable.mozac_ic_eye_24
    }

private fun shapeLabelRes(preset: HandleShapePreset): Int =
    when (preset) {
        HandleShapePreset.Pill -> R.string.zeno_handle_shape_pill
        HandleShapePreset.Capsule -> R.string.zeno_handle_shape_capsule
        HandleShapePreset.Rectangle -> R.string.zeno_handle_shape_rectangle
        HandleShapePreset.RoundedRectangle -> R.string.zeno_handle_shape_rounded
    }

private fun positionLabelRes(preset: HandlePositionPreset): Int =
    when (preset) {
        HandlePositionPreset.Top -> R.string.zeno_handle_position_top
        HandlePositionPreset.Center -> R.string.zeno_handle_position_center
        HandlePositionPreset.Bottom -> R.string.zeno_handle_position_bottom
        HandlePositionPreset.Custom -> R.string.zeno_handle_position_custom
    }
