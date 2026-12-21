/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.news

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * First-time personalization (and topic editor) dialog for Google News.
 * Displays all 12 curated topics with Select All / Clear All, Continue, and Skip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoogleNewsPersonalizationDialog(
    initialSelectedIds: List<String>,
    isFirstTimeSetup: Boolean,
    onContinue: (selectedIds: List<String>) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var selectedIds by remember(initialSelectedIds) {
        mutableStateOf(initialSelectedIds.toSet())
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
                            text = stringResource(R.string.zeno_google_news_setup_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.zeno_google_news_setup_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )

                Spacer(Modifier.height(14.dp))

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
                            .heightIn(max = 360.dp)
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
                                label = topic.label,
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
                        onClick = { onContinue(selectedIds.toList()) },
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
                                    stringResource(R.string.zeno_google_news_continue)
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
        animationSpec = tween(durationMillis = 180),
        label = "topicChipBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
        animationSpec = tween(durationMillis = 180),
        label = "topicChipBorder",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurface,
        animationSpec = tween(durationMillis = 180),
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
                    items = selectedInterests,
                    key = { it.id },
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
        animationSpec = tween(160),
        label = "feedFilterBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = tween(160),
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
        val resolvedUrl = GoogleNewsRepository.resolveArticleImageUrl(article, context)
        if (resolvedUrl != null) {
            thumbnail =
                GoogleNewsRepository.loadThumbnail(
                    imageUrl = resolvedUrl,
                    context = context,
                    targetSize = if (featured) 720 else 360,
                )
        }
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
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            .width(96.dp)
                            .height(84.dp)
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
            animationSpec = tween(durationMillis = 220),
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
