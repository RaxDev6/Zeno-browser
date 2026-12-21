/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.zeno.browser.ZenoMediaControlsFeature
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.compose.MenuGroup
import org.mozilla.fenix.components.menu.compose.MenuItem
import kotlin.math.abs

/**
 * Media Settings card inside the 3-dot browser menu providing live video playback speed
 * controls (0.25x..2x) and default speed persistence.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZenoMediaMenuGroup() {
    if (LocalInspectionMode.current) return
    val context = LocalContext.current
    LaunchedEffect(context) { ZenoMediaControlsFeature.ensureLoaded(context) }

    val currentSpeed by ZenoMediaControlsFeature.currentSpeed.collectAsState()
    val defaultSpeed by ZenoMediaControlsFeature.defaultSpeed.collectAsState()
    var expanded by remember { mutableStateOf(false) }

    val speedLabel = ZenoMediaControlsFeature.formatSpeed(currentSpeed)
    val defaultLabel = ZenoMediaControlsFeature.formatSpeed(defaultSpeed)
    val isCurrentDefault = abs(currentSpeed - defaultSpeed) < 0.001f

    MenuGroup {
        MenuItem(
            label = stringResource(R.string.zeno_media_settings_title),
            description =
                stringResource(
                    R.string.zeno_menu_media_speed_summary,
                    speedLabel,
                    defaultLabel,
                ),
            beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_play_fill_24),
            onClick = { expanded = !expanded },
        )

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.zeno_menu_playback_speed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ZenoMediaControlsFeature.SUPPORTED_SPEEDS.forEach { speed ->
                        val selected = abs(speed - currentSpeed) < 0.001f
                        val isDefault = abs(speed - defaultSpeed) < 0.001f
                        val colors = MaterialTheme.colorScheme
                        Box(
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                    )
                                    .then(
                                        if (isDefault && !selected) {
                                            Modifier.border(
                                                1.dp,
                                                colors.primary.copy(alpha = 0.5f),
                                                RoundedCornerShape(10.dp),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable(role = Role.Button) {
                                        ZenoMediaControlsFeature.setPlaybackSpeed(
                                            context = context,
                                            speed = speed,
                                            saveAsDefault = false,
                                        )
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = ZenoMediaControlsFeature.formatSpeed(speed),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            if (isCurrentDefault) {
                                stringResource(R.string.zeno_menu_default_speed_saved, defaultLabel)
                            } else {
                                stringResource(R.string.zeno_menu_default_speed_label, defaultLabel)
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!isCurrentDefault) {
                        TextButton(
                            onClick = {
                                ZenoMediaControlsFeature.setPlaybackSpeed(
                                    context = context,
                                    speed = currentSpeed,
                                    saveAsDefault = true,
                                )
                            },
                        ) {
                            Text(text = stringResource(R.string.zeno_menu_set_as_default))
                        }
                    }
                }
            }
        }
    }
}
