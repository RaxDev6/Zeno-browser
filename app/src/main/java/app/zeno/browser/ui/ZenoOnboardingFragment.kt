/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.ui

import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import app.zeno.browser.ZenoTour
import app.zeno.browser.ZenoWhatsNew
import mozilla.components.compose.base.theme.Theme
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.hideToolbar
import org.mozilla.fenix.ext.nav
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Full-screen root navigation destination hosting Zeno's first-launch setup flow.
 *
 * Keeping setup as its own NavHost fragment ensures HomeFragment is never created,
 * composed, or flashed until onboarding is genuinely completed.
 */
class ZenoOnboardingFragment : Fragment() {
    private var launchingAuth = false
    private var pendingNavigateHomeOnResume = false
    private var hasNavigatedHome = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setContent {
                FirefoxTheme(theme = tourTheme()) {
                    ZenoTourContent(
                        onClose = { navigateToHomeOnce() },
                        onAuthLaunchStarted = { launchingAuth = true },
                        activity = requireActivity(),
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        hideToolbar()
        if (pendingNavigateHomeOnResume) {
            pendingNavigateHomeOnResume = false
            navigateToHomeOnce()
        }
    }

    override fun onStop() {
        super.onStop()
        if (launchingAuth) {
            launchingAuth = false
            pendingNavigateHomeOnResume = true
        }
    }

    private fun navigateToHomeOnce() {
        if (hasNavigatedHome || !isAdded) return
        hasNavigatedHome = true

        val appContext = requireContext().applicationContext
        if (!ZenoTour.hasSeen(appContext)) {
            ZenoTour.markCompleted(appContext, markJustCompleted = true)
        }

        findNavController().nav(
            id = R.id.zenoOnboardingFragment,
            directions = ZenoOnboardingFragmentDirections.actionHome(),
        )

        activity?.let { ZenoWhatsNew.maybeShow(it) }
    }

    private fun tourTheme(): Theme {
        val night =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        return when {
            requireComponents.appStore.state.mode.isPrivate -> Theme.Private
            night -> Theme.Dark
            else -> Theme.Light
        }
    }
}
