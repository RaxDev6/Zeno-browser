/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap

sealed class ShellInstallEvent {
    data class Success(val packageName: String, val record: ShellWebAppRecord) : ShellInstallEvent()
    data class Cancelled(val packageName: String) : ShellInstallEvent()
    data class Failed(val packageName: String, val message: String) : ShellInstallEvent()
}

/**
 * Installs signed shell APKs via Android's PackageInstaller and tracks pending installs
 * so the registry is updated only after confirmed installation.
 */
object ShellApkInstaller {
    private const val TAG = "ZenoShellApkInstaller"
    const val ACTION_INSTALL_RESULT = "app.zeno.browser.webapp.ACTION_SHELL_INSTALL_RESULT"
    const val EXTRA_PACKAGE_NAME = "extra_package_name"

    private val pendingRecords = ConcurrentHashMap<String, ShellWebAppRecord>()
    private val _events = MutableSharedFlow<ShellInstallEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ShellInstallEvent> = _events.asSharedFlow()

    fun install(
        context: Context,
        apkFile: File,
        pendingRecord: ShellWebAppRecord,
    ) {
        val appContext = context.applicationContext
        pendingRecords[pendingRecord.packageName] = pendingRecord

        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(pendingRecord.packageName)
            setSize(apkFile.length())
        }

        var session: PackageInstaller.Session? = null
        try {
            val sessionId = installer.createSession(params)
            session = installer.openSession(sessionId)
            FileInputStream(apkFile).use { input ->
                session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }

            val callbackIntent = Intent(appContext, ShellInstallReceiver::class.java).apply {
                action = ACTION_INSTALL_RESULT
                putExtra(EXTRA_PACKAGE_NAME, pendingRecord.packageName)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                sessionId,
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pendingIntent.intentSender)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install shell APK for ${pendingRecord.packageName}", e)
            runCatching { session?.abandon() }
                .onFailure { Log.w(TAG, "Failed to abandon install session", it) }
            pendingRecords.remove(pendingRecord.packageName)
            _events.tryEmit(
                ShellInstallEvent.Failed(
                    pendingRecord.packageName,
                    e.message ?: "Unable to start installation",
                ),
            )
        } finally {
            runCatching { session?.close() }
                .onFailure { Log.w(TAG, "Failed to close install session", it) }
        }
    }

    internal fun onResult(
        context: Context,
        packageName: String,
        status: Int,
        message: String?,
    ) {
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                val record = pendingRecords.remove(packageName)
                if (record != null) {
                    WebAppRegistry.save(context, record)
                    _events.tryEmit(ShellInstallEvent.Success(packageName, record))
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                pendingRecords.remove(packageName)
                _events.tryEmit(ShellInstallEvent.Cancelled(packageName))
            }
            else -> {
                pendingRecords.remove(packageName)
                _events.tryEmit(
                    ShellInstallEvent.Failed(
                        packageName,
                        message?.takeIf { it.isNotBlank() } ?: "Installation failed (code $status)",
                    ),
                )
            }
        }
    }
}
