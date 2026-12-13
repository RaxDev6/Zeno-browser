/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import mozilla.components.browser.state.state.SecurityInfo
import mozilla.components.browser.state.state.createTab
import mozilla.components.concept.engine.manifest.Size
import mozilla.components.concept.engine.manifest.WebAppManifest
import mozilla.components.concept.fetch.Client
import mozilla.components.concept.fetch.Response
import mozilla.components.feature.pwa.ManifestStorage
import mozilla.components.feature.pwa.WebAppShortcutManager
import mozilla.components.feature.pwa.ext.installableManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PwaShortcutSupportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private val dummyClient =
        object : Client() {
            override fun fetch(request: mozilla.components.concept.fetch.Request): Response {
                return Response(request.url, 404, mozilla.components.concept.fetch.MutableHeaders(), Response.Body.empty())
            }
        }

    @Test
    fun `ManifestStorage getManifestCache preserves entry across repeated reads`() {
        val storage = ManifestStorage(context)
        val manifest = WebAppManifest(name = "Demo", startUrl = "https://example.com")
        storage.setManifestCache("https://example.com", manifest)

        assertEquals(manifest, storage.getManifestCache("https://example.com"))
        assertEquals(manifest, storage.getManifestCache("https://example.com"))
    }

    @Test
    fun `buildBasicShortcut falls back to host and generates adaptive icon when session has no icon`() =
        runBlocking {
            val storage = ManifestStorage(context)
            val manager = WebAppShortcutManager(context, dummyClient, storage)
            val session = createTab("https://docs.example.com/page", title = "")

            val shortcut = manager.buildBasicShortcut(context, session, overrideShortcutName = "  ")

            assertEquals("docs.example.com", shortcut.shortLabel)
            assertEquals("docs.example.com", shortcut.longLabel)
            assertNotNull(shortcut.icon)
        }

    @Test
    fun `buildBasicShortcut wraps session favicon into an adaptive icon`() =
        runBlocking {
            val storage = ManifestStorage(context)
            val manager = WebAppShortcutManager(context, dummyClient, storage)
            val favicon = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val session = createTab("https://example.com", title = "Example").let {
                it.copy(content = it.content.copy(icon = favicon))
            }

            val shortcut = manager.buildBasicShortcut(context, session)

            assertEquals("Example", shortcut.shortLabel)
            assertEquals(IconCompat.TYPE_ADAPTIVE_BITMAP, shortcut.icon?.type)
        }

    @Test
    fun `localhost HTTP PWA with valid manifest is installable`() {
        val manifest =
            WebAppManifest(
                name = "Local App",
                startUrl = "http://localhost:8080/",
                display = WebAppManifest.DisplayMode.STANDALONE,
                icons = listOf(WebAppManifest.Icon(src = "http://localhost:8080/icon.png", sizes = listOf(Size(192, 192)))),
            )
        val session =
            createTab("http://localhost:8080/").let {
                it.copy(content = it.content.copy(securityInfo = SecurityInfo.from(false), webAppManifest = manifest))
            }

        assertEquals(manifest, session.installableManifest())
    }
}
