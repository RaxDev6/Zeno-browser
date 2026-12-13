/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import androidx.core.net.toUri
import java.util.UUID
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

/**
 * Local persistence for Zeno Home's user-pinned Favorites and dismissed Frequently Visited URLs.
 */
object ZenoHomeSitesStore {
    private const val PREFS_NAME = "zeno_home_sites"
    private const val KEY_FAVORITES = "favorites_json"
    private const val KEY_HIDDEN_FREQUENT = "hidden_frequent_json"

    private val _favorites = MutableStateFlow<List<ZenoFavoriteSite>>(emptyList())
    val favorites: StateFlow<List<ZenoFavoriteSite>> = _favorites.asStateFlow()

    private val _hiddenFrequent = MutableStateFlow<Set<String>>(emptySet())
    val hiddenFrequent: StateFlow<Set<String>> = _hiddenFrequent.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _favorites.value = parseFavorites(prefs.getString(KEY_FAVORITES, "[]").orEmpty())
            _hiddenFrequent.value = parseStringSet(prefs.getString(KEY_HIDDEN_FREQUENT, "[]").orEmpty())
            loaded = true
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
        val next = _hiddenFrequent.value + url
        _hiddenFrequent.value = next
        val arr = JSONArray()
        next.forEach { arr.put(it) }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HIDDEN_FREQUENT, arr.toString())
            .apply()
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

    private fun saveFavorites(
        context: Context,
        list: List<ZenoFavoriteSite>,
    ) {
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
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FAVORITES, arr.toString())
            .apply()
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
