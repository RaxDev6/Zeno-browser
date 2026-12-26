/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.net.Uri
import mozilla.components.browser.state.search.SearchEngine
import org.mozilla.fenix.ext.isGoogleSearchEngine

/**
 * Helpers for keeping Google Search URLs free of another browser's partner codes and for
 * offering an alternative search engine when Google displays its `/sorry/` traffic-check page.
 */
object GoogleSearchSanitizer {
    private val GOOGLE_HOST_REGEX = Regex("^(www\\.)?google\\.[a-z.]{2,}$")
    private val FIREFOX_CHANNELS = setOf("ts", "fenix", "fenn")

    enum class FallbackSearchProvider(
        val label: String,
        val engineIds: Set<String>,
        private val searchUrlPrefix: String,
        private val homeUrl: String,
    ) {
        DUCKDUCKGO(
            label = "DuckDuckGo",
            engineIds = setOf("ddg", "duckduckgo"),
            searchUrlPrefix = "https://duckduckgo.com/?q=",
            homeUrl = "https://duckduckgo.com/",
        ),
        BING(
            label = "Bing",
            engineIds = setOf("bing"),
            searchUrlPrefix = "https://www.bing.com/search?q=",
            homeUrl = "https://www.bing.com/",
        ),
        BRAVE(
            label = "Brave",
            engineIds = setOf("brave"),
            searchUrlPrefix = "https://search.brave.com/search?q=",
            homeUrl = "https://search.brave.com/",
        ),
        ;

        fun buildUrl(query: String?): String {
            val trimmed = query?.trim().orEmpty()
            return if (trimmed.isEmpty()) homeUrl else "$searchUrlPrefix${Uri.encode(trimmed)}"
        }

        fun matches(engine: SearchEngine): Boolean {
            val id = engine.id.lowercase()
            return id in engineIds || engine.name.equals(label, ignoreCase = true)
        }
    }

    /**
     * Strips Mozilla/Firefox partner parameters (`client=firefox-*`, `channel=ts|fenix|fenn`)
     * from a Google web search template or URL while preserving `{searchTerms}` and all other params.
     *
     * Does NOT modify `/complete/search` suggestion URLs because Google's JSON autocomplete API
     * relies on the `client` parameter to return OpenSearch JSON.
     *
     * Returns the cleaned URL if modified, or `null` if no changes were needed.
     */
    fun stripFirefoxPartnerParams(url: String): String? {
        if (!url.startsWith("https://", ignoreCase = true) &&
            !url.startsWith("http://", ignoreCase = true)
        ) {
            return null
        }
        val hashIndex = url.indexOf('#')
        val withoutFragment = if (hashIndex >= 0) url.substring(0, hashIndex) else url
        val fragment = if (hashIndex >= 0) url.substring(hashIndex) else ""
        val queryIndex = withoutFragment.indexOf('?')
        if (queryIndex < 0) return null

        val base = withoutFragment.substring(0, queryIndex)
        val parsedBase = runCatching { Uri.parse(base) }.getOrNull() ?: return null
        val host = parsedBase.host?.lowercase() ?: return null
        if (!host.matches(GOOGLE_HOST_REGEX)) return null
        val path = parsedBase.path.orEmpty()
        if (path != "/search" && path != "/search/" && path != "/webhp" && path != "/webhp/") {
            return null
        }

        val queryString = withoutFragment.substring(queryIndex + 1)
        if (queryString.isEmpty()) return null

        val parts = queryString.split('&')
        var changed = false
        val kept = ArrayList<String>(parts.size)
        for (part in parts) {
            if (part.isEmpty()) continue
            val eqIndex = part.indexOf('=')
            val key = (if (eqIndex >= 0) part.substring(0, eqIndex) else part).lowercase()
            val value = if (eqIndex >= 0) Uri.decode(part.substring(eqIndex + 1)).lowercase() else ""
            val shouldDrop =
                (key == "client" && value.startsWith("firefox")) ||
                    (key == "channel" && value in FIREFOX_CHANNELS)
            if (shouldDrop) {
                changed = true
            } else {
                kept.add(part)
            }
        }
        if (!changed) return null

        return if (kept.isEmpty()) {
            "$base$fragment"
        } else {
            "$base?${kept.joinToString("&")}$fragment"
        }
    }

    /**
     * Returns a copy of [searchEngine] with Firefox partner parameters stripped from `resultUrls`.
     * Leaves `suggestUrl` untouched so autocomplete JSON responses keep working.
     */
    fun sanitizeSearchEngine(searchEngine: SearchEngine): SearchEngine {
        if (!searchEngine.isGoogleSearchEngine()) return searchEngine
        var changed = false
        val cleaned =
            searchEngine.resultUrls.map { url ->
                stripFirefoxPartnerParams(url)?.also { changed = true } ?: url
            }
        return if (changed) searchEngine.copy(resultUrls = cleaned) else searchEngine
    }

    /**
     * Returns just the `scheme://authority` origin of [url] for safe `speculativeConnect` calls,
     * avoiding preconnects carrying full search templates or partner parameters.
     */
    fun originOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.takeIf { it == "https" || it == "http" } ?: return null
        val authority = uri.authority?.takeIf { it.isNotBlank() } ?: return null
        return "$scheme://$authority"
    }

    /** Returns `true` when [url] is Google's "unusual traffic" (`/sorry/`) verification page. */
    fun isGoogleSorryUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (!host.matches(GOOGLE_HOST_REGEX)) return false
        val path = uri.path.orEmpty().lowercase()
        return path == "/sorry" || path.startsWith("/sorry/")
    }

    /**
     * Extracts the original search query from a Google `/sorry/` URL's `continue=` parameter,
     * if present.
     */
    fun extractGoogleSorryQuery(url: String?): String? {
        if (!isGoogleSorryUrl(url)) return null
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val continueUrl = uri.getQueryParameter("continue")
        if (!continueUrl.isNullOrBlank()) {
            val innerQuery =
                runCatching { Uri.parse(continueUrl).getQueryParameter("q") }.getOrNull()
            if (!innerQuery.isNullOrBlank()) {
                return innerQuery
            }
        }
        return uri.getQueryParameter("q")?.takeIf { it.isNotBlank() }
    }
}
