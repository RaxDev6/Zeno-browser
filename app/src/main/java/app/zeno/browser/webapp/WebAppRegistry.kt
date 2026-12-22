/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import app.zeno.browser.allowDiskReads
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

data class ShellWebAppRecord(
    val packageName: String,
    val certSha256Hex: String,
    val url: String,
    val originKey: String,
    val appName: String,
    val versionCode: Int,
    val iconFileName: String? = null,
)

/**
 * Persists installed shell web apps separately from Fenix's legacy webAppManifestStorage
 * and strictly validates callers of [WebAppActivity].
 */
object WebAppRegistry {
    private const val TAG = "ZenoWebAppRegistry"
    private const val PREFS_NAME = "zeno_shell_webapps"
    private const val KEY_RECORDS = "records_json"
    private const val ICONS_DIR = "shell_webapp_icons"

    // Debug-only prototype allowlist for the standalone :shell debug APK.
    // Never active in release builds.
    private const val DEBUG_SHELL_PACKAGE = "app.zeno.shell.debug"
    private const val DEBUG_SHELL_CERT_SHA256 =
        "0E9F5CF28032FAC1F30128D43C1A96D69EB0D42840065A20E9933E6701F8DED3"
    private const val DEBUG_SHELL_TEST_URL = "https://example.com"

    private val INTERNAL_SCHEMES = setOf(
        "about",
        "chrome",
        "resource",
        "moz-extension",
        "file",
        "data",
        "javascript",
        "view-source",
        "content",
    )

    fun isDisabledPageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return true
        val trimmed = url.trim()
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return true
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return true
        if (scheme in INTERNAL_SCHEMES) return true
        return uri.host.isNullOrBlank()
    }

    fun isEligibleHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        return scheme == "https" && !uri.host.isNullOrBlank()
    }

    fun originKeyForUrl(url: String): String {
        val uri = Uri.parse(url.trim())
        val scheme = (uri.scheme ?: "https").lowercase(Locale.US)
        val host = (uri.host ?: "").lowercase(Locale.US)
        val port = uri.port
        return if (port != -1 && !((scheme == "https" && port == 443) || (scheme == "http" && port == 80))) {
            "$scheme://$host:$port"
        } else {
            "$scheme://$host"
        }
    }

    fun packageNameForUrl(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(originKeyForUrl(url).toByteArray(Charsets.UTF_8))
        val shortHex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "app.zeno.webapp.s$shortHex"
    }

    @Synchronized
    fun getAll(context: Context): List<ShellWebAppRecord> {
        val raw = allowDiskReads {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getString(KEY_RECORDS, null)
        } ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("packageName")
                    val cert = obj.optString("certSha256Hex")
                    val url = obj.optString("url")
                    val originKey = obj.optString("originKey").ifBlank { originKeyForUrl(url) }
                    val appName = obj.optString("appName")
                    val versionCode = obj.optInt("versionCode", 1)
                    val iconFile = obj.optString("iconFileName").takeIf { it.isNotBlank() }
                    if (pkg.isNotBlank() && cert.isNotBlank() && url.isNotBlank()) {
                        add(ShellWebAppRecord(pkg, cert, url, originKey, appName, versionCode, iconFile))
                    }
                }
            }
        }.getOrElse {
            Log.e(TAG, "Failed to parse stored web app records", it)
            emptyList()
        }
    }

    @Synchronized
    fun save(context: Context, record: ShellWebAppRecord) {
        val updated = getAll(context).filterNot {
            it.packageName == record.packageName || it.originKey == record.originKey
        } + record
        writeAll(context, updated)
    }

    @Synchronized
    fun remove(context: Context, packageName: String) {
        val current = getAll(context)
        val removed = current.filter { it.packageName == packageName }
        if (removed.isEmpty()) return
        removed.forEach { rec ->
            rec.iconFileName?.let { fileName ->
                runCatching { File(iconsDir(context), fileName).delete() }
            }
        }
        writeAll(context, current.filterNot { it.packageName == packageName })
    }

    fun findByPackage(context: Context, packageName: String): ShellWebAppRecord? =
        getAll(context).firstOrNull { it.packageName == packageName }

    fun findByUrl(context: Context, url: String?): ShellWebAppRecord? {
        if (!isEligibleHttpsUrl(url)) return null
        val targetOrigin = originKeyForUrl(url!!)
        val record = getAll(context).firstOrNull { it.originKey == targetOrigin } ?: return null
        if (!isPackageInstalled(context, record.packageName)) {
            remove(context, record.packageName)
            return null
        }
        return record
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean =
        runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)

    fun saveIcon(context: Context, packageName: String, bitmap: Bitmap): String? {
        return runCatching {
            val dir = iconsDir(context)
            if (!dir.exists()) dir.mkdirs()
            val fileName = "$packageName.png"
            val file = File(dir, fileName)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            fileName
        }.onFailure {
            Log.w(TAG, "Failed to save icon for $packageName", it)
        }.getOrNull()
    }

    fun loadIcon(context: Context, record: ShellWebAppRecord): Bitmap? {
        val fileName = record.iconFileName ?: return null
        val file = File(iconsDir(context), fileName)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }
            .onFailure { Log.w(TAG, "Failed to decode icon for ${record.packageName}", it) }
            .getOrNull()
    }

    fun launchInstalledApp(context: Context, record: ShellWebAppRecord): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(record.packageName)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.onFailure {
            Log.w(TAG, "Failed to launch installed web app ${record.packageName}", it)
        }.getOrDefault(false)
    }

    /**
     * Verifies callingPackage + APK signing certificate SHA-256 + saved https URL.
     * Returns null if any check fails.
     */
    fun verifyCaller(context: Context, callingPackage: String?): ShellWebAppRecord? {
        if (callingPackage.isNullOrBlank()) {
            Log.w(TAG, "Rejected caller with null/blank callingPackage")
            return null
        }

        val record = findByPackage(context, callingPackage) ?: debugAllowlistRecord(callingPackage)
        if (record == null) {
            Log.w(TAG, "Rejected unallowlisted package: $callingPackage")
            return null
        }

        if (!isEligibleHttpsUrl(record.url)) {
            Log.w(TAG, "Rejected non-https or invalid URL for $callingPackage")
            return null
        }

        val expectedBytes = hexToBytes(record.certSha256Hex) ?: run {
            Log.w(TAG, "Invalid stored certificate fingerprint for $callingPackage")
            return null
        }

        val actualDigests = getSigningCertSha256Digests(context.packageManager, callingPackage)
        if (actualDigests.isEmpty() || actualDigests.none { MessageDigest.isEqual(it, expectedBytes) }) {
            Log.w(TAG, "Rejected caller due to signing certificate mismatch: $callingPackage")
            return null
        }

        return record
    }

    private fun debugAllowlistRecord(packageName: String): ShellWebAppRecord? {
        if (!BuildConfig.DEBUG) return null
        if (packageName != DEBUG_SHELL_PACKAGE) return null
        return ShellWebAppRecord(
            packageName = DEBUG_SHELL_PACKAGE,
            certSha256Hex = DEBUG_SHELL_CERT_SHA256,
            url = DEBUG_SHELL_TEST_URL,
            originKey = originKeyForUrl(DEBUG_SHELL_TEST_URL),
            appName = "Zeno Shell",
            versionCode = 1,
            iconFileName = null,
        )
    }

    @Suppress("DEPRECATION")
    private fun getSigningCertSha256Digests(pm: PackageManager, packageName: String): List<ByteArray> {
        return runCatching {
            val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo ?: return emptyList()
            val signers = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            } ?: return emptyList()
            val sha = MessageDigest.getInstance("SHA-256")
            signers.map { sig -> sha.digest(sig.toByteArray()) }
        }.getOrElse {
            Log.w(TAG, "Failed to read signing certificates for $packageName", it)
            emptyList()
        }
    }

    private fun iconsDir(context: Context): File = File(context.applicationContext.filesDir, ICONS_DIR)

    private fun writeAll(context: Context, records: List<ShellWebAppRecord>) {
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("packageName", rec.packageName)
                    put("certSha256Hex", rec.certSha256Hex)
                    put("url", rec.url)
                    put("originKey", rec.originKey)
                    put("appName", rec.appName)
                    put("versionCode", rec.versionCode)
                    if (rec.iconFileName != null) {
                        put("iconFileName", rec.iconFileName)
                    }
                },
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECORDS, arr.toString())
            .apply()
    }

    fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02X".format(it) }

    private fun hexToBytes(hex: String): ByteArray? {
        val clean = hex.replace(":", "").trim()
        if (clean.length != 64 || clean.length % 2 != 0) return null
        return runCatching {
            ByteArray(clean.length / 2) { i ->
                clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }.onFailure {
            Log.w(TAG, "Failed to parse hex certificate fingerprint", it)
        }.getOrNull()
    }
}
