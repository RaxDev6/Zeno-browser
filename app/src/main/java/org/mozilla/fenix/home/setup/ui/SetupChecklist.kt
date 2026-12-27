/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.setup.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.annotation.FlexibleWindowLightDarkPreview
import mozilla.components.compose.base.button.FilledButton
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.appstate.setup.checklist.ChecklistItem
import org.mozilla.fenix.components.appstate.setup.checklist.SetupChecklistState
import org.mozilla.fenix.components.appstate.setup.checklist.checklistItemsAreGroups
import org.mozilla.fenix.components.appstate.setup.checklist.getSetupChecklistSubtitle
import org.mozilla.fenix.components.appstate.setup.checklist.getSetupChecklistTitle
import org.mozilla.fenix.home.sessioncontrol.SetupChecklistInteractor
import org.mozilla.fenix.theme.FirefoxTheme

private val CardShape = RoundedCornerShape(24.dp)
private val CardElevation = 4.dp

/**
 * The Setup checklist displayed on homepage that contains onboarding tasks.
 *
 * @param setupChecklistState The [SetupChecklistState] used to manage the state of feature.
 * @param interactor The [SetupChecklistInteractor] used to handle user interactions.
 */
@Composable
fun SetupChecklist(setupChecklistState: SetupChecklistState, interactor: SetupChecklistInteractor) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
    ) {
        Column(
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start,
        ) {
            Header(setupChecklistState)

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )

            Spacer(modifier = Modifier.height(4.dp))

            ChecklistView(
                interactor = interactor,
                checklistItems = setupChecklistState.checklistItems,
            )

            Spacer(modifier = Modifier.height(4.dp))

            if (setupChecklistState.progress.allTasksCompleted()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )

                RemoveChecklistButton(interactor)
            }
        }
    }
}

/** The header for setup checklist that contains the title, progress pill, subtitle, and progress bar. */
@Composable
private fun Header(state: SetupChecklistState) {
    val context = LocalContext.current
    val progress = state.progress
    val allCompleted = progress.allTasksCompleted()

    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Top),
        horizontalAlignment = Alignment.Start,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text =
                    getSetupChecklistTitle(
                        context = context,
                        allTasksCompleted = allCompleted,
                    ),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(end = 12.dp).semantics { heading() },
            )

            ProgressBadge(
                completed = progress.completedTasks,
                total = progress.totalTasks,
                allCompleted = allCompleted,
            )
        }

        getSetupChecklistSubtitle(
                context = context,
                progress = progress,
                isGroups = state.checklistItems.checklistItemsAreGroups(),
            )
            ?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

        Spacer(modifier = Modifier.height(2.dp))

        ProgressBarSetupChecklistView(progress.totalTasks, progress.completedTasks)
    }
}

@Composable
private fun ProgressBadge(
    completed: Int,
    total: Int,
    allCompleted: Boolean,
) {
    val containerColor =
        if (allCompleted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        }
    val contentColor =
        if (allCompleted) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    Box(
        modifier =
            Modifier.clip(RoundedCornerShape(50))
                .background(containerColor)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$completed/$total",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
        )
    }
}

/** The button that will remove the setup checklist from homepage. */
@Composable
private fun RemoveChecklistButton(interactor: SetupChecklistInteractor) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        FilledButton(
            text = stringResource(R.string.setup_checklist_button_remove),
            modifier = Modifier.fillMaxWidth(),
            onClick = { interactor.onRemoveChecklistButtonClicked() },
        )
    }
}

private class SetupChecklistPreviewParameterProvider : PreviewParameterProvider<SetupChecklistState> {
    override val values: Sequence<SetupChecklistState>
        get() =
            sequenceOf(
                SetupChecklistState(checklistItems = createPreviewTasks()),
                SetupChecklistState(checklistItems = createPreviewGroups()),
            )
}

private fun createPreviewTasks() =
    listOf(
        setAsDefaultTaskPreview(),
        webExtensionTaskPreview(),
        signInTaskPreview(),
    )

private fun setAsDefaultTaskPreview() =
    ChecklistItem.Task(
        type = ChecklistItem.Task.Type.SET_AS_DEFAULT,
        title = R.string.setup_checklist_task_default_browser,
        icon = iconsR.drawable.mozac_ic_globe_24,
        isCompleted = false,
    )

private fun webExtensionTaskPreview() =
    ChecklistItem.Task(
        type = ChecklistItem.Task.Type.EXPLORE_EXTENSION,
        title = R.string.setup_checklist_task_explore_extensions,
        icon = iconsR.drawable.mozac_ic_extension_fill_24,
        isCompleted = false,
    )

private fun signInTaskPreview() =
    ChecklistItem.Task(
        type = ChecklistItem.Task.Type.SIGN_IN,
        title = R.string.setup_checklist_task_account_sync,
        icon = iconsR.drawable.mozac_ic_globe_24,
        isCompleted = true,
    )

private fun createPreviewGroups() =
    listOf(
        ChecklistItem.Group(
            title = R.string.setup_checklist_group_essentials,
            tasks = listOf(setAsDefaultTaskPreview(), signInTaskPreview()),
            isExpanded = true,
        ),
        ChecklistItem.Group(
            title = R.string.setup_checklist_group_customize,
            tasks =
                listOf(
                    ChecklistItem.Task(
                        type = ChecklistItem.Task.Type.SELECT_THEME,
                        title = R.string.setup_checklist_task_toolbar_selection,
                        icon = iconsR.drawable.mozac_ic_globe_24,
                        isCompleted = false,
                    ),
                    ChecklistItem.Task(
                        type = ChecklistItem.Task.Type.CHANGE_TOOLBAR_PLACEMENT,
                        title = R.string.setup_checklist_task_theme_selection,
                        icon = iconsR.drawable.mozac_ic_globe_24,
                        isCompleted = false,
                    ),
                ),
            isExpanded = false,
        ),
        ChecklistItem.Group(
            title = R.string.setup_checklist_group_helpful_tools,
            tasks =
                listOf(
                    ChecklistItem.Task(
                        type = ChecklistItem.Task.Type.INSTALL_SEARCH_WIDGET,
                        title = R.string.setup_checklist_task_search_widget_2,
                        icon = iconsR.drawable.mozac_ic_globe_24,
                        isCompleted = false,
                    ),
                    ChecklistItem.Task(
                        type = ChecklistItem.Task.Type.EXPLORE_EXTENSION,
                        title = R.string.setup_checklist_task_explore_extensions,
                        icon = iconsR.drawable.mozac_ic_extension_fill_24,
                        isCompleted = false,
                    ),
                ),
            isExpanded = false,
        ),
    )

@FlexibleWindowLightDarkPreview
@Composable
private fun SetupChecklistPreview(
    @PreviewParameter(SetupChecklistPreviewParameterProvider::class) initialState: SetupChecklistState
) {
    FirefoxTheme {
        Surface {
            SetupChecklist(
                setupChecklistState = initialState,
                interactor =
                    object : SetupChecklistInteractor {
                        override fun onChecklistItemClicked(item: ChecklistItem) {
                            /* no op */
                        }

                        override fun onRemoveChecklistButtonClicked() {
                            /* no op */
                        }
                    },
            )
        }
    }
}
