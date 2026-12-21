/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.compose.MenuGroup
import org.mozilla.fenix.components.menu.compose.MenuItem

/**
 * Dedicated Media settings card in the 3-dot main menu. Clicking it opens
 * [app.zeno.browser.settings.ZenoMediaSettingsFragment] directly (replaces the old inline speed summary).
 */
@Composable
internal fun ZenoMediaSettingsCard(onClick: () -> Unit) {
    if (LocalInspectionMode.current) return
    MenuGroup {
        MenuItem(
            label = stringResource(R.string.zeno_media_settings_title),
            beforeIconPainter = painterResource(id = iconsR.drawable.mozac_ic_play_fill_24),
            onClick = onClick,
        )
    }
}
