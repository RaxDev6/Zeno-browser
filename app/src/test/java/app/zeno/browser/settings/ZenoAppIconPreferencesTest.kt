/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import mozilla.components.support.test.robolectric.testContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.fenix.iconpicker.DefaultPackageManagerWrapper

@RunWith(AndroidJUnit4::class)
class ZenoAppIconPreferencesTest {

    @Test
    fun `exactly 10 icon variants exist with Coral as default`() {
        assertEquals(10, ZenoAppIconVariant.entries.size)
        assertEquals(ZenoAppIconVariant.Coral, ZenoAppIconVariant.entries.first())
        assertTrue(ZenoAppIconVariant.Coral.isDefault)
        assertEquals(1, ZenoAppIconVariant.entries.count { it.isDefault })
    }

    @Test
    fun `all alias suffixes are unique`() {
        val suffixes = ZenoAppIconVariant.entries.map { it.aliasSuffix }
        assertEquals(suffixes.size, suffixes.toSet().size)
    }

    @Test
    fun `fromAliasSuffix resolves every variant and falls back to Coral`() {
        ZenoAppIconVariant.entries.forEach { variant ->
            assertEquals(variant, ZenoAppIconVariant.fromAliasSuffix(variant.aliasSuffix))
        }
        assertEquals(ZenoAppIconVariant.Coral, ZenoAppIconVariant.fromAliasSuffix("UnknownAlias"))
    }

    @Test
    fun `currentVariant reads active launcher alias from PackageManager`() {
        val packageName = testContext.packageName
        val packageManager = testContext.packageManager

        assertEquals(ZenoAppIconVariant.Coral, ZenoAppIconPreferences.currentVariant(testContext))

        packageManager.setComponentEnabledSetting(
            ComponentName(packageName, "$packageName.${ZenoAppIconVariant.Coral.aliasSuffix}"),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        packageManager.setComponentEnabledSetting(
            ComponentName(packageName, "$packageName.${ZenoAppIconVariant.White.aliasSuffix}"),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )

        assertEquals(ZenoAppIconVariant.White, ZenoAppIconPreferences.currentVariant(testContext))
        assertEquals(
            ZenoAppIconVariant.White.aliasSuffix,
            ZenoAppIconPreferences.currentAliasSuffix(DefaultPackageManagerWrapper(packageManager), packageName),
        )
    }
}
