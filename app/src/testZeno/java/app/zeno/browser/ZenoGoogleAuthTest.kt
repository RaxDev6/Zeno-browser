/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.util.Base64
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.zeno.browser.settings.ZenoGoogleAccountDialog
import app.zeno.browser.settings.ZenoGoogleAccountPreference
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import mozilla.components.concept.fetch.Client
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.fenix.R

@RunWith(AndroidJUnit4::class)
class ZenoGoogleAuthTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun resetState() = runBlocking {
        ZenoGoogleAuth.clearLocalSession(context)
    }

    @Test
    fun `extractUserInfo reads subject, email, name, and picture from Google ID token`() {
        val header = base64Url("""{"alg":"RS256","typ":"JWT"}""")
        val payload =
            base64Url(
                """{"sub":"10987654321","email":"zeno.user@gmail.com","name":"Zeno User","picture":"https://example.com/avatar.png"}""",
            )
        val token = "$header.$payload.sig"
        val credential =
            GoogleIdTokenCredential(
                id = "zeno.user@gmail.com",
                idToken = token,
                displayName = "Zeno User",
                familyName = null,
                givenName = null,
                profilePictureUri = null,
                phoneNumber = null,
            )

        val info = ZenoGoogleAuth.extractUserInfo(credential)

        assertEquals("10987654321", info.uid)
        assertEquals("zeno.user@gmail.com", info.email)
        assertEquals("Zeno User", info.displayName)
        assertEquals("https://example.com/avatar.png", info.photoUrl)
    }

    @Test
    fun `signed-out ZenoGoogleAccountPreference shows Sign in to Zeno and Use your Google Account across websites`() {
        val screen = PreferenceManager(context).createPreferenceScreen(context)
        val pref = ZenoGoogleAccountPreference(context)
        screen.addPreference(pref)
        val fakeClient = mockk<Client>(relaxed = true)

        ZenoGoogleAccountDialog.bindPreference(
            context = context,
            scope = TestScope(),
            httpClient = fakeClient,
            preference = pref,
            onUpdated = {},
        )

        assertNull(ZenoGoogleAuth.currentUser(context))
        assertEquals(context.getString(R.string.zeno_google_account_title), pref.title)
        if (ZenoGoogleAuth.isConfigured(context)) {
            assertEquals(context.getString(R.string.zeno_google_account_summary), pref.summary)
            assertTrue(pref.showContinueButton)
            assertFalse(pref.showSignedInActions)
        } else {
            assertEquals(context.getString(R.string.zeno_google_not_configured), pref.summary)
            assertFalse(pref.showContinueButton)
            assertFalse(pref.showSignedInActions)
        }
    }

    @Test
    fun `persisted session restores user across preload and clears on clearLocalSession`() = runBlocking {
        val sample =
            ZenoGoogleAuth.GoogleUserInfo(
                uid = "sub-42",
                displayName = "Alice Zeno",
                email = "alice@gmail.com",
                photoUrl = "https://example.com/alice.png",
            )
        ZenoGoogleAuth.setSignedInUserForTesting(context, sample)
        ZenoGoogleAuth.preload(context)

        val restored = ZenoGoogleAuth.currentUser(context)
        assertEquals(sample, restored)

        val screen = PreferenceManager(context).createPreferenceScreen(context)
        val pref = ZenoGoogleAccountPreference(context)
        screen.addPreference(pref)
        ZenoGoogleAccountDialog.bindPreference(
            context = context,
            scope = TestScope(),
            httpClient = mockk(relaxed = true),
            preference = pref,
            onUpdated = {},
        )
        assertEquals("Alice Zeno", pref.title)
        assertEquals("alice@gmail.com", pref.summary)
        assertFalse(pref.showContinueButton)
        assertTrue(pref.showSignedInActions)

        ZenoGoogleAuth.clearLocalSession(context)
        assertNull(ZenoGoogleAuth.currentUser(context))
    }

    private fun base64Url(json: String): String =
        Base64.encodeToString(
            json.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
}
