/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Cleans up saved shell web app records when the user uninstalls a shell APK.
 */
class ShellUninstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_FULLY_REMOVED) return
        val packageName = intent.data?.schemeSpecificPart ?: return
        if (packageName.startsWith("app.zeno.webapp.")) {
            WebAppRegistry.remove(context, packageName)
        }
    }
}
