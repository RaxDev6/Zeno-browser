/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log

/**
 * Receives PackageInstaller commit status callbacks for generated shell APKs.
 */
class ShellInstallReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "ZenoShellInstallRcvr"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ShellApkInstaller.ACTION_INSTALL_RESULT) return
        val packageName = intent.getStringExtra(ShellApkInstaller.EXTRA_PACKAGE_NAME) ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirmIntent = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if (confirmIntent != null) {
                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(confirmIntent)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to launch install confirmation for $packageName", e)
                    ShellApkInstaller.onResult(
                        context,
                        packageName,
                        PackageInstaller.STATUS_FAILURE,
                        e.message ?: "Unable to show install confirmation",
                    )
                }
            } else {
                Log.w(TAG, "Missing confirmation intent for $packageName")
                ShellApkInstaller.onResult(
                    context,
                    packageName,
                    PackageInstaller.STATUS_FAILURE,
                    "Install confirmation was unavailable.",
                )
            }
            return
        }

        ShellApkInstaller.onResult(context, packageName, status, message)
    }
}
