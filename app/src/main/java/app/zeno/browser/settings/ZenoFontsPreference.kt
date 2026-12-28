/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import app.zeno.browser.theme.ZenoMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceViewHolder
import app.zeno.browser.ZenoSerifFeature
import app.zeno.browser.theme.CustomFontEntry
import app.zeno.browser.theme.FontImportValidationResult
import app.zeno.browser.theme.ValidatedFontCandidate
import app.zeno.browser.theme.ZenoBrowserFont
import app.zeno.browser.theme.ZenoBrowserFonts
import app.zeno.browser.theme.ZenoCustomFontStorage
import app.zeno.browser.theme.ZenoFontScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme

private val FONT_MIME_TYPES =
    arrayOf(
        "font/ttf",
        "font/otf",
        "application/x-font-ttf",
        "application/x-font-opentype",
        "application/font-sfnt",
        "application/octet-stream",
    )

private data class PendingFontPreview(
    val scope: ZenoFontScope,
    val candidate: ValidatedFontCandidate,
    val replaceEntry: CustomFontEntry?,
)

private data class PendingDeleteDialog(
    val scope: ZenoFontScope,
    val entry: CustomFontEntry,
    val isCurrentlyInUse: Boolean,
)

/** Installs the browser fonts picker inside Zeno Settings → Fonts. */
object ZenoFontsPreferences {
    private const val PREF_KEY = "zeno_fonts_picker"

    fun install(
        context: Context,
        screen: PreferenceGroup,
    ) {
        screen.removeAll()
        screen.addPreference(
            ZenoFontsPickerPreference(context).apply {
                key = PREF_KEY
                isSelectable = false
                isPersistent = false
            },
        )
    }
}

private class ZenoFontsPickerPreference(context: Context) : Preference(context) {
    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val container = holder.itemView as? ViewGroup ?: return
        val existing = container.findViewWithTag<ComposeView>("zeno_fonts_picker_compose")
        val composeView =
            existing ?: ComposeView(context).apply {
                tag = "zeno_fonts_picker_compose"
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                container.removeAllViews()
                container.setPadding(0, 0, 0, 0)
                container.addView(
                    this,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        composeView.setContent {
            FirefoxTheme {
                ZenoFontsPickerScreen()
            }
        }
    }
}

@Composable
private fun ZenoFontsPickerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(context) { ZenoBrowserFonts.ensureLoaded(context) }

    val appFontKey by ZenoBrowserFonts.selectedFontKey.collectAsState()
    val browsingFontKey by ZenoBrowserFonts.selectedBrowsingFontKey.collectAsState()
    val customAppFonts by ZenoBrowserFonts.customAppFonts.collectAsState()
    val customBrowsingFonts by ZenoBrowserFonts.customBrowsingFonts.collectAsState()

    var appExpanded by rememberSaveable { mutableStateOf(false) }
    var browsingExpanded by rememberSaveable { mutableStateOf(false) }

    var pendingPickerScope by remember { mutableStateOf<ZenoFontScope?>(null) }
    var pendingReplaceEntry by remember { mutableStateOf<CustomFontEntry?>(null) }
    var pendingPreview by remember { mutableStateOf<PendingFontPreview?>(null) }
    var pendingDelete by remember { mutableStateOf<PendingDeleteDialog?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            ZenoCustomFontStorage.discardCandidate(pendingPreview?.candidate)
        }
    }

    val fontPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val targetScope = pendingPickerScope
            val replaceTarget = pendingReplaceEntry
            pendingPickerScope = null
            pendingReplaceEntry = null
            if (uri == null || targetScope == null) return@rememberLauncherForActivityResult

            scope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        ZenoCustomFontStorage.validateFromUri(
                            context = context,
                            uri = uri,
                            scope = targetScope,
                            excludingId = replaceTarget?.id,
                        )
                    }
                when (result) {
                    is FontImportValidationResult.Success -> {
                        ZenoCustomFontStorage.discardCandidate(pendingPreview?.candidate)
                        pendingPreview =
                            PendingFontPreview(
                                scope = targetScope,
                                candidate = result.candidate,
                                replaceEntry = replaceTarget,
                            )
                    }
                    is FontImportValidationResult.Error -> {
                        Toast.makeText(context, context.getString(result.messageRes), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

    fun launchPicker(fontScope: ZenoFontScope, replaceEntry: CustomFontEntry? = null) {
        pendingPickerScope = fontScope
        pendingReplaceEntry = replaceEntry
        fontPickerLauncher.launch(FONT_MIME_TYPES)
    }

    val colors = MaterialTheme.colorScheme

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.zeno_fonts_picker_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        ExpandableFontFolderCard(
            title = stringResource(R.string.zeno_fonts_section_app),
            subtitle = stringResource(R.string.zeno_fonts_section_app_desc),
            selectedDisplayName = ZenoBrowserFonts.displayName(context, appFontKey),
            selectedFontKey = appFontKey,
            expanded = appExpanded,
            onToggleExpand = { appExpanded = !appExpanded },
            fonts = ZenoBrowserFonts.all,
            customFonts = customAppFonts,
            onSelectFont = { key ->
                ZenoBrowserFonts.selectFont(context, key)
            },
            onAddCustomFont = { launchPicker(ZenoFontScope.APP) },
            onReplaceCustomFont = { entry -> launchPicker(ZenoFontScope.APP, entry) },
            onDeleteCustomFont = { entry ->
                pendingDelete =
                    PendingDeleteDialog(
                        scope = ZenoFontScope.APP,
                        entry = entry,
                        isCurrentlyInUse = appFontKey == entry.key,
                    )
            },
        )

        ExpandableFontFolderCard(
            title = stringResource(R.string.zeno_fonts_section_browsing),
            subtitle = stringResource(R.string.zeno_fonts_section_browsing_desc),
            selectedDisplayName = ZenoBrowserFonts.displayName(context, browsingFontKey),
            selectedFontKey = browsingFontKey,
            expanded = browsingExpanded,
            onToggleExpand = { browsingExpanded = !browsingExpanded },
            fonts = ZenoBrowserFonts.all,
            customFonts = customBrowsingFonts,
            onSelectFont = { key ->
                ZenoBrowserFonts.selectBrowsingFont(context, key)
                ZenoSerifFeature.setFont(context, key)
            },
            onAddCustomFont = { launchPicker(ZenoFontScope.BROWSING) },
            onReplaceCustomFont = { entry -> launchPicker(ZenoFontScope.BROWSING, entry) },
            onDeleteCustomFont = { entry ->
                pendingDelete =
                    PendingDeleteDialog(
                        scope = ZenoFontScope.BROWSING,
                        entry = entry,
                        isCurrentlyInUse = browsingFontKey == entry.key,
                    )
            },
        )

        Spacer(Modifier.height(16.dp))
    }

    pendingPreview?.let { preview ->
        CustomFontPreviewDialog(
            preview = preview,
            onDismiss = {
                ZenoCustomFontStorage.discardCandidate(preview.candidate)
                pendingPreview = null
            },
            onConfirm = { customName ->
                val isReplacing = preview.replaceEntry != null
                scope.launch {
                    val saved =
                        withContext(Dispatchers.IO) {
                            ZenoBrowserFonts.saveCustomFont(
                                context = context,
                                scope = preview.scope,
                                candidate = preview.candidate,
                                customName = customName,
                                replaceEntryId = preview.replaceEntry?.id,
                                applyImmediately = !isReplacing ||
                                    (preview.scope == ZenoFontScope.APP && appFontKey == preview.replaceEntry.key) ||
                                    (preview.scope == ZenoFontScope.BROWSING && browsingFontKey == preview.replaceEntry.key),
                            )
                        }
                    if (preview.scope == ZenoFontScope.BROWSING) {
                        val activeBrowsing = ZenoBrowserFonts.selectedBrowsingFontKey.value
                        if (activeBrowsing == saved.key) {
                            ZenoSerifFeature.setFont(context, saved.key)
                        }
                    }
                    Toast.makeText(
                        context,
                        context.getString(R.string.zeno_custom_font_saved, saved.name),
                        Toast.LENGTH_SHORT,
                    ).show()
                    pendingPreview = null
                }
            },
        )
    }

    pendingDelete?.let { dialog ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(text = stringResource(R.string.zeno_custom_font_delete_title)) },
            text = {
                Text(
                    text =
                        if (dialog.isCurrentlyInUse) {
                            stringResource(R.string.zeno_custom_font_delete_in_use_msg, dialog.entry.name)
                        } else {
                            stringResource(R.string.zeno_custom_font_delete_msg, dialog.entry.name)
                        },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val resetActive =
                            ZenoBrowserFonts.deleteCustomFont(
                                context = context,
                                scope = dialog.scope,
                                entry = dialog.entry,
                            )
                        if (dialog.scope == ZenoFontScope.BROWSING && resetActive) {
                            ZenoSerifFeature.setFont(context, ZenoBrowserFonts.DEFAULT_FONT_KEY)
                        }
                        pendingDelete = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.zeno_custom_font_delete_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun ExpandableFontFolderCard(
    title: String,
    subtitle: String,
    selectedDisplayName: String,
    selectedFontKey: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    fonts: List<ZenoBrowserFont>,
    customFonts: List<CustomFontEntry>,
    onSelectFont: (String) -> Unit,
    onAddCustomFont: () -> Unit,
    onReplaceCustomFont: (CustomFontEntry) -> Unit,
    onDeleteCustomFont: (CustomFontEntry) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(ZenoMotion.CHEVRON_ROTATE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "font_section_chevron",
    )

    Surface(
        shape = shape,
        color = colors.surfaceContainerLow,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(
                    width = 1.dp,
                    color = if (expanded) colors.primary.copy(alpha = 0.6f) else colors.outlineVariant.copy(alpha = 0.7f),
                    shape = shape,
                ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onToggleExpand)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = selectedDisplayName,
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = ZenoBrowserFonts.uiFontFamily(selectedFontKey),
                                fontWeight = FontWeight.Medium,
                            ),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                }

                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_chevron_down_24),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier =
                        Modifier
                            .size(22.dp)
                            .rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter =
                    expandVertically(tween(ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.EaseOutStrong)) +
                        fadeIn(tween(ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.FadeRevealEasing)),
                exit =
                    shrinkVertically(tween(ZenoMotion.DISMISS_MS, easing = ZenoMotion.ExpandEasing)) +
                        fadeOut(tween(ZenoMotion.POPUP_EXIT_MS, easing = ZenoMotion.ExpandEasing)),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(
                        color = colors.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    fonts.forEach { font ->
                        FontPreviewCard(
                            font = font,
                            isSelected = font.key == selectedFontKey,
                            onClick = { onSelectFont(font.key) },
                        )
                    }
                    customFonts.forEach { entry ->
                        CustomFontPreviewCard(
                            entry = entry,
                            isSelected = entry.key == selectedFontKey,
                            onClick = { onSelectFont(entry.key) },
                            onReplace = { onReplaceCustomFont(entry) },
                            onDelete = { onDeleteCustomFont(entry) },
                        )
                    }
                    AddCustomFontCard(onClick = onAddCustomFont)
                }
            }
        }
    }
}

@Composable
private fun CustomFontPreviewCard(
    entry: CustomFontEntry,
    isSelected: Boolean,
    onClick: () -> Unit,
    onReplace: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val family = remember(entry.key, entry.sha256) {
        ZenoBrowserFonts.warmCustomFontFamily(context, entry)
    }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val formatLabel = if (entry.format == "opentype") "OTF" else "TTF"

    Surface(
        shape = shape,
        color = colors.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f),
                    shape = shape,
                )
                .clickable(role = Role.RadioButton, onClick = onClick)
                .semantics { selected = isSelected },
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.name,
                    style =
                        MaterialTheme.typography.titleMedium.copy(
                            fontFamily = family,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Aa Bb Cc — ${entry.name}",
                    style =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = family,
                        ),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.zeno_custom_font_imported_desc, formatLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                )
            }

            IconButton(
                onClick = onReplace,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                    contentDescription = stringResource(R.string.zeno_custom_font_replace_action),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_delete_24),
                    contentDescription = stringResource(R.string.zeno_custom_font_delete_action),
                    tint = colors.error.copy(alpha = 0.9f),
                    modifier = Modifier.size(18.dp),
                )
            }

            if (isSelected) {
                Box(
                    modifier =
                        Modifier
                            .padding(end = 6.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AddCustomFontCard(
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)

    Surface(
        shape = shape,
        color = colors.surfaceContainerLow,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(
                    width = 1.dp,
                    color = colors.primary.copy(alpha = 0.5f),
                    shape = shape,
                )
                .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.zeno_custom_font_add),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                )
                Text(
                    text = stringResource(R.string.zeno_custom_font_add_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CustomFontPreviewDialog(
    preview: PendingFontPreview,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var fontName by remember(preview.candidate.sha256) {
        mutableStateOf(preview.replaceEntry?.name ?: preview.candidate.suggestedName)
    }
    val family: FontFamily = preview.candidate.fontFamily
    val colors = MaterialTheme.colorScheme
    val isReplace = preview.replaceEntry != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                    stringResource(
                        if (isReplace) R.string.zeno_custom_font_replace_title
                        else R.string.zeno_custom_font_preview_title,
                    ),
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.zeno_custom_font_preview_headline),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = family),
                            color = colors.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.zeno_custom_font_preview_alphabet),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = family),
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.zeno_custom_font_preview_body),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = family),
                            color = colors.onSurfaceVariant.copy(alpha = 0.9f),
                        )
                    }
                }

                OutlinedTextField(
                    value = fontName,
                    onValueChange = { fontName = it },
                    label = { Text(stringResource(R.string.zeno_custom_font_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(fontName) }) {
                Text(
                    text =
                        stringResource(
                            if (isReplace) R.string.zeno_custom_font_replace_action
                            else R.string.zeno_custom_font_save_apply,
                        ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun FontPreviewCard(
    font: ZenoBrowserFont,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val uiFamily = ZenoBrowserFonts.uiFontFamily(font.key)
    val readingFamily = ZenoBrowserFonts.readingFontFamily(font.key)

    Surface(
        shape = shape,
        color = colors.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f),
                    shape = shape,
                )
                .clickable(role = Role.RadioButton, onClick = onClick)
                .semantics { selected = isSelected },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(font.nameRes),
                    style =
                        MaterialTheme.typography.titleMedium.copy(
                            fontFamily = uiFamily,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = font.sampleText,
                    style =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = readingFamily,
                        ),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(font.descriptionRes),
                    style =
                        MaterialTheme.typography.bodySmall.copy(
                            fontFamily = readingFamily,
                        ),
                    color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                )
            }

            if (isSelected) {
                Box(
                    modifier =
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}
