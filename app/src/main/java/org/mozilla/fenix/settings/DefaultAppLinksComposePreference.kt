/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings

import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.core.graphics.drawable.toBitmap
import androidx.preference.PreferenceManager
import app.zeno.browser.settings.DomainAppLinkPreference
import app.zeno.browser.settings.DomainAppLinkPreferences
import app.zeno.browser.settings.DomainLinkAction
import app.zeno.browser.settings.ResolvedLinkApp
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import mozilla.components.compose.base.button.RadioButton
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Custom [ComposePreference] that lets users view, add, edit, and remove per-domain default app link preferences.
 */
class DefaultAppLinksComposePreference
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ComposePreference(context, attrs, defStyleAttr) {

    private var refreshToken by mutableStateOf(0)

    fun refresh() {
        refreshToken++
    }

    @Composable
    override fun Content() {
        val ctx = LocalContext.current
        val prefs = remember(ctx) { PreferenceManager.getDefaultSharedPreferences(ctx) }
        val items = remember(refreshToken, prefs) {
            DomainAppLinkPreferences.pruneUninstalledApps(ctx, prefs)
            DomainAppLinkPreferences.getAll(prefs)
        }
        var editingItem by remember { mutableStateOf<DomainAppLinkPreference?>(null) }
        var showAddDialog by remember { mutableStateOf(false) }

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = FirefoxTheme.layout.space.dynamic200, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.preferences_open_links_default_apps_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (items.isEmpty()) {
                Text(
                    text = stringResource(R.string.preferences_open_links_no_domains_saved),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(16.dp),
                )
            } else {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    items.forEachIndexed { index, pref ->
                        DomainPreferenceRow(
                            context = ctx,
                            preference = pref,
                            onEdit = { editingItem = pref },
                            onReset = {
                                DomainAppLinkPreferences.remove(prefs, pref.domain)
                                refresh()
                            },
                        )
                        if (index < items.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.preferences_open_links_add_domain))
                }

                if (items.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            DomainAppLinkPreferences.clearAll(prefs)
                            refresh()
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.preferences_open_links_reset_domain),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (showAddDialog) {
            DomainPreferenceEditorDialog(
                context = ctx,
                prefs = prefs,
                initialPreference = null,
                onDismiss = { showAddDialog = false },
                onSaved = {
                    showAddDialog = false
                    refresh()
                },
                onRemoved = {
                    showAddDialog = false
                    refresh()
                },
            )
        }

        editingItem?.let { current ->
            DomainPreferenceEditorDialog(
                context = ctx,
                prefs = prefs,
                initialPreference = current,
                onDismiss = { editingItem = null },
                onSaved = {
                    editingItem = null
                    refresh()
                },
                onRemoved = {
                    editingItem = null
                    refresh()
                },
            )
        }
    }
}

@Composable
private fun DomainPreferenceRow(
    context: Context,
    preference: DomainAppLinkPreference,
    onEdit: () -> Unit,
    onReset: () -> Unit,
) {
    val isInstalled = remember(preference.packageName) {
        preference.packageName.isEmpty() ||
            DomainAppLinkPreferences.isAppInstalled(context, preference.packageName)
    }
    val isVerified = remember(preference.domain, preference.packageName, isInstalled) {
        isInstalled &&
            preference.packageName.isNotEmpty() &&
            DomainAppLinkPreferences.isDomainVerifiedForPackage(context, preference.packageName, preference.domain)
    }
    val appIcon: Drawable? = remember(preference.packageName, isInstalled) {
        if (isInstalled && preference.packageName.isNotEmpty()) {
            DomainAppLinkPreferences.getAppIcon(context, preference.packageName)
        } else {
            null
        }
    }

    val summaryText = when (preference.action) {
        DomainLinkAction.ALWAYS_OPEN_IN_APP -> {
            if (!isInstalled && preference.packageName.isNotEmpty()) {
                stringResource(R.string.preferences_open_links_app_unavailable)
            } else {
                val appLabel = preference.appName.ifBlank { preference.packageName }
                val base = stringResource(R.string.applinks_smart_open_in_app, appLabel)
                if (isVerified) {
                    "$base · ${stringResource(R.string.preferences_open_links_verified_app_link)}"
                } else {
                    base
                }
            }
        }
        DomainLinkAction.OPEN_IN_ZENO -> stringResource(R.string.preferences_open_links_action_open_in_zeno)
        DomainLinkAction.ASK -> stringResource(R.string.preferences_open_links_action_ask)
    }

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onEdit)
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (preference.action == DomainLinkAction.OPEN_IN_ZENO) {
                            Color(0xFFF2F0E3)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                preference.action == DomainLinkAction.OPEN_IN_ZENO -> {
                    Image(
                        painter = painterResource(R.drawable.zeno_ic_launcher_rings_coral),
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                appIcon != null -> {
                    Image(
                        painter = rememberDrawablePainter(appIcon),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        contentScale = ContentScale.Crop,
                    )
                }
                else -> {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_globe_24),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = preference.domain,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (!isInstalled && preference.action == DomainLinkAction.ALWAYS_OPEN_IN_APP) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        IconButton(onClick = onReset) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_delete_24),
                contentDescription = stringResource(R.string.preferences_open_links_reset_domain),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun DomainPreferenceEditorDialog(
    context: Context,
    prefs: SharedPreferences,
    initialPreference: DomainAppLinkPreference?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onRemoved: () -> Unit,
) {
    val isEditing = initialPreference != null
    var domainInput by remember { mutableStateOf(initialPreference?.domain.orEmpty()) }
    var selectedAction by remember {
        mutableStateOf(initialPreference?.action ?: DomainLinkAction.ALWAYS_OPEN_IN_APP)
    }
    var selectedPackage by remember { mutableStateOf(initialPreference?.packageName.orEmpty()) }
    var selectedAppName by remember { mutableStateOf(initialPreference?.appName.orEmpty()) }
    var showAllApps by remember { mutableStateOf(false) }

    val normalizedDomain = remember(domainInput) {
        DomainAppLinkPreferences.normalizeDomain(domainInput)
    }

    val domainApps: List<ResolvedLinkApp> = remember(normalizedDomain) {
        if (normalizedDomain.isNotEmpty()) {
            DomainAppLinkPreferences.getAppsHandlingDomain(context, normalizedDomain)
        } else {
            emptyList()
        }
    }

    val allApps: List<ResolvedLinkApp> = remember(showAllApps) {
        if (showAllApps) {
            DomainAppLinkPreferences.getAllNonBrowserApps(context)
        } else {
            emptyList()
        }
    }

    val displayApps = remember(domainApps, allApps, showAllApps) {
        if (!showAllApps) {
            domainApps
        } else {
            val handledPkgs = domainApps.map { it.packageName }.toSet()
            domainApps + allApps.filterNot { it.packageName in handledPkgs }
        }
    }

    val canSave = normalizedDomain.isNotEmpty() &&
        (selectedAction != DomainLinkAction.ALWAYS_OPEN_IN_APP || selectedPackage.isNotEmpty() || displayApps.isEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                    stringResource(
                        if (isEditing) {
                            R.string.preferences_open_links_edit_domain
                        } else {
                            R.string.preferences_open_links_add_domain
                        },
                    ),
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    label = { Text(stringResource(R.string.preferences_open_links_domain_hint)) },
                    singleLine = true,
                    enabled = !isEditing,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (!isEditing) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DomainAppLinkPreferences.popularPresets.forEach { preset ->
                            FilterChip(
                                selected = normalizedDomain == preset.domain,
                                onClick = {
                                    domainInput = preset.domain
                                    val matching = DomainAppLinkPreferences.getAppsHandlingDomain(context, preset.domain)
                                    matching.firstOrNull()?.let { app ->
                                        selectedPackage = app.packageName
                                        selectedAppName = app.appName
                                    }
                                },
                                label = { Text(preset.domain, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }

                ActionRadioRow(
                    title = stringResource(R.string.preferences_open_links_action_always_app),
                    selected = selectedAction == DomainLinkAction.ALWAYS_OPEN_IN_APP,
                    onClick = { selectedAction = DomainLinkAction.ALWAYS_OPEN_IN_APP },
                )
                ActionRadioRow(
                    title = stringResource(R.string.preferences_open_links_action_ask),
                    selected = selectedAction == DomainLinkAction.ASK,
                    onClick = { selectedAction = DomainLinkAction.ASK },
                )
                ActionRadioRow(
                    title = stringResource(R.string.preferences_open_links_action_open_in_zeno),
                    selected = selectedAction == DomainLinkAction.OPEN_IN_ZENO,
                    onClick = { selectedAction = DomainLinkAction.OPEN_IN_ZENO },
                )

                if (selectedAction == DomainLinkAction.ALWAYS_OPEN_IN_APP && normalizedDomain.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.preferences_open_links_choose_app),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    if (displayApps.isEmpty()) {
                        Text(
                            text = stringResource(R.string.preferences_open_links_no_matching_apps),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        displayApps.forEach { app ->
                            val isSelected = selectedPackage == app.packageName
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
                                        .clickable {
                                            selectedPackage = app.packageName
                                            selectedAppName = app.appName
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (app.icon != null) {
                                    Image(
                                        bitmap = remember(app.icon) { app.icon.toBitmap().asImageBitmap() },
                                        contentDescription = null,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val badge = when {
                                        app.isVerifiedAppLink ->
                                            stringResource(R.string.preferences_open_links_verified_app_link)
                                        app.handlesDomain ->
                                            stringResource(R.string.preferences_open_links_handles_domain)
                                        else -> app.packageName
                                    }
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                RadioButton(selected = isSelected, onClick = {
                                    selectedPackage = app.packageName
                                    selectedAppName = app.appName
                                })
                            }
                        }
                    }

                    if (!showAllApps) {
                        TextButton(onClick = { showAllApps = true }) {
                            Text(stringResource(R.string.preferences_open_links_show_all_apps))
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row {
                if (isEditing) {
                    TextButton(
                        onClick = {
                            DomainAppLinkPreferences.remove(prefs, initialPreference.domain)
                            onRemoved()
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.preferences_open_links_remove),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.preferences_open_links_cancel))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val prefToSave = DomainAppLinkPreference(
                        domain = normalizedDomain,
                        packageName = if (selectedAction == DomainLinkAction.ALWAYS_OPEN_IN_APP) {
                            selectedPackage
                        } else {
                            ""
                        },
                        appName = if (selectedAction == DomainLinkAction.ALWAYS_OPEN_IN_APP) {
                            selectedAppName
                        } else {
                            ""
                        },
                        action = selectedAction,
                    )
                    DomainAppLinkPreferences.save(prefs, prefToSave)
                    onSaved()
                },
            ) {
                Text(stringResource(R.string.preferences_open_links_save))
            }
        },
    )
}

@Composable
private fun ActionRadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
