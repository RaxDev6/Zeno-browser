/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.fenix.R
import org.mozilla.fenix.iconpicker.AppIcon

/** The app icon picker's previews match the Zen-style launcher icons: cream rings on dark backgrounds. */
class AppIconVariantsTest {
    @Test
    fun `THEN every light-rings background is one of the picker's icons`() {
        val aliases = AppIcon.entries.map { it.aliasSuffix }.toSet()
        assertTrue(ZenoAppIcons.lightRings - aliases == emptySet<String>())
    }

    @Test
    fun `THEN the dark backgrounds preview cream rings and the light ones dark rings`() {
        assertEquals(R.drawable.zeno_ic_icon_preview_cream, AppIcon.AppSolidDark.iconForegroundId)
        assertEquals(R.drawable.zeno_ic_icon_preview_cream, AppIcon.AppGradientMidnight.iconForegroundId)
        assertEquals(R.drawable.zeno_ic_icon_preview_dark, AppIcon.AppSolidLight.iconForegroundId)
        assertEquals(R.drawable.zeno_ic_icon_preview_dark, AppIcon.AppGradientGoldenHour.iconForegroundId)
    }

    @Test
    fun `THEN the Featured icons preview their own Zen rings`() {
        assertEquals(R.drawable.zeno_ic_icon_preview_coral, AppIcon.AppZenoCream.iconForegroundId)
        assertEquals(R.drawable.zeno_ic_icon_preview_dark, AppIcon.AppZenoEmber.iconForegroundId)
        assertEquals(R.drawable.zeno_ic_icon_preview_cream, AppIcon.AppZenoObsidian.iconForegroundId)
        assertEquals(R.drawable.zeno_ic_icon_preview_cream, AppIcon.AppZenoAurora.iconForegroundId)
        assertEquals(R.drawable.zeno_ic_icon_preview_coral, AppIcon.AppZenoRosewood.iconForegroundId)
    }
}
