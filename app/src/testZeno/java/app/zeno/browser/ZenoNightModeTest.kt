/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.fenix.R
import org.mozilla.fenix.utils.Settings

@RunWith(AndroidJUnit4::class)
class ZenoNightModeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun clearPrefs() {
        Settings(context).preferences.edit().clear().commit()
    }

    @Test
    fun `forcedDarkWebContent defaults to false and persists across Settings instances`() {
        val initial = Settings(context)
        assertFalse(initial.forcedDarkWebContent)

        initial.forcedDarkWebContent = true

        val reloaded = Settings(context)
        assertTrue(reloaded.forcedDarkWebContent)
        assertTrue(
            reloaded.preferences.getBoolean(
                context.getString(R.string.pref_key_zeno_night_mode),
                false,
            ),
        )

        reloaded.forcedDarkWebContent = false
        assertFalse(Settings(context).forcedDarkWebContent)
    }
}
