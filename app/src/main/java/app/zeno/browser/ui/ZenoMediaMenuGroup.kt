/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import app.zeno.browser.PlaybackSpeedController
import kotlin.math.abs
import kotlin.math.round
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.compose.MenuGroup
import org.mozilla.fenix.components.menu.compose.MenuItem

/**
 * Dedicated Media card in the 3-dot main menu.
 *
 * - Always shows the Media settings entry opening [app.zeno.browser.settings.ZenoMediaSettingsFragment].
 * - When [showPlaybackSpeed] is true (tab pages), also shows an expandable Playback speed
 *   toggle for portrait/inline video & audio control using the active tab's isolated speed state.
 */
@Composable
internal fun ZenoMediaSettingsCard(
    showPlaybackSpeed: Boolean = false,
    onClick: () -> Unit,
) {
    if (LocalInspectionMode.current) return
    val context = LocalContext.current
    LaunchedEffect(context) { PlaybackSpeedController.ensureLoaded(context) }

    val currentSpeed by PlaybackSpeedController.currentSpeed.collectAsState()
    val enabledSpeeds by PlaybackSpeedController.enabledSpeedOptions.collectAsState()
    var speedExpanded by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val isCustomSpeed = abs(currentSpeed - 1.0f) > 0.001f

    if (showCustomDialog) {
        var sliderValue by remember(currentSpeed) { mutableFloatStateOf(currentSpeed) }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text(text = stringResource(R.string.zeno_playback_speed_custom_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = PlaybackSpeedController.formatSpeed(sliderValue),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Slider(
                        value = sliderValue,
                        onValueChange = { raw ->
                            sliderValue =
                                (round(raw * 20f) / 20f)
                                    .coerceIn(PlaybackSpeedController.MIN_SPEED, PlaybackSpeedController.MAX_SPEED)
                        },
                        valueRange = PlaybackSpeedController.MIN_SPEED..PlaybackSpeedController.MAX_SPEED,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        PlaybackSpeedController.setPlaybackSpeed(
                            context = context,
                            speed = sliderValue,
                            saveAsDefault = false,
                        )
                        showCustomDialog = false
                    },
                ) {
                    Text(text = stringResource(R.string.zeno_playback_speed_custom_apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) {
                    Text(text = stringResource(R.string.zeno_cancel))
                }
            },
        )
    }

    MenuGroup {
        MenuItem(
            label = stringResource(R.string.zeno_media_settings_title),
            beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_play_fill_24),
            onClick = onClick,
        )

        if (showPlaybackSpeed) {
            MenuItem(
                label = stringResource(R.string.zeno_menu_playback_speed),
                beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_history_24),
                onClick = { speedExpanded = !speedExpanded },
                afterContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isCustomSpeed) colors.primaryContainer else colors.surfaceContainerHigh,
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = PlaybackSpeedController.formatSpeed(currentSpeed),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isCustomSpeed) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isCustomSpeed) colors.onPrimaryContainer else colors.onSurface,
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            painter =
                                painterResource(
                                    id =
                                        if (speedExpanded) {
                                            iconsR.drawable.mozac_ic_chevron_up_24
                                        } else {
                                            iconsR.drawable.mozac_ic_chevron_down_24
                                        },
                                ),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )

            AnimatedVisibility(visible = speedExpanded) {
                Surface(
                    color = colors.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        enabledSpeeds.forEach { speed ->
                            val selected = abs(speed - currentSpeed) < 0.001f
                            Box(
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                        )
                                        .then(
                                            if (selected) {
                                                Modifier.border(
                                                    1.dp,
                                                    colors.primary.copy(alpha = 0.6f),
                                                    RoundedCornerShape(10.dp),
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clickable(role = Role.Button) {
                                            PlaybackSpeedController.setPlaybackSpeed(
                                                context = context,
                                                speed = speed,
                                                saveAsDefault = false,
                                            )
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = PlaybackSpeedController.formatSpeed(speed),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                )
                            }
                        }

                        val isNonPreset =
                            enabledSpeeds.none { abs(it - currentSpeed) < 0.001f }
                        Box(
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isNonPreset) colors.primaryContainer else colors.surfaceContainerHigh,
                                    )
                                    .then(
                                        if (isNonPreset) {
                                            Modifier.border(
                                                1.dp,
                                                colors.primary.copy(alpha = 0.6f),
                                                RoundedCornerShape(10.dp),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable(role = Role.Button) { showCustomDialog = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text =
                                    if (isNonPreset) {
                                        "${stringResource(R.string.zeno_playback_speed_custom)} (${PlaybackSpeedController.formatSpeed(currentSpeed)})"
                                    } else {
                                        stringResource(R.string.zeno_playback_speed_custom)
                                    },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isNonPreset) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isNonPreset) colors.onPrimaryContainer else colors.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
