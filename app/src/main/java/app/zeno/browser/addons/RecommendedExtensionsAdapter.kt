/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.addons

import android.graphics.Bitmap
import android.view.ViewGroup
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.recyclerview.widget.RecyclerView
import app.zeno.browser.ExtensionCompatibility
import app.zeno.browser.RecommendedExtensionEntry
import app.zeno.browser.ZenoRecommendedExtensions
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme

private val REC_CARD_OUTER_RADIUS = 16.dp
private val REC_CARD_INNER_RADIUS = 4.dp
private val REC_CARD_GAP = 2.dp

private fun recommendedCardShape(
    index: Int,
    count: Int,
): Shape =
    when {
        count <= 1 -> RoundedCornerShape(REC_CARD_OUTER_RADIUS)
        index == 0 ->
            RoundedCornerShape(
                topStart = REC_CARD_OUTER_RADIUS,
                topEnd = REC_CARD_OUTER_RADIUS,
                bottomStart = REC_CARD_INNER_RADIUS,
                bottomEnd = REC_CARD_INNER_RADIUS,
            )
        index == count - 1 ->
            RoundedCornerShape(
                topStart = REC_CARD_INNER_RADIUS,
                topEnd = REC_CARD_INNER_RADIUS,
                bottomStart = REC_CARD_OUTER_RADIUS,
                bottomEnd = REC_CARD_OUTER_RADIUS,
            )
        else -> RoundedCornerShape(REC_CARD_INNER_RADIUS)
    }

/**
 * Single-item [RecyclerView.Adapter] rendering the **YouTube & Video Experience** recommended
 * extensions category inside [org.mozilla.fenix.addons.AddonsManagementFragment] while preserving
 * all existing add-on rows and functionality.
 */
class RecommendedExtensionsAdapter(
    private val onViewExtensionClicked: (entry: RecommendedExtensionEntry) -> Unit,
    private val onInstallExtensionClicked: (entry: RecommendedExtensionEntry) -> Unit,
) : RecyclerView.Adapter<RecommendedExtensionsAdapter.ViewHolder>() {

    private var entries: List<RecommendedExtensionEntry> = emptyList()
    private var installedIds: Set<String> = emptySet()
    private var installingId: String? = null

    fun submitState(
        entries: List<RecommendedExtensionEntry>,
        installedIds: Set<String>,
        installingId: String? = null,
    ) {
        val wasVisible = this.entries.isNotEmpty()
        this.entries = entries
        this.installedIds = installedIds
        this.installingId = installingId
        val isVisible = entries.isNotEmpty()
        when {
            !wasVisible && isVisible -> notifyItemInserted(0)
            wasVisible && !isVisible -> notifyItemRemoved(0)
            isVisible -> notifyItemChanged(0)
        }
    }

    override fun getItemCount(): Int = if (entries.isNotEmpty()) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val composeView = ComposeView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT,
            )
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        return ViewHolder(composeView)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val currentEntries = entries
        val currentInstalled = installedIds
        val currentInstalling = installingId
        holder.composeView.setContent {
            FirefoxTheme {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    YouTubeAndVideoRecommendedSection(
                        entries = currentEntries,
                        installedIds = currentInstalled,
                        installingId = currentInstalling,
                        showHeader = true,
                        onViewExtensionClicked = onViewExtensionClicked,
                        onInstallExtensionClicked = onInstallExtensionClicked,
                    )
                }
            }
        }
    }

    class ViewHolder(val composeView: ComposeView) : RecyclerView.ViewHolder(composeView)
}

/**
 * Reusable Compose section displaying the **YouTube & Video Experience** recommended extensions
 * in Zeno's grouped rounded-card style. Shared between the Extensions management screen and
 * Settings -> Media -> YouTube.
 */
@Composable
fun YouTubeAndVideoRecommendedSection(
    entries: List<RecommendedExtensionEntry>,
    installedIds: Set<String>,
    installingId: String? = null,
    showHeader: Boolean = true,
    onViewExtensionClicked: (RecommendedExtensionEntry) -> Unit,
    onInstallExtensionClicked: (RecommendedExtensionEntry) -> Unit,
) {
    if (entries.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showHeader) {
            Text(
                text = stringResource(R.string.zeno_recommended_category_youtube_video),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }

        Text(
            text = stringResource(R.string.zeno_recommended_youtube_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        )

        Column(verticalArrangement = Arrangement.spacedBy(REC_CARD_GAP)) {
            entries.forEachIndexed { index, entry ->
                RecommendedExtensionCard(
                    entry = entry,
                    isInstalled = installedIds.contains(entry.id),
                    isInstalling = installingId == entry.id,
                    shape = recommendedCardShape(index = index, count = entries.size),
                    onViewExtensionClicked = { onViewExtensionClicked(entry) },
                    onInstallExtensionClicked = { onInstallExtensionClicked(entry) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendedExtensionCard(
    entry: RecommendedExtensionEntry,
    isInstalled: Boolean,
    isInstalling: Boolean,
    shape: Shape,
    onViewExtensionClicked: () -> Unit,
    onInstallExtensionClicked: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var iconBitmap by remember(entry.iconUrl) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry.iconUrl) {
        iconBitmap = ZenoRecommendedExtensions.loadIconBitmap(
            context = context,
            url = entry.iconUrl,
        )
    }

    Surface(
        shape = shape,
        color = colors.surfaceContainerLowest,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onViewExtensionClicked),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    val bitmap = iconBitmap
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = entry.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(30.dp),
                        )
                    } else {
                        Icon(
                            painter = painterResource(id = iconsR.drawable.mozac_ic_extension_24),
                            contentDescription = entry.name,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 20.sp,
                        ),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = stringResource(
                            R.string.zeno_recommended_extension_by_author,
                            entry.author,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CompatibilityBadge(compatibility = entry.compatibility, androidMin = entry.androidMinVersion)

                        if (isInstalled) {
                            StatusBadge(
                                text = stringResource(R.string.zeno_recommended_extension_installed),
                                containerColor = colors.secondaryContainer,
                                contentColor = colors.onSecondaryContainer,
                            )
                        }

                        StatusBadge(
                            text = stringResource(R.string.phone_feature_recommended),
                            containerColor = colors.surfaceContainerHigh,
                            contentColor = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = entry.summary,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
                color = colors.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (entry.compatibility == ExtensionCompatibility.UNVERIFIED && entry.firefoxMinVersion != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.zeno_extension_compat_unverified_note,
                        entry.firefoxMinVersion,
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = colors.tertiary,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (entry.canDirectInstall && !isInstalled) {
                    Button(
                        onClick = onInstallExtensionClicked,
                        enabled = !isInstalling,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = colors.onPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.zeno_recommended_extension_install_action),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onViewExtensionClicked,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = stringResource(R.string.zeno_recommended_extension_view_action),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompatibilityBadge(
    compatibility: ExtensionCompatibility,
    androidMin: String?,
) {
    val colors = MaterialTheme.colorScheme
    when (compatibility) {
        ExtensionCompatibility.COMPATIBLE -> {
            val label =
                if (!androidMin.isNullOrBlank()) {
                    "${stringResource(R.string.zeno_extension_compat_compatible)} • Android $androidMin+"
                } else {
                    stringResource(R.string.zeno_extension_compat_compatible)
                }
            StatusBadge(
                text = label,
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            )
        }
        ExtensionCompatibility.UNVERIFIED -> {
            StatusBadge(
                text = stringResource(R.string.zeno_extension_compat_unverified),
                containerColor = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
            )
        }
        ExtensionCompatibility.UNSUPPORTED -> {
            StatusBadge(
                text = stringResource(R.string.zeno_extension_compat_unsupported),
                containerColor = colors.errorContainer,
                contentColor = colors.onErrorContainer,
            )
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
            ),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
