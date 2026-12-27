/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import app.zeno.browser.RecommendedExtensionEntry
import app.zeno.browser.ZenoMediaSettings
import app.zeno.browser.ZenoRecommendedExtensions
import app.zeno.browser.addons.YouTubeAndVideoRecommendedSection
import app.zeno.browser.ui.PlaybackSpeedControls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.concept.engine.webextension.InstallationMethod
import kotlin.math.abs
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.hideToolbar
import org.mozilla.fenix.ext.openToBrowser
import org.mozilla.fenix.theme.FirefoxTheme

private val CARD_OUTER_RADIUS = 16.dp
private val CARD_INNER_RADIUS = 4.dp
private val CARD_GAP = 2.dp

private fun cardShape(
    index: Int,
    count: Int,
): Shape =
    when {
        count <= 1 -> RoundedCornerShape(CARD_OUTER_RADIUS)
        index == 0 ->
            RoundedCornerShape(
                topStart = CARD_OUTER_RADIUS,
                topEnd = CARD_OUTER_RADIUS,
                bottomStart = CARD_INNER_RADIUS,
                bottomEnd = CARD_INNER_RADIUS,
            )
        index == count - 1 ->
            RoundedCornerShape(
                topStart = CARD_INNER_RADIUS,
                topEnd = CARD_INNER_RADIUS,
                bottomStart = CARD_OUTER_RADIUS,
                bottomEnd = CARD_OUTER_RADIUS,
            )
        else -> RoundedCornerShape(CARD_INNER_RADIUS)
    }

/** Settings â†’ Media screen replicating Brave's grouped rounded-card layout with Zeno's theme. */
class ZenoMediaSettingsFragment : Fragment(), SystemInsetsPaddedFragment {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    ZenoMediaSettingsScreen(
                        onBack = { findNavController().popBackStack() },
                        onClose = {
                            val nav = findNavController()
                            if (!nav.popBackStack(R.id.browserFragment, inclusive = false)) {
                                if (!nav.popBackStack(R.id.homeFragment, inclusive = false)) {
                                    nav.popBackStack()
                                }
                            }
                        },
                        onOpenListing = { url ->
                            findNavController().openToBrowser()
                            requireContext().components.useCases.fenixBrowserUseCases.loadUrlOrSearch(
                                searchTermOrURL = url,
                                newTab = true,
                            )
                        },
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        hideToolbar()
        ZenoMediaSettings.ensureLoaded(requireContext())
    }
}

private data class MediaToggleItem(
    val title: String,
    val description: String? = null,
    val checked: Boolean,
    val onCheckedChange: (Boolean) -> Unit,
)

@Composable
private fun ZenoMediaSettingsScreen(
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpenListing: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installedExtensionIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var installingExtensionId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(context) {
        val addons =
            withContext(Dispatchers.IO) {
                runCatching { context.components.addonManager.getAddons() }.getOrDefault(emptyList())
            }
        ZenoRecommendedExtensions.updateGlobalSpeedInstalledState(addons)
        installedExtensionIds = addons.filter { it.isInstalled() }.mapTo(HashSet()) { it.id }
    }

    val handleInstallExtension: (RecommendedExtensionEntry) -> Unit = { entry ->
        if (!entry.canDirectInstall) {
            onOpenListing(entry.listingUrl)
        } else if (installingExtensionId == null) {
            installingExtensionId = entry.id
            scope.launch {
                val liveAddon =
                    withContext(Dispatchers.IO) {
                        runCatching { context.components.addonsProvider.getAddonByID(entry.id) }.getOrNull()
                    }
                val downloadUrl = liveAddon?.downloadUrl.orEmpty()
                if (downloadUrl.isBlank()) {
                    installingExtensionId = null
                    Toast.makeText(
                        context,
                        R.string.zeno_recommended_extension_opening_listing,
                        Toast.LENGTH_SHORT,
                    ).show()
                    onOpenListing(entry.listingUrl)
                } else {
                    context.components.addonManager.installAddon(
                        url = downloadUrl,
                        installationMethod = InstallationMethod.MANAGER,
                        onSuccess = {
                            scope.launch {
                                val updated =
                                    withContext(Dispatchers.IO) {
                                        runCatching { context.components.addonManager.getAddons() }
                                            .getOrDefault(emptyList())
                                    }
                                ZenoRecommendedExtensions.updateGlobalSpeedInstalledState(updated)
                                installedExtensionIds = updated.filter { it.isInstalled() }.mapTo(HashSet()) { it.id }
                                installingExtensionId = null
                            }
                        },
                        onError = { _ ->
                            installingExtensionId = null
                            Toast.makeText(
                                context,
                                R.string.zeno_recommended_extension_opening_listing,
                                Toast.LENGTH_SHORT,
                            ).show()
                            onOpenListing(entry.listingUrl)
                        },
                    )
                }
            }
        }
    }
    val state by ZenoMediaSettings.state.collectAsState()

    val generalItems =
        listOf(
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_widevine_title),
                description = stringResource(R.string.zeno_media_widevine_summary),
                checked = state.widevineDrm,
                onCheckedChange = { ZenoMediaSettings.setWidevineDrm(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_background_play_title),
                description = stringResource(R.string.zeno_media_background_play_summary),
                checked = state.backgroundPlay,
                onCheckedChange = { ZenoMediaSettings.setBackgroundPlay(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_auto_pip_title),
                description = stringResource(R.string.zeno_media_auto_pip_summary),
                checked = state.autoPip,
                onCheckedChange = { ZenoMediaSettings.setAutoPip(context, it) },
            ),
        )

    val youtubeItems =
        listOf(
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_open_youtube_title),
                description = null,
                checked = state.openYoutubeLinksInZeno,
                onCheckedChange = { ZenoMediaSettings.setOpenYoutubeLinksInZeno(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_block_shorts_title),
                description = stringResource(R.string.zeno_media_block_shorts_summary),
                checked = state.blockYoutubeShorts,
                onCheckedChange = { ZenoMediaSettings.setBlockYoutubeShorts(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_block_playables_title),
                description = stringResource(R.string.zeno_media_block_playables_summary),
                checked = state.blockYoutubePlayables,
                onCheckedChange = { ZenoMediaSettings.setBlockYoutubePlayables(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_block_recommended_title),
                description = stringResource(R.string.zeno_media_block_recommended_summary),
                checked = state.blockYoutubeRecommendedContent,
                onCheckedChange = { ZenoMediaSettings.setBlockYoutubeRecommendedContent(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_block_distracting_title),
                description = stringResource(R.string.zeno_media_block_distracting_summary),
                checked = state.blockYoutubeDistractingElements,
                onCheckedChange = { ZenoMediaSettings.setBlockYoutubeDistractingElements(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_block_thumbnails_title),
                description = stringResource(R.string.zeno_media_block_thumbnails_summary),
                checked = state.blockYoutubeThumbnails,
                onCheckedChange = { ZenoMediaSettings.setBlockYoutubeThumbnails(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_block_auto_dubbed_title),
                description = stringResource(R.string.zeno_media_block_auto_dubbed_summary),
                checked = state.blockYoutubeAutoDubbedVideos,
                onCheckedChange = { ZenoMediaSettings.setBlockYoutubeAutoDubbedVideos(context, it) },
            ),
            MediaToggleItem(
                title = stringResource(R.string.zeno_media_block_members_only_title),
                description = stringResource(R.string.zeno_media_block_members_only_summary),
                checked = state.blockYoutubeMembersOnlyVideos,
                onCheckedChange = { ZenoMediaSettings.setBlockYoutubeMembersOnlyVideos(context, it) },
            ),
        )

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        MediaSettingsTopBar(
            title = stringResource(R.string.zeno_media_settings_title),
            onBack = onBack,
            onClose = onClose,
        )

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            SectionLabel(text = stringResource(R.string.zeno_media_section_general))
            MediaCardGroup(items = generalItems)

            Spacer(modifier = Modifier.height(20.dp))
            SectionLabel(text = stringResource(R.string.zeno_playback_speed_title))
            Surface(
                shape = RoundedCornerShape(CARD_OUTER_RADIUS),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    PlaybackSpeedControls()
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            SectionLabel(text = stringResource(R.string.zeno_media_section_youtube))
            MediaCardGroup(items = youtubeItems)

            Spacer(modifier = Modifier.height(20.dp))

            SectionLabel(text = stringResource(R.string.zeno_recommended_category_youtube_video))
            YouTubeAndVideoRecommendedSection(
                entries = ZenoRecommendedExtensions.youtubeAndVideoExtensions,
                installedIds = installedExtensionIds,
                installingId = installingExtensionId,
                showHeader = false,
                onViewExtensionClicked = { entry -> onOpenListing(entry.listingUrl) },
                onInstallExtensionClicked = handleInstallExtension,
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MediaSettingsTopBar(
    title: String,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                contentDescription = stringResource(R.string.action_bar_up_description),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style =
                MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 22.sp,
                ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClose) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_cross_24),
                contentDescription = stringResource(R.string.content_description_close_button),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style =
            MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 10.dp),
    )
}

@Composable
private fun MediaCardGroup(items: List<MediaToggleItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
        items.forEachIndexed { index, item ->
            MediaToggleCard(
                item = item,
                shape = cardShape(index = index, count = items.size),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaToggleCard(
    item: MediaToggleItem,
    shape: Shape,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .clickable(role = Role.Switch) { item.onCheckedChange(!item.checked) },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
            ) {
                Text(
                    text = item.title,
                    style =
                        MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 22.sp,
                        ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!item.description.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.description,
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(
                checked = item.checked,
                onCheckedChange = item.onCheckedChange,
            )
        }
    }
}
