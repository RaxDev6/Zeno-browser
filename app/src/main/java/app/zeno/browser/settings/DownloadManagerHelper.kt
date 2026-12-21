/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.core.net.toUri
import mozilla.components.feature.downloads.ui.DownloaderApp
import mozilla.components.support.utils.BrowsersCache
import mozilla.components.support.utils.ext.packageManagerCompatHelper
import java.util.Locale

/** User-selectable download manager mode. */
enum class DownloadManagerMode(val storageValue: String) {
    /** Zeno's built-in download manager (default). */
    ZENO("zeno"),

    /** Always forward supported downloads to a specific external app. */
    EXTERNAL("external"),

    /** Prompt the user to choose between Zeno and compatible external apps each time. */
    ASK("ask"),
    ;

    companion object {
        fun fromStorageValue(value: String?): DownloadManagerMode =
            entries.firstOrNull { it.storageValue == value } ?: ZENO
    }
}

/** Represents an installed external app that can receive download intents. */
data class CompatibleDownloadApp(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
)

/**
 * Helper for discovering compatible external download managers and checking availability.
 */
object DownloadManagerHelper {
    private val PROBE_MIME_TYPES = listOf(
        "application/octet-stream",
        "application/pdf",
        "application/zip",
        "application/vnd.android.package-archive",
    )

    private const val PROBE_URL = "https://example.com/file.bin"

    /** Returns installed non-browser apps that advertise support for downloading/viewing files via HTTP(S). */
    fun getCompatibleExternalDownloaders(context: Context): List<CompatibleDownloadApp> {
        val pm = context.packageManager
        val browsers = BrowsersCache.all(context)
        val seenPackages = mutableSetOf<String>()
        val results = mutableListOf<CompatibleDownloadApp>()

        for (mimeType in PROBE_MIME_TYPES) {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(PROBE_URL.toUri(), mimeType)
            }
            val resolvers = runCatching {
                context.packageManagerCompatHelper.queryIntentActivitiesCompat(intent, PackageManager.MATCH_ALL)
            }.getOrDefault(emptyList())

            for (info in resolvers) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || !seenPackages.add(pkg)) continue
                if (browsers.isInstalled(pkg)) continue

                val appName = runCatching {
                    pm.getApplicationLabel(info.activityInfo.applicationInfo).toString()
                }.getOrDefault(pkg)
                val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

                results.add(
                    CompatibleDownloadApp(
                        packageName = pkg,
                        appName = appName,
                        icon = icon,
                    ),
                )
            }
        }

        return results.sortedBy { it.appName.lowercase(Locale.ROOT) }
    }

    /** Finds a matching [DownloaderApp] for [preferredPackage] from the resolved list. */
    fun findMatchingDownloader(
        apps: List<DownloaderApp>,
        preferredPackage: String,
    ): DownloaderApp? {
        if (preferredPackage.isBlank()) return null
        return apps.firstOrNull { it.packageName == preferredPackage }
    }

    /** Returns true if [packageName] is installed and enabled. */
    fun isAppInstalled(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return try {
            context.packageManager.getApplicationInfo(packageName, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
