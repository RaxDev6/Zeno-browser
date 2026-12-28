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
private const val PREF_HTTP3_ENABLED = "network.http.http3.enable"
private const val PREF_DNS_DISABLE_PREFETCH = "network.dns.disablePrefetch"
private const val PREF_NETWORK_PREDICTOR_ENABLED = "network.predictor.enabled"
private const val PREF_HW_VIDEO_DECODE_ENABLED = "media.hardware-video-decoding.enabled"
private const val PREF_CACHE_DISK_ENABLED = "browser.cache.disk.enable"
private const val PREF_CACHE_MEMORY_ENABLED = "browser.cache.memory.enable"
private const val PREF_SPECULATIVE_PARALLEL_LIMIT = "network.http.speculative-parallel-limit"
private const val SPECULATIVE_PARALLEL_LIMIT = 6
private const val PREF_DNS_CACHE_EXPIRATION = "network.dnsCacheExpiration"
private const val DNS_CACHE_EXPIRATION_SEC = 300
private const val PREF_DNS_CACHE_ENTRIES = "network.dnsCacheEntries"
private const val DNS_CACHE_ENTRIES = 800
private const val PREF_MAX_PERSISTENT_CONNS = "network.http.max-persistent-connections-per-server"
private const val MAX_PERSISTENT_CONNS = 6
private const val PREF_INITIAL_PAINT_DELAY = "nglayout.initialpaint.delay"
private const val PREF_INITIAL_PAINT_DELAY_OOPIF = "nglayout.initialpaint.delay_in_oopif"
private const val INITIAL_PAINT_DELAY_MS = 0
private val logger = Logger("GeckoProvider")

object GeckoProvider {
    private const val SHIELDS_TAG = "ZenoShields"
    const val UBLOCK_ORIGIN_ID = "uBlock0@raymondhill.net"
    const val UBLOCK_ORIGIN_ASSET_URL = "resource://android/assets/ublock/"
    const val SPONSORBLOCK_ID = "sponsorBlocker@ajay.app"
    const val SPONSORBLOCK_ASSET_URL = "resource://android/assets/sponsorblock/"
    const val GLOBAL_SPEED_ID = "{f4961478-ac79-4a18-87e9-d2fb8c0442c4}"
    const val GLOBAL_SPEED_ASSET_URL = "resource://android/assets/global-speed/"
    const val VIDEO_BG_PLAY_FIX_ID = "video-bg-play@timdream.org"
    const val VIDEO_BG_PLAY_FIX_ASSET_URL = "resource://android/assets/video-background-play-fix/"
    const val PREF_UBLOCK_PB_INITIALIZED = "zeno_ublock_private_browsing_initialized"
    const val PREF_UBLOCK_REMOVED_BY_USER = "zeno_ublock_removed_by_user"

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

        val uBlockRemovedByUser = settings.preferences.getBoolean(PREF_UBLOCK_REMOVED_BY_USER, false)
        if (!uBlockRemovedByUser) {
            geckoRuntime.webExtensionController
                .ensureBuiltIn(UBLOCK_ORIGIN_ASSET_URL, UBLOCK_ORIGIN_ID)
                .accept(
                    { extension ->
                        Log.i(
                            SHIELDS_TAG,
                            "uBlock Origin ready (id=${extension?.id}, version=${extension?.metaData?.version}, enabled=${extension?.metaData?.enabled}, allowedInPB=${extension?.metaData?.allowedInPrivateBrowsing})",
                        )
                        if (extension != null) {
                            val needsInit = !settings.preferences.getBoolean(PREF_UBLOCK_PB_INITIALIZED, false)
                            if (needsInit && !extension.metaData.enabled) {
                                geckoRuntime.webExtensionController
                                    .enable(extension, mozilla.components.concept.engine.webextension.EnableSource.USER.id)
                                    .accept(
                                        { enabledExt ->
                                            val target = enabledExt ?: extension
                                            ensureAllowedInPrivateBrowsing(geckoRuntime, target, settings)
                                        },
                                        { throwable ->
                                            Log.e(SHIELDS_TAG, "Failed to enable built-in uBlock Origin", throwable)
                                            ensureAllowedInPrivateBrowsing(geckoRuntime, extension, settings)
                                        },
                                    )
                            } else if (needsInit || !extension.metaData.allowedInPrivateBrowsing) {
                                ensureAllowedInPrivateBrowsing(geckoRuntime, extension, settings)
                            }
                        }
                    },
                    { throwable ->
                        Log.e(SHIELDS_TAG, "Failed to install built-in uBlock Origin", throwable)
                    },
                )
        } else {
            Log.i(SHIELDS_TAG, "uBlock Origin was removed by user; skipping automatic built-in setup")
        }

        // ZENO-HOOK: defer optional bundled YouTube/video extensions until after visual completeness
        // so they do not compete with cold-start GeckoRuntime initialization and first paint.
        appContext.components.performance.visualCompletenessQueue.runIfReadyOrQueue {
            listOf(
                SPONSORBLOCK_ASSET_URL to SPONSORBLOCK_ID,
                GLOBAL_SPEED_ASSET_URL to GLOBAL_SPEED_ID,
                VIDEO_BG_PLAY_FIX_ASSET_URL to VIDEO_BG_PLAY_FIX_ID,
            ).forEach { (assetUrl, extId) ->
                geckoRuntime.webExtensionController
                    .ensureBuiltIn(assetUrl, extId)
                    .accept(
                        { extension ->
                            Log.i(
                                SHIELDS_TAG,
                                "Bundled extension ready (id=${extension?.id}, version=${extension?.metaData?.version}, enabled=${extension?.metaData?.enabled})",
                            )
                        },
                        { throwable ->
                            Log.e(SHIELDS_TAG, "Failed to install bundled extension $extId", throwable)
                        },
                    )
            }
        }
        // ZENO-HOOK-END

        // ZENO-HOOK: mitigate AudioTrack/Cubeb buffer underruns during DRM playback (e.g. Netflix, ZEE5, Hotstar)
        // on Android 11+ while preserving Widevine DRM, A/V sync, and hardware decoding quality.
        applyMediaAudioLatencyPrefs()
        // ZENO-HOOK: apply persisted Settings -> Media GeckoView prefs (Widevine DRM & background media).
        app.zeno.browser.ZenoMediaSettings.applyGeckoPrefs(appContext)
        // ZENO-HOOK: ensure HTTP/3, DNS prefetch, network predictor, and HW video decoding stay enabled.
        applyPerformancePrefs()
        // ZENO-HOOK-END

        geckoRuntime.autocompleteStorageDelegate =
            GeckoAutocompleteStorageDelegate(
                GeckoCreditCardsAddressesStorageDelegate(
                    storage = autofillStorage,
                    isCreditCardAutofillEnabled = { appContext.components.settings.shouldAutofillCreditCardDetails },
                    isAddressAutofillEnabled = { appContext.components.settings.shouldAutofillAddressDetails },
                ),
                GeckoLoginStorageDelegate(
                    loginStorage = loginStorage,
                    isLoginAutofillEnabled = { appContext.components.settings.shouldAutofillLogins },
                ),
                applicationScope = applicationScope,
            )

        geckoRuntime.crashPullDelegate =
            GeckoCrashPullDelegate(
                dispatcher = { crashIDs ->
                    appContext.components.appStore.dispatch(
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

    private fun ensureAllowedInPrivateBrowsing(
        geckoRuntime: GeckoRuntime,
        extension: org.mozilla.geckoview.WebExtension,
        settings: org.mozilla.fenix.utils.Settings,
    ) {
        if (extension.metaData.allowedInPrivateBrowsing) {
            settings.preferences.edit().putBoolean(PREF_UBLOCK_PB_INITIALIZED, true).apply()
            return
        }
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

    @OptIn(ExperimentalGeckoViewApi::class)
    private fun applyPerformancePrefs() {
        val boolPrefs =
            listOf(
                PREF_HTTP3_ENABLED to true,
                PREF_DNS_DISABLE_PREFETCH to false,
                PREF_NETWORK_PREDICTOR_ENABLED to true,
                PREF_HW_VIDEO_DECODE_ENABLED to true,
                PREF_CACHE_DISK_ENABLED to true,
                PREF_CACHE_MEMORY_ENABLED to true,
            )
        for ((key, value) in boolPrefs) {
            runCatching {
                GeckoPreferenceController.setGeckoPref(
                    key,
                    value,
                    GeckoPreferenceController.PREF_BRANCH_DEFAULT,
                ).accept(
                    {},
                    { error ->
                        logger.warn("Failed to set $key=$value", error)
                    },
                )
            }.onFailure { error ->
                logger.warn("Failed to apply performance pref $key", error)
            }
        }
        val intPrefs =
            listOf(
                PREF_SPECULATIVE_PARALLEL_LIMIT to SPECULATIVE_PARALLEL_LIMIT,
                PREF_DNS_CACHE_EXPIRATION to DNS_CACHE_EXPIRATION_SEC,
                PREF_DNS_CACHE_ENTRIES to DNS_CACHE_ENTRIES,
                PREF_MAX_PERSISTENT_CONNS to MAX_PERSISTENT_CONNS,
                PREF_INITIAL_PAINT_DELAY to INITIAL_PAINT_DELAY_MS,
                PREF_INITIAL_PAINT_DELAY_OOPIF to INITIAL_PAINT_DELAY_MS,
            )
        for ((key, value) in intPrefs) {
            runCatching {
                GeckoPreferenceController.setGeckoPref(
                    key,
                    value,
                    GeckoPreferenceController.PREF_BRANCH_DEFAULT,
                ).accept(
                    {},
                    { error ->
                        logger.warn("Failed to set $key=$value", error)
                    },
                )
            }.onFailure { error ->
                logger.warn("Failed to apply performance pref $key", error)
            }
        }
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
