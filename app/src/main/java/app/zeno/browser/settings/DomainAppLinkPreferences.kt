/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.content.edit
import androidx.core.net.toUri
import mozilla.components.support.utils.BrowsersCache
import mozilla.components.support.utils.ext.packageManagerCompatHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Per-domain link handling action. */
enum class DomainLinkAction(val storageValue: String) {
    ALWAYS_OPEN_IN_APP("always_app"),
    OPEN_IN_ZENO("open_in_zeno"),
    ASK("ask"),
    ;

    companion object {
        fun fromStorageValue(value: String?): DomainLinkAction =
            entries.firstOrNull { it.storageValue == value } ?: ASK
    }
}

/** Saved per-domain app link preference. */
data class DomainAppLinkPreference(
    val domain: String,
    val packageName: String,
    val appName: String,
    val action: DomainLinkAction,
)

/** Information about an installed app that can handle a domain or link. */
data class ResolvedLinkApp(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isVerifiedAppLink: Boolean = false,
    val handlesDomain: Boolean = false,
)

/** Popular preset domain suggestion for quick configuration. */
data class DomainPreset(
    val domain: String,
    val label: String,
)

/**
 * Manages persisted per-domain app link preferences and Android App Link resolution.
 */
object DomainAppLinkPreferences {
    private const val PREF_KEY_DOMAIN_APP_LINKS = "pref_key_zeno_domain_app_links"
    private const val KEY_DOMAIN = "domain"
    private const val KEY_PACKAGE = "packageName"
    private const val KEY_APP_NAME = "appName"
    private const val KEY_ACTION = "action"

    private val COMMON_SUBDOMAIN_PREFIXES = listOf("www.", "m.", "mobile.")

    val popularPresets: List<DomainPreset> = listOf(
        DomainPreset("youtube.com", "YouTube"),
        DomainPreset("youtu.be", "YouTube (short links)"),
        DomainPreset("instagram.com", "Instagram"),
        DomainPreset("reddit.com", "Reddit"),
        DomainPreset("x.com", "X (Twitter)"),
        DomainPreset("github.com", "GitHub"),
        DomainPreset("spotify.com", "Spotify"),
        DomainPreset("tiktok.com", "TikTok"),
    )

    /** Normalizes a user-entered domain or URL into a bare lowercase hostname. */
    fun normalizeDomain(rawInput: String): String {
        val trimmed = rawInput.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return ""

        val host = if (trimmed.contains("://")) {
            trimmed.toUri().host.orEmpty()
        } else {
            trimmed.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        }

        var normalized = host.trim().trimEnd('.')
        for (prefix in COMMON_SUBDOMAIN_PREFIXES) {
            if (normalized.startsWith(prefix)) {
                normalized = normalized.removePrefix(prefix)
                break
            }
        }
        return normalized
    }

    /** Extracts a normalized domain from an http/https URL, or null for other schemes. */
    fun extractDomain(url: String): String? {
        val uri = runCatching { url.toUri() }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") {
            return null
        }
        val host = uri.host ?: return null
        val normalized = normalizeDomain(host)
        return normalized.takeIf { it.isNotEmpty() }
    }

    /** Loads all persisted domain link preferences sorted alphabetically by domain. */
    fun getAll(prefs: SharedPreferences): List<DomainAppLinkPreference> {
        val raw = prefs.getString(PREF_KEY_DOMAIN_APP_LINKS, null).orEmpty()
        if (raw.isEmpty()) return emptyList()

        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val domain = normalizeDomain(obj.optString(KEY_DOMAIN))
                    if (domain.isEmpty()) continue
                    add(
                        DomainAppLinkPreference(
                            domain = domain,
                            packageName = obj.optString(KEY_PACKAGE),
                            appName = obj.optString(KEY_APP_NAME),
                            action = DomainLinkAction.fromStorageValue(obj.optString(KEY_ACTION)),
                        ),
                    )
                }
            }.sortedBy { it.domain }
        }.getOrDefault(emptyList())
    }

    /** Saves (inserts or updates) a per-domain preference. */
    fun save(prefs: SharedPreferences, preference: DomainAppLinkPreference) {
        val normalizedDomain = normalizeDomain(preference.domain)
        if (normalizedDomain.isEmpty()) return

        val updated = getAll(prefs)
            .filterNot { it.domain == normalizedDomain }
            .plus(preference.copy(domain = normalizedDomain))
            .sortedBy { it.domain }

        persist(prefs, updated)
    }

    /** Removes (resets) the preference for a single domain. */
    fun remove(prefs: SharedPreferences, domain: String) {
        val normalizedDomain = normalizeDomain(domain)
        val updated = getAll(prefs).filterNot { it.domain == normalizedDomain }
        persist(prefs, updated)
    }

    /** Clears all saved per-domain preferences. */
    fun clearAll(prefs: SharedPreferences) {
        prefs.edit { remove(PREF_KEY_DOMAIN_APP_LINKS) }
    }

    /**
     * Removes any [DomainLinkAction.ALWAYS_OPEN_IN_APP] preferences whose target package is no longer
     * installed or enabled on the device. Returns the number of stale preferences removed.
     */
    fun pruneUninstalledApps(context: Context, prefs: SharedPreferences): Int {
        val current = getAll(prefs)
        if (current.isEmpty()) return 0

        val retained = current.filter { pref ->
            pref.action != DomainLinkAction.ALWAYS_OPEN_IN_APP ||
                pref.packageName.isEmpty() ||
                isAppInstalled(context, pref.packageName)
        }
        val removedCount = current.size - retained.size
        if (removedCount > 0) {
            persist(prefs, retained)
        }
        return removedCount
    }

    /**
     * Finds the best matching preference for the given URL.
     * Matches exact normalized domain first, then parent domain (e.g. `music.youtube.com` -> `youtube.com`).
     */
    fun findForUrl(prefs: SharedPreferences, url: String): DomainAppLinkPreference? {
        val domain = extractDomain(url) ?: return null
        val all = getAll(prefs)
        if (all.isEmpty()) return null

        // Exact match first
        all.firstOrNull { it.domain == domain }?.let { return it }

        // Parent domain match (longest suffix wins)
        return all
            .filter { domain.endsWith(".${it.domain}") }
            .maxByOrNull { it.domain.length }
    }

    private fun persist(prefs: SharedPreferences, list: List<DomainAppLinkPreference>) {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject()
                .put(KEY_DOMAIN, item.domain)
                .put(KEY_PACKAGE, item.packageName)
                .put(KEY_APP_NAME, item.appName)
                .put(KEY_ACTION, item.action.storageValue)
            array.put(obj)
        }
        prefs.edit { putString(PREF_KEY_DOMAIN_APP_LINKS, array.toString()) }
    }

    /** Checks whether a package is currently installed and enabled on the device. */
    fun isAppInstalled(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return try {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            appInfo.enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** Resolves a human-readable app label for [packageName], or null if unavailable. */
    fun getAppLabel(context: Context, packageName: String): String? {
        if (packageName.isBlank()) return null
        return try {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    /** Loads an app icon for [packageName], or null if unavailable. */
    fun getAppIcon(context: Context, packageName: String): Drawable? {
        if (packageName.isBlank()) return null
        return try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * Builds an explicit [Intent.ACTION_VIEW] targeting [packageName] for [url].
     * Returns null if the app is not installed or cannot handle the URL.
     */
    fun buildPreferredAppIntent(context: Context, url: String, packageName: String): Intent? {
        if (!isAppInstalled(context, packageName)) return null
        val uri = runCatching { url.toUri() }.getOrNull() ?: return null
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val resolved = runCatching {
            context.packageManagerCompatHelper.resolveActivityCompat(
                intent,
                PackageManager.MATCH_DEFAULT_ONLY,
            )
        }.getOrNull()

        return if (resolved != null) intent else null
    }

    /**
     * Returns installed non-browser apps that can handle links for [domain],
     * sorted with verified Android App Links first.
     */
    fun getAppsHandlingDomain(context: Context, domain: String): List<ResolvedLinkApp> {
        val normalized = normalizeDomain(domain)
        if (normalized.isEmpty()) return emptyList()

        val pm = context.packageManager
        val browsers = BrowsersCache.all(context)
        val probeIntent = Intent(Intent.ACTION_VIEW, "https://$normalized/".toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

        val resolvedActivities = runCatching {
            context.packageManagerCompatHelper.queryIntentActivitiesCompat(
                probeIntent,
                PackageManager.GET_RESOLVED_FILTER or PackageManager.MATCH_ALL,
            )
        }.getOrDefault(emptyList())

        val seenPackages = mutableSetOf<String>()
        val result = mutableListOf<ResolvedLinkApp>()

        for (resolveInfo in resolvedActivities) {
            val pkg = resolveInfo.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seenPackages.add(pkg)) continue
            if (browsers.isInstalled(pkg)) continue

            val appName = runCatching {
                pm.getApplicationLabel(resolveInfo.activityInfo.applicationInfo).toString()
            }.getOrDefault(pkg)

            val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
            val isVerified = isDomainVerifiedForPackage(context, pkg, normalized)

            result.add(
                ResolvedLinkApp(
                    packageName = pkg,
                    appName = appName,
                    icon = icon,
                    isVerifiedAppLink = isVerified,
                    handlesDomain = true,
                ),
            )
        }

        return result.sortedWith(
            compareByDescending<ResolvedLinkApp> { it.isVerifiedAppLink }
                .thenBy { it.appName.lowercase(Locale.ROOT) },
        )
    }

    /** Checks Android 12+ Domain Verification status for [packageName] and [domain]. */
    fun isDomainVerifiedForPackage(context: Context, packageName: String, domain: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return runCatching {
            val manager = context.getSystemService(DomainVerificationManager::class.java) ?: return false
            val userState = manager.getDomainVerificationUserState(packageName) ?: return false
            val state = userState.hostToStateMap[domain]
                ?: userState.hostToStateMap["www.$domain"]
                ?: userState.hostToStateMap.entries
                    .firstOrNull { (host, _) ->
                        val cleaned = host.removePrefix("*.")
                        domain == cleaned || domain.endsWith(".$cleaned")
                    }?.value
            state == DomainVerificationUserState.DOMAIN_STATE_VERIFIED ||
                state == DomainVerificationUserState.DOMAIN_STATE_SELECTED
        }.getOrDefault(false)
    }

    /** Returns launchable non-browser apps installed on the device for manual selection fallback. */
    fun getAllNonBrowserApps(context: Context): List<ResolvedLinkApp> {
        val pm = context.packageManager
        val browsers = BrowsersCache.all(context)
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val activities = runCatching {
            context.packageManagerCompatHelper.queryIntentActivitiesCompat(launcherIntent, 0)
        }.getOrDefault(emptyList())

        val seen = mutableSetOf<String>()
        return activities.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null
            if (browsers.isInstalled(pkg)) return@mapNotNull null

            val appName = runCatching {
                pm.getApplicationLabel(info.activityInfo.applicationInfo).toString()
            }.getOrDefault(pkg)
            val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

            ResolvedLinkApp(
                packageName = pkg,
                appName = appName,
                icon = icon,
                isVerifiedAppLink = false,
                handlesDomain = false,
            )
        }.sortedBy { it.appName.lowercase(Locale.ROOT) }
    }
}
