/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetDialog
import mozilla.components.support.utils.ext.packageManagerCompatHelper
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.databinding.DialogZenoSupportUpiBinding
import org.mozilla.fenix.databinding.FragmentAboutBinding
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.openToBrowser
import org.mozilla.fenix.ext.showToolbarWithIconButton
import org.mozilla.fenix.utils.Settings
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import org.mozilla.geckoview.BuildConfig as GeckoViewBuildConfig

/** Displays dynamically fetched version, OS, legal information, and developer support options for Zeno. */
class AboutFragment(private val toastHandler: ToastHandler = DefaultToastHandler()) :
    Fragment(), SystemInsetsPaddedFragment {

    private lateinit var appName: String
    private var _binding: FragmentAboutBinding? = null
    private var previousActionBarBackground: Drawable? = null

    private val binding
        get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentAboutBinding.inflate(inflater, container, false)
        appName = getString(R.string.app_name)

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupDebugMenu(binding.cardAppVersion, view.context.components.settings, lifecycle)
        populateAboutCards()

        binding.cardSupportDeveloper.setOnClickListener {
            showSupportDialog()
        }
    }

    override fun onResume() {
        super.onResume()
        val toolbar = activity?.findViewById<View>(R.id.navigationToolbar)
        if (toolbar != null) {
            previousActionBarBackground = toolbar.background
            toolbar.setBackgroundColor(
                ContextCompat.getColor(requireContext(), R.color.zeno_about_background),
            )
        }

        showToolbarWithIconButton(
            title = getString(R.string.preferences_about, appName),
            contentDescription = getString(R.string.zeno_support_dialog_close),
            iconResId = iconsR.drawable.mozac_ic_cross_24,
            onClick = { findNavController().openToBrowser() },
        )
    }

    override fun onPause() {
        super.onPause()
        val toolbar = activity?.findViewById<View>(R.id.navigationToolbar)
        if (toolbar != null) {
            toolbar.background = previousActionBarBackground
        }
        previousActionBarBackground = null
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    /**
     * Sets up the secret debug menu trigger on the application version card.
     */
    @VisibleForTesting
    internal fun setupDebugMenu(view: View, settings: Settings, lifecycle: Lifecycle) {
        val secretDebugMenuTrigger =
            SecretDebugMenuTrigger(
                onLogoClicked = { clicksLeft -> onLogoClicked(view.context, clicksLeft) },
                onDebugMenuActivated = { onDebugMenuActivated(view.context, settings) },
            )

        if (!settings.showSecretDebugMenuThisSession) {
            view.setOnClickListener {
                secretDebugMenuTrigger.onClick()
            }
        }

        lifecycle.addObserver(secretDebugMenuTrigger)
    }

    /** Handles a click on the application version card for debug menu activation. */
    @VisibleForTesting
    internal fun onLogoClicked(context: Context, clicksLeft: Int) {
        toastHandler.showToast(
            context,
            context.getString(R.string.about_debug_menu_toast_progress, clicksLeft),
            Toast.LENGTH_SHORT,
        )
    }

    /** Handles the activation of the debug menu. */
    @VisibleForTesting
    internal fun onDebugMenuActivated(context: Context, settings: Settings) {
        settings.showSecretDebugMenuThisSession = true
        toastHandler.showToast(
            context,
            context.getString(R.string.about_debug_menu_toast_done),
            Toast.LENGTH_LONG,
        )
    }

    private fun populateAboutCards() {
        val context = requireContext()

        val (versionName, versionCode) = try {
            val packageInfo = context.packageManagerCompatHelper.getPackageInfoCompat(context.packageName, 0)
            val name = packageInfo.versionName.orEmpty()
            val code = PackageInfoCompat.getLongVersionCode(packageInfo).toString()
            name to code
        } catch (e: PackageManager.NameNotFoundException) {
            "" to ""
        }

        val engineVersion = buildString {
            append(GeckoViewBuildConfig.MOZ_APP_VERSION)
            if (GeckoViewBuildConfig.MOZ_APP_BUILDID.isNotBlank()) {
                append("-")
                append(GeckoViewBuildConfig.MOZ_APP_BUILDID)
            }
        }

        binding.aboutAppVersion.text = getString(
            R.string.zeno_about_card_app_version_line,
            appName,
            versionName,
            versionCode,
        )
        binding.aboutEngineVersion.text = getString(
            R.string.zeno_about_card_engine_line,
            engineVersion,
        )

        val buildIdentifier = Build.ID.takeIf { it.isNotBlank() } ?: Build.DISPLAY
        binding.aboutOsVersion.text = getString(
            R.string.zeno_about_card_os_android_line,
            Build.VERSION.RELEASE,
        )
        binding.aboutOsBuild.text = getString(
            R.string.zeno_about_card_os_build_line,
            buildIdentifier,
        )

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        binding.aboutLegalCopyright.text = getString(
            R.string.zeno_about_card_legal_copyright,
            currentYear,
        )
    }

    private fun showSupportDialog() {
        showSupportDialog(requireContext(), layoutInflater, toastHandler)
    }

    companion object {
        private const val SUPPORT_UPI_ID = "shreyas.rakshe@superyes"
        private const val SUPPORT_PAYEE_NAME = "Shreyas Santosh Rakshe"
        private const val SUPPORT_QR_CACHE_FILE_NAME = "zeno_support_upi_qr.jpg"

        /** Shows the Support Zeno (UPI QR) bottom sheet from About or Settings. */
        fun showSupportDialog(
            context: Context,
            layoutInflater: LayoutInflater,
            toastHandler: ToastHandler = DefaultToastHandler(),
        ) {
            val dialog = BottomSheetDialog(context)
            val dialogBinding = DialogZenoSupportUpiBinding.inflate(layoutInflater)
            dialog.setContentView(dialogBinding.root)

            dialogBinding.supportOpenUpiButton.setOnClickListener {
                openUpiApp(context, toastHandler)
            }
            dialogBinding.supportCloseButton.setOnClickListener {
                dialog.dismiss()
            }

            dialog.show()
        }

        private fun openUpiApp(context: Context, toastHandler: ToastHandler) {
            if (SUPPORT_UPI_ID.isNotBlank()) {
                val upiUri = Uri.Builder()
                    .scheme("upi")
                    .authority("pay")
                    .appendQueryParameter("pa", SUPPORT_UPI_ID)
                    .appendQueryParameter("pn", SUPPORT_PAYEE_NAME)
                    .appendQueryParameter("cu", "INR")
                    .build()

                val intent = Intent(Intent.ACTION_VIEW, upiUri)
                try {
                    context.startActivity(
                        Intent.createChooser(
                            intent,
                            context.getString(R.string.zeno_support_upi_chooser_title),
                        ),
                    )
                    return
                } catch (_: ActivityNotFoundException) {
                    toastHandler.showToast(
                        context,
                        context.getString(R.string.zeno_support_upi_unavailable),
                        Toast.LENGTH_SHORT,
                    )
                    return
                }
            }

            try {
                val qrFile = File(context.cacheDir, SUPPORT_QR_CACHE_FILE_NAME)
                context.resources.openRawResource(R.drawable.zeno_support_upi_qr).use { input ->
                    FileOutputStream(qrFile).use { output ->
                        input.copyTo(output)
                    }
                }
                val qrUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    qrFile,
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, qrUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(
                        shareIntent,
                        context.getString(R.string.zeno_support_upi_chooser_title),
                    ),
                )
            } catch (_: Exception) {
                toastHandler.showToast(
                    context,
                    context.getString(R.string.zeno_support_upi_unavailable),
                    Toast.LENGTH_SHORT,
                )
            }
        }
    }

    /** Helper functions for handling Toast messages. */
    interface ToastHandler {
        /**
         * Displays a Toast message to the user.
         */
        fun showToast(context: Context, message: String, duration: Int)
    }

    /** Default implementation of the [ToastHandler] interface. */
    class DefaultToastHandler : ToastHandler {
        private var currentToast: Toast? = null

        override fun showToast(context: Context, message: String, duration: Int) {
            cancelCurrentToast()
            val toast = Toast.makeText(context.applicationContext, message, duration)
            currentToast = toast
            toast.show()
        }

        /** Cancels the currently shown Toast, if any. */
        fun cancelCurrentToast() {
            currentToast?.cancel()
            currentToast = null
        }
    }
}
