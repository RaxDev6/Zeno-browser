/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import androidx.core.net.toUri
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class ZenoFavoriteSite(
    val id: String,
    val title: String,
    val url: String,
)

data class ZenoVisitEntry(
    val domain: String,
    val url: String,
    val title: String,
    val visitCount: Int,
    val lastVisitedAt: Long,
)

/**
 * Local persistence for Zeno Home's user-pinned Favorites, dismissed Frequently Visited URLs,
 * and domain-deduplicated visit-frequency tracking.
 */
object ZenoHomeSitesStore {
    private const val PREFS_NAME = "zeno_home_sites"
    private const val KEY_FAVORITES = "favorites_json"
    private const val KEY_HIDDEN_FREQUENT = "hidden_frequent_json"
    private const val KEY_VISIT_COUNTS = "visit_counts_json"

    const val MIN_FREQUENT_VISITS = 2
    const val MAX_FREQUENT_SITES = 6

    private val _favorites = MutableStateFlow<List<ZenoFavoriteSite>>(emptyList())
    val favorites: StateFlow<List<ZenoFavoriteSite>> = _favorites.asStateFlow()

    private val _hiddenFrequent = MutableStateFlow<Set<String>>(emptySet())
    val hiddenFrequent: StateFlow<Set<String>> = _hiddenFrequent.asStateFlow()

    private val _frequentVisits = MutableStateFlow<List<ZenoVisitEntry>>(emptyList())
    val frequentVisits: StateFlow<List<ZenoVisitEntry>> = _frequentVisits.asStateFlow()

    private val allVisitEntries = mutableMapOf<String, ZenoVisitEntry>()
    private val failedNavigations = ConcurrentHashMap<String, Long>()
    private val pendingVisitsSnapshot = AtomicReference<List<ZenoVisitEntry>?>(null)
    private val ioExecutor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "zeno-home-sites-io").apply { isDaemon = true }
        }

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _favorites.value = parseFavorites(prefs.getString(KEY_FAVORITES, "[]").orEmpty())
            _hiddenFrequent.value = parseStringSet(prefs.getString(KEY_HIDDEN_FREQUENT, "[]").orEmpty())
            val visits = parseVisits(prefs.getString(KEY_VISIT_COUNTS, "[]").orEmpty())
            allVisitEntries.clear()
            visits.forEach { allVisitEntries[it.domain] = it }
            recomputeFrequentVisitsLocked()
            loaded = true
        }
    }

    fun markNavigationFailed(uri: String?) {
        if (uri.isNullOrBlank()) return
        failedNavigations[uri] = System.currentTimeMillis()
    }

    fun consumeFailedNavigation(uri: String): Boolean {
        val failedAt = failedNavigations.remove(uri) ?: return false
        return System.currentTimeMillis() - failedAt < 30_000L
    }

    fun recordVisit(
        context: Context,
        rawUrl: String,
        title: String,
    ) {
        if (!isTrackableWebUrl(rawUrl)) return
        ensureLoaded(context)
        val domain = normalizedDomain(rawUrl) ?: return
        synchronized(this) {
            val existing = allVisitEntries[domain]
            val cleanTitle = title.trim().ifEmpty { existing?.title ?: domain }
            val updated =
                ZenoVisitEntry(
                    domain = domain,
                    url = rawUrl,
                    title = cleanTitle,
                    visitCount = (existing?.visitCount ?: 0) + 1,
                    lastVisitedAt = System.currentTimeMillis(),
                )
            allVisitEntries[domain] = updated
            if (domain in _hiddenFrequent.value) {
                val nextHidden = _hiddenFrequent.value - domain
                _hiddenFrequent.value = nextHidden
                saveHiddenFrequentLocked(context, nextHidden)
            }
            saveVisitsLocked(context)
            recomputeFrequentVisitsLocked()
        }
    }

    fun updateVisitTitle(
        context: Context,
        rawUrl: String,
        title: String,
    ) {
        if (title.isBlank() || !isTrackableWebUrl(rawUrl)) return
        ensureLoaded(context)
        val domain = normalizedDomain(rawUrl) ?: return
        synchronized(this) {
            val existing = allVisitEntries[domain] ?: return
            if (existing.title == title.trim()) return
            allVisitEntries[domain] = existing.copy(title = title.trim())
            saveVisitsLocked(context)
            recomputeFrequentVisitsLocked()
        }
    }

    fun addFavorite(
        context: Context,
        title: String,
        rawUrl: String,
    ) {
        ensureLoaded(context)
        val url = normalizeUrl(rawUrl) ?: return
        val cleanTitle = title.trim().ifEmpty { hostLabel(url) }
        val updated =
            _favorites.value.filterNot { it.url.equals(url, ignoreCase = true) } +
                ZenoFavoriteSite(
                    id = UUID.randomUUID().toString(),
                    title = cleanTitle,
                    url = url,
                )
        saveFavorites(context, updated)
    }

    fun updateFavorite(
        context: Context,
        id: String,
        title: String,
        rawUrl: String,
    ) {
        ensureLoaded(context)
        val url = normalizeUrl(rawUrl) ?: return
        val cleanTitle = title.trim().ifEmpty { hostLabel(url) }
        val updated =
            _favorites.value.map { item ->
                if (item.id == id) item.copy(title = cleanTitle, url = url) else item
            }
        saveFavorites(context, updated)
    }

    fun removeFavorite(
        context: Context,
        id: String,
    ) {
        ensureLoaded(context)
        saveFavorites(context, _favorites.value.filterNot { it.id == id })
    }

    fun hideFrequentUrl(
        context: Context,
        url: String,
    ) {
        ensureLoaded(context)
        val domain = normalizedDomain(url) ?: url
        synchronized(this) {
            allVisitEntries.remove(domain)
            val next = _hiddenFrequent.value + domain + url
            _hiddenFrequent.value = next
            saveHiddenFrequentLocked(context, next)
            saveVisitsLocked(context)
            recomputeFrequentVisitsLocked()
        }
    }

    fun isTrackableWebUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { trimmed.toUri() }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        return !uri.host.isNullOrBlank()
    }

    fun normalizedDomain(url: String): String? {
        val host = runCatching { url.toUri().host }.getOrNull()?.lowercase(Locale.ROOT) ?: return null
        return host.removePrefix("www.").ifBlank { null }
    }

    fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme =
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
        val uri = runCatching { withScheme.toUri() }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank()) return null
        return withScheme
    }

    fun hostLabel(url: String): String {
        val host = runCatching { url.toUri().host }.getOrNull().orEmpty().removePrefix("www.")
        return host.ifBlank { url }
    }

    private fun recomputeFrequentVisitsLocked() {
        val favDomains = _favorites.value.mapNotNull { normalizedDomain(it.url) }.toSet()
        val hidden = _hiddenFrequent.value
        _frequentVisits.value =
            allVisitEntries.values
                .asSequence()
                .filter { it.visitCount >= MIN_FREQUENT_VISITS }
                .filter { it.domain !in favDomains && it.domain !in hidden && it.url !in hidden }
                .sortedWith(
                    compareByDescending<ZenoVisitEntry> { it.visitCount }
                        .thenByDescending { it.lastVisitedAt },
                )
                .take(MAX_FREQUENT_SITES)
                .toList()
    }

    private fun saveFavorites(
        context: Context,
        list: List<ZenoFavoriteSite>,
    ) {
        synchronized(this) {
            _favorites.value = list
            val arr = JSONArray()
            list.forEach { fav ->
                arr.put(
                    JSONObject()
                        .put("id", fav.id)
                        .put("title", fav.title)
                        .put("url", fav.url),
                )
            }
            (context.applicationContext ?: context)
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FAVORITES, arr.toString())
                .apply()
            recomputeFrequentVisitsLocked()
        }
    }

    private fun saveHiddenFrequentLocked(
        context: Context,
        hidden: Set<String>,
    ) {
        val arr = JSONArray()
        hidden.forEach { arr.put(it) }
        (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HIDDEN_FREQUENT, arr.toString())
            .apply()
    }

    private fun saveVisitsLocked(context: Context) {
        val appContext = context.applicationContext ?: context
        val snapshot = allVisitEntries.values.toList()
        val hadPending = pendingVisitsSnapshot.getAndSet(snapshot) != null
        if (!hadPending) {
            ioExecutor.execute {
                val entries = pendingVisitsSnapshot.getAndSet(null) ?: return@execute
                val arr = JSONArray()
                entries.forEach { entry ->
                    arr.put(
                        JSONObject()
                            .put("domain", entry.domain)
                            .put("url", entry.url)
                            .put("title", entry.title)
                            .put("visitCount", entry.visitCount)
                            .put("lastVisitedAt", entry.lastVisitedAt),
                    )
                }
                appContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_VISIT_COUNTS, arr.toString())
                    .apply()
            }
        }
    }

    private fun parseFavorites(raw: String): List<ZenoFavoriteSite> =
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    val url = obj.optString("url")
                    if (id.isNotBlank() && url.isNotBlank()) {
                        add(ZenoFavoriteSite(id = id, title = title.ifBlank { hostLabel(url) }, url = url))
                    }
                }
            }
        }.getOrDefault(emptyList())

    private fun parseVisits(raw: String): List<ZenoVisitEntry> =
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val domain = obj.optString("domain")
                    val url = obj.optString("url")
                    val title = obj.optString("title")
                    val visitCount = obj.optInt("visitCount", 0)
                    val lastVisitedAt = obj.optLong("lastVisitedAt", 0L)
                    if (domain.isNotBlank() && url.isNotBlank() && visitCount > 0) {
                        add(
                            ZenoVisitEntry(
                                domain = domain,
                                url = url,
                                title = title.ifBlank { domain },
                                visitCount = visitCount,
                                lastVisitedAt = lastVisitedAt,
                            ),
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())

    private fun parseStringSet(raw: String): Set<String> =
        runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptySet())
}
