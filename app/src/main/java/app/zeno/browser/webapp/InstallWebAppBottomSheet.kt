/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.concept.engine.manifest.WebAppManifest
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.theme.FirefoxTheme
import java.net.URL

/**
 * Bottom sheet opened from the existing 3-dot "Install app / Add web shortcut" menu item.
 * Offers:
 * - "Install as app" (https only, shell APK built & signed on-device)
 * - "Add shortcut" (existing WebAppUseCases code path, unchanged)
 * - "Open" and "Update" when the site is already installed as a shell APK
 */
private sealed class InstallSheetState {
    data object Idle : InstallSheetState()
    data class Working(val label: String) : InstallSheetState()
    data class Installed(val record: ShellWebAppRecord) : InstallSheetState()
    data object Cancelled : InstallSheetState()
    data class Error(val message: String, val needsInstallPermission: Boolean = false) : InstallSheetState()
}

class InstallWebAppBottomSheet : BottomSheetDialogFragment() {
    companion object {
        const val TAG = "InstallWebAppBottomSheet"
        private const val MAX_ICON_BYTES = 5 * 1024 * 1024 // 5 MB
        private const val MAX_ICON_DIMENSION = 1024
        private const val STATE_APP_NAME = "state_app_name"
        private const val STATE_CURRENT_URL = "state_current_url"
        private const val STATE_PENDING_INSTALL_AFTER_PERMISSION = "state_pending_install_after_permission"

        fun show(fragmentManager: FragmentManager) {
            if (fragmentManager.isDestroyed || fragmentManager.isStateSaved) return
            if (fragmentManager.findFragmentByTag(TAG) != null) return
            runCatching {
                InstallWebAppBottomSheet().show(fragmentManager, TAG)
            }.onFailure {
                Log.w(TAG, "Failed to show InstallWebAppBottomSheet", it)
            }
        }
    }

    private var sheetState by mutableStateOf<InstallSheetState>(InstallSheetState.Idle)
    private var installedRecord by mutableStateOf<ShellWebAppRecord?>(null)
    private var previewBitmap by mutableStateOf<Bitmap?>(null)
    private var sourceIconBitmap by mutableStateOf<Bitmap?>(null)
    private var appName by mutableStateOf("")
    private var currentUrl by mutableStateOf("")
    private var currentHost by mutableStateOf("")
    private var preferredBgColor by mutableStateOf<Int?>(null)
    private var isHttpsEligible by mutableStateOf(false)
    private var isLegacyPwaInstallable by mutableStateOf(false)
    private var pendingInstallAfterPermission = false

    private val unknownAppsSettingsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (!pendingInstallAfterPermission) return@registerForActivityResult
            pendingInstallAfterPermission = false
            val ctx = context?.applicationContext ?: return@registerForActivityResult
            if (ctx.packageManager.canRequestPackageInstalls()) {
                startBuildAndInstall()
            } else {
                sheetState = InstallSheetState.Error(
                    message = "Allow Zeno to install unknown apps, then tap Retry.",
                    needsInstallPermission = true,
                )
            }
        }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
        }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    InstallWebAppSheetContent(
                        appName = appName,
                        host = currentHost,
                        previewIcon = previewBitmap,
                        isHttpsEligible = isHttpsEligible,
                        installedRecord = installedRecord,
                        state = sheetState,
                        onNameChange = { appName = it },
                        onInstallOrUpdate = { startBuildAndInstall() },
                        onOpenInstalled = {
                            val ctx = context ?: return@InstallWebAppSheetContent
                            val record = installedRecord ?: return@InstallWebAppSheetContent
                            if (WebAppRegistry.launchInstalledApp(ctx, record)) {
                                dismissAllowingStateLoss()
                            } else {
                                installedRecord = WebAppRegistry.findByUrl(ctx, currentUrl)
                                sheetState = InstallSheetState.Error("App could not be opened. Try reinstalling.")
                            }
                        },
                        onAddShortcut = { runExistingAddShortcut() },
                        onOpenInstallSettings = { openUnknownAppsSettings() },
                        onDismiss = { dismissAllowingStateLoss() },
                    )
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val tab = requireComponents.core.store.state.selectedTab
        if (tab == null || WebAppRegistry.isDisabledPageUrl(tab.content.url)) {
            dismissAllowingStateLoss()
            return
        }

        val manifest = tab.content.webAppManifest
        pendingInstallAfterPermission = savedInstanceState?.getBoolean(STATE_PENDING_INSTALL_AFTER_PERMISSION, false) ?: false
        val savedUrl = savedInstanceState?.getString(STATE_CURRENT_URL)
        val startUrl = savedUrl?.takeIf { !WebAppRegistry.isDisabledPageUrl(it) }
            ?: resolveStartUrl(tab, manifest)
        currentUrl = startUrl
        currentHost = runCatching { startUrl.toUri().host.orEmpty() }
            .onFailure { Log.w(TAG, "Failed to parse host for $startUrl", it) }
            .getOrDefault("")
        isHttpsEligible = WebAppRegistry.isEligibleHttpsUrl(startUrl)
        isLegacyPwaInstallable = requireComponents.useCases.webAppUseCases.isInstallable()

        val existing = WebAppRegistry.findByUrl(requireContext(), startUrl)
        installedRecord = existing

        val defaultLabel = existing?.appName?.takeIf { it.isNotBlank() }
            ?: manifest?.shortName?.takeIf { it.isNotBlank() }
            ?: manifest?.name?.takeIf { it.isNotBlank() }
            ?: tab.content.title.takeIf { it.isNotBlank() }
            ?: currentHost.ifBlank { startUrl }
        appName = savedInstanceState?.getString(STATE_APP_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: defaultLabel

        preferredBgColor = manifest?.backgroundColor ?: manifest?.themeColor

        val initialIcon = tab.content.icon
        sourceIconBitmap = initialIcon
        viewLifecycleOwner.lifecycleScope.launch {
            val initialPreview = withContext(Dispatchers.Default) {
                runCatching {
                    AdaptiveIconGenerator.generate(initialIcon, defaultLabel, preferredBgColor).previewBitmap
                }.onFailure {
                    Log.w(TAG, "Failed to generate initial icon preview", it)
                }.getOrNull()
            }
            if (initialPreview != null) {
                previewBitmap = initialPreview
            }
        }

        // Try loading a higher-resolution manifest icon in the background.
        if (manifest != null && manifest.icons.isNotEmpty()) {
            viewLifecycleOwner.lifecycleScope.launch {
                val manifestBitmap = loadBestManifestIcon(manifest)
                if (manifestBitmap != null) {
                    sourceIconBitmap = manifestBitmap
                    val updatedPreview = withContext(Dispatchers.Default) {
                        runCatching {
                            AdaptiveIconGenerator.generate(
                                manifestBitmap,
                                appName.ifBlank { defaultLabel },
                                preferredBgColor,
                            ).previewBitmap
                        }.onFailure {
                            Log.w(TAG, "Failed to generate manifest icon preview", it)
                        }.getOrNull()
                    }
                    if (updatedPreview != null) {
                        previewBitmap = updatedPreview
                    }
                }
            }
        }

        val targetPackageName = WebAppRegistry.packageNameForUrl(startUrl)
        viewLifecycleOwner.lifecycleScope.launch {
            ShellApkInstaller.events.collectLatest { event ->
                when (event) {
                    is ShellInstallEvent.Success -> {
                        if (event.packageName == targetPackageName) {
                            installedRecord = event.record
                            sheetState = InstallSheetState.Installed(event.record)
                        }
                    }
                    is ShellInstallEvent.Cancelled -> {
                        if (event.packageName == targetPackageName) {
                            sheetState = InstallSheetState.Cancelled
                        }
                    }
                    is ShellInstallEvent.Failed -> {
                        if (event.packageName == targetPackageName) {
                            sheetState = InstallSheetState.Error(event.message)
                        }
                    }
                }
            }
        }
    }

    private fun resolveStartUrl(tab: TabSessionState, manifest: WebAppManifest?): String {
        val tabUrl = tab.content.url
        val manifestStart = manifest?.startUrl?.takeIf { it.isNotBlank() } ?: return tabUrl
        return if (WebAppRegistry.isEligibleHttpsUrl(manifestStart)) {
            manifestStart
        } else {
            tabUrl
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_APP_NAME, appName)
        outState.putBoolean(STATE_PENDING_INSTALL_AFTER_PERMISSION, pendingInstallAfterPermission)
        if (currentUrl.isNotBlank()) {
            outState.putString(STATE_CURRENT_URL, currentUrl)
        }
    }

    private suspend fun loadBestManifestIcon(manifest: WebAppManifest): Bitmap? = withContext(Dispatchers.IO) {
        val best = manifest.icons
            .filter { it.src.startsWith("https://") }
            .maxByOrNull { icon -> icon.sizes.maxOfOrNull { it.width } ?: 0 }
            ?: return@withContext null
        try {
            val conn = URL(best.src).openConnection().apply {
                connectTimeout = 5000
                readTimeout = 5000
            }
            val bytes = conn.getInputStream().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_ICON_BYTES) {
                        Log.w(TAG, "Manifest icon exceeds ${MAX_ICON_BYTES} bytes: ${best.src}")
                        return@withContext null
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                Log.w(TAG, "Invalid manifest icon dimensions for ${best.src}")
                return@withContext null
            }
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > MAX_ICON_DIMENSION ||
                boundsOpts.outHeight / sampleSize > MAX_ICON_DIMENSION
            ) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Out of memory decoding manifest icon: ${best.src}", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load manifest icon: ${best.src}", e)
            null
        }
    }

    private fun startBuildAndInstall() {
        val ctx = context?.applicationContext ?: return
        val name = appName.trim().ifBlank { currentHost.ifBlank { "Web App" } }
        if (!WebAppRegistry.isEligibleHttpsUrl(currentUrl)) {
            sheetState = InstallSheetState.Error("Only https websites can be installed as an app.")
            return
        }

        if (!ctx.packageManager.canRequestPackageInstalls()) {
            pendingInstallAfterPermission = true
            sheetState = InstallSheetState.Error(
                message = "Allow Zeno to install unknown apps to continue installing.",
                needsInstallPermission = true,
            )
            openUnknownAppsSettings()
            return
        }

        val packageName = WebAppRegistry.packageNameForUrl(currentUrl)
        val nextVersion = (installedRecord?.versionCode ?: 0) + 1
        val targetZenoPackage = ctx.packageName

        sheetState = InstallSheetState.Working("Building app package…")

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val layers = withContext(Dispatchers.Default) {
                    AdaptiveIconGenerator.generate(sourceIconBitmap, name, preferredBgColor)
                }
                previewBitmap = layers.previewBitmap

                sheetState = InstallSheetState.Working("Signing app package…")
                val buildResult = withContext(Dispatchers.IO) {
                    ShellApkBuilder.buildAndSign(
                        ctx,
                        ShellApkBuilder.BuildRequest(
                            packageName = packageName,
                            appName = name,
                            versionCode = nextVersion,
                            targetZenoPackage = targetZenoPackage,
                            foregroundPng = layers.foregroundPng,
                            backgroundPng = layers.backgroundPng,
                        ),
                    )
                }

                val iconFileName = withContext(Dispatchers.IO) {
                    WebAppRegistry.saveIcon(ctx, packageName, layers.previewBitmap)
                }

                val pendingRecord = ShellWebAppRecord(
                    packageName = packageName,
                    certSha256Hex = buildResult.certSha256Hex,
                    url = currentUrl,
                    originKey = WebAppRegistry.originKeyForUrl(currentUrl),
                    appName = name,
                    versionCode = nextVersion,
                    iconFileName = iconFileName,
                )

                sheetState = InstallSheetState.Working("Waiting for install confirmation…")
                withContext(Dispatchers.IO) {
                    ShellApkInstaller.install(ctx, buildResult.apkFile, pendingRecord)
                }
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "Out of memory building web app package", e)
                sheetState = InstallSheetState.Error(
                    "Not enough memory to build app icon or package. Please try again.",
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to build or install web app package", e)
                sheetState = InstallSheetState.Error(
                    e.message?.takeIf { it.isNotBlank() } ?: "Could not build app package.",
                )
            }
        }
    }

    private fun runExistingAddShortcut() {
        val customName = appName.trim().takeIf { it.isNotBlank() }
        val activity = activity ?: return
        val webAppUseCases = activity.components.useCases.webAppUseCases
        val legacyInstallable = isLegacyPwaInstallable
        activity.lifecycleScope.launch {
            if (legacyInstallable) {
                webAppUseCases.addToHomescreen()
            } else {
                webAppUseCases.addToHomescreen(customName)
            }
        }
        dismissAllowingStateLoss()
    }

    private fun openUnknownAppsSettings() {
        val ctx = context ?: return
        pendingInstallAfterPermission = true
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${ctx.packageName}"),
        )
        runCatching { unknownAppsSettingsLauncher.launch(intent) }
            .onFailure {
                pendingInstallAfterPermission = false
                Log.w(TAG, "Unable to open unknown apps settings", it)
                sheetState = InstallSheetState.Error(
                    message = "Could not open install permission settings. Enable it in Android Settings.",
                    needsInstallPermission = true,
                )
            }
    }
}

@Composable
private fun InstallWebAppSheetContent(
    appName: String,
    host: String,
    previewIcon: Bitmap?,
    isHttpsEligible: Boolean,
    installedRecord: ShellWebAppRecord?,
    state: InstallSheetState,
    onNameChange: (String) -> Unit,
    onInstallOrUpdate: () -> Unit,
    onOpenInstalled: () -> Unit,
    onAddShortcut: () -> Unit,
    onOpenInstallSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isWorking = state is InstallSheetState.Working
    val isCancelled = state is InstallSheetState.Cancelled
    val isError = state is InstallSheetState.Error
    val isInstalledNow = state is InstallSheetState.Installed

    val statusText: String? = when (state) {
        is InstallSheetState.Working -> state.label
        is InstallSheetState.Error -> state.message
        is InstallSheetState.Cancelled -> "Installation was cancelled. You can retry or add a home screen shortcut instead."
        is InstallSheetState.Installed -> "Installed. Tap Open to launch fullscreen."
        is InstallSheetState.Idle -> null
    }
    val needsPermission = (state as? InstallSheetState.Error)?.needsInstallPermission == true

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (previewIcon != null && !previewIcon.isRecycled) {
                    Image(
                        bitmap = previewIcon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = appName.trim().firstOrNull()?.uppercase() ?: "W",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (installedRecord != null) "Web app installed" else "Add to Home screen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (host.isNotBlank()) {
                        Text(
                            text = host,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = appName,
                onValueChange = onNameChange,
                label = { Text("App name") },
                singleLine = true,
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth(),
            )

            if (isWorking) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = statusText.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else if (statusText != null) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else if (isInstalledNow) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            if (needsPermission) {
                OutlinedButton(
                    onClick = onOpenInstallSettings,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open install permission settings")
                }
            }

            when {
                isWorking -> {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                installedRecord != null && !isError && !isCancelled -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onInstallOrUpdate,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Update")
                        }
                        Button(
                            onClick = onOpenInstalled,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Open")
                        }
                    }
                }
                isError || isCancelled -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onAddShortcut,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Add shortcut")
                        }
                        Button(
                            onClick = onInstallOrUpdate,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Retry")
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onAddShortcut,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Add shortcut")
                        }
                        if (isHttpsEligible) {
                            Button(
                                onClick = onInstallOrUpdate,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Install as app")
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    }
}
