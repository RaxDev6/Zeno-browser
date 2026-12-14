/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.news

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.util.Xml
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.mozilla.fenix.ext.components
import org.xmlpull.v1.XmlPullParser

/**
 * Fetches and parses real Google News RSS feeds and persists user preferences via [Settings].
 */
object GoogleNewsRepository {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private const val MAX_PARALLEL_TOPICS = 6
    private const val MAX_ARTICLES_PER_FEED = 12
    private const val MAX_TOTAL_ARTICLES = 36
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android) ZenoBrowser"

    private data class CacheEntry(
        val cacheKey: String,
        val timestampMillis: Long,
        val articles: List<GoogleNewsArticle>,
    )

    @Volatile
    private var cachedFeed: CacheEntry? = null

    private val thumbnailCache = object : LruCache<String, Bitmap>(24) {}

    fun getSelectedTopicIds(context: Context): List<String> =
        parseTopics(context.components.settings.zenoGoogleNewsTopicsJson)

    fun getSelectedInterests(context: Context): List<GoogleNewsInterest> =
        getSelectedTopicIds(context).map { GoogleNewsInterest.fromToken(it) }

    fun saveSelectedTopicIds(
        context: Context,
        topicIds: List<String>,
    ) {
        val clean = topicIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val array = JSONArray()
        clean.forEach { array.put(it) }
        context.components.settings.zenoGoogleNewsTopicsJson = array.toString()
        invalidateCache()
    }

    fun resetPersonalization(context: Context) {
        val settings = context.components.settings
        settings.zenoGoogleNewsTopicsJson = "[]"
        settings.zenoGoogleNewsSetupCompleted = false
        invalidateCache()
    }

    fun invalidateCache() {
        cachedFeed = null
    }

    internal fun parseTopics(raw: String): List<String> =
        runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotEmpty() && !contains(value)) add(value)
                }
            }
        }.getOrDefault(emptyList())

    /**
     * Fetches News articles for the given [adapter] and [selectedTopicIds] (or Top Stories if empty).
     * When [filterTopicId] is non-null, fetches only that specific topic.
     */
    suspend fun fetchFeed(
        adapter: NewsProviderAdapter,
        selectedTopicIds: List<String>,
        filterTopicId: String? = null,
        forceRefresh: Boolean = false,
    ): Result<List<GoogleNewsArticle>> =
        withContext(Dispatchers.IO) {
            val cacheKey = "${adapter.providerId}|${selectedTopicIds.joinToString(",")}|${filterTopicId.orEmpty()}"
            val now = System.currentTimeMillis()
            val existing = cachedFeed
            if (!forceRefresh && existing != null && existing.cacheKey == cacheKey && (now - existing.timestampMillis) < CACHE_TTL_MS) {
                return@withContext Result.success(existing.articles)
            }

            val targets: List<Pair<String, String>> =
                adapter.feedTargetsFor(
                    selectedTopicIds = selectedTopicIds,
                    filterTopicId = filterTopicId,
                ).take(MAX_PARALLEL_TOPICS)

            val results =
                coroutineScope {
                    targets.map { (label, url) ->
                        async {
                            runCatching { fetchRssFeed(url, label, adapter.displayName) }
                        }
                    }.awaitAll()
                }

            val successful = results.mapNotNull { it.getOrNull() }
            if (successful.isEmpty()) {
                val firstError = results.firstNotNullOfOrNull { it.exceptionOrNull() }
                return@withContext Result.failure(firstError ?: IllegalStateException("Failed to fetch News"))
            }

            val merged =
                successful
                    .flatten()
                    .distinctBy { it.link.ifBlank { it.title } }
                    .sortedByDescending { it.publishedAtMillis }
                    .take(MAX_TOTAL_ARTICLES)

            cachedFeed = CacheEntry(cacheKey = cacheKey, timestampMillis = now, articles = merged)
            Result.success(merged)
        }

    /**
     * Loads and caches a thumbnail [Bitmap] if an article has an image URL.
     */
    suspend fun loadThumbnail(imageUrl: String): Bitmap? {
        thumbnailCache.get(imageUrl)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn =
                    (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6_000
                        readTimeout = 6_000
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", USER_AGENT)
                    }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val bytes = conn.inputStream.use { it.readBytes() }
                    val bounds =
                        BitmapFactory.Options().apply {
                            inJustDecodeBounds = true
                        }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val targetSize = 240
                    var sampleSize = 1
                    while (bounds.outWidth / sampleSize > targetSize * 2 || bounds.outHeight / sampleSize > targetSize * 2) {
                        sampleSize *= 2
                    }
                    val decodeOpts =
                        BitmapFactory.Options().apply {
                            inSampleSize = sampleSize
                        }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.also { bmp ->
                        thumbnailCache.put(imageUrl, bmp)
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
    }

    private fun fetchRssFeed(
        feedUrl: String,
        topicLabel: String,
        fallbackSource: String,
    ): List<GoogleNewsArticle> {
        val connection =
            (URL(feedUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
                setRequestProperty("User-Agent", USER_AGENT)
            }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                error("Feed returned HTTP $code")
            }
            return connection.inputStream.use { stream ->
                parseRssXml(stream, topicLabel, fallbackSource)
            }
        } finally {
            connection.disconnect()
        }
    }

    internal fun parseRssXml(
        inputStream: InputStream,
        topicLabel: String,
        fallbackSource: String = "News",
    ): List<GoogleNewsArticle> {
        val parser =
            Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(inputStream, null)
            }

        val articles = mutableListOf<GoogleNewsArticle>()
        var insideItem = false
        var isAtomEntry = false
        var insideAuthor = false
        var rawTitle = ""
        var link = ""
        var pubDate = ""
        var source = ""
        var description = ""
        var imageUrl: String? = null
        var currentTag = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name.orEmpty()
                    if (currentTag.equals("item", ignoreCase = true) || currentTag.equals("entry", ignoreCase = true)) {
                        insideItem = true
                        isAtomEntry = currentTag.equals("entry", ignoreCase = true)
                        insideAuthor = false
                        rawTitle = ""
                        link = ""
                        pubDate = ""
                        source = ""
                        description = ""
                        imageUrl = null
                    } else if (insideItem) {
                        if (currentTag.equals("author", ignoreCase = true)) {
                            insideAuthor = true
                        } else if (currentTag.equals("link", ignoreCase = true) && isAtomEntry) {
                            val rel = parser.getAttributeValue(null, "rel")
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank() && (rel == null || rel.equals("alternate", ignoreCase = true))) {
                                link = href
                            }
                        } else if (currentTag.equals("media:content", ignoreCase = true) ||
                            currentTag.equals("media:thumbnail", ignoreCase = true) ||
                            currentTag.equals("enclosure", ignoreCase = true)
                        ) {
                            val candidate = parser.getAttributeValue(null, "url")
                            if (!candidate.isNullOrBlank() && imageUrl == null) {
                                imageUrl = candidate
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideItem) {
                        val text = parser.text.orEmpty()
                        when (currentTag.lowercase(Locale.US)) {
                            "title" -> rawTitle += text
                            "link" -> if (!isAtomEntry) link += text
                            "pubdate", "published", "updated", "dc:date" -> if (pubDate.isEmpty() || currentTag.equals("published", ignoreCase = true)) pubDate += text
                            "source" -> source += text
                            "name" -> if (insideAuthor) source += text
                            "description", "summary", "content" -> description += text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.orEmpty()
                    if (tag.equals("author", ignoreCase = true)) {
                        insideAuthor = false
                    }
                    if ((tag.equals("item", ignoreCase = true) || tag.equals("entry", ignoreCase = true)) && insideItem) {
                        insideItem = false
                        val cleanLink = link.trim()
                        val cleanSource = source.trim().ifEmpty { extractSourceFromTitle(rawTitle) }
                        val cleanTitle = cleanHeadline(rawTitle, cleanSource)
                        val millis = parsePubDate(pubDate.trim())
                        if (imageUrl == null && description.isNotBlank()) {
                            imageUrl = extractImageFromHtml(description)
                        }
                        if (cleanTitle.isNotBlank() && cleanLink.isNotBlank()) {
                            articles +=
                                GoogleNewsArticle(
                                    id = cleanLink,
                                    title = cleanTitle,
                                    link = cleanLink,
                                    source = cleanSource.ifEmpty { fallbackSource },
                                    topicLabel = topicLabel,
                                    publishedAtMillis = millis,
                                    relativeTime = formatRelativeTime(millis),
                                    imageUrl = imageUrl,
                                )
                            if (articles.size >= MAX_ARTICLES_PER_FEED) {
                                break
                            }
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return articles
    }

    private fun cleanHeadline(
        rawTitle: String,
        source: String,
    ): String {
        val trimmed = rawTitle.trim()
        if (source.isNotBlank()) {
            val suffix = " - $source"
            if (trimmed.endsWith(suffix, ignoreCase = true)) {
                return trimmed.dropLast(suffix.length).trim()
            }
        }
        return trimmed
    }

    private fun extractSourceFromTitle(rawTitle: String): String {
        val idx = rawTitle.lastIndexOf(" - ")
        return if (idx > 0 && idx + 3 < rawTitle.length) {
            rawTitle.substring(idx + 3).trim()
        } else {
            ""
        }
    }

    private fun extractImageFromHtml(html: String): String? {
        val regex = Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.startsWith("http") }
    }

    private fun parsePubDate(raw: String): Long {
        if (raw.isEmpty()) return System.currentTimeMillis()
        val formats =
            listOf(
                "EEE, dd MMM yyyy HH:mm:ss Z",
                "EEE, dd MMM yyyy HH:mm:ss z",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            )
        for (pattern in formats) {
            val parsed =
                runCatching {
                    SimpleDateFormat(pattern, Locale.US).parse(raw)?.time
                }.getOrNull()
            if (parsed != null) return parsed
        }
        return System.currentTimeMillis()
    }

    private fun formatRelativeTime(publishedMillis: Long): String {
        val diff = (System.currentTimeMillis() - publishedMillis).coerceAtLeast(0L)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days == 1L -> "Yesterday"
            else -> "${days}d ago"
        }
    }
}
