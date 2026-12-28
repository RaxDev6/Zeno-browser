/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zeno.browser.DEFAULT_SPACE_ACCENT
import app.zeno.browser.ZenoContainer
import app.zeno.browser.ZenoProfile
import app.zeno.browser.ZenoProfiles
import app.zeno.browser.theme.ZenoMotion
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * Actions for Zeno Workspaces and Containers, supplied by `SidebarHost` via [LocalWorkspaceActions].
 */
data class WorkspaceActions(
    val onSwitchWorkspace: (workspaceId: String) -> Unit = {},
    val onCreateWorkspace: (name: String, icon: String, accent: String) -> Unit = { _, _, _ -> },
    val onUpdateWorkspace: (workspaceId: String, name: String, icon: String, accent: String) -> Unit = { _, _, _, _ -> },
    val onDeleteWorkspace: (workspaceId: String) -> Unit = {},
    val onOpenTabInContainer: (containerId: String) -> Unit = {},
    val onAssignTabToContainer: (tabId: String, containerId: String?) -> Unit = { _, _ -> },
    val onCreateContainer: (name: String, icon: String, accent: String) -> Unit = { _, _, _ -> },
    val onDeleteContainer: (containerId: String) -> Unit = {},
)

val LocalWorkspaceActions = staticCompositionLocalOf { WorkspaceActions() }

/**
 * Compact Zen Desktop–inspired Workspace Switcher for Zeno's Android sidebar.
 *
 * Uses crisp Lucide/Zen vector icons (zero emojis), customizable accent colors, subtle animated
 * selection states, and direct access to workspace management and containers.
 */
@Composable
internal fun WorkspaceSwitcherBar(
    workspaces: List<ZenoProfile>,
    activeWorkspaceId: String,
    containers: List<ZenoContainer>,
    showLabels: Boolean,
    modifier: Modifier = Modifier,
) {
    if (workspaces.isEmpty()) return
    val actions = LocalWorkspaceActions.current
    val activeWorkspace = workspaces.firstOrNull { it.id == activeWorkspaceId } ?: workspaces.first()
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current

    var creatingWorkspace by rememberSaveable { mutableStateOf(false) }
    var editingWorkspaceId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var managingContainers by rememberSaveable { mutableStateOf(false) }
    var railMenuOpen by remember { mutableStateOf(false) }

    if (!showLabels) {
        // Collapsed Mode rail: single compact icon button with active workspace accent.
        val accent = ZenoProfiles.accentColorOf(activeWorkspace.effectiveAccentKey)
        Box(
            modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { railMenuOpen = true }
                        .semantics {
                            contentDescription = activeWorkspace.name
                        },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(ZenoProfiles.iconResFor(activeWorkspace)),
                    contentDescription = activeWorkspace.name,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(
                expanded = railMenuOpen,
                onDismissRequest = { railMenuOpen = false },
            ) {
                workspaces.forEach { ws ->
                    val isCurrent = ws.id == activeWorkspace.id
                    val wsAccent = ZenoProfiles.accentColorOf(ws.effectiveAccentKey)
                    DropdownMenuItem(
                        leadingIcon = {
                            Box(
                                modifier =
                                    Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isCurrent) wsAccent else wsAccent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(ZenoProfiles.iconResFor(ws)),
                                    contentDescription = null,
                                    tint = if (isCurrent) contrastOn(wsAccent) else wsAccent,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        },
                        text = {
                            Text(
                                text = ws.name,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isCurrent) wsAccent else colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon =
                            if (isCurrent) {
                                {
                                    Icon(
                                        painter = painterResource(R.drawable.zeno_ic_profile_check_24),
                                        contentDescription = null,
                                        tint = wsAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        onClick = {
                            railMenuOpen = false
                            if (!isCurrent) actions.onSwitchWorkspace(ws.id)
                        },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.zeno_ic_profile_plus_24),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    text = { Text(stringResource(R.string.zeno_workspace_new)) },
                    onClick = {
                        railMenuOpen = false
                        creatingWorkspace = true
                    },
                )
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.zeno_zen_layers),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    text = { Text(stringResource(R.string.zeno_containers_title)) },
                    onClick = {
                        railMenuOpen = false
                        managingContainers = true
                    },
                )
            }
        }
    } else {
        // Persistent Mode: compact header label + horizontal workspace icon strip.
        Column(
            modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    workspaces.forEach { ws ->
                        val isCurrent = ws.id == activeWorkspace.id
                        val accent = ZenoProfiles.accentColorOf(ws.effectiveAccentKey)
                        val motion = LocalSidebarMotion.current
                        val bg by animateColorAsState(
                            targetValue = if (isCurrent) accent.copy(alpha = 0.18f) else Color.Transparent,
                            animationSpec = motion.fade(ZenoMotion.SELECTION_FADE_MS),
                            label = "wsBg",
                        )
                        val borderColor by animateColorAsState(
                            targetValue = if (isCurrent) accent.copy(alpha = 0.50f) else colors.outlineVariant.copy(alpha = 0.45f),
                            animationSpec = motion.fade(ZenoMotion.SELECTION_FADE_MS),
                            label = "wsBorder",
                        )
                        val iconTint by animateColorAsState(
                            targetValue = if (isCurrent) accent else colors.onSurfaceVariant,
                            animationSpec = motion.fade(ZenoMotion.SELECTION_FADE_MS),
                            label = "wsTint",
                        )
                        val scale by animateFloatAsState(
                            targetValue = if (isCurrent) 1.0f else 0.94f,
                            animationSpec = motion.settle(),
                            label = "wsScale",
                        )
                        var itemMenuOpen by remember { mutableStateOf(false) }

                        Box {
                            Row(
                                modifier =
                                    Modifier
                                        .height(30.dp)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(bg)
                                        .border(1.dp, borderColor, RoundedCornerShape(9.dp))
                                        .combinedClickable(
                                            onClick = {
                                                if (!isCurrent) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    actions.onSwitchWorkspace(ws.id)
                                                }
                                            },
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                itemMenuOpen = true
                                            },
                                        )
                                        .semantics {
                                            selected = isCurrent
                                            contentDescription = ws.name
                                        }
                                        .padding(horizontal = if (isCurrent) 9.dp else 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(ZenoProfiles.iconResFor(ws)),
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(14.dp),
                                )
                                AnimatedVisibility(
                                    visible = isCurrent,
                                    enter =
                                        fadeIn(motion.fade(ZenoMotion.POPUP_ENTER_MS)) +
                                            expandHorizontally(motion.move(ZenoMotion.SELECTION_FADE_MS)),
                                    exit =
                                        fadeOut(motion.fade(ZenoMotion.POPUP_EXIT_MS)) +
                                            shrinkHorizontally(motion.move(ZenoMotion.POPUP_EXIT_MS)),
                                ) {
                                    Text(
                                        text = ws.name,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                        ),
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 5.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = itemMenuOpen,
                                onDismissRequest = { itemMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    text = { Text(stringResource(R.string.zeno_workspace_edit)) },
                                    onClick = {
                                        itemMenuOpen = false
                                        editingWorkspaceId = ws.id
                                    },
                                )
                                if (ws.id != ZenoProfile.DEFAULT_ID) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                painter = painterResource(R.drawable.zeno_ic_profile_trash_24),
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        },
                                        text = { Text(stringResource(R.string.zeno_profiles_delete)) },
                                        onClick = {
                                            itemMenuOpen = false
                                            confirmingDeleteId = ws.id
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Compact containers button
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { managingContainers = true }
                            .semantics { contentDescription = "Containers" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.zeno_zen_layers),
                        contentDescription = stringResource(R.string.zeno_containers_title),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }

                // Compact + button for new workspace
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { creatingWorkspace = true }
                            .semantics { contentDescription = "New workspace" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.zeno_ic_profile_plus_24),
                        contentDescription = stringResource(R.string.zeno_workspace_new),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }

    if (creatingWorkspace) {
        WorkspaceEditorDialog(
            initialName = "",
            initialIcon = "globe",
            initialAccent = DEFAULT_SPACE_ACCENT,
            isNew = true,
            canDelete = false,
            onDismiss = { creatingWorkspace = false },
            onSave = { name, icon, accent ->
                creatingWorkspace = false
                actions.onCreateWorkspace(name, icon, accent)
            },
            onDelete = {},
        )
    }

    editingWorkspaceId?.let { editId ->
        val ws = workspaces.firstOrNull { it.id == editId }
        if (ws != null) {
            WorkspaceEditorDialog(
                initialName = ws.name,
                initialIcon = ws.effectiveIconKey,
                initialAccent = ws.effectiveAccentKey,
                isNew = false,
                canDelete = ws.id != ZenoProfile.DEFAULT_ID,
                onDismiss = { editingWorkspaceId = null },
                onSave = { name, icon, accent ->
                    editingWorkspaceId = null
                    actions.onUpdateWorkspace(ws.id, name, icon, accent)
                },
                onDelete = {
                    editingWorkspaceId = null
                    confirmingDeleteId = ws.id
                },
            )
        }
    }

    confirmingDeleteId?.let { deleteId ->
        val ws = workspaces.firstOrNull { it.id == deleteId }
        if (ws != null) {
            AlertDialog(
                onDismissRequest = { confirmingDeleteId = null },
                title = { Text(stringResource(R.string.zeno_workspace_delete_title, ws.name)) },
                text = { Text(stringResource(R.string.zeno_workspace_delete_message)) },
                dismissButton = {
                    TextButton(onClick = { confirmingDeleteId = null }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmingDeleteId = null
                            actions.onDeleteWorkspace(ws.id)
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.zeno_profiles_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
        }
    }

    if (managingContainers) {
        ContainersManagerDialog(
            containers = containers,
            onDismiss = { managingContainers = false },
            onOpenTabInContainer = { containerId ->
                managingContainers = false
                actions.onOpenTabInContainer(containerId)
            },
            onCreateContainer = { name, icon, accent ->
                actions.onCreateContainer(name, icon, accent)
            },
            onDeleteContainer = { containerId ->
                actions.onDeleteContainer(containerId)
            },
        )
    }
}

/**
 * Compact recognizable container indicator rendered inside a tab row.
 */
@Composable
internal fun ContainerIndicatorDot(
    container: ZenoContainer,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = ZenoProfiles.accentColorOf(container.accent)
    if (!showLabel) {
        Box(
            modifier =
                modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent),
        )
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(6.dp),
            color = accent.copy(alpha = 0.14f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(accent),
                )
                Text(
                    text = container.name,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = accent,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkspaceEditorDialog(
    initialName: String,
    initialIcon: String,
    initialAccent: String,
    isNew: Boolean,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String, accent: String) -> Unit,
    onDelete: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var selectedIcon by rememberSaveable { mutableStateOf(initialIcon) }
    var selectedAccent by rememberSaveable { mutableStateOf(initialAccent) }
    val colors = MaterialTheme.colorScheme
    val accentColor = ZenoProfiles.accentColorOf(selectedAccent)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(ZenoProfiles.iconResForKey(selectedIcon)),
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = stringResource(if (isNew) R.string.zeno_workspace_new else R.string.zeno_workspace_edit),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.zeno_ic_profile_trash_24),
                            contentDescription = stringResource(R.string.zeno_profiles_delete),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.zeno_space_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(R.string.zeno_workspace_accent_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ZenoProfiles.accentKeys.forEach { key ->
                        val swatch = ZenoProfiles.accentColorOf(key)
                        val isSelected = key == selectedAccent
                        Box(
                            modifier =
                                Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(2.dp, colors.onSurface, CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { selectedAccent = key },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(R.drawable.zeno_ic_profile_check_24),
                                    contentDescription = null,
                                    tint = contrastOn(swatch),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.zeno_workspace_icon_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ZenoProfiles.iconOptions.forEach { option ->
                        val isSelected = option.key == selectedIcon
                        Box(
                            modifier =
                                Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        if (isSelected) accentColor.copy(alpha = 0.18f) else colors.surfaceContainer,
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) accentColor else Color.Transparent,
                                        shape = RoundedCornerShape(9.dp),
                                    )
                                    .clickable { selectedIcon = option.key },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(option.drawableRes),
                                contentDescription = option.label,
                                tint = if (isSelected) accentColor else colors.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = name.trim()
                    if (clean.isNotEmpty()) {
                        onSave(clean, selectedIcon, selectedAccent)
                    }
                },
                enabled = name.trim().isNotEmpty(),
            ) {
                Text(stringResource(if (isNew) R.string.zeno_space_create else R.string.zeno_space_save))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContainersManagerDialog(
    containers: List<ZenoContainer>,
    onDismiss: () -> Unit,
    onOpenTabInContainer: (containerId: String) -> Unit,
    onCreateContainer: (name: String, icon: String, accent: String) -> Unit,
    onDeleteContainer: (containerId: String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var creating by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var newIcon by rememberSaveable { mutableStateOf("layers") }
    var newAccent by rememberSaveable { mutableStateOf("claude_sky_blue") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.zeno_containers_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.zeno_containers_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                containers.forEach { container ->
                    val accent = ZenoProfiles.accentColorOf(container.accent)
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceContainer)
                                .clickable { onOpenTabInContainer(container.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(ZenoProfiles.iconResFor(container)),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = container.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (containers.size > 1) {
                            IconButton(
                                onClick = { onDeleteContainer(container.id) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.zeno_ic_profile_trash_24),
                                    contentDescription = stringResource(R.string.zeno_profiles_delete),
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }

                if (creating) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(stringResource(R.string.zeno_container_name_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ZenoProfiles.accentKeys.take(8).forEach { key ->
                            val swatch = ZenoProfiles.accentColorOf(key)
                            Box(
                                modifier =
                                    Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .then(
                                            if (key == newAccent) Modifier.border(2.dp, colors.onSurface, CircleShape) else Modifier,
                                        )
                                        .clickable { newAccent = key },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { creating = false; newName = "" }) {
                            Text(stringResource(android.R.string.cancel))
                        }
                        TextButton(
                            onClick = {
                                val clean = newName.trim()
                                if (clean.isNotEmpty()) {
                                    onCreateContainer(clean, newIcon, newAccent)
                                    creating = false
                                    newName = ""
                                }
                            },
                            enabled = newName.trim().isNotEmpty(),
                        ) {
                            Text(stringResource(R.string.zeno_space_create))
                        }
                    }
                } else {
                    TextButton(
                        onClick = { creating = true },
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.zeno_ic_profile_plus_24),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.zeno_container_new))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.ok))
            }
        },
    )
}

private fun contrastOn(color: Color): Color = if (color.luminance() > 0.45f) Color(0xFF141414) else Color.White
