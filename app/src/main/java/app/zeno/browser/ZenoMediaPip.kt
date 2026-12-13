/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.util.Rational
import android.widget.Toast
import mozilla.components.browser.state.state.TabSessionState
import org.mozilla.fenix.R

/**
 * Address-bar Pop-Play (Picture-in-Picture) helper for YouTube and HTML5 video websites.
 */
object ZenoMediaPip {
    private val videoHostPatterns =
        listOf(
            "youtube.com",
            "youtu.be",
            "vimeo.com",
            "twitch.tv",
            "dailymotion.com",
            "netflix.com",
            "primevideo.com",
            "hotstar.com",
            "kick.com",
            "bilibili.com",
        )

    /** Returns true when the tab has active media or is on a supported video site. */
    fun isVideoSupported(tab: TabSessionState?): Boolean {
        if (tab == null) return false
        if (tab.mediaSessionState != null) return true
        val url = tab.content.url.lowercase()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        return videoHostPatterns.any { host -> url.contains(host) }
    }

    /** Enters Android Picture-in-Picture mode for the hosting Activity. */
    fun enterPictureInPicture(context: Context) {
        val activity = context.findActivity() ?: return
        if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            Toast.makeText(activity, R.string.zeno_pip_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val params =
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
            activity.enterPictureInPictureMode(params)
        }.onFailure {
            Toast.makeText(activity, R.string.zeno_pip_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }
}
