/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.zeno.browser.ZenoMenuCustomization
import app.zeno.browser.ZenoMenuItemId
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * In-sheet editor for Zeno's 3-dot main menu.
 *
 * Users can drag items by their grip handle to reorder, toggle visibility with the eye icon,
 * and restore defaults. Every change persists immediately to local preferences and updates
 * the actual 3-dot menu right away.
 */
@Composable
internal fun ZenoCustomizeMenuScreen(
    onBack: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(context) { ZenoMenuCustomization.ensureLoaded(context) }

    val state by ZenoMenuCustomization.state.collectAsState()
    val items = state.order

    var draggedId by remember { mutableStateOf<ZenoMenuItemId?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeights = remember { mutableStateMapOf<ZenoMenuItemId, Int>() }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        // Header
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                    contentDescription = stringResource(R.string.action_bar_up_description),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.zeno_customize_menu_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    ZenoMenuCustomization.restoreDefaults(context)
                },
            ) {
                Text(text = stringResource(R.string.zeno_customize_menu_restore_defaults))
            }
        }

        Text(
            text = stringResource(R.string.zeno_customize_menu_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        // Reorderable items list
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEachIndexed { index, itemId ->
                key(itemId) {
                    val isDragging = draggedId == itemId
                    val isVisible = state.isVisible(itemId)
                    val moveUpLabel = stringResource(R.string.zeno_move_up)
                    val moveDownLabel = stringResource(R.string.zeno_move_down)

                    val shape =
                        when {
                            items.size <= 1 -> RoundedCornerShape(16.dp)
                            index == 0 ->
                                RoundedCornerShape(
                                    topStart = 16.dp,
                                    topEnd = 16.dp,
                                    bottomStart = 4.dp,
                                    bottomEnd = 4.dp,
                                )
                            index == items.lastIndex ->
                                RoundedCornerShape(
                                    topStart = 4.dp,
                                    topEnd = 4.dp,
                                    bottomStart = 16.dp,
                                    bottomEnd = 16.dp,
                                )
                            else -> RoundedCornerShape(4.dp)
                        }

                    Surface(
                        shape = shape,
                        color =
                            if (isDragging) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.surfaceBright
                            },
                        shadowElevation = if (isDragging) 6.dp else 0.dp,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffsetY else 0f
                                }
                                .onSizeChanged { size ->
                                    itemHeights[itemId] = size.height
                                }
                                .semantics {
                                    customActions =
                                        buildList {
                                            if (index > 0) {
                                                add(
                                                    CustomAccessibilityAction(moveUpLabel) {
                                                        ZenoMenuCustomization.moveItem(context, index, index - 1)
                                                        true
                                                    },
                                                )
                                            }
                                            if (index < items.lastIndex) {
                                                add(
                                                    CustomAccessibilityAction(moveDownLabel) {
                                                        ZenoMenuCustomization.moveItem(context, index, index + 1)
                                                        true
                                                    },
                                                )
                                            }
                                        }
                                },
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Drag handle
                            Box(
                                modifier =
                                    Modifier
                                        .size(44.dp)
                                        .pointerInput(itemId) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    draggedId = itemId
                                                    dragOffsetY = 0f
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                },
                                                onDragCancel = {
                                                    draggedId = null
                                                    dragOffsetY = 0f
                                                },
                                                onDragEnd = {
                                                    draggedId = null
                                                    dragOffsetY = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetY += dragAmount.y
                                                    val currentList = ZenoMenuCustomization.state.value.order
                                                    val currentIndex = currentList.indexOf(itemId)
                                                    if (currentIndex == -1) return@detectDragGestures

                                                    val currentHeight = (itemHeights[itemId] ?: 120).toFloat()
                                                    val threshold = currentHeight * 0.55f

                                                    if (dragOffsetY > threshold && currentIndex < currentList.lastIndex) {
                                                        val neighborHeight =
                                                            (itemHeights[currentList[currentIndex + 1]] ?: currentHeight.toInt()).toFloat()
                                                        ZenoMenuCustomization.moveItem(
                                                            context = context,
                                                            fromIndex = currentIndex,
                                                            toIndex = currentIndex + 1,
                                                        )
                                                        dragOffsetY -= neighborHeight
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else if (dragOffsetY < -threshold && currentIndex > 0) {
                                                        val neighborHeight =
                                                            (itemHeights[currentList[currentIndex - 1]] ?: currentHeight.toInt()).toFloat()
                                                        ZenoMenuCustomization.moveItem(
                                                            context = context,
                                                            fromIndex = currentIndex,
                                                            toIndex = currentIndex - 1,
                                                        )
                                                        dragOffsetY += neighborHeight
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                },
                                            )
                                        },
                                contentAlignment = Alignment.Center,
                            ) {
                                DragGripIcon(
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Icon(
                                painter = painterResource(id = itemId.iconRes()),
                                contentDescription = null,
                                tint =
                                    if (isVisible) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                modifier =
                                    Modifier
                                        .size(22.dp)
                                        .alpha(if (isVisible) 1f else 0.45f),
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .alpha(if (isVisible) 1f else 0.45f),
                            ) {
                                Text(
                                    text = stringResource(id = itemId.labelRes()),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!itemId.hideable) {
                                    Text(
                                        text = stringResource(R.string.zeno_customize_menu_always_visible),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (!isVisible) {
                                    Text(
                                        text = stringResource(R.string.zeno_customize_menu_hidden),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            if (itemId.hideable) {
                                IconButton(
                                    onClick = {
                                        ZenoMenuCustomization.setItemVisible(context, itemId, !isVisible)
                                    },
                                ) {
                                    Icon(
                                        painter =
                                            painterResource(
                                                id =
                                                    if (isVisible) {
                                                        iconsR.drawable.mozac_ic_eye_24
                                                    } else {
                                                        iconsR.drawable.mozac_ic_eye_slash_24
                                                    },
                                            ),
                                        contentDescription =
                                            stringResource(
                                                if (isVisible) {
                                                    R.string.zeno_customize_menu_hide_item
                                                } else {
                                                    R.string.zeno_customize_menu_show_item
                                                },
                                            ),
                                        tint =
                                            if (isVisible) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(48.dp))
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = onBack,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(text = stringResource(R.string.zeno_arrange_done))
        }
    }
}

@Composable
private fun DragGripIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(width = 14.dp, height = 18.dp)) {
        val radius = 1.6.dp.toPx()
        val leftX = size.width * 0.28f
        val rightX = size.width * 0.72f
        val ys = listOf(size.height * 0.2f, size.height * 0.5f, size.height * 0.8f)
        for (y in ys) {
            drawCircle(color = tint, radius = radius, center = Offset(leftX, y))
            drawCircle(color = tint, radius = radius, center = Offset(rightX, y))
        }
    }
}

private fun ZenoMenuItemId.labelRes(): Int =
    when (this) {
        ZenoMenuItemId.BOOKMARK -> R.string.browser_menu_bookmark_this_page_2
        ZenoMenuItemId.FIND_IN_PAGE -> R.string.browser_menu_find_in_page
        ZenoMenuItemId.DESKTOP_SITE -> R.string.browser_menu_desktop_site
        ZenoMenuItemId.EXTENSIONS -> R.string.browser_menu_extensions
        ZenoMenuItemId.MORE -> R.string.browser_menu_more_settings
        ZenoMenuItemId.LIBRARY -> R.string.zeno_customize_menu_library
        ZenoMenuItemId.ZENO_CONTROLS -> R.string.zeno_customize_menu_zeno_controls
        ZenoMenuItemId.MEDIA -> R.string.zeno_media_settings_title
        ZenoMenuItemId.PLAYBACK_SPEED -> R.string.zeno_playback_speed_title
        ZenoMenuItemId.ACCOUNT -> R.string.zeno_zen_sync
        ZenoMenuItemId.GOOGLE_AI_MODE -> R.string.zeno_google_ai_mode
        ZenoMenuItemId.CUSTOMIZE_HOMEPAGE -> R.string.browser_menu_customize_homepage
        ZenoMenuItemId.SETTINGS -> R.string.browser_menu_settings
    }

private fun ZenoMenuItemId.iconRes(): Int =
    when (this) {
        ZenoMenuItemId.BOOKMARK -> iconsR.drawable.mozac_ic_bookmark_24
        ZenoMenuItemId.FIND_IN_PAGE -> iconsR.drawable.mozac_ic_search_24
        ZenoMenuItemId.DESKTOP_SITE -> iconsR.drawable.mozac_ic_device_desktop_24
        ZenoMenuItemId.EXTENSIONS -> iconsR.drawable.mozac_ic_extension_24
        ZenoMenuItemId.MORE -> iconsR.drawable.mozac_ic_ellipsis_horizontal_24
        ZenoMenuItemId.LIBRARY -> iconsR.drawable.mozac_ic_bookmark_tray_fill_24
        ZenoMenuItemId.ZENO_CONTROLS -> R.drawable.zeno_ic_sidebar_persistent_24
        ZenoMenuItemId.MEDIA -> iconsR.drawable.mozac_ic_play_fill_24
        ZenoMenuItemId.PLAYBACK_SPEED -> iconsR.drawable.mozac_ic_play_fill_24
        ZenoMenuItemId.ACCOUNT -> iconsR.drawable.mozac_ic_avatar_circle_24
        ZenoMenuItemId.GOOGLE_AI_MODE -> R.drawable.zeno_ic_google_ai_24
        ZenoMenuItemId.CUSTOMIZE_HOMEPAGE -> iconsR.drawable.mozac_ic_home_24
        ZenoMenuItemId.SETTINGS -> iconsR.drawable.mozac_ic_settings_24
    }
