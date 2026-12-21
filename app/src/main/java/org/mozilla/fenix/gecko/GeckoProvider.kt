/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.gecko

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineScope
import mozilla.components.browser.engine.gecko.autofill.GeckoAutocompleteStorageDelegate
import mozilla.components.browser.engine.gecko.crash.GeckoCrashPullDelegate
import mozilla.components.browser.engine.gecko.ext.toContentBlockingSetting
import mozilla.components.concept.engine.EngineSession.TrackingProtectionPolicy
import mozilla.components.concept.storage.CreditCardsAddressesStorage
import mozilla.components.concept.storage.LoginsStorage
import mozilla.components.experiment.NimbusExperimentDelegate
import mozilla.components.lib.crash.handler.CrashHandlerService
import mozilla.components.lib.crash.store.CrashAction
import mozilla.components.service.sync.autofill.GeckoCreditCardsAddressesStorageDelegate
import mozilla.components.service.sync.logins.GeckoLoginStorageDelegate
import mozilla.components.support.base.log.logger.Logger
import org.mozilla.fenix.Config
import org.mozilla.fenix.components.appstate.AppAction
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.nimbus.FxNimbus
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

private const val PREF_CUBEB_LATENCY_PLAYBACK_MS = "media.cubeb_latency_playback_ms"
private const val CUBEB_LATENCY_PLAYBACK_MS = 50
private val logger = Logger("GeckoProvider")

object GeckoProvider {
    private const val SHIELDS_TAG = "ZenoShields"
    private const val UBLOCK_ORIGIN_ID = "uBlock0@raymondhill.net"
    private const val UBLOCK_ORIGIN_ASSET_URL = "resource://android/assets/ublock/"
    private const val PREF_UBLOCK_PB_INITIALIZED = "zeno_ublock_private_browsing_initialized"

    private var runtime: GeckoRuntime? = null

    /**
     * Gets the existing [GeckoRuntime] instance or creates a new one if it hasn't been initialized. This method is
     * synchronized to ensure that only a single instance of the runtime is created.
     *
     * @param context The application context used to initialize the runtime and its settings.
     * @param autofillStorage Lazy provider for credit card and address storage.
     * @param loginStorage Lazy provider for login and password storage.
     * @param trackingProtectionPolicy The policy defining how tracking protection should be configured.
     * @param applicationScope The [CoroutineScope] used for background operations within the autocomplete delegate.
     * @return The singleton [GeckoRuntime] instance.
     */
    @Synchronized
    fun getOrCreateRuntime(
        context: Context,
        autofillStorage: Lazy<CreditCardsAddressesStorage>,
        loginStorage: Lazy<LoginsStorage>,
        trackingProtectionPolicy: TrackingProtectionPolicy,
        applicationScope: CoroutineScope,
    ): GeckoRuntime {
        if (runtime == null) {
            runtime = createRuntime(context, autofillStorage, loginStorage, trackingProtectionPolicy, applicationScope)
        }

        return runtime!!
    }

    private fun createRuntime(
        context: Context,
        autofillStorage: Lazy<CreditCardsAddressesStorage>,
        loginStorage: Lazy<LoginsStorage>,
        policy: TrackingProtectionPolicy,
        applicationScope: CoroutineScope,
    ): GeckoRuntime {
        val appContext = context.applicationContext ?: context
        val runtimeSettings = createRuntimeSettings(appContext, policy)

        val settings = appContext.components.settings
        if (!settings.shouldUseAutoSize) {
            runtimeSettings.automaticFontSizeAdjustment = false
            val fontSize = settings.fontSizeFactor
            runtimeSettings.fontSizeFactor = fontSize
        }

        val geckoRuntime = GeckoRuntime.create(appContext, runtimeSettings)

        geckoRuntime.webExtensionController
            .ensureBuiltIn(UBLOCK_ORIGIN_ASSET_URL, UBLOCK_ORIGIN_ID)
            .accept(
                { extension ->
                    Log.i(
                        SHIELDS_TAG,
                        "uBlock Origin ready (id=${extension?.id}, version=${extension?.metaData?.version})",
                    )
                    if (extension != null && !settings.preferences.getBoolean(PREF_UBLOCK_PB_INITIALIZED, false)) {
                        if (extension.metaData.allowedInPrivateBrowsing) {
                            settings.preferences.edit().putBoolean(PREF_UBLOCK_PB_INITIALIZED, true).apply()
                        } else {
                            geckoRuntime.webExtensionController
                                .setAllowedInPrivateBrowsing(extension, true)
                                .accept(
                                    { updated ->
                                        if (updated?.metaData?.allowedInPrivateBrowsing == true) {
                                            settings.preferences.edit().putBoolean(PREF_UBLOCK_PB_INITIALIZED, true).apply()
                                        }
                                        Log.i(
                                            SHIELDS_TAG,
                                            "uBlock Origin enabled in private browsing (allowed=${updated?.metaData?.allowedInPrivateBrowsing})",
                                        )
                                    },
                                    { throwable ->
                                        Log.e(
                                            SHIELDS_TAG,
                                            "Failed to allow uBlock Origin in private browsing",
                                            throwable,
                                        )
                                    },
                                )
                        }
                    }
                },
                { throwable ->
                    Log.e(SHIELDS_TAG, "Failed to install built-in uBlock Origin", throwable)
                },
            )

        // ZENO-HOOK: mitigate AudioTrack/Cubeb buffer underruns during DRM playback (e.g. Netflix, ZEE5, Hotstar)
        // on Android 11+ while preserving Widevine DRM, A/V sync, and hardware decoding quality.
        applyMediaAudioLatencyPrefs()
        // ZENO-HOOK: apply persisted Settings -> Media GeckoView prefs (Widevine DRM & background media).
        app.zeno.browser.ZenoMediaSettings.applyGeckoPrefs(appContext)
        // ZENO-HOOK-END

        geckoRuntime.autocompleteStorageDelegate =
            GeckoAutocompleteStorageDelegate(
                GeckoCreditCardsAddressesStorageDelegate(
                    storage = autofillStorage,
                    isCreditCardAutofillEnabled = { context.components.settings.shouldAutofillCreditCardDetails },
                    isAddressAutofillEnabled = { context.components.settings.shouldAutofillAddressDetails },
                ),
                GeckoLoginStorageDelegate(
                    loginStorage = loginStorage,
                    isLoginAutofillEnabled = { context.components.settings.shouldAutofillLogins },
                ),
                applicationScope = applicationScope,
            )

        geckoRuntime.crashPullDelegate =
            GeckoCrashPullDelegate(
                dispatcher = { crashIDs ->
                    context.components.appStore.dispatch(
                        AppAction.CrashActionWrapper(CrashAction.CheckDeferred(crashIDs.toList()))
                    )
                }
            )

        return geckoRuntime
    }

    @VisibleForTesting
    internal fun createRuntimeSettings(
        context: Context,
        policy: TrackingProtectionPolicy,
    ): GeckoRuntimeSettings {
        val builder =
            GeckoRuntimeSettings.Builder()
                .crashHandler(CrashHandlerService::class.java)
                .experimentDelegate(NimbusExperimentDelegate())
                .contentBlocking(
                    policy.toContentBlockingSetting(
                        queryParameterStripping = false,
                        queryParameterStrippingPrivateBrowsing = false,
                        queryParameterStrippingAllowList = "",
                        queryParameterStrippingStripList = "",
                        allowListBaselineTrackingProtection =
                            context.components.settings.strictAllowListBaselineTrackingProtection,
                        allowListConvenienceTrackingProtection =
                            context.components.settings.strictAllowListConvenienceTrackingProtection,
                        safeBrowsingGlobalCacheEnabled = Config.channel.isNightlyOrDebug,
                        safeBrowsingRealTimeEnabled = Config.channel.isNightlyOrDebug,
                        safeBrowsingRealTimeSimulationEnabled = Config.channel.isNightlyOrDebug,
                        safeBrowsingRealTimeSimulationHitProbability = 5,
                        safeBrowsingRealTimeSimulationCacheTTLSec = 300,
                        safeBrowsingRealTimeSimulationNegativeCacheEnabled = false,
                        safeBrowsingRealTimeSimulationNegativeCacheTTLSec = 300,
                    )
                )
                .consoleOutput(context.components.settings.enableGeckoLogs)
                .debugLogging(Config.channel.isDebug || context.components.settings.enableGeckoLogs)
                .remoteDebuggingEnabled(!Config.channel.isRelease && context.components.settings.isRemoteDebuggingEnabled)
                .lowMemoryDetection(true)
                .aboutConfigEnabled(true)
                .extensionsProcessEnabled(true)
                .extensionsWebAPIEnabled(true)
                .translationsOfferPopup(context.components.settings.offerTranslation)
                .crashPullNeverShowAgain(context.components.settings.crashPullNeverShowAgain)
                .setSameDocumentNavigationOverridesLoadType(
                    FxNimbus.features.sameDocumentNavigationOverridesLoadType.value().enabled
                )
                .setSameDocumentNavigationOverridesLoadTypeForceDisable(
                    FxNimbus.features.sameDocumentNavigationOverridesLoadType.value().forceDisableUri
                )
                .isolatedProcessEnabled(context.components.settings.isIsolatedProcessEnabled)
                .appZygoteProcessEnabled(context.components.settings.isAppZygoteEnabled)
                .fissionEnabled(context.components.settings.isFissionEnabled)

        return builder.build()
    }

    @OptIn(ExperimentalGeckoViewApi::class)
    private fun applyMediaAudioLatencyPrefs() {
        runCatching {
            GeckoPreferenceController.setGeckoPref(
                PREF_CUBEB_LATENCY_PLAYBACK_MS,
                CUBEB_LATENCY_PLAYBACK_MS,
                GeckoPreferenceController.PREF_BRANCH_DEFAULT,
            ).accept(
                {},
                { error ->
                    logger.warn("Failed to set $PREF_CUBEB_LATENCY_PLAYBACK_MS=$CUBEB_LATENCY_PLAYBACK_MS", error)
                },
            )
        }.onFailure { error ->
            logger.warn("Failed to apply Cubeb audio latency preference", error)
        }
    }
}
