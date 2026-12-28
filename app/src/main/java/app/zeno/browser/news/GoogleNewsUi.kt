/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.news

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import app.zeno.browser.theme.ZenoMotion
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import org.mozilla.fenix.ext.components
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * First-time personalization (and language/provider/topic editor) dialog for News.
 * Step 1: Multi-select languages (English, Hindi, Marathi, and 10 major Indian languages).
 * Step 2: Multi-select news providers filtered by the selected languages (Google News, Sakal, Lokmat, BBC, etc.).
 * Step 3: Multi-select interests (Technology, Science, Sports, Politics, Business, Entertainment, World News, etc.).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoogleNewsPersonalizationDialog(
    initialSelectedIds: List<String>,
    isFirstTimeSetup: Boolean,
    onContinue: (selectedIds: List<String>) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
    initialSelectedLanguages: List<NewsLanguage> = listOf(NewsLanguage.ENGLISH),
    initialSelectedProviderIds: List<String> = emptyList(),
    onContinueWithLanguages: ((languages: List<NewsLanguage>, selectedIds: List<String>) -> Unit)? = null,
    onCompleteSetup: ((languages: List<NewsLanguage>, providerIds: List<String>, selectedIds: List<String>) -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var step by remember(isFirstTimeSetup) { mutableIntStateOf(if (isFirstTimeSetup) 0 else 2) }
    var selectedLanguages by remember(initialSelectedLanguages) {
        mutableStateOf(initialSelectedLanguages.ifEmpty { listOf(NewsLanguage.ENGLISH) }.toSet())
    }
    var selectedProviderIds by remember(initialSelectedProviderIds, initialSelectedLanguages) {
        val seed =
            if (initialSelectedProviderIds.isNotEmpty()) {
                initialSelectedProviderIds
            } else {
                RegionalNewsSource.defaultSourceIdsForLanguages(
                    initialSelectedLanguages.ifEmpty { listOf(NewsLanguage.ENGLISH) },
                )
            }
        mutableStateOf(seed.toSet())
    }
    var selectedIds by remember(initialSelectedIds) {
        mutableStateOf(initialSelectedIds.toSet())
    }
    val primaryLanguage = remember(selectedLanguages) {
        selectedLanguages.firstOrNull() ?: NewsLanguage.ENGLISH
    }
    val availableProvidersForLangs = remember(selectedLanguages) {
        val langs = selectedLanguages.toList().ifEmpty { listOf(NewsLanguage.ENGLISH) }
        RegionalNewsSource.sourcesForLanguages(langs) +
            langs.flatMap { GoogleNewsRepository.getCustomRegionalSources(context, it) }
    }
    val customInterests =
        remember(initialSelectedIds) {
            initialSelectedIds
                .filter { GoogleNewsTopic.fromIdOrLabel(it) == null }
                .map { GoogleNewsInterest.fromToken(it) }
        }

    Dialog(
        onDismissRequest = {
            if (isFirstTimeSetup) onSkip() else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier =
                Modifier
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.zeno_ic_news_24),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text =
                                when (step) {
                                    0 -> stringResource(R.string.zeno_news_language_setup_title)
                                    1 -> stringResource(R.string.zeno_news_provider_setup_title)
                                    else -> stringResource(R.string.zeno_google_news_setup_title)
                                },
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.zeno_news_step_indicator, step + 1, 3),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                // Minimal 3-step progress bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (i in 0..2) {
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (i <= step) colors.primary else colors.outlineVariant.copy(alpha = 0.4f),
                                    ),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text =
                        when (step) {
                            0 -> stringResource(R.string.zeno_news_language_setup_subtitle)
                            1 -> stringResource(R.string.zeno_news_provider_setup_subtitle)
                            else -> stringResource(R.string.zeno_google_news_setup_subtitle)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )

                Spacer(Modifier.height(14.dp))

                when (step) {
                    0 -> {
                        // Step 1: Language selection
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.zeno_google_news_selected_count, selectedLanguages.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = { selectedLanguages = NewsLanguage.entries.toSet() },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.zeno_google_news_select_all),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                TextButton(
                                    onClick = { selectedLanguages = emptySet() },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.zeno_google_news_clear_all),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 340.dp)
                                    .verticalScroll(rememberScrollState()),
                        ) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                NewsLanguage.entries.forEach { lang ->
                                    val isSelected = selectedLanguages.contains(lang)
                                    val label =
                                        if (lang.nativeName.equals(lang.displayName, ignoreCase = true)) {
                                            lang.displayName
                                        } else {
                                            "${lang.nativeName} · ${lang.displayName}"
                                        }
                                    TopicSelectionChip(
                                        emoji = "🌐",
                                        label = label,
                                        selected = isSelected,
                                        onClick = {
                                            selectedLanguages =
                                                if (isSelected) {
                                                    selectedLanguages - lang
                                                } else {
                                                    selectedLanguages + lang
                                                }
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = if (isFirstTimeSetup) onSkip else onDismiss,
                            ) {
                                Text(
                                    text =
                                        if (isFirstTimeSetup) {
                                            stringResource(R.string.zeno_google_news_skip)
                                        } else {
                                            stringResource(android.R.string.cancel)
                                        },
                                    color = colors.onSurfaceVariant,
                                )
                            }

                            Button(
                                onClick = {
                                    val activeLangs = selectedLanguages.toList().ifEmpty { listOf(NewsLanguage.ENGLISH) }
                                    selectedLanguages = activeLangs.toSet()
                                    val allowedIds =
                                        RegionalNewsSource.sourcesForLanguages(activeLangs).map { it.id }.toSet()
                                    val kept = selectedProviderIds.filter { allowedIds.contains(it) }.toSet()
                                    selectedProviderIds =
                                        kept.ifEmpty {
                                            RegionalNewsSource.defaultSourceIdsForLanguages(activeLangs).toSet()
                                        }
                                    step = 1
                                },
                                shape = CircleShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = colors.primary,
                                        contentColor = colors.onPrimary,
                                    ),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.zeno_news_next),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }

                    1 -> {
                        // Step 2: News provider selection based on selected languages
                        val activeProviderCount =
                            availableProvidersForLangs.count { p ->
                                selectedProviderIds.any { it.equals(p.id, ignoreCase = true) }
                            }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.zeno_google_news_selected_count, activeProviderCount),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        selectedProviderIds = availableProvidersForLangs.map { it.id }.toSet()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.zeno_google_news_select_all),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                TextButton(
                                    onClick = { selectedProviderIds = emptySet() },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.zeno_google_news_clear_all),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 340.dp)
                                    .verticalScroll(rememberScrollState()),
                        ) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                availableProvidersForLangs.forEach { provider ->
                                    val isSelected = selectedProviderIds.any { it.equals(provider.id, ignoreCase = true) }
                                    val displayLabel =
                                        if (provider.nativeName.equals(provider.name, ignoreCase = true)) {
                                            provider.name
                                        } else {
                                            "${provider.nativeName} · ${provider.name}"
                                        }
                                    TopicSelectionChip(
                                        emoji = if (provider.isGoogleNewsAggregator) "🌐" else "📰",
                                        label = displayLabel,
                                        selected = isSelected,
                                        onClick = {
                                            selectedProviderIds =
                                                if (isSelected) {
                                                    selectedProviderIds.filterNot { it.equals(provider.id, ignoreCase = true) }.toSet()
                                                } else {
                                                    selectedProviderIds + provider.id
                                                }
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { step = 0 }) {
                                Text(
                                    text = stringResource(R.string.zeno_news_back),
                                    color = colors.onSurfaceVariant,
                                )
                            }

                            Button(
                                onClick = {
                                    if (selectedProviderIds.isEmpty()) {
                                        val activeLangs = selectedLanguages.toList().ifEmpty { listOf(NewsLanguage.ENGLISH) }
                                        selectedProviderIds = RegionalNewsSource.defaultSourceIdsForLanguages(activeLangs).toSet()
                                    }
                                    step = 2
                                },
                                shape = CircleShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = colors.primary,
                                        contentColor = colors.onPrimary,
                                    ),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.zeno_news_next),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }

                    else -> {
                        // Step 3: Interest selection
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.zeno_google_news_selected_count, selectedIds.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        selectedIds =
                                            GoogleNewsTopic.entries.map { it.id }.toSet() +
                                            customInterests.map { it.id }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.zeno_google_news_select_all),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                TextButton(
                                    onClick = { selectedIds = emptySet() },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.zeno_google_news_clear_all),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 340.dp)
                                    .verticalScroll(rememberScrollState()),
                        ) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GoogleNewsTopic.entries.forEach { topic ->
                                    val isSelected = selectedIds.any { it.equals(topic.id, ignoreCase = true) }
                                    TopicSelectionChip(
                                        emoji = topic.emoji,
                                        label = topic.labelFor(primaryLanguage),
                                        selected = isSelected,
                                        onClick = {
                                            selectedIds =
                                                if (isSelected) {
                                                    selectedIds.filterNot { it.equals(topic.id, ignoreCase = true) }.toSet()
                                                } else {
                                                    selectedIds + topic.id
                                                }
                                        },
                                    )
                                }
                                customInterests.forEach { custom ->
                                    val isSelected = selectedIds.any { it.equals(custom.id, ignoreCase = true) }
                                    TopicSelectionChip(
                                        emoji = custom.emoji,
                                        label = custom.label,
                                        selected = isSelected,
                                        onClick = {
                                            selectedIds =
                                                if (isSelected) {
                                                    selectedIds.filterNot { it.equals(custom.id, ignoreCase = true) }.toSet()
                                                } else {
                                                    selectedIds + custom.id
                                                }
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { step = 1 }) {
                                Text(
                                    text = stringResource(R.string.zeno_news_back),
                                    color = colors.onSurfaceVariant,
                                )
                            }

                            Button(
                                onClick = {
                                    val finalLangs = selectedLanguages.toList().ifEmpty { listOf(NewsLanguage.ENGLISH) }
                                    val finalProviders =
                                        selectedProviderIds
                                            .toList()
                                            .ifEmpty { RegionalNewsSource.defaultSourceIdsForLanguages(finalLangs) }
                                    val finalIds = selectedIds.toList()
                                    when {
                                        onCompleteSetup != null -> onCompleteSetup(finalLangs, finalProviders, finalIds)
                                        onContinueWithLanguages != null -> {
                                            GoogleNewsRepository.saveSelectedProviderIds(context, finalProviders)
                                            onContinueWithLanguages(finalLangs, finalIds)
                                        }
                                        else -> {
                                            GoogleNewsRepository.saveSelectedProviderIds(context, finalProviders)
                                            onContinue(finalIds)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = colors.primary,
                                        contentColor = colors.onPrimary,
                                    ),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text =
                                        if (isFirstTimeSetup) {
                                            stringResource(R.string.zeno_news_finish)
                                        } else {
                                            stringResource(R.string.zeno_space_save)
                                        },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicSelectionChip(
    emoji: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        animationSpec = tween(durationMillis = ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "topicChipBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
        animationSpec = tween(durationMillis = ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "topicChipBorder",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurface,
        animationSpec = tween(durationMillis = ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "topicChipText",
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier =
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = emoji,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = textColor,
            )
            if (selected) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Header, provider switcher, and topic filter bar for the News section on the homepage.
 */
@Composable
fun GoogleNewsFeedHeader(
    activeProvider: NewsProviderInfo,
    availableProviders: List<NewsProviderInfo>,
    selectedInterests: List<GoogleNewsInterest>,
    activeFilterId: String?,
    isRefreshing: Boolean,
    onSelectProvider: (String) -> Unit,
    onSelectFilter: (String?) -> Unit,
    onRefresh: () -> Unit,
    onEditTopics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var showProviderMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.zeno_ic_news_24),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.zeno_google_news_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
                Box {
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
                        modifier =
                            Modifier
                                .clip(CircleShape)
                                .clickable { showProviderMenu = true },
                    ) {
                        Text(
                            text = activeProvider.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showProviderMenu,
                        onDismissRequest = { showProviderMenu = false },
                    ) {
                        availableProviders.forEach { provider ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = provider.name,
                                        fontWeight =
                                            if (provider.id == activeProvider.id) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
                                    )
                                },
                                trailingIcon =
                                    if (provider.id == activeProvider.id) {
                                        {
                                            Icon(
                                                painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                onClick = {
                                    showProviderMenu = false
                                    onSelectProvider(provider.id)
                                },
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.size(36.dp),
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.primary,
                        )
                    } else {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_arrow_clockwise_24),
                            contentDescription = stringResource(R.string.zeno_google_news_refresh),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (activeProvider.supportsPersonalization) {
                    IconButton(
                        onClick = onEditTopics,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                            contentDescription = stringResource(R.string.zeno_google_news_edit_topics),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (activeProvider.supportsPersonalization && selectedInterests.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                item(key = "all") {
                    FeedFilterChip(
                        label = stringResource(R.string.zeno_google_news_for_you),
                        selected = activeFilterId == null,
                        onClick = { onSelectFilter(null) },
                    )
                }
                items(
                    items = selectedInterests.distinctBy { it.id },
                    key = { "interest_${it.id}" },
                ) { interest ->
                    FeedFilterChip(
                        label = "${interest.emoji} ${interest.label}",
                        selected = activeFilterId.equals(interest.id, ignoreCase = true),
                        onClick = { onSelectFilter(interest.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        animationSpec = tween(durationMillis = ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "feedFilterBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = tween(durationMillis = ZenoMotion.CHIP_STATE_MS, easing = ZenoMotion.EaseOutStrong),
        label = "feedFilterFg",
    )
    Surface(
        shape = CircleShape,
        color = bg,
        border =
            BorderStroke(
                width = 1.dp,
                color = if (selected) colors.primary.copy(alpha = 0.7f) else colors.outlineVariant.copy(alpha = 0.4f),
            ),
        modifier =
            Modifier
                .clip(CircleShape)
                .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/**
 * Modern Google Discover / Chrome-inspired news card for a single article.
 * When [featured] is true, displays a large 16:9 hero image above the headline.
 * Handles missing or broken thumbnails gracefully with a themed fallback image.
 */
@Composable
fun GoogleNewsArticleCard(
    article: GoogleNewsArticle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    featured: Boolean = false,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var thumbnail by remember(article.id, article.imageUrl) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(article.id, article.imageUrl, featured) {
        thumbnail =
            runCatching {
                GoogleNewsRepository.loadArticleThumbnail(
                    article = article,
                    context = context,
                    targetSize = if (featured) 720 else 360,
                )
            }.getOrNull()
    }

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.42f)),
        tonalElevation = 1.dp,
    ) {
        if (featured) {
            Column(modifier = Modifier.fillMaxWidth()) {
                NewsThumbnailBox(
                    bitmap = thumbnail,
                    source = article.source,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(16.dp)),
                )
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (article.description.isNotBlank()) {
                        Text(
                            text = article.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    NewsMetaRow(
                        source = article.source,
                        relativeTime = article.relativeTime,
                        topicLabel = article.topicLabel,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NewsMetaRow(
                        source = article.source,
                        relativeTime = article.relativeTime,
                        topicLabel = null,
                    )
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = colors.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (article.description.isNotBlank()) {
                        Text(
                            text = article.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainer,
                    ) {
                        Text(
                            text = article.topicLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }

                NewsThumbnailBox(
                    bitmap = thumbnail,
                    source = article.source,
                    modifier =
                        Modifier
                            .width(104.dp)
                            .height(88.dp)
                            .clip(RoundedCornerShape(14.dp)),
                )
            }
        }
    }
}

@Composable
private fun NewsMetaRow(
    source: String,
    relativeTime: String,
    topicLabel: String?,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = source,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (relativeTime.isNotBlank()) {
            Text(
                text = "·",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = relativeTime,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (topicLabel != null) {
            Spacer(Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = colors.surfaceContainer,
            ) {
                Text(
                    text = topicLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun NewsThumbnailBox(
    bitmap: Bitmap?,
    source: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(modifier = modifier) {
        Crossfade(
            targetState = bitmap,
            animationSpec = tween(durationMillis = ZenoMotion.ITEM_ENTER_MS, easing = ZenoMotion.FadeRevealEasing),
            label = "newsThumbnail",
        ) { bmp ->
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = source,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors =
                                        listOf(
                                            colors.primaryContainer.copy(alpha = 0.55f),
                                            colors.surfaceContainerHighest,
                                        ),
                                ),
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.zeno_ic_news_24),
                        contentDescription = null,
                        tint = colors.primary.copy(alpha = 0.65f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun GoogleNewsLoadingCard(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = colors.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.zeno_google_news_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun GoogleNewsErrorCard(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.zeno_google_news_error_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.zeno_google_news_error_body),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            OutlinedButton(
                onClick = onRetry,
                shape = CircleShape,
            ) {
                Text(stringResource(R.string.zeno_google_news_retry))
            }
        }
    }
}

@Composable
fun GoogleNewsEmptyCard(
    onEditTopics: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.zeno_google_news_empty_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.zeno_google_news_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onEditTopics,
                    shape = CircleShape,
                ) {
                    Text(stringResource(R.string.zeno_google_news_edit_topics))
                }
                TextButton(
                    onClick = onRetry,
                    shape = CircleShape,
                ) {
                    Text(stringResource(R.string.zeno_google_news_retry))
                }
            }
        }
    }
}

/**
 * Dedicated full-screen in-app News screen inspired by Google Discover and modern newspaper apps.
 * Opens within the browser without creating a new tab, supports Marathi/Hindi/English/regional
 * languages, defaults Marathi to Sakal and Lokmat, and loads real headlines and article thumbnails.
 */
@Composable
fun ZenoNewsScreen(
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val settings = remember(context) { context.components.settings }
    val colors = MaterialTheme.colorScheme

    var selectedLanguages by remember { mutableStateOf(GoogleNewsRepository.getSelectedLanguages(context)) }
    val language = selectedLanguages.firstOrNull() ?: NewsLanguage.ENGLISH
    var customRegionalSources by remember(selectedLanguages) {
        mutableStateOf(
            selectedLanguages.flatMap { GoogleNewsRepository.getCustomRegionalSources(context, it) },
        )
    }
    var enabledSourceIds by remember(selectedLanguages) {
        mutableStateOf(GoogleNewsRepository.getSelectedProviderIds(context, selectedLanguages))
    }
    var activeProviderId by remember { mutableStateOf(NewsProviderRegistry.getActiveProviderId(context)) }
    var selectedTopicIds by remember { mutableStateOf(GoogleNewsRepository.getSelectedTopicIds(context)) }
    var activeFilterId by remember { mutableStateOf<String?>(null) }
    var feedState by remember { mutableStateOf<GoogleNewsFeedState>(GoogleNewsFeedState.Loading) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var forceRefresh by remember { mutableStateOf(false) }

    var showLanguageMenu by remember { mutableStateOf(false) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var showTopicsDialog by remember { mutableStateOf(false) }
    var showFirstTimeSetup by remember { mutableStateOf(!settings.zenoGoogleNewsSetupCompleted) }

    val availableRegionalSources = remember(selectedLanguages, customRegionalSources) {
        RegionalNewsSource.sourcesForLanguages(selectedLanguages) + customRegionalSources
    }
    val activeProvider = remember(activeProviderId) { NewsProviderRegistry.adapterFor(context, activeProviderId) }
    val interests =
        remember(selectedTopicIds, language) {
            if (selectedTopicIds.isNotEmpty()) {
                selectedTopicIds.map { GoogleNewsInterest.fromToken(it, language) }.distinctBy { it.id }
            } else {
                GoogleNewsTopic.entries.take(8).map {
                    GoogleNewsInterest(it.id, it.emoji, it.labelFor(language), it.feedUrlFor(language), false)
                }
            }
        }

    val allStoriesLabel =
        when (language) {
            NewsLanguage.MARATHI -> stringResource(R.string.zeno_news_all_stories_mr)
            NewsLanguage.HINDI -> stringResource(R.string.zeno_news_all_stories_hi)
            else -> stringResource(R.string.zeno_news_all_stories)
        }

    // Automatic periodic background refresh every 5 minutes while screen is open
    LaunchedEffect(Unit) {
        while (true) {
            delay(5 * 60 * 1000L)
            if (!showFirstTimeSetup) {
                forceRefresh = true
                refreshTrigger++
            }
        }
    }

    LaunchedEffect(activeProviderId, selectedLanguages, enabledSourceIds, customRegionalSources, selectedTopicIds, activeFilterId, refreshTrigger) {
        val shouldForce = forceRefresh
        forceRefresh = false
        feedState = GoogleNewsFeedState.Loading
        val result =
            GoogleNewsRepository.fetchFeed(
                adapter = activeProvider,
                selectedTopicIds = selectedTopicIds,
                filterTopicId = activeFilterId,
                forceRefresh = shouldForce,
                language = language,
                languages = selectedLanguages,
                enabledRegionalSourceIds = enabledSourceIds,
                customRegionalSources = customRegionalSources,
            )
        feedState =
            result.fold(
                onSuccess = { articles -> GoogleNewsFeedState.Success(articles = articles) },
                onFailure = { err -> GoogleNewsFeedState.Error(err.message) },
            )
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.surface),
    ) {
        // Top navigation bar: Back, Title, Language selector, Refresh, Customize
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                    contentDescription = stringResource(R.string.zeno_news_back_to_home),
                    tint = colors.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.zeno_google_news_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Box {
                Surface(
                    shape = CircleShape,
                    color = colors.primaryContainer.copy(alpha = 0.75f),
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable { showLanguageMenu = true },
                ) {
                    Text(
                        text =
                            if (selectedLanguages.size > 1) {
                                "${language.nativeName} +${selectedLanguages.size - 1}"
                            } else {
                                language.nativeName
                            },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                DropdownMenu(
                    expanded = showLanguageMenu,
                    onDismissRequest = { showLanguageMenu = false },
                ) {
                    NewsLanguage.entries.forEach { lang ->
                        val selected = selectedLanguages.contains(lang)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${if (selected) "✓ " else ""}${lang.nativeName} · ${lang.displayName}",
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                val updated =
                                    if (selected && selectedLanguages.size > 1) {
                                        selectedLanguages.filterNot { it == lang }
                                    } else if (selected) {
                                        selectedLanguages
                                    } else {
                                        selectedLanguages + lang
                                    }
                                GoogleNewsRepository.saveSelectedLanguages(context, updated)
                                selectedLanguages = updated
                                customRegionalSources = updated.flatMap { GoogleNewsRepository.getCustomRegionalSources(context, it) }
                                enabledSourceIds = GoogleNewsRepository.getSelectedProviderIds(context, updated)
                                activeProviderId = BuiltInNewsProvider.NEWS.id
                                NewsProviderRegistry.setActiveProviderId(context, activeProviderId)
                                activeFilterId = null
                                forceRefresh = true
                                refreshTrigger++
                            },
                        )
                    }
                }
            }
            IconButton(
                onClick = {
                    forceRefresh = true
                    refreshTrigger++
                },
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_arrow_clockwise_24),
                    contentDescription = stringResource(R.string.zeno_google_news_refresh),
                    tint = colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = { showTopicsDialog = true }) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                    contentDescription = stringResource(R.string.zeno_google_news_edit_topics),
                    tint = colors.onSurfaceVariant,
                )
            }
        }

        // Newspaper source pill strip when regional sources are available (e.g. Marathi: Sakal & Lokmat)
        if (availableRegionalSources.isNotEmpty()) {
            val activeSourceNames =
                availableRegionalSources
                    .filter { src -> enabledSourceIds.any { it.equals(src.id, ignoreCase = true) } }
                    .map { "${it.nativeName} (${it.name})" }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable { showSourcesDialog = true },
                ) {
                    Text(
                        text = "📰 ${activeSourceNames.joinToString(" · ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        // Horizontal category chip bar
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "cat_all") {
                val selected = activeFilterId == null
                Surface(
                    shape = CircleShape,
                    color = if (selected) colors.primary else colors.surfaceContainerHigh,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable { activeFilterId = null },
                ) {
                    Text(
                        text = allStoriesLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            items(interests, key = { "cat_${it.id}" }) { interest ->
                val selected = activeFilterId.equals(interest.id, ignoreCase = true)
                Surface(
                    shape = CircleShape,
                    color = if (selected) colors.primary else colors.surfaceContainerHigh,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable { activeFilterId = interest.id },
                ) {
                    Text(
                        text = "${interest.emoji} ${interest.label}",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Main Discover-style article feed
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (val feed = feedState) {
                GoogleNewsFeedState.Idle,
                GoogleNewsFeedState.Loading,
                -> {
                    item(key = "loading") {
                        GoogleNewsLoadingCard(modifier = Modifier.widthIn(max = 600.dp))
                    }
                }
                is GoogleNewsFeedState.Error -> {
                    item(key = "error") {
                        GoogleNewsErrorCard(
                            onRetry = {
                                forceRefresh = true
                                refreshTrigger++
                            },
                            modifier = Modifier.widthIn(max = 600.dp),
                        )
                    }
                }
                is GoogleNewsFeedState.Success -> {
                    if (feed.isEmpty) {
                        item(key = "empty") {
                            GoogleNewsEmptyCard(
                                onEditTopics = { showTopicsDialog = true },
                                onRetry = {
                                    forceRefresh = true
                                    refreshTrigger++
                                },
                                modifier = Modifier.widthIn(max = 600.dp),
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = feed.articles,
                            key = { _, article -> "screen_news_${article.id}" },
                        ) { index, article ->
                            GoogleNewsArticleCard(
                                article = article,
                                featured = index == 0 || index % 4 == 0,
                                onClick = { onOpenArticle(article.link) },
                                modifier = Modifier.widthIn(max = 600.dp),
                            )
                        }
                        item(key = "bottom_spacer") {
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }

    if (showFirstTimeSetup) {
        GoogleNewsPersonalizationDialog(
            initialSelectedIds = selectedTopicIds,
            initialSelectedLanguages = selectedLanguages,
            initialSelectedProviderIds = enabledSourceIds,
            isFirstTimeSetup = true,
            onContinue = { selected ->
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                settings.zenoGoogleNewsSetupCompleted = true
                selectedTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                activeFilterId = null
                forceRefresh = true
                refreshTrigger++
                showFirstTimeSetup = false
            },
            onCompleteSetup = { languages, providerIds, selected ->
                GoogleNewsRepository.saveSelectedLanguages(context, languages)
                GoogleNewsRepository.saveSelectedProviderIds(context, providerIds)
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                settings.zenoGoogleNewsSetupCompleted = true
                selectedLanguages = GoogleNewsRepository.getSelectedLanguages(context)
                customRegionalSources = selectedLanguages.flatMap { GoogleNewsRepository.getCustomRegionalSources(context, it) }
                enabledSourceIds = GoogleNewsRepository.getSelectedProviderIds(context, selectedLanguages)
                selectedTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                activeProviderId = BuiltInNewsProvider.NEWS.id
                NewsProviderRegistry.setActiveProviderId(context, activeProviderId)
                activeFilterId = null
                forceRefresh = true
                refreshTrigger++
                showFirstTimeSetup = false
            },
            onSkip = {
                settings.zenoGoogleNewsSetupCompleted = true
                showFirstTimeSetup = false
            },
            onDismiss = {
                settings.zenoGoogleNewsSetupCompleted = true
                showFirstTimeSetup = false
            },
        )
    }

    if (showTopicsDialog) {
        GoogleNewsPersonalizationDialog(
            initialSelectedIds = selectedTopicIds,
            initialSelectedLanguages = selectedLanguages,
            initialSelectedProviderIds = enabledSourceIds,
            isFirstTimeSetup = false,
            onContinue = { selected ->
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                selectedTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                if (activeFilterId != null && selectedTopicIds.none { it.equals(activeFilterId, ignoreCase = true) }) {
                    activeFilterId = null
                }
                forceRefresh = true
                refreshTrigger++
                showTopicsDialog = false
            },
            onCompleteSetup = { languages, providerIds, selected ->
                GoogleNewsRepository.saveSelectedLanguages(context, languages)
                GoogleNewsRepository.saveSelectedProviderIds(context, providerIds)
                GoogleNewsRepository.saveSelectedTopicIds(context, selected)
                selectedLanguages = GoogleNewsRepository.getSelectedLanguages(context)
                customRegionalSources = selectedLanguages.flatMap { GoogleNewsRepository.getCustomRegionalSources(context, it) }
                enabledSourceIds = GoogleNewsRepository.getSelectedProviderIds(context, selectedLanguages)
                selectedTopicIds = GoogleNewsRepository.getSelectedTopicIds(context)
                activeProviderId = BuiltInNewsProvider.NEWS.id
                NewsProviderRegistry.setActiveProviderId(context, activeProviderId)
                if (activeFilterId != null && selectedTopicIds.none { it.equals(activeFilterId, ignoreCase = true) }) {
                    activeFilterId = null
                }
                forceRefresh = true
                refreshTrigger++
                showTopicsDialog = false
            },
            onSkip = { showTopicsDialog = false },
            onDismiss = { showTopicsDialog = false },
        )
    }

    if (showSourcesDialog && availableRegionalSources.isNotEmpty()) {
        RegionalSourcesPickerDialog(
            sources = availableRegionalSources,
            initialSelectedIds = enabledSourceIds,
            onAddSource = { name, domain ->
                val targetLang = selectedLanguages.firstOrNull() ?: NewsLanguage.ENGLISH
                val added = GoogleNewsRepository.addCustomRegionalSource(context, targetLang, name, domain)
                if (added != null) {
                    customRegionalSources = selectedLanguages.flatMap { GoogleNewsRepository.getCustomRegionalSources(context, it) }
                    enabledSourceIds = (enabledSourceIds + added.id).distinct()
                    GoogleNewsRepository.saveSelectedProviderIds(context, enabledSourceIds)
                    true
                } else {
                    false
                }
            },
            onRemoveCustomSource = { sourceId ->
                val targetLang = selectedLanguages.firstOrNull() ?: NewsLanguage.ENGLISH
                GoogleNewsRepository.removeCustomRegionalSource(context, targetLang, sourceId)
                customRegionalSources = selectedLanguages.flatMap { GoogleNewsRepository.getCustomRegionalSources(context, it) }
                enabledSourceIds = enabledSourceIds.filterNot { it.equals(sourceId, ignoreCase = true) }
                    .ifEmpty { RegionalNewsSource.defaultSourceIdsForLanguages(selectedLanguages) }
                GoogleNewsRepository.saveSelectedProviderIds(context, enabledSourceIds)
            },
            onSave = { selected ->
                val finalIds =
                    if (selected.isEmpty()) {
                        RegionalNewsSource.defaultSourceIdsForLanguages(selectedLanguages)
                    } else {
                        selected
                    }
                GoogleNewsRepository.saveSelectedProviderIds(context, finalIds)
                enabledSourceIds = finalIds
                showSourcesDialog = false
                forceRefresh = true
                refreshTrigger++
            },
            onDismiss = { showSourcesDialog = false },
        )
    }
}

@Composable
private fun RegionalSourcesPickerDialog(
    sources: List<RegionalNewsSource>,
    initialSelectedIds: List<String>,
    onAddSource: (name: String, domain: String) -> Boolean,
    onRemoveCustomSource: (sourceId: String) -> Unit,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var selectedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds.toSet()) }
    var newName by remember { mutableStateOf("") }
    var newDomain by remember { mutableStateOf("") }
    var domainError by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.zeno_news_sources_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                ) {
                    sources.forEach { src ->
                        val checked = selectedIds.any { it.equals(src.id, ignoreCase = true) }
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedIds =
                                            if (checked) {
                                                selectedIds.filterNot { it.equals(src.id, ignoreCase = true) }.toSet()
                                            } else {
                                                selectedIds + src.id
                                            }
                                    }
                                    .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedIds =
                                        if (isChecked) {
                                            selectedIds + src.id
                                        } else {
                                            selectedIds.filterNot { it.equals(src.id, ignoreCase = true) }.toSet()
                                        }
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text =
                                        if (src.nativeName.equals(src.name, ignoreCase = true)) {
                                            src.name
                                        } else {
                                            "${src.nativeName} (${src.name})"
                                        },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface,
                                )
                                Text(
                                    text = src.siteDomain,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            if (src.isCustom) {
                                IconButton(
                                    onClick = {
                                        selectedIds = selectedIds.filterNot { it.equals(src.id, ignoreCase = true) }.toSet()
                                        onRemoveCustomSource(src.id)
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(iconsR.drawable.mozac_ic_cross_24),
                                        contentDescription = stringResource(R.string.zeno_news_source_remove),
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text(stringResource(R.string.zeno_news_source_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newDomain,
                        onValueChange = {
                            newDomain = it
                            domainError = false
                        },
                        isError = domainError,
                        placeholder = { Text(stringResource(R.string.zeno_news_source_domain_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val ok = onAddSource(newName, newDomain)
                            if (ok) {
                                newName = ""
                                newDomain = ""
                                domainError = false
                            } else {
                                domainError = true
                            }
                        },
                    ) {
                        Text(stringResource(R.string.zeno_google_news_add_custom_action))
                    }
                }
                if (domainError) {
                    Text(
                        text = stringResource(R.string.zeno_news_source_invalid_domain),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onSave(selectedIds.toList()) }) {
                        Text(stringResource(R.string.zeno_space_save))
                    }
                }
            }
        }
    }
}
