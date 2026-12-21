/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.downloads

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.zeno.browser.settings.CompatibleDownloadApp
import app.zeno.browser.settings.DownloadManagerHelper
import app.zeno.browser.settings.DownloadManagerMode
import mozilla.components.compose.base.button.RadioButton
import org.mozilla.fenix.R
import org.mozilla.fenix.settings.ComposePreference
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Custom [ComposePreference] that allows users to pick Zeno's built-in download manager,
 * a specific external download manager app, or ask every time.
 */
class DownloadManagerComposePreference
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ComposePreference(context, attrs, defStyleAttr) {

    var currentMode by mutableStateOf(DownloadManagerMode.ZENO)
    var selectedPackage by mutableStateOf("")
    var selectedAppName by mutableStateOf("")

    var onModeSelected: ((DownloadManagerMode) -> Unit)? = null
    var onExternalAppSelected: ((packageName: String, appName: String) -> Unit)? = null

    @Composable
    override fun Content() {
        val ctx = LocalContext.current
        var showAppPicker by remember { mutableStateOf(false) }

        val isSelectedAppInstalled = remember(selectedPackage) {
            selectedPackage.isNotEmpty() && DownloadManagerHelper.isAppInstalled(ctx, selectedPackage)
        }

        val externalSummary = when {
            currentMode == DownloadManagerMode.EXTERNAL && selectedPackage.isNotEmpty() && isSelectedAppInstalled ->
                stringResource(
                    R.string.preferences_download_manager_external_selected,
                    selectedAppName.ifBlank { selectedPackage },
                )
            currentMode == DownloadManagerMode.EXTERNAL && selectedPackage.isNotEmpty() && !isSelectedAppInstalled ->
                stringResource(
                    R.string.preferences_download_manager_external_unavailable,
                    selectedAppName.ifBlank { selectedPackage },
                )
            currentMode == DownloadManagerMode.EXTERNAL ->
                stringResource(R.string.preferences_download_manager_external_pick_prompt)
            else -> stringResource(R.string.preferences_download_manager_external_description)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            DownloadManagerOptionRow(
                title = stringResource(R.string.preferences_download_manager_zeno),
                summary = stringResource(R.string.preferences_download_manager_zeno_description),
                selected = currentMode == DownloadManagerMode.ZENO,
                onClick = {
                    currentMode = DownloadManagerMode.ZENO
                    onModeSelected?.invoke(DownloadManagerMode.ZENO)
                },
            )

            DownloadManagerOptionRow(
                title = stringResource(R.string.preferences_download_manager_external),
                summary = externalSummary,
                summaryIsWarning =
                    currentMode == DownloadManagerMode.EXTERNAL &&
                        selectedPackage.isNotEmpty() &&
                        !isSelectedAppInstalled,
                selected = currentMode == DownloadManagerMode.EXTERNAL,
                onClick = {
                    currentMode = DownloadManagerMode.EXTERNAL
                    onModeSelected?.invoke(DownloadManagerMode.EXTERNAL)
                    showAppPicker = true
                },
            )

            if (currentMode == DownloadManagerMode.EXTERNAL) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(start = 64.dp, end = 16.dp, bottom = 4.dp),
                ) {
                    TextButton(onClick = { showAppPicker = true }) {
                        Text(text = stringResource(R.string.preferences_download_manager_change_app))
                    }
                }
            }

            DownloadManagerOptionRow(
                title = stringResource(R.string.preferences_download_manager_ask),
                summary = stringResource(R.string.preferences_download_manager_ask_description),
                selected = currentMode == DownloadManagerMode.ASK,
                onClick = {
                    currentMode = DownloadManagerMode.ASK
                    onModeSelected?.invoke(DownloadManagerMode.ASK)
                },
            )
        }

        if (showAppPicker) {
            ExternalDownloadAppPickerDialog(
                context = ctx,
                currentPackage = selectedPackage,
                onDismiss = { showAppPicker = false },
                onAppPicked = { app ->
                    selectedPackage = app.packageName
                    selectedAppName = app.appName
                    onExternalAppSelected?.invoke(app.packageName, app.appName)
                    showAppPicker = false
                },
            )
        }
    }
}

@Composable
private fun DownloadManagerOptionRow(
    title: String,
    summary: String,
    selected: Boolean,
    summaryIsWarning: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(
                    horizontal = FirefoxTheme.layout.space.dynamic200,
                    vertical = FirefoxTheme.layout.space.static150,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FirefoxTheme.layout.space.static200, Alignment.Start),
    ) {
        RadioButton(selected = selected, onClick = onClick)

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (summaryIsWarning) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        }
    }
}

@Composable
private fun ExternalDownloadAppPickerDialog(
    context: Context,
    currentPackage: String,
    onDismiss: () -> Unit,
    onAppPicked: (CompatibleDownloadApp) -> Unit,
) {
    val compatibleApps = remember(context) {
        DownloadManagerHelper.getCompatibleExternalDownloaders(context)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.preferences_download_manager_choose_app_title)) },
        text = {
            if (compatibleApps.isEmpty()) {
                Text(
                    text = stringResource(R.string.preferences_download_manager_no_external_apps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    compatibleApps.forEach { app ->
                        val isSelected = app.packageName == currentPackage
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                    )
                                    .clickable { onAppPicked(app) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (app.icon != null) {
                                Image(
                                    bitmap = remember(app.icon) { app.icon.toBitmap().asImageBitmap() },
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            RadioButton(selected = isSelected, onClick = { onAppPicked(app) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.preferences_open_links_cancel))
            }
        },
    )
}
