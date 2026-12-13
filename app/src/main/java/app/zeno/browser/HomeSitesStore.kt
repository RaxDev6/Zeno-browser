/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Which homepage row a shortcut belongs to. */
enum class HomeSiteRowKind {
    Favorites,
    FrequentlyVisited,
}

/** One site tile in the Homepage Favorites or Frequently Visited row. */
data class HomeSiteEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val isFromHistory: Boolean = false,
)

/** Snapshot of the Homepage site rows and visibility preferences. */
data class HomeSitesUiState(
    val favorites: List<HomeSiteEntry> = HomeSitesStore.defaultFavorites(),
    val frequentlyVisited: List<HomeSiteEntry> = HomeSitesStore.defaultFrequentlyVisited(),
    val showFavorites: Boolean = true,
    val showFrequentlyVisited: Boolean = true,
    val hiddenFrecentUrls: Set<String> = emptySet(),
)

/**
 * Persisted storage for the Homepage's Favorites and Frequently Visited rows,
 * including visibility toggles from the tile long-press menu.
 */
object HomeSitesStore {
    private const val PREFS_NAME = "zeno_home_sites"
    private const val KEY_FAVORITES = "favorites_json"
    private const val KEY_FREQUENTLY_VISITED = "frequently_visited_json"
    private const val KEY_HIDDEN_FRECENT = "hidden_frecent_json"
    private const val KEY_SHOW_FAVORITES = "show_favorites"
    private const val KEY_SHOW_FREQUENTLY_VISITED = "show_frequently_visited"

    @Volatile
    private var loaded = false

    private val _state = MutableStateFlow(HomeSitesUiState())
    val state: StateFlow<HomeSitesUiState> = _state.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val favorites =
                if (prefs.contains(KEY_FAVORITES)) {
                    decodeList(prefs.getString(KEY_FAVORITES, null))
                } else {
                    defaultFavorites()
                }
            val frequentlyVisited =
                if (prefs.contains(KEY_FREQUENTLY_VISITED)) {
                    decodeList(prefs.getString(KEY_FREQUENTLY_VISITED, null))
                } else {
                    defaultFrequentlyVisited()
                }
            val hiddenFrecent = decodeStringSet(prefs.getString(KEY_HIDDEN_FRECENT, null))
            val showFavorites = prefs.getBoolean(KEY_SHOW_FAVORITES, true)
            val showFrequentlyVisited = prefs.getBoolean(KEY_SHOW_FREQUENTLY_VISITED, true)
            _state.value =
                HomeSitesUiState(
                    favorites = favorites,
                    frequentlyVisited = frequentlyVisited,
                    showFavorites = showFavorites,
                    showFrequentlyVisited = showFrequentlyVisited,
                    hiddenFrecentUrls = hiddenFrecent,
                )
            loaded = true
        }
    }

    fun addSite(
        context: Context,
        kind: HomeSiteRowKind,
        title: String,
        url: String,
    ) {
        ensureLoaded(context)
        val normalizedUrl = normalizeSiteUrl(url)
        val cleanTitle = title.trim().ifBlank { hostLabel(normalizedUrl) }
        val entry = HomeSiteEntry(title = cleanTitle, url = normalizedUrl)
        val current = _state.value
        val updated =
            when (kind) {
                HomeSiteRowKind.Favorites ->
                    current.copy(favorites = current.favorites + entry)
                HomeSiteRowKind.FrequentlyVisited ->
                    current.copy(
                        frequentlyVisited = current.frequentlyVisited + entry,
                        hiddenFrecentUrls = current.hiddenFrecentUrls - normalizedUrl,
                    )
            }
        commit(context, updated)
    }

    fun editSite(
        context: Context,
        kind: HomeSiteRowKind,
        entry: HomeSiteEntry,
        newTitle: String,
        newUrl: String,
    ) {
        ensureLoaded(context)
        val normalizedUrl = normalizeSiteUrl(newUrl)
        val cleanTitle = newTitle.trim().ifBlank { hostLabel(normalizedUrl) }
        val current = _state.value
        val updated =
            when (kind) {
                HomeSiteRowKind.Favorites ->
                    current.copy(
                        favorites =
                            current.favorites.map {
                                if (it.id == entry.id) it.copy(title = cleanTitle, url = normalizedUrl) else it
                            },
                    )
                HomeSiteRowKind.FrequentlyVisited -> {
                    val existing = current.frequentlyVisited.any { it.id == entry.id }
                    val newList =
                        if (existing) {
                            current.frequentlyVisited.map {
                                if (it.id == entry.id) it.copy(title = cleanTitle, url = normalizedUrl) else it
                            }
                        } else {
                            current.frequentlyVisited + HomeSiteEntry(title = cleanTitle, url = normalizedUrl)
                        }
                    current.copy(
                        frequentlyVisited = newList,
                        hiddenFrecentUrls =
                            if (entry.isFromHistory) current.hiddenFrecentUrls + entry.url else current.hiddenFrecentUrls,
                    )
                }
            }
        commit(context, updated)
    }

    fun unpinSite(
        context: Context,
        kind: HomeSiteRowKind,
        entry: HomeSiteEntry,
    ) {
        ensureLoaded(context)
        val current = _state.value
        val updated =
            when (kind) {
                HomeSiteRowKind.Favorites ->
                    current.copy(favorites = current.favorites.filterNot { it.id == entry.id || it.url == entry.url })
                HomeSiteRowKind.FrequentlyVisited ->
                    current.copy(
                        frequentlyVisited = current.frequentlyVisited.filterNot { it.id == entry.id || it.url == entry.url },
                        hiddenFrecentUrls = current.hiddenFrecentUrls + entry.url,
                    )
            }
        commit(context, updated)
    }

    fun toggleShowFavorites(context: Context) {
        ensureLoaded(context)
        val current = _state.value
        commit(context, current.copy(showFavorites = !current.showFavorites))
    }

    fun toggleShowFrequentlyVisited(context: Context) {
        ensureLoaded(context)
        val current = _state.value
        commit(context, current.copy(showFrequentlyVisited = !current.showFrequentlyVisited))
    }

    fun setBothRowsVisible(context: Context) {
        ensureLoaded(context)
        val current = _state.value
        commit(context, current.copy(showFavorites = true, showFrequentlyVisited = true))
    }

    private fun commit(
        context: Context,
        next: HomeSitesUiState,
    ) {
        _state.value = next
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_FAVORITES, encodeList(next.favorites))
            .putString(KEY_FREQUENTLY_VISITED, encodeList(next.frequentlyVisited))
            .putString(KEY_HIDDEN_FRECENT, JSONArray(next.hiddenFrecentUrls.toList()).toString())
            .putBoolean(KEY_SHOW_FAVORITES, next.showFavorites)
            .putBoolean(KEY_SHOW_FREQUENTLY_VISITED, next.showFrequentlyVisited)
            .apply()
    }

    internal fun normalizeSiteUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun hostLabel(url: String): String =
        runCatching {
            val host = android.net.Uri.parse(url).host.orEmpty().removePrefix("www.")
            host.substringBefore('.').replaceFirstChar { it.uppercase() }.ifBlank { url }
        }.getOrDefault(url)

    private fun encodeList(items: List<HomeSiteEntry>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("url", item.url),
            )
        }
        return array.toString()
    }

    private fun decodeList(raw: String?): List<HomeSiteEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
                    val title = obj.optString("title").ifBlank { hostLabel(url) }
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    add(HomeSiteEntry(id = id, title = title, url = url))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            buildSet {
                for (i in 0 until array.length()) {
                    val v = array.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptySet())
    }

    internal fun defaultFavorites(): List<HomeSiteEntry> =
        listOf(
            HomeSiteEntry(id = "fav_google", title = "Google", url = "https://www.google.com"),
            HomeSiteEntry(id = "fav_youtube", title = "YouTube", url = "https://www.youtube.com"),
            HomeSiteEntry(id = "fav_github", title = "GitHub", url = "https://github.com"),
            HomeSiteEntry(id = "fav_reddit", title = "Reddit", url = "https://www.reddit.com"),
        )

    internal fun defaultFrequentlyVisited(): List<HomeSiteEntry> =
        listOf(
            HomeSiteEntry(id = "freq_wikipedia", title = "Wikipedia", url = "https://www.wikipedia.org"),
            HomeSiteEntry(id = "freq_discord", title = "Discord", url = "https://discord.com"),
            HomeSiteEntry(id = "freq_spotify", title = "Spotify", url = "https://open.spotify.com"),
            HomeSiteEntry(id = "freq_chatgpt", title = "ChatGPT", url = "https://chatgpt.com"),
        )
}
