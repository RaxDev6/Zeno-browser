/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.fenix.R
import app.zeno.browser.settings.ZenoSettings
import app.zeno.browser.ui.headerPeek
import app.zeno.browser.ui.inlineChangelog

/** Tickets 36, 37 and 57: the changelog's gate, persistence, parser, Settings row and peek. */
@RunWith(AndroidJUnit4::class)
class ZenoWhatsNewTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun clear() {
        context.getSharedPreferences(ZenoWhatsNew.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `GIVEN a previous version THEN the notes show once`() {
        assertTrue(ZenoWhatsNew.shouldShow("1.2.0", ZenoWhatsNew.CURRENT_VERSION, freshInstall = false))
    }

    @Test
    fun `GIVEN an older build without the feature THEN the notes show`() {
        assertTrue(ZenoWhatsNew.shouldShow(null, ZenoWhatsNew.CURRENT_VERSION, freshInstall = false))
    }

    @Test
    fun `GIVEN the same version THEN the notes do not show`() {
        assertFalse(
            ZenoWhatsNew.shouldShow(
                ZenoWhatsNew.CURRENT_VERSION,
                ZenoWhatsNew.CURRENT_VERSION,
                freshInstall = false,
            ),
        )
    }

    @Test
    fun `GIVEN a fresh install THEN the tour owns the moment`() {
        assertFalse(ZenoWhatsNew.shouldShow("1.2.0", ZenoWhatsNew.CURRENT_VERSION, freshInstall = true))
    }

    @Test
    fun `WHEN the notes are marked seen THEN the version persists`() {
        ZenoWhatsNew.markSeen(context)

        assertTrue(ZenoWhatsNew.hasSeen(context))
        assertEquals(ZenoWhatsNew.CURRENT_VERSION, ZenoWhatsNew.lastVersion(context))
    }

    @Test
    fun `THEN the changelog parser keeps headings, bullets, paragraphs and images`() {
        val blocks = parseChangelog("Intro\n\n## New\n\n- **One.** Two\n- Three\n  ![shot](x.png)")

        assertEquals(ChangelogBlock.Paragraph("Intro"), blocks[0])
        assertEquals(ChangelogBlock.Heading("New"), blocks[1])
        assertEquals(ChangelogBlock.Bullet("**One.** Two"), blocks[2])
        assertEquals(ChangelogBlock.Bullet("Three"), blocks[3])
        assertEquals(ChangelogBlock.Image(alt = "shot", path = "x.png"), blocks[4])
        assertEquals(5, blocks.size)
    }

    @Test
    fun `THEN the changelog parser keeps an image's alt and absolute URL`() {
        val path = "https://raw.githubusercontent.com/Dweep4269/zeno/v1.3.0/docs/readme/changelog/share.png"

        val blocks = parseChangelog("![The share sheet]($path)")

        assertEquals(ChangelogBlock.Image(alt = "The share sheet", path = path), blocks.single())
    }

    @Test
    fun `THEN the inline parser marks bold and code`() {
        val text = inlineChangelog("A **bold** and `code`.")

        assertEquals("A bold and code.", text.text)
        assertTrue(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(text.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
    }

    @Test
    fun `THEN the peek is the fixed header plus the sheet's top inset`() {
        assertEquals(420, headerPeek(headerHeightPx = 360, topInsetPx = 60))
    }

    @Test
    fun `THEN Settings offers Updates and notes and opens it`() {
        var opened = 0
        val screen = PreferenceManager(context).createPreferenceScreen(context)

        ZenoSettings.installMenu(context, screen, SidebarTier.Tablet, onWhatsNew = { opened++ }) {}

        val row = screen.findPreference<Preference>(ZenoSettings.WHATS_NEW_KEY)!!
        assertEquals(context.getString(R.string.zeno_updates), row.title)
        row.performClick()
        assertEquals(1, opened)
    }
}
