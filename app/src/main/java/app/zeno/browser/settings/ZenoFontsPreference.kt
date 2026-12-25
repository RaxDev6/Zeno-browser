/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import android.view.ViewGroup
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceViewHolder
import app.zeno.browser.ZenoSerifFeature
import app.zeno.browser.theme.ZenoBrowserFont
import app.zeno.browser.theme.ZenoBrowserFonts
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.theme.FirefoxTheme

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
    LaunchedEffect(context) { ZenoBrowserFonts.ensureLoaded(context) }
    val selectedAppFontKey by ZenoBrowserFonts.selectedFontKey.collectAsState()
    val selectedBrowsingFontKey by ZenoBrowserFonts.selectedBrowsingFontKey.collectAsState()
    var useSerifOnWebsites by remember(context) {
        mutableStateOf(context.components.settings.useZenoSerifOnWebsites)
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

        FontSectionHeader(
            title = stringResource(R.string.zeno_fonts_section_app),
            subtitle = stringResource(R.string.zeno_fonts_section_app_desc),
        )

        ZenoBrowserFonts.all.forEach { font ->
            FontPreviewCard(
                font = font,
                isSelected = font.key == selectedAppFontKey,
                onClick = { ZenoBrowserFonts.selectFont(context, font.key) },
            )
        }

        Spacer(Modifier.height(8.dp))

        FontSectionHeader(
            title = stringResource(R.string.zeno_fonts_section_browsing),
            subtitle = stringResource(R.string.zeno_fonts_section_browsing_desc),
        )

        WebsiteSerifToggleCard(
            checked = useSerifOnWebsites,
            onCheckedChange = { enabled ->
                useSerifOnWebsites = enabled
                context.components.settings.useZenoSerifOnWebsites = enabled
                ZenoSerifFeature.setEnabled(context, enabled)
            },
        )

        ZenoBrowserFonts.all.forEach { font ->
            FontPreviewCard(
                font = font,
                isSelected = font.key == selectedBrowsingFontKey,
                onClick = {
                    ZenoBrowserFonts.selectBrowsingFont(context, font.key)
                    ZenoSerifFeature.setFont(context, font.key)
                },
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun FontSectionHeader(
    title: String,
    subtitle: String,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.primary,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun WebsiteSerifToggleCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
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
                    color = colors.outlineVariant.copy(alpha = 0.7f),
                    shape = shape,
                )
                .clickable(role = Role.Switch) { onCheckedChange(!checked) },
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
                    text = stringResource(R.string.zeno_use_serif_on_websites_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(R.string.zeno_use_serif_on_websites_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        }
    }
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
    val uiFeatureSettings = if (font.key == ZenoBrowserFonts.KEY_SMALL_CAPS) "smcp" else null

    Surface(
        shape = shape,
        color = colors.surfaceContainerLow,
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
                            fontFeatureSettings = uiFeatureSettings,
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
