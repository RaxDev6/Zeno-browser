/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.setup.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.annotation.FlexibleWindowLightDarkPreview
import org.mozilla.fenix.theme.FirefoxTheme

private val heightProgressBarChecklist = 8.dp

/**
 * The progress bar for checklist tasks.
 *
 * @param numberOfTasks The total of tasks that can be completed.
 * @param numberOfTasksCompleted The number of tasks completed.
 */
@Composable
fun ProgressBarSetupChecklistView(numberOfTasks: Int, numberOfTasksCompleted: Int) {
    val targetProgress =
        if (numberOfTasks > 0) {
            (numberOfTasksCompleted.toFloat() / numberOfTasks.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        label = "setupChecklistProgress",
    )

    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(heightProgressBarChecklist)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (animatedProgress > 0f) {
            val gradient =
                Brush.horizontalGradient(
                    colors =
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary,
                        )
                )

            Box(
                modifier =
                    Modifier.fillMaxWidth(animatedProgress)
                        .height(heightProgressBarChecklist)
                        .clip(CircleShape)
                        .background(brush = gradient),
            )
        }

        ProgressBarSegmentation(numberOfTasks)
    }
}

/** The layer to create the segmented visual. */
@Composable
private fun ProgressBarSegmentation(numberOfTasks: Int) {
    if (numberOfTasks <= 1) return

    Row(modifier = Modifier.fillMaxWidth().height(heightProgressBarChecklist)) {
        for (task in 1..numberOfTasks) {
            Spacer(
                modifier =
                    Modifier.height(heightProgressBarChecklist)
                        .background(Color.Transparent)
                        .weight(1f),
            )

            if (task != numberOfTasks) {
                Spacer(
                    modifier =
                        Modifier.height(heightProgressBarChecklist)
                            .width(2.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                )
            }
        }
    }
}

@FlexibleWindowLightDarkPreview
@Composable
private fun PreviewProgressIndicatorSetupChecklist() {
    FirefoxTheme {
        Surface {
            Box(modifier = Modifier.padding(16.dp)) {
                ProgressBarSetupChecklistView(
                    numberOfTasks = 6,
                    numberOfTasksCompleted = 3,
                )
            }
        }
    }
}
