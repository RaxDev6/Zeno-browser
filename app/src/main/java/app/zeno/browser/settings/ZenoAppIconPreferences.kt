/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceGroup
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.iconpicker.DefaultPackageManagerWrapper
import org.mozilla.fenix.iconpicker.PackageManagerWrapper
import org.mozilla.fenix.settings.ComposePreference
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.ShortcutManagerWrapperDefault
import org.mozilla.fenix.utils.ShortcutsUpdaterDefault
import org.mozilla.fenix.utils.changeAppLauncherIcon
import org.mozilla.gecko.search.SearchWidgetProvider
import mozilla.components.ui.icons.R as iconsR

/**
 * The 10 concentric-ring app icon variants selectable under General → Zeno → App Icon.
 *
 * [Coral] maps to the default `.App` activity-alias so the existing app icon remains untouched.
 */
enum class ZenoAppIconVariant(
    val aliasSuffix: String,
    @param:StringRes val titleRes: Int,
    @param:DrawableRes val previewRes: Int,
    val isDefault: Boolean = false,
) {
    Coral(
        aliasSuffix = "App",
        titleRes = R.string.zeno_app_icon_coral,
        previewRes = R.drawable.zeno_ic_icon_preview_coral,
        isDefault = true,
    ),
    White(
        aliasSuffix = "AppZenoWhite",
        titleRes = R.string.zeno_app_icon_white,
        previewRes = R.drawable.zeno_ic_icon_preview_white,
    ),
    Crimson(
        aliasSuffix = "AppZenoCrimson",
        titleRes = R.string.zeno_app_icon_crimson,
        previewRes = R.drawable.zeno_ic_icon_preview_crimson,
    ),
    Amber(
        aliasSuffix = "AppZenoAmber",
        titleRes = R.string.zeno_app_icon_amber,
        previewRes = R.drawable.zeno_ic_icon_preview_amber,
    ),
    Emerald(
        aliasSuffix = "AppZenoEmerald",
        titleRes = R.string.zeno_app_icon_emerald,
        previewRes = R.drawable.zeno_ic_icon_preview_emerald,
    ),
    Teal(
        aliasSuffix = "AppZenoTeal",
        titleRes = R.string.zeno_app_icon_teal,
        previewRes = R.drawable.zeno_ic_icon_preview_teal,
    ),
    Sky(
        aliasSuffix = "AppZenoSky",
        titleRes = R.string.zeno_app_icon_sky,
        previewRes = R.drawable.zeno_ic_icon_preview_sky,
    ),
    Cobalt(
        aliasSuffix = "AppZenoCobalt",
        titleRes = R.string.zeno_app_icon_cobalt,
        previewRes = R.drawable.zeno_ic_icon_preview_cobalt,
    ),
    Violet(
        aliasSuffix = "AppZenoViolet",
        titleRes = R.string.zeno_app_icon_violet,
        previewRes = R.drawable.zeno_ic_icon_preview_violet,
    ),
    Rose(
        aliasSuffix = "AppZenoRose",
        titleRes = R.string.zeno_app_icon_rose,
        previewRes = R.drawable.zeno_ic_icon_preview_rose,
    );

    companion object {
        /** Returns the [ZenoAppIconVariant] matching [aliasSuffix], or [Coral] if unknown. */
        fun fromAliasSuffix(aliasSuffix: String): ZenoAppIconVariant =
            entries.find { it.aliasSuffix == aliasSuffix } ?: Coral
    }
}

/**
 * Installs and manages Zeno's App Icon picker under General → Zeno → App Icon.
 */
object ZenoAppIconPreferences {
    const val PICKER_KEY = "zeno_app_icon_picker"

    /** Installs the icon picker preference onto [screen]. */
    fun install(
        context: Context,
        screen: PreferenceGroup,
    ) {
        if (screen.findPreference<ZenoAppIconPickerPreference>(PICKER_KEY) != null) return
        screen.addPreference(
            ZenoAppIconPickerPreference(context).apply {
                key = PICKER_KEY
                isSelectable = false
                isPersistent = false
                isIconSpaceReserved = false
            },
        )
    }

    /** Returns the currently active launcher alias suffix, defaulting to [ZenoAppIconVariant.Coral]. */
    fun currentAliasSuffix(
        packageManager: PackageManagerWrapper,
        packageName: String,
    ): String =
        packageManager.getFenixLauncherName(packageName)
            ?.substringAfter("$packageName.")
            ?: ZenoAppIconVariant.Coral.aliasSuffix

    /** Returns the currently selected [ZenoAppIconVariant] from [context]'s package manager. */
    fun currentVariant(context: Context): ZenoAppIconVariant {
        val suffix = currentAliasSuffix(DefaultPackageManagerWrapper(context.packageManager), context.packageName)
        return ZenoAppIconVariant.fromAliasSuffix(suffix)
    }

    /**
     * Switches the launcher icon immediately (without restarting the app) to [target].
     *
     * @return `true` if the icon was updated or already active, `false` otherwise.
     */
    fun applyIcon(
        context: Context,
        target: ZenoAppIconVariant,
    ): Boolean {
        val packageName = context.packageName
        val currentSuffix = currentAliasSuffix(DefaultPackageManagerWrapper(context.packageManager), packageName)
        if (currentSuffix == target.aliasSuffix) return true

        val updated =
            changeAppLauncherIcon(
                packageManager = context.packageManager,
                shortcutManager = ShortcutManagerWrapperDefault(context),
                shortcutInfo = ShortcutsUpdaterDefault(context),
                appAlias = ComponentName(context, "$packageName.$currentSuffix"),
                newAppAlias = ComponentName(context, "$packageName.${target.aliasSuffix}"),
                crashReporter = context.components.analytics.crashReporter,
            )
        if (updated) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            SearchWidgetProvider.updateAllWidgets(context, appWidgetManager)
        }
        return updated
    }
}

private val IconCardShape = RoundedCornerShape(16.dp)
private val LauncherPreviewShape = RoundedCornerShape(14.dp)

/**
 * Compose-rendered 2-column grid of the 10 concentric-ring app icon variants.
 */
class ZenoAppIconPickerPreference(
    context: Context,
) : ComposePreference(context) {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        var selected by remember { mutableStateOf(ZenoAppIconPreferences.currentVariant(context)) }
        val rows = remember { ZenoAppIconVariant.entries.chunked(2) }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rows.forEach { rowVariants ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowVariants.forEach { variant ->
                            AppIconVariantCard(
                                variant = variant,
                                isSelected = variant == selected,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (variant == selected) return@AppIconVariantCard
                                    val previous = selected
                                    selected = variant
                                    if (!ZenoAppIconPreferences.applyIcon(context, variant)) {
                                        selected = previous
                                        Toast.makeText(
                                            context,
                                            R.string.zeno_app_icon_apply_failed,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            )
                        }
                        if (rowVariants.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIconVariantCard(
    variant: ZenoAppIconVariant,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val label = stringResource(variant.titleRes)
    val defaultBadge = stringResource(R.string.zeno_app_icon_default_badge)
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val borderWidth = if (isSelected) 2.dp else 1.dp
    val containerColor =
        if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }

    Box(
        modifier = modifier
            .clip(IconCardShape)
            .background(containerColor)
            .border(width = borderWidth, color = borderColor, shape = IconCardShape)
            .selectable(
                selected = isSelected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics {
                contentDescription = if (variant.isDefault) "$label ($defaultBadge)" else label
            }
            .padding(vertical = 16.dp, horizontal = 12.dp),
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(LauncherPreviewShape)
                    .background(colorResource(R.color.ic_launcher_background)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(variant.previewRes),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = label,
                style = FirefoxTheme.typography.body1,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (variant.isDefault) {
                Text(
                    text = defaultBadge,
                    style = FirefoxTheme.typography.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
