/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.news

import android.content.Context
import java.net.URI
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.ext.components

/**
 * Built-in news providers shipped with Zeno. Kept separate from [CustomNewsProvider].
 */
enum class BuiltInNewsProvider(
    val id: String,
    val displayName: String,
    val description: String,
) {
    NEWS(
        id = "news",
        displayName = "News",
        description = "Default personalized multi-topic news feed",
    ),
    MICROSOFT_START(
        id = "microsoft_start",
        displayName = "Microsoft Start",
        description = "Microsoft Start curated headlines and sections",
    ),
    YAHOO_NEWS(
        id = "yahoo_news",
        displayName = "Yahoo News",
        description = "Yahoo News headlines and category feeds",
    ),
    REUTERS(
        id = "reuters",
        displayName = "Reuters",
        description = "Reuters global, business, and technology reporting",
    ),
    BBC_NEWS(
        id = "bbc_news",
        displayName = "BBC News",
        description = "BBC News world and topic RSS feeds",
    ),
    ;

    companion object {
        fun fromId(id: String): BuiltInNewsProvider? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

/**
 * Curated directory of additional supported RSS/Atom providers users can add via "+ Add More Providers".
 */
data class SupportedCatalogProvider(
    val name: String,
    val feedUrl: String,
    val description: String,
)

/**
 * User-added custom news provider (either from the supported catalog or a custom RSS/Atom URL).
 */
data class CustomNewsProvider(
    val id: String,
    val name: String,
    val feedUrl: String,
)

/**
 * Unified descriptor for any active/selectable provider (built-in or custom).
 */
data class NewsProviderInfo(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val supportsPersonalization: Boolean,
)

/**
 * Modular adapter interface for resolving feed URLs for a given provider and topic selection.
 */
interface NewsProviderAdapter {
    val providerId: String
    val displayName: String
    val supportsTopicPersonalization: Boolean

    fun feedTargetsFor(
        selectedTopicIds: List<String>,
        filterTopicId: String?,
    ): List<Pair<String, String>>
}

private class DefaultNewsAdapter : NewsProviderAdapter {
    override val providerId = BuiltInNewsProvider.NEWS.id
    override val displayName = BuiltInNewsProvider.NEWS.displayName
    override val supportsTopicPersonalization = true

    override fun feedTargetsFor(
        selectedTopicIds: List<String>,
        filterTopicId: String?,
    ): List<Pair<String, String>> =
        when {
            filterTopicId != null -> {
                val interest = GoogleNewsInterest.fromToken(filterTopicId)
                listOf(interest.label to interest.feedUrl)
            }
            selectedTopicIds.isNotEmpty() -> {
                selectedTopicIds.map { token ->
                    val interest = GoogleNewsInterest.fromToken(token)
                    interest.label to interest.feedUrl
                }
            }
            else -> listOf("Top Stories" to GoogleNewsTopic.TOP_STORIES_URL)
        }
}

private class BbcNewsAdapter : NewsProviderAdapter {
    override val providerId = BuiltInNewsProvider.BBC_NEWS.id
    override val displayName = BuiltInNewsProvider.BBC_NEWS.displayName
    override val supportsTopicPersonalization = true

    private val topStoriesUrl = "https://feeds.bbci.co.uk/news/rss.xml"
    private val topicFeeds =
        mapOf(
            GoogleNewsTopic.WORLD_NEWS.id to "https://feeds.bbci.co.uk/news/world/rss.xml",
            GoogleNewsTopic.INDIA_NEWS.id to "https://feeds.bbci.co.uk/news/world/asia/india/rss.xml",
            GoogleNewsTopic.BUSINESS.id to "https://feeds.bbci.co.uk/news/business/rss.xml",
            GoogleNewsTopic.TECHNOLOGY.id to "https://feeds.bbci.co.uk/news/technology/rss.xml",
            GoogleNewsTopic.SCIENCE.id to "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml",
            GoogleNewsTopic.HEALTH.id to "https://feeds.bbci.co.uk/news/health/rss.xml",
            GoogleNewsTopic.ENTERTAINMENT.id to "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml",
            GoogleNewsTopic.EDUCATION.id to "https://feeds.bbci.co.uk/news/education/rss.xml",
            GoogleNewsTopic.SPORTS.id to "https://feeds.bbci.co.uk/sport/rss.xml",
        )

    override fun feedTargetsFor(
        selectedTopicIds: List<String>,
        filterTopicId: String?,
    ): List<Pair<String, String>> {
        if (filterTopicId != null) {
            val topic = GoogleNewsTopic.fromIdOrLabel(filterTopicId)
            val url = topic?.let { topicFeeds[it.id] } ?: topStoriesUrl
            return listOf((topic?.label ?: filterTopicId) to url)
        }
        val mapped =
            selectedTopicIds.mapNotNull { token ->
                val topic = GoogleNewsTopic.fromIdOrLabel(token) ?: return@mapNotNull null
                val url = topicFeeds[topic.id] ?: return@mapNotNull null
                topic.label to url
            }
        return mapped.ifEmpty { listOf("Top Stories" to topStoriesUrl) }
    }
}

private class YahooNewsAdapter : NewsProviderAdapter {
    override val providerId = BuiltInNewsProvider.YAHOO_NEWS.id
    override val displayName = BuiltInNewsProvider.YAHOO_NEWS.displayName
    override val supportsTopicPersonalization = true

    private val topStoriesUrl = "https://news.yahoo.com/rss/"
    private val topicFeeds =
        mapOf(
            GoogleNewsTopic.WORLD_NEWS.id to "https://news.yahoo.com/rss/world",
            GoogleNewsTopic.BUSINESS.id to "https://finance.yahoo.com/news/rssindex",
            GoogleNewsTopic.TECHNOLOGY.id to "https://news.yahoo.com/rss/tech",
            GoogleNewsTopic.SCIENCE.id to "https://news.yahoo.com/rss/science",
            GoogleNewsTopic.HEALTH.id to "https://news.yahoo.com/rss/health",
            GoogleNewsTopic.ENTERTAINMENT.id to "https://www.yahoo.com/entertainment/rss/",
            GoogleNewsTopic.SPORTS.id to "https://sports.yahoo.com/rss/",
            GoogleNewsTopic.LIFESTYLE.id to "https://www.yahoo.com/lifestyle/rss/",
        )

    override fun feedTargetsFor(
        selectedTopicIds: List<String>,
        filterTopicId: String?,
    ): List<Pair<String, String>> {
        if (filterTopicId != null) {
            val topic = GoogleNewsTopic.fromIdOrLabel(filterTopicId)
            val url = topic?.let { topicFeeds[it.id] } ?: topStoriesUrl
            return listOf((topic?.label ?: filterTopicId) to url)
        }
        val mapped =
            selectedTopicIds.mapNotNull { token ->
                val topic = GoogleNewsTopic.fromIdOrLabel(token) ?: return@mapNotNull null
                val url = topicFeeds[topic.id] ?: return@mapNotNull null
                topic.label to url
            }
        return mapped.ifEmpty { listOf("Top Stories" to topStoriesUrl) }
    }
}

private class ReutersAdapter : NewsProviderAdapter {
    override val providerId = BuiltInNewsProvider.REUTERS.id
    override val displayName = BuiltInNewsProvider.REUTERS.displayName
    override val supportsTopicPersonalization = true

    private val topStoriesUrl = "https://news.google.com/rss/search?q=site:reuters.com&hl=en&gl=US&ceid=US:en"
    private val topicFeeds =
        mapOf(
            GoogleNewsTopic.WORLD_NEWS.id to "https://news.google.com/rss/search?q=site:reuters.com/world&hl=en&gl=US&ceid=US:en",
            GoogleNewsTopic.BUSINESS.id to "https://news.google.com/rss/search?q=site:reuters.com/business&hl=en&gl=US&ceid=US:en",
            GoogleNewsTopic.TECHNOLOGY.id to "https://news.google.com/rss/search?q=site:reuters.com/technology&hl=en&gl=US&ceid=US:en",
            GoogleNewsTopic.HEALTH.id to "https://news.google.com/rss/search?q=site:reuters.com+health&hl=en&gl=US&ceid=US:en",
            GoogleNewsTopic.LIFESTYLE.id to "https://news.google.com/rss/search?q=site:reuters.com/lifestyle&hl=en&gl=US&ceid=US:en",
            GoogleNewsTopic.SCIENCE.id to "https://news.google.com/rss/search?q=site:reuters.com/science&hl=en&gl=US&ceid=US:en",
            GoogleNewsTopic.SPORTS.id to "https://news.google.com/rss/search?q=site:reuters.com/sports&hl=en&gl=US&ceid=US:en",
        )

    override fun feedTargetsFor(
        selectedTopicIds: List<String>,
        filterTopicId: String?,
    ): List<Pair<String, String>> {
        if (filterTopicId != null) {
            val topic = GoogleNewsTopic.fromIdOrLabel(filterTopicId)
            val url = topic?.let { topicFeeds[it.id] } ?: topStoriesUrl
            return listOf((topic?.label ?: filterTopicId) to url)
        }
        val mapped =
            selectedTopicIds.mapNotNull { token ->
                val topic = GoogleNewsTopic.fromIdOrLabel(token) ?: return@mapNotNull null
                val url = topicFeeds[topic.id] ?: return@mapNotNull null
                topic.label to url
            }
        return mapped.ifEmpty { listOf("Top Stories" to topStoriesUrl) }
    }
}

private class MicrosoftStartAdapter : NewsProviderAdapter {
    override val providerId = BuiltInNewsProvider.MICROSOFT_START.id
    override val displayName = BuiltInNewsProvider.MICROSOFT_START.displayName
    override val supportsTopicPersonalization = true

    private val topStoriesUrl = "https://www.bing.com/news/search?q=top+stories&format=rss"
    private val topicQueries =
        mapOf(
            GoogleNewsTopic.SPORTS.id to "sports",
            GoogleNewsTopic.EDUCATION.id to "education",
            GoogleNewsTopic.TECHNOLOGY.id to "technology",
            GoogleNewsTopic.SCIENCE.id to "science",
            GoogleNewsTopic.WORLD_NEWS.id to "world+news",
            GoogleNewsTopic.BUSINESS.id to "business",
            GoogleNewsTopic.HEALTH.id to "health",
            GoogleNewsTopic.ENTERTAINMENT.id to "entertainment",
            GoogleNewsTopic.LIFESTYLE.id to "lifestyle",
            GoogleNewsTopic.INDIA_NEWS.id to "india+news",
            GoogleNewsTopic.AUTOMOBILE.id to "automobile",
            GoogleNewsTopic.GAMING.id to "gaming",
        )

    override fun feedTargetsFor(
        selectedTopicIds: List<String>,
        filterTopicId: String?,
    ): List<Pair<String, String>> {
        if (filterTopicId != null) {
            val topic = GoogleNewsTopic.fromIdOrLabel(filterTopicId)
            val q = topic?.let { topicQueries[it.id] } ?: filterTopicId.replace(" ", "+")
            return listOf((topic?.label ?: filterTopicId) to "https://www.bing.com/news/search?q=$q&format=rss")
        }
        val mapped =
            selectedTopicIds.map { token ->
                val topic = GoogleNewsTopic.fromIdOrLabel(token)
                val label = topic?.label ?: token
                val q = topic?.let { topicQueries[it.id] } ?: token.replace(" ", "+")
                label to "https://www.bing.com/news/search?q=$q&format=rss"
            }
        return mapped.ifEmpty { listOf("Top Stories" to topStoriesUrl) }
    }
}

private class CustomRssAdapter(
    private val custom: CustomNewsProvider,
) : NewsProviderAdapter {
    override val providerId: String = custom.id
    override val displayName: String = custom.name
    override val supportsTopicPersonalization: Boolean = false

    override fun feedTargetsFor(
        selectedTopicIds: List<String>,
        filterTopicId: String?,
    ): List<Pair<String, String>> = listOf(custom.name to custom.feedUrl)
}

/**
 * Registry and persistence manager for built-in and custom news providers.
 */
object NewsProviderRegistry {
    val supportedCatalog: List<SupportedCatalogProvider> =
        listOf(
            SupportedCatalogProvider("NPR News", "https://feeds.npr.org/1001/rss.xml", "National & world journalism"),
            SupportedCatalogProvider("The Guardian", "https://www.theguardian.com/world/rss", "International news & analysis"),
            SupportedCatalogProvider("Al Jazeera", "https://www.aljazeera.com/xml/rss/all.xml", "Global breaking news"),
            SupportedCatalogProvider("TechCrunch", "https://techcrunch.com/feed/", "Technology & startups"),
            SupportedCatalogProvider("Ars Technica", "https://feeds.arstechnica.com/arstechnica/index", "Science, tech & policy"),
            SupportedCatalogProvider("Hacker News", "https://hnrss.org/frontpage", "Developer & tech community"),
        )

    fun validateFeedUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank() && (host.contains('.') || host == "localhost")) {
                trimmed
            } else {
                null
            }
        }.getOrNull()
    }

    fun getCustomProviders(context: Context): List<CustomNewsProvider> =
        parseCustomProviders(context.components.settings.zenoNewsCustomProvidersJson)

    fun saveCustomProviders(
        context: Context,
        providers: List<CustomNewsProvider>,
    ) {
        val array = JSONArray()
        providers.forEach { p ->
            array.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("feedUrl", p.feedUrl)
                },
            )
        }
        context.components.settings.zenoNewsCustomProvidersJson = array.toString()
        GoogleNewsRepository.invalidateCache()
    }

    fun addCustomProvider(
        context: Context,
        name: String,
        feedUrl: String,
    ): CustomNewsProvider? {
        val validUrl = validateFeedUrl(feedUrl) ?: return null
        val cleanName = name.trim().ifEmpty { URI(validUrl).host ?: "Custom Feed" }
        val existing = getCustomProviders(context)
        val created =
            CustomNewsProvider(
                id = "custom_${UUID.randomUUID().toString().take(8)}",
                name = cleanName,
                feedUrl = validUrl,
            )
        saveCustomProviders(context, existing + created)
        return created
    }

    fun renameCustomProvider(
        context: Context,
        providerId: String,
        newName: String,
    ) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val updated =
            getCustomProviders(context).map { p ->
                if (p.id == providerId) p.copy(name = clean) else p
            }
        saveCustomProviders(context, updated)
    }

    fun removeCustomProvider(
        context: Context,
        providerId: String,
    ) {
        val updated = getCustomProviders(context).filterNot { it.id == providerId }
        saveCustomProviders(context, updated)
        if (context.components.settings.zenoNewsProviderId == providerId) {
            context.components.settings.zenoNewsProviderId = BuiltInNewsProvider.NEWS.id
        }
        GoogleNewsRepository.invalidateCache()
    }

    fun getActiveProviderId(context: Context): String {
        val saved = context.components.settings.zenoNewsProviderId
        if (BuiltInNewsProvider.fromId(saved) != null) return saved
        if (getCustomProviders(context).any { it.id == saved }) return saved
        return BuiltInNewsProvider.NEWS.id
    }

    fun setActiveProviderId(
        context: Context,
        providerId: String,
    ) {
        context.components.settings.zenoNewsProviderId = providerId
        GoogleNewsRepository.invalidateCache()
    }

    fun allProviders(context: Context): List<NewsProviderInfo> {
        val builtIn =
            BuiltInNewsProvider.entries.map {
                NewsProviderInfo(
                    id = it.id,
                    name = it.displayName,
                    isBuiltIn = true,
                    supportsPersonalization = true,
                )
            }
        val custom =
            getCustomProviders(context).map {
                NewsProviderInfo(
                    id = it.id,
                    name = it.name,
                    isBuiltIn = false,
                    supportsPersonalization = false,
                )
            }
        return builtIn + custom
    }

    fun adapterFor(
        context: Context,
        providerId: String = getActiveProviderId(context),
    ): NewsProviderAdapter {
        return when (BuiltInNewsProvider.fromId(providerId)) {
            BuiltInNewsProvider.NEWS -> DefaultNewsAdapter()
            BuiltInNewsProvider.MICROSOFT_START -> MicrosoftStartAdapter()
            BuiltInNewsProvider.YAHOO_NEWS -> YahooNewsAdapter()
            BuiltInNewsProvider.REUTERS -> ReutersAdapter()
            BuiltInNewsProvider.BBC_NEWS -> BbcNewsAdapter()
            null -> {
                val custom = getCustomProviders(context).firstOrNull { it.id == providerId }
                if (custom != null) CustomRssAdapter(custom) else DefaultNewsAdapter()
            }
        }
    }

    internal fun parseCustomProviders(raw: String): List<CustomNewsProvider> =
        runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val url = obj.optString("feedUrl").trim()
                    if (id.isNotEmpty() && name.isNotEmpty() && url.isNotEmpty()) {
                        add(CustomNewsProvider(id = id, name = name, feedUrl = url))
                    }
                }
            }
        }.getOrDefault(emptyList())
}
