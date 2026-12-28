/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.zeno.browser.SidebarAppearance
import app.zeno.browser.SidebarModeStore
import app.zeno.browser.SidebarSide
import app.zeno.browser.collectAsState
import app.zeno.browser.theme.ZenoMotion
import org.mozilla.fenix.R
import org.mozilla.fenix.settings.ComposePreference
import mozilla.components.ui.icons.R as iconsR

/**
 * Visual selector for [SidebarAppearance] rendered as a responsive grid of live miniature
 * browser UI previews with smooth selection transitions and no lengthy descriptions.
 */
class SidebarStylePickerPreference(
    context: Context,
    private val store: SidebarModeStore,
    initial: SidebarAppearance,
    private val onChoose: (SidebarAppearance) -> Unit,
) : ComposePreference(context), Choice<SidebarAppearance> {
    override var selected: SidebarAppearance by mutableStateOf(initial)
        private set

    init {
        isSelectable = false
        isPersistent = false
        isIconSpaceReserved = false
    }

    override fun choose(value: SidebarAppearance) {
        if (value == selected) return
        selected = value
        onChoose(value)
    }

    override fun show(value: SidebarAppearance) {
        selected = value
    }

    @Composable
    override fun Content() {
        val side by store.sidebarSide.collectAsState()
        val customOpacity by store.customSidebarOpacity.collectAsState()
        val customCornerRadiusDp by store.customSidebarCornerRadius.collectAsState()
        val styles = SidebarAppearance.entries
        val colors = MaterialTheme.colorScheme

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            title?.toString()?.takeIf { it.isNotEmpty() }?.let { heading ->
                Text(
                    text = heading,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(12.dp))
            }

            BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
            ) {
                val columns =
                    when {
                        maxWidth >= 560.dp -> 5
                        maxWidth >= 420.dp -> 3
                        else -> 2
                    }
                val rows = styles.chunked(columns)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { style ->
                                SidebarStyleCard(
                                    style = style,
                                    selected = style == selected,
                                    dockRight = side == SidebarSide.Right,
                                    customOpacity = customOpacity,
                                    customCornerRadiusDp = customCornerRadiusDp,
                                    onClick = { choose(style) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarStyleCard(
    style: SidebarAppearance,
    selected: Boolean,
    dockRight: Boolean,
    customOpacity: Float,
    customCornerRadiusDp: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(14.dp)

    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant,
        animationSpec = tween(durationMillis = ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "styleBorderColor",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = tween(durationMillis = ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "styleBorderWidth",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer.copy(alpha = 0.28f) else Color.Transparent,
        animationSpec = tween(durationMillis = ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "styleContainerColor",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurface,
        animationSpec = tween(durationMillis = ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "styleLabelColor",
    )

    Column(
        modifier =
            modifier
                .clip(cardShape)
                .border(borderWidth, borderColor, cardShape)
                .background(containerColor)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.38f),
        ) {
            MiniatureBrowserPreview(
                style = style,
                dockRight = dockRight,
                customOpacity = customOpacity,
                customCornerRadiusDp = customCornerRadiusDp,
                modifier = Modifier.fillMaxSize(),
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter =
                    fadeIn(tween(ZenoMotion.SELECTION_FADE_MS, easing = ZenoMotion.FadeRevealEasing)) +
                        scaleIn(initialScale = 0.85f, animationSpec = tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.EaseOutStrong)),
                exit =
                    fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)) +
                        scaleOut(targetScale = 0.85f, animationSpec = tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)),
                modifier =
                    Modifier
                        .align(if (dockRight) Alignment.TopStart else Alignment.TopEnd)
                        .padding(5.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(10.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(sidebarStyleLabelRes(style)),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Miniature browser viewport built with actual Compose layout components mirroring the real
 * sidebar panel styling in `SidebarContent.kt` for each [SidebarAppearance].
 */
@Composable
private fun MiniatureBrowserPreview(
    style: SidebarAppearance,
    dockRight: Boolean,
    customOpacity: Float,
    customCornerRadiusDp: Float,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val viewportShape = RoundedCornerShape(10.dp)
    val pageBackground = colors.surfaceContainerLowest
    val pageCardColor = colors.surfaceContainerHigh
    val sidebarAlign = if (dockRight) Alignment.CenterEnd else Alignment.CenterStart

    // Offset webpage content slightly clear of visible sidebar rails.
    val contentStartPadding: Dp = if (!dockRight && style != SidebarAppearance.AutoHide) 24.dp else 8.dp
    val contentEndPadding: Dp = if (dockRight && style != SidebarAppearance.AutoHide) 24.dp else 8.dp

    Box(
        modifier =
            modifier
                .clip(viewportShape)
                .background(pageBackground)
                .border(0.75.dp, colors.outlineVariant.copy(alpha = 0.7f), viewportShape),
    ) {
        // Lightweight miniature webpage content (address bar pill + page cards).
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(
                        start = contentStartPadding,
                        end = contentEndPadding,
                        top = 7.dp,
                        bottom = 7.dp,
                    ),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            // Miniature URL bar strip.
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.78f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.outlineVariant.copy(alpha = 0.55f)),
            )
            // Miniature webpage hero block.
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(pageCardColor.copy(alpha = 0.85f)),
            )
            // Miniature secondary content block.
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(pageCardColor.copy(alpha = 0.6f)),
            )
        }

        // Actual miniature sidebar representation for each style.
        when (style) {
            SidebarAppearance.Minimal -> {
                // Transparent, icon-only sidebar integrated directly over the webpage.
                MiniatureSidebarIcons(
                    compact = false,
                    modifier =
                        Modifier
                            .align(sidebarAlign)
                            .fillMaxHeight()
                            .width(20.dp)
                            .background(Color.Transparent),
                )
            }

            SidebarAppearance.Floating -> {
                // Icons inside a rounded floating translucent container (mirrors 0.78f surface + rounded corners).
                val floatShape = RoundedCornerShape(9.dp)
                MiniatureSidebarIcons(
                    compact = false,
                    modifier =
                        Modifier
                            .align(sidebarAlign)
                            .fillMaxHeight()
                            .padding(horizontal = 3.dp, vertical = 6.dp)
                            .width(18.dp)
                            .clip(floatShape)
                            .background(colors.surface.copy(alpha = 0.78f))
                            .border(0.75.dp, colors.outlineVariant.copy(alpha = 0.75f), floatShape),
                )
            }

            SidebarAppearance.Compact -> {
                // Slim edge-to-edge vertical icon rail (mirrors CompactRailWidth + 0.08f surface tint).
                Box(
                    modifier =
                        Modifier
                            .align(sidebarAlign)
                            .fillMaxHeight()
                            .width(16.dp)
                            .background(colors.surface.copy(alpha = 0.08f)),
                ) {
                    MiniatureSidebarIcons(
                        compact = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Subtle inner hairline divider separating rail from page.
                    Box(
                        modifier =
                            Modifier
                                .align(if (dockRight) Alignment.CenterStart else Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(0.75.dp)
                                .background(colors.outlineVariant.copy(alpha = 0.65f)),
                    )
                }
            }

            SidebarAppearance.AutoHide -> {
                // Sidebar remains hidden; only the slim edge handle pill (flap) is visible.
                Box(
                    modifier =
                        Modifier
                            .align(sidebarAlign)
                            .padding(horizontal = 3.dp)
                            .width(3.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.onSurfaceVariant.copy(alpha = 0.55f)),
                )
            }

            SidebarAppearance.Custom -> {
                // Live preview reflecting the user's configured opacity and corner radius.
                val clampedAlpha = customOpacity.coerceIn(0f, 1f)
                val scaledRadius = (customCornerRadiusDp.coerceIn(0f, 28f) * 0.42f).dp
                val customShape = RoundedCornerShape(scaledRadius)
                val panelModifier =
                    Modifier
                        .align(sidebarAlign)
                        .fillMaxHeight()
                        .then(
                            if (scaledRadius > 0.dp) {
                                Modifier.padding(horizontal = 2.dp, vertical = 5.dp)
                            } else {
                                Modifier
                            },
                        )
                        .width(19.dp)
                        .clip(customShape)
                        .background(colors.surface.copy(alpha = clampedAlpha))
                        .border(0.75.dp, colors.outlineVariant.copy(alpha = 0.7f), customShape)

                MiniatureSidebarIcons(
                    compact = false,
                    modifier = panelModifier,
                )
            }
        }
    }
}

@Composable
private fun MiniatureSidebarIcons(
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val iconSize = if (compact) 8.dp else 9.dp
    val activePillSize = if (compact) 12.dp else 13.dp

    Column(
        modifier = modifier.padding(vertical = if (compact) 6.dp else 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(
            painter = painterResource(R.drawable.zeno_ic_home_outline_24),
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.75f),
            modifier = Modifier.size(iconSize),
        )
        Box(
            modifier =
                Modifier
                    .size(activePillSize)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.primary.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_globe_24),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(iconSize),
            )
        }
        Icon(
            painter = painterResource(iconsR.drawable.mozac_ic_tab_tray_24),
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(iconSize),
        )
        Icon(
            painter = painterResource(iconsR.drawable.mozac_ic_ellipsis_vertical_24),
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(iconSize),
        )
    }
}

private fun sidebarStyleLabelRes(style: SidebarAppearance): Int =
    when (style) {
        SidebarAppearance.Minimal -> R.string.zeno_sidebar_appearance_minimal
        SidebarAppearance.Floating -> R.string.zeno_sidebar_appearance_floating
        SidebarAppearance.Compact -> R.string.zeno_sidebar_appearance_compact
        SidebarAppearance.AutoHide -> R.string.zeno_sidebar_appearance_autohide
        SidebarAppearance.Custom -> R.string.zeno_sidebar_appearance_custom
    }
