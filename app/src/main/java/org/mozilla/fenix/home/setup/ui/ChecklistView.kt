/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.setup.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.annotation.FlexibleWindowLightDarkPreview
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.appstate.setup.checklist.ChecklistItem
import org.mozilla.fenix.home.sessioncontrol.SetupChecklistInteractor
import org.mozilla.fenix.theme.FirefoxTheme

private const val ROTATE_180 = 180F

/**
 * Renders a checklist for onboarding users.
 *
 * @param interactor the interactor to handle user actions.
 * @param checklistItems The list of [ChecklistItem] displayed in setup checklist.
 */
@Composable
fun ChecklistView(
    interactor: SetupChecklistInteractor,
    checklistItems: List<ChecklistItem>,
) {
    Column {
        checklistItems.forEachIndexed { index, item ->
            when (item) {
                is ChecklistItem.Group ->
                    GroupWithTasks(
                        group = item,
                        onChecklistItemClicked = { clickedTask ->
                            interactor.onChecklistItemClicked(clickedTask)
                        },
                        // No divider for the last group, in case it is the last element
                        // in the parent composable.
                        addDivider = index != checklistItems.size - 1,
                    )

                is ChecklistItem.Task -> Task(item) { interactor.onChecklistItemClicked(item) }
            }
        }
    }
}

@Composable
private fun Task(
    task: ChecklistItem.Task,
    onChecklistItemClicked: (ChecklistItem) -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(onClick = { onChecklistItemClicked(task) })
                .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val badgeColor =
            if (task.isCompleted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            }
        val iconTint =
            if (task.isCompleted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }

        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(badgeColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter =
                    painterResource(
                        id = if (task.isCompleted) iconsR.drawable.mozac_ic_checkmark_24 else task.icon
                    ),
                contentDescription =
                    stringResource(
                        if (task.isCompleted) {
                            R.string.a11y_completed_task_description
                        } else {
                            R.string.a11y_task_icon_description
                        }
                    ),
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = stringResource(task.title),
            modifier = Modifier.weight(1f).semantics { heading() },
            style =
                MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (task.isCompleted) FontWeight.Normal else FontWeight.Medium,
                ),
            color =
                if (task.isCompleted) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )

        if (!task.isCompleted) {
            Icon(
                painter = painterResource(id = iconsR.drawable.mozac_ic_chevron_right_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun GroupWithTasks(
    group: ChecklistItem.Group,
    onChecklistItemClicked: (ChecklistItem) -> Unit,
    addDivider: Boolean,
) {
    Column {
        Group(group, onChecklistItemClicked)

        if (group.isExpanded) {
            group.tasks.forEach { task -> Task(task, onChecklistItemClicked) }
        }

        if (addDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
            )
        }
    }
}

@Composable
private fun Group(
    group: ChecklistItem.Group,
    onChecklistItemClicked: (ChecklistItem) -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (group.isExpanded) ROTATE_180 else 0f,
        label = "groupChevronRotation",
    )

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable { onChecklistItemClicked(group) }
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(group.title, stringResource(R.string.firefox)),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).semantics { heading() },
        )

        Box(
            modifier =
                Modifier.clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${group.progress.completedTasks}/${group.progress.totalTasks}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Icon(
            painter = painterResource(id = iconsR.drawable.mozac_ic_chevron_down_24),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp).rotate(rotation),
        )
    }
}

@FlexibleWindowLightDarkPreview
@Composable
private fun TasksChecklistPreview() {
    FirefoxTheme {
        Surface {
            val tasks =
                listOf(
                    ChecklistItem.Task(
                        type = ChecklistItem.Task.Type.EXPLORE_EXTENSION,
                        title = R.string.setup_checklist_task_explore_extensions,
                        icon = iconsR.drawable.mozac_ic_extension_24,
                        isCompleted = true,
                    ),
                    ChecklistItem.Task(
                        type = ChecklistItem.Task.Type.INSTALL_SEARCH_WIDGET,
                        title = R.string.setup_checklist_task_search_widget_2,
                        icon = iconsR.drawable.mozac_ic_search_24,
                        isCompleted = false,
                    ),
                )

            val group1 =
                ChecklistItem.Group(
                    title = R.string.setup_checklist_group_essentials,
                    tasks = tasks,
                    isExpanded = true,
                )
            val group2 =
                ChecklistItem.Group(
                    title = R.string.setup_checklist_group_customize,
                    tasks = tasks,
                    isExpanded = false,
                )

            ChecklistView(
                interactor =
                    object : SetupChecklistInteractor {
                        override fun onChecklistItemClicked(item: ChecklistItem) {
                            /* no op */
                        }

                        override fun onRemoveChecklistButtonClicked() {
                            /* no op */
                        }
                    },
                checklistItems = listOf(group1, group2),
            )
        }
    }
}
