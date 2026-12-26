/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.applinks

import android.app.Dialog
import android.content.DialogInterface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.fragment.compose.content
import androidx.navigation.fragment.findNavController
import app.zeno.browser.settings.DomainAppLinkPreferences
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.google.android.material.R as materialR
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import mozilla.components.compose.base.theme.PreviewThemeProvider
import mozilla.components.compose.base.theme.Theme
import mozilla.components.feature.app.links.RedirectDialogFragment
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.runIfFragmentIsAttached
import org.mozilla.fenix.theme.FirefoxTheme

/** Compact bottom sheet chooser for opening a supported link in an external app or in Zeno. */
class AppLinksPromptFragment : RedirectDialogFragment() {

    private val appName: String
        get() = requireArguments().getString(KEY_APP_NAME, "")

    private val dialogTitle: String
        get() = requireArguments().getString(KEY_TITLE, "")

    private val dialogMessage: String
        get() = requireArguments().getString(KEY_MESSAGE, "")

    private val showCheckbox: Boolean
        get() = requireArguments().getBoolean(KEY_SHOW_CHECKBOX, false)

    private val sourceUrl: String
        get() = requireArguments().getString(KEY_SOURCE_URL, "")

    private val destinationUrl: String
        get() = requireArguments().getString(KEY_DESTINATION_URL, "")

    private val firefoxUrl: String?
        get() = requireArguments().getString(KEY_FIREFOX_URL)

    private val packageName: String
        get() = requireArguments().getString(KEY_PACKAGE_NAME, "")

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        (super.onCreateDialog(savedInstanceState) as BottomSheetDialog).apply {
            setOnShowListener {
                runIfFragmentIsAttached {
                    val bottomSheet = findViewById<FrameLayout>(materialR.id.design_bottom_sheet)
                    bottomSheet?.let {
                        ViewCompat.setOnApplyWindowInsetsListener(it) { view, insets ->
                            val systemBarInsets = insets.getInsets(systemBars())
                            view.setPadding(0, systemBarInsets.top, 0, systemBarInsets.bottom)
                            insets
                        }
                    }
                    bottomSheet?.setBackgroundResource(R.drawable.bottom_sheet_with_top_rounded_corners)

                    behavior.peekHeight = context.resources.displayMetrics.heightPixels
                    behavior.state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }

    override fun onCancel(dialog: DialogInterface) {
        onDismissRedirect()
        super.onCancel(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ) = content {
        val ctx = LocalContext.current
        val appIcon = remember(packageName) {
            DomainAppLinkPreferences.getAppIcon(ctx, packageName)
        }
        val resolvedExternalAppLabel = remember(packageName, dialogTitle) {
            DomainAppLinkPreferences.getAppLabel(ctx, packageName)
                ?: dialogTitle
                    .removePrefix("Open this link in ")
                    .removePrefix("Open in ")
                    .removeSuffix("?")
                    .trim()
        }
        val targetDomain = remember(destinationUrl, firefoxUrl, sourceUrl) {
            listOfNotNull(destinationUrl, firefoxUrl, sourceUrl)
                .firstNotNullOfOrNull { candidate ->
                    candidate.takeIf { it.isNotEmpty() }?.let {
                        DomainAppLinkPreferences.extractDomain(it)
                    }
                }
                .orEmpty()
        }

        FirefoxTheme {
            val config = AppLinkChooserConfig(
                externalAppName = resolvedExternalAppLabel,
                appIcon = appIcon,
                showSetAsDefault = showCheckbox && targetDomain.isNotEmpty(),
                packageName = packageName,
            )

            AppLinkChooserBottomSheetContent(
                config = config,
                onConfirm = { choice, setAsDefault ->
                    when (choice) {
                        LinkOpenTarget.EXTERNAL_APP -> {
                            if (setAsDefault && targetDomain.isNotEmpty()) {
                                ctx.components.settings.saveAlwaysOpenDomainPreference(
                                    urlOrDomain = targetDomain,
                                    packageName = packageName,
                                    appName = resolvedExternalAppLabel,
                                )
                            }
                            onConfirmRedirect(false)
                        }
                        LinkOpenTarget.ZENO -> {
                            if (setAsDefault && targetDomain.isNotEmpty()) {
                                ctx.components.settings.saveOpenInZenoDomainPreference(targetDomain)
                            }
                            onCancelRedirect()
                        }
                    }
                    dismiss()
                },
                onManagePreferences = {
                    val scrollKey = getString(R.string.pref_key_open_links_default_apps_category)
                    val navArgs = Bundle().apply {
                        putString("preference_to_scroll_to", scrollKey)
                    }
                    dismiss()
                    runCatching {
                        val navController = parentFragment?.findNavController() ?: findNavController()
                        navController.navigate(R.id.openLinksInAppsFragment, navArgs)
                    }
                },
            )
        }
    }

    companion object {
        private const val KEY_APP_NAME = "app_name"
        private const val KEY_TITLE = "title"
        private const val KEY_MESSAGE = "message"
        private const val KEY_SHOW_CHECKBOX = "show_checkbox"
        private const val KEY_SOURCE_URL = "source_url"
        private const val KEY_DESTINATION_URL = "destination_url"
        private const val KEY_FIREFOX_URL = "firefox_url"
        private const val KEY_UNIQUE_IDENTIFIER = "unique_identifier"
        private const val KEY_PACKAGE_NAME = "package_name"

        /** Creates a new instance of [AppLinksPromptFragment] with the given parameters. */
        fun create(
            appName: String,
            title: String,
            message: String,
            showCheckbox: Boolean,
            sourceUrl: String = "",
            destinationUrl: String = "",
            firefoxUrl: String? = null,
            uniqueIdentifier: String = "",
            packageName: String = "",
        ): AppLinksPromptFragment {
            return AppLinksPromptFragment().apply {
                arguments = Bundle().apply {
                    putString(KEY_APP_NAME, appName)
                    putString(KEY_TITLE, title)
                    putString(KEY_MESSAGE, message)
                    putBoolean(KEY_SHOW_CHECKBOX, showCheckbox)
                    putString(KEY_SOURCE_URL, sourceUrl)
                    putString(KEY_DESTINATION_URL, destinationUrl)
                    putString(KEY_FIREFOX_URL, firefoxUrl)
                    putString(KEY_UNIQUE_IDENTIFIER, uniqueIdentifier)
                    putString(KEY_PACKAGE_NAME, packageName)
                }
            }
        }
    }
}

private enum class LinkOpenTarget {
    EXTERNAL_APP,
    ZENO,
}

private data class AppLinkChooserConfig(
    val externalAppName: String,
    val appIcon: Drawable?,
    val showSetAsDefault: Boolean,
    val packageName: String,
)

private val ZenoCreamBackgroundColor = Color(0xFFF2F0E3)

@Composable
private fun AppLinkChooserBottomSheetContent(
    config: AppLinkChooserConfig,
    onConfirm: (LinkOpenTarget, Boolean) -> Unit,
    onManagePreferences: () -> Unit,
) {
    var selectedTarget by remember { mutableStateOf(LinkOpenTarget.EXTERNAL_APP) }
    var setAsDefault by remember { mutableStateOf(false) }

    val resolvedAppLabel = config.externalAppName.ifBlank {
        stringResource(R.string.preferences_open_links_choose_app)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            )
            .padding(horizontal = 16.dp)
            .padding(top = 10.dp, bottom = 16.dp),
    ) {
        // Subtle drag handle
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 14.dp)
                .size(width = 36.dp, height = 4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
        )

        // Option 1: Open in [App Name]
        ChooserOptionRow(
            title = stringResource(R.string.applinks_smart_open_in_app, resolvedAppLabel),
            subtitle = stringResource(R.string.applinks_smart_any_app_supported),
            isSelected = selectedTarget == LinkOpenTarget.EXTERNAL_APP,
            icon = {
                ExternalAppIconBadge(appIcon = config.appIcon)
            },
            onClick = { selectedTarget = LinkOpenTarget.EXTERNAL_APP },
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Option 2: Open in Zeno
        ChooserOptionRow(
            title = stringResource(R.string.applinks_smart_open_in_zeno),
            subtitle = null,
            isSelected = selectedTarget == LinkOpenTarget.ZENO,
            icon = {
                ZenoCreamIconBadge()
            },
            onClick = { selectedTarget = LinkOpenTarget.ZENO },
        )

        if (config.showSetAsDefault) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Checkbox) { setAsDefault = !setAsDefault }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = setAsDefault,
                    onCheckedChange = { setAsDefault = it },
                    modifier = Modifier.size(24.dp),
                    colors = CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.primary,
                        checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                        uncheckedColor = MaterialTheme.colorScheme.outline,
                    ),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.applinks_smart_set_as_default),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(top = if (config.showSetAsDefault) 6.dp else 14.dp, bottom = 10.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onManagePreferences)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_settings_24),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.applinks_smart_manage_app_preferences),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_chevron_right_20),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Button(
                onClick = { onConfirm(selectedTarget, setAsDefault) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = stringResource(R.string.applinks_smart_open),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun ChooserOptionRow(
    title: String,
    subtitle: String?,
    isSelected: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(containerColor)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        SelectionTickBadge(isSelected = isSelected)
    }
}

@Composable
private fun ExternalAppIconBadge(appIcon: Drawable?) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (appIcon != null) {
            Image(
                painter = rememberDrawablePainter(appIcon),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_globe_24),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ZenoCreamIconBadge() {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(ZenoCreamBackgroundColor),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.zeno_ic_launcher_rings_coral),
            contentDescription = null,
            modifier = Modifier.size(34.dp),
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
private fun SelectionTickBadge(isSelected: Boolean) {
    if (isSelected) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_checkmark_16),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                    shape = CircleShape,
                ),
        )
    }
}

@Preview
@Composable
private fun AppLinkChooserBottomSheetPreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        AppLinkChooserBottomSheetContent(
            config = AppLinkChooserConfig(
                externalAppName = "YouTube",
                appIcon = null,
                showSetAsDefault = true,
                packageName = "com.google.android.youtube",
            ),
            onConfirm = { _, _ -> },
            onManagePreferences = {},
        )
    }
}
