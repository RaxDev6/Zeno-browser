/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.zeno.browser.PlaybackSpeeds
import app.zeno.browser.SpeedController
import java.util.Locale
import org.mozilla.fenix.R

@Composable
fun PlaybackSpeedDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(context.getString(R.string.zeno_playback_speed_title)) },
        text = {
            PlaybackSpeedControls()
        },
        confirmButton = { Button(onClick = onDismiss) { Text(context.getString(R.string.zeno_playback_speed_done)) } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PlaybackSpeedControls() {
    val context = LocalContext.current
    var speed by remember { mutableStateOf(SpeedController.speed(context)) }
    val update: (Double) -> Unit = { next ->
        speed = (kotlin.math.round(next.coerceIn(0.1, 16.0) * 10.0) / 10.0)
        SpeedController.set(context, speed)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(String.format(Locale.getDefault(), "%.1fx", speed))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { update(speed - 0.1) }) { Text("−0.1") }
            OutlinedButton(onClick = { update(speed + 0.1) }) { Text("+0.1") }
            OutlinedButton(onClick = { update(1.0) }) { Text(context.getString(R.string.zeno_playback_speed_reset)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PlaybackSpeeds.PRESETS.forEach { preset ->
                OutlinedButton(onClick = { update(preset) }, modifier = Modifier.padding(bottom = 2.dp)) {
                    Text(String.format(Locale.getDefault(), "%.2gx", preset))
                }
            }
        }
    }
}
