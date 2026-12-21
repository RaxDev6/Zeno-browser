/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
import app.zeno.browser.ZenoMediaControlsFeature
import app.zeno.browser.ZenoMediaSettings
import kotlin.math.abs
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.hideToolbar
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

/** Settings → Media screen replicating Brave's grouped rounded-card layout with Zeno's theme. */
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
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        hideToolbar()
        ZenoMediaSettings.ensureLoaded(requireContext())
        ZenoMediaControlsFeature.ensureLoaded(requireContext())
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
) {
    val context = LocalContext.current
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

            Spacer(modifier = Modifier.height(12.dp))
            PlaybackSpeedSettingsCard()

            Spacer(modifier = Modifier.height(20.dp))

            SectionLabel(text = stringResource(R.string.zeno_media_section_youtube))
            MediaCardGroup(items = youtubeItems)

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
private fun PlaybackSpeedSettingsCard() {
    val context = LocalContext.current
    LaunchedEffect(context) { ZenoMediaControlsFeature.ensureLoaded(context) }
    val defaultSpeed by ZenoMediaControlsFeature.defaultSpeed.collectAsState()
    val playbackStatus by ZenoMediaControlsFeature.playbackStatus.collectAsState()
    var showCustomDialog by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(CARD_OUTER_RADIUS)
    val isCustomSelected = ZenoMediaControlsFeature.SUPPORTED_SPEEDS.none { abs(it - defaultSpeed) < 0.001f }

    if (showCustomDialog) {
        var sliderValue by remember(defaultSpeed) { mutableFloatStateOf(defaultSpeed) }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text(text = stringResource(R.string.zeno_playback_speed_custom_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = ZenoMediaControlsFeature.formatSpeed(sliderValue),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Slider(
                        value = sliderValue,
                        onValueChange = { raw ->
                            sliderValue = (kotlin.math.round(raw * 20f) / 20f)
                                .coerceIn(ZenoMediaControlsFeature.MIN_SPEED, ZenoMediaControlsFeature.MAX_SPEED)
                        },
                        valueRange = ZenoMediaControlsFeature.MIN_SPEED..ZenoMediaControlsFeature.MAX_SPEED,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ZenoMediaControlsFeature.setPlaybackSpeed(
                            context = context,
                            speed = sliderValue,
                            saveAsDefault = true,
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

    Surface(
        shape = shape,
        color = colors.surfaceContainerLowest,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.zeno_menu_playback_speed),
                    style =
                        MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                    color = colors.onSurface,
                )
                Text(
                    text = ZenoMediaControlsFeature.formatSpeed(defaultSpeed),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.zeno_media_playback_speed_summary),
                style =
                    MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                    ),
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ZenoMediaControlsFeature.SUPPORTED_SPEEDS.forEach { speed ->
                    val selected = abs(speed - defaultSpeed) < 0.001f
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
                                    ZenoMediaControlsFeature.setPlaybackSpeed(
                                        context = context,
                                        speed = speed,
                                        saveAsDefault = true,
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
                Box(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isCustomSelected) colors.primaryContainer else colors.surfaceContainerHigh,
                            )
                            .then(
                                if (isCustomSelected) {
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
                            if (isCustomSelected) {
                                "${stringResource(R.string.zeno_playback_speed_custom)} (${ZenoMediaControlsFeature.formatSpeed(defaultSpeed)})"
                            } else {
                                stringResource(R.string.zeno_playback_speed_custom)
                            },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isCustomSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isCustomSelected) colors.onPrimaryContainer else colors.onSurface,
                    )
                }
            }
            if (!playbackStatus.supported) {
                Spacer(modifier = Modifier.height(10.dp))
                val actualFormatted = ZenoMediaControlsFeature.formatSpeed(playbackStatus.actualSpeed)
                Text(
                    text =
                        if (playbackStatus.isDrm || playbackStatus.reason == "drm_rejected") {
                            stringResource(R.string.zeno_playback_speed_drm_status_note, actualFormatted)
                        } else {
                            stringResource(R.string.zeno_playback_speed_status_note, actualFormatted)
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }
        }
    }
}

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
