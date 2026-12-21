/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.news

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.util.Xml
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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
    private const val IMAGE_TIMEOUT_MS = 8_000
    private const val MAX_REDIRECTS = 4
    private const val MAX_HTML_PEEK_BYTES = 98_304
    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private const val MAX_PARALLEL_TOPICS = 6
    private const val MAX_ARTICLES_PER_FEED = 12
    private const val MAX_TOTAL_ARTICLES = 36
    private const val MAX_DISK_THUMB_FILES = 96
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    private const val THUMB_CACHE_DIR = "zeno_news_thumbs"
    private const val NO_IMAGE_SENTINEL = ""

    private data class CacheEntry(
        val cacheKey: String,
        val timestampMillis: Long,
        val articles: List<GoogleNewsArticle>,
    )

    @Volatile
    private var cachedFeed: CacheEntry? = null

    private val thumbnailCache = object : LruCache<String, Bitmap>(48) {}
    private val resolvedImageUrlCache = ConcurrentHashMap<String, String>()

    fun getSelectedTopicIds(context: Context): List<String> =
        parseTopics(context.components.settings.zenoGoogleNewsTopicsJson)

    fun getSelectedInterests(context: Context): List<GoogleNewsInterest> {
        val language = getSelectedLanguage(context)
        return getSelectedTopicIds(context).map { GoogleNewsInterest.fromToken(it, language) }
    }

    fun getSelectedLanguage(context: Context): NewsLanguage =
        NewsLanguage.fromCode(context.components.settings.zenoNewsLanguage)

    fun saveSelectedLanguage(
        context: Context,
        language: NewsLanguage,
    ) {
        context.components.settings.zenoNewsLanguage = language.code
        invalidateCache()
    }

    /**
     * Returns enabled regional newspaper source IDs for [language].
     * For Marathi, defaults to Sakal and Lokmat when not yet customized by the user.
     */
    fun getEnabledRegionalSourceIds(
        context: Context,
        language: NewsLanguage = getSelectedLanguage(context),
    ): List<String> {
        val available = RegionalNewsSource.sourcesFor(language)
        if (available.isEmpty()) return emptyList()
        val raw = context.components.settings.zenoNewsRegionalSourcesJson
        if (raw.isBlank()) {
            return RegionalNewsSource.defaultSourceIdsFor(language)
        }
        val parsed = parseTopics(raw)
        val valid = parsed.filter { id -> available.any { it.id.equals(id, ignoreCase = true) } }
        return valid.ifEmpty { RegionalNewsSource.defaultSourceIdsFor(language) }
    }

    fun saveEnabledRegionalSourceIds(
        context: Context,
        sourceIds: List<String>,
    ) {
        val clean = sourceIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val array = JSONArray()
        clean.forEach { array.put(it) }
        context.components.settings.zenoNewsRegionalSourcesJson = array.toString()
        invalidateCache()
    }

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
     * Fetches News articles for the given [adapter], [language], and [selectedTopicIds] (or Top Stories if empty).
     * When [language] has regional newspaper sources (e.g. Marathi defaults to Sakal and Lokmat),
     * fetches real articles directly from those sources when using the default News adapter.
     */
    suspend fun fetchFeed(
        adapter: NewsProviderAdapter,
        selectedTopicIds: List<String>,
        filterTopicId: String? = null,
        forceRefresh: Boolean = false,
        language: NewsLanguage = NewsLanguage.ENGLISH,
        enabledRegionalSourceIds: List<String> = RegionalNewsSource.defaultSourceIdsFor(language),
    ): Result<List<GoogleNewsArticle>> =
        withContext(Dispatchers.IO) {
            val sourcesKey = enabledRegionalSourceIds.joinToString(",")
            val cacheKey = "${adapter.providerId}|${language.code}|$sourcesKey|${selectedTopicIds.joinToString(",")}|${filterTopicId.orEmpty()}"
            val now = System.currentTimeMillis()
            val existing = cachedFeed
            if (!forceRefresh && existing != null && existing.cacheKey == cacheKey && (now - existing.timestampMillis) < CACHE_TTL_MS) {
                return@withContext Result.success(existing.articles)
            }

            val regionalSources = RegionalNewsSource.sourcesFor(language)
            val activeRegionalSources =
                if (adapter.providerId == BuiltInNewsProvider.NEWS.id && regionalSources.isNotEmpty()) {
                    val chosen =
                        regionalSources.filter { src ->
                            enabledRegionalSourceIds.any { it.equals(src.id, ignoreCase = true) }
                        }
                    chosen.ifEmpty { regionalSources.filter { it.isDefault } }
                } else {
                    emptyList()
                }

            val targets: List<Pair<String, String>> =
                when {
                    activeRegionalSources.isNotEmpty() -> {
                        val topic = filterTopicId?.let { GoogleNewsTopic.fromIdOrLabel(it) }
                        val query =
                            when {
                                topic != null -> topic.queryFor(language)
                                filterTopicId != null -> filterTopicId
                                else -> null
                            }
                        val labelPrefix = topic?.labelFor(language) ?: filterTopicId
                        activeRegionalSources.map { src ->
                            val label = if (labelPrefix != null) "${src.name} · $labelPrefix" else src.name
                            label to src.feedUrlFor(language, query)
                        }
                    }
                    adapter.providerId == BuiltInNewsProvider.NEWS.id -> {
                        when {
                            filterTopicId != null -> {
                                val interest = GoogleNewsInterest.fromToken(filterTopicId, language)
                                listOf(interest.label to interest.feedUrlFor(language))
                            }
                            selectedTopicIds.isNotEmpty() -> {
                                selectedTopicIds.map { token ->
                                    val interest = GoogleNewsInterest.fromToken(token, language)
                                    interest.label to interest.feedUrlFor(language)
                                }
                            }
                            else -> {
                                val topLabel =
                                    when (language) {
                                        NewsLanguage.MARATHI -> "ताज्या बातम्या"
                                        NewsLanguage.HINDI -> "प्रमुख समाचार"
                                        else -> "Top Stories"
                                    }
                                listOf(topLabel to language.topStoriesUrl)
                            }
                        }
                    }
                    else -> {
                        adapter.feedTargetsFor(
                            selectedTopicIds = selectedTopicIds,
                            filterTopicId = filterTopicId,
                        )
                    }
                }.take(MAX_PARALLEL_TOPICS)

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
     * Resolves a featured/thumbnail image URL for [article], extracting `og:image` / `twitter:image`
     * from the article page when the RSS feed did not include an image (e.g. Google News RSS).
     */
    suspend fun resolveArticleImageUrl(
        article: GoogleNewsArticle,
        context: Context? = null,
    ): String? {
        normalizeImageUrl(article.imageUrl)?.let { return it }
        val articleUrl = article.link.trim()
        if (articleUrl.isEmpty()) return null

        resolvedImageUrlCache[articleUrl]?.let { cached ->
            return cached.takeIf { it.isNotEmpty() }
        }

        return withContext(Dispatchers.IO) {
            val cacheFile = context?.let { diskCacheFile(it, "og_$articleUrl", ".txt") }
            if (cacheFile != null && cacheFile.exists()) {
                val saved = runCatching { cacheFile.readText().trim() }.getOrNull()
                if (saved != null) {
                    resolvedImageUrlCache[articleUrl] = saved
                    return@withContext saved.takeIf { it.isNotEmpty() }
                }
            }

            val discovered = fetchOgImageUrl(articleUrl).orEmpty()
            resolvedImageUrlCache[articleUrl] = discovered
            if (cacheFile != null) {
                runCatching { cacheFile.writeText(discovered) }
            }
            discovered.takeIf { it.isNotEmpty() }
        }
    }

    /**
     * Loads and caches a thumbnail [Bitmap] in memory and on disk if [imageUrl] is valid.
     */
    suspend fun loadThumbnail(
        imageUrl: String,
        context: Context? = null,
        targetSize: Int = 640,
    ): Bitmap? {
        val cleanUrl = normalizeImageUrl(imageUrl) ?: return null
        thumbnailCache.get(cleanUrl)?.let { return it }

        return withContext(Dispatchers.IO) {
            val diskFile = context?.let { diskCacheFile(it, cleanUrl, ".img") }
            if (diskFile != null && diskFile.exists()) {
                val bytes = runCatching { diskFile.readBytes() }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    decodeSampledBitmap(bytes, targetSize)?.also { bmp ->
                        thumbnailCache.put(cleanUrl, bmp)
                        return@withContext bmp
                    }
                }
            }

            val bytes = fetchBytesWithRedirects(cleanUrl, accept = "image/webp,image/avif,image/*,*/*;q=0.8", timeoutMs = IMAGE_TIMEOUT_MS)
                ?: return@withContext null
            val bitmap = decodeSampledBitmap(bytes, targetSize) ?: return@withContext null
            thumbnailCache.put(cleanUrl, bitmap)
            if (diskFile != null) {
                runCatching {
                    diskFile.writeBytes(bytes)
                    pruneDiskCacheIfNeeded(diskFile.parentFile)
                }
            }
            bitmap
        }
    }

    private fun decodeSampledBitmap(
        bytes: ByteArray,
        targetSize: Int,
    ): Bitmap? =
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > targetSize * 2 || bounds.outHeight / sampleSize > targetSize * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }.getOrNull()

    private fun fetchOgImageUrl(startUrl: String): String? {
        val result = openWithRedirects(startUrl, accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8", timeoutMs = IMAGE_TIMEOUT_MS)
            ?: return null
        val (conn, finalUrl) = result
        return try {
            val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
            if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("xml")) {
                return null
            }
            val html =
                conn.inputStream.use { stream ->
                    readUpToBytes(stream, MAX_HTML_PEEK_BYTES).toString(Charsets.UTF_8)
                }
            extractMetaImage(html, finalUrl)
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchBytesWithRedirects(
        startUrl: String,
        accept: String,
        timeoutMs: Int,
    ): ByteArray? {
        val result = openWithRedirects(startUrl, accept = accept, timeoutMs = timeoutMs) ?: return null
        val (conn, _) = result
        return try {
            conn.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun openWithRedirects(
        startUrl: String,
        accept: String,
        timeoutMs: Int,
    ): Pair<HttpURLConnection, String>? {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            val conn =
                runCatching {
                    (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = timeoutMs
                        readTimeout = timeoutMs
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        setRequestProperty("Accept", accept)
                        setRequestProperty("Accept-Language", "mr,hi,en-IN;q=0.9,en;q=0.8")
                        setRequestProperty("User-Agent", USER_AGENT)
                    }
                }.getOrNull() ?: return null
            val code = runCatching { conn.responseCode }.getOrElse {
                conn.disconnect()
                return null
            }
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                currentUrl = resolveRelativeUrl(currentUrl, location) ?: return null
                redirects++
                continue
            }
            if (code in 200..299) {
                return conn to currentUrl
            }
            conn.disconnect()
            return null
        }
        return null
    }

    private fun readUpToBytes(
        stream: InputStream,
        maxBytes: Int,
    ): ByteArray {
        val buffer = ByteArray(4096)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun diskCacheFile(
        context: Context,
        key: String,
        ext: String,
    ): File {
        val dir = File(context.cacheDir, THUMB_CACHE_DIR).apply { if (!exists()) mkdirs() }
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) }.take(32)
        return File(dir, "$name$ext")
    }

    private fun pruneDiskCacheIfNeeded(dir: File?) {
        if (dir == null || !dir.isDirectory) return
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_DISK_THUMB_FILES) return
        files
            .sortedBy { it.lastModified() }
            .take(files.size - MAX_DISK_THUMB_FILES)
            .forEach { runCatching { it.delete() } }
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
                            val type = parser.getAttributeValue(null, "type").orEmpty().lowercase(Locale.US)
                            val isNonImage = type.startsWith("audio/") || type.startsWith("video/")
                            val candidate = parser.getAttributeValue(null, "url")
                            if (!isNonImage && imageUrl == null) {
                                imageUrl = normalizeImageUrl(candidate)
                            }
                        } else if (currentTag.equals("itunes:image", ignoreCase = true)) {
                            val candidate = parser.getAttributeValue(null, "href")
                            if (imageUrl == null) {
                                imageUrl = normalizeImageUrl(candidate)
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
                            "news:image" -> if (imageUrl == null) imageUrl = normalizeImageUrl(text)
                            "description", "summary", "content", "content:encoded" -> description += text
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
        val regex = Regex("""<img[^>]+(?:src|data-src)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.findAll(html)
            .mapNotNull { normalizeImageUrl(it.groupValues.getOrNull(1)) }
            .firstOrNull { !it.endsWith(".svg", ignoreCase = true) && !it.contains("1x1") && !it.contains("pixel") }
    }

    private fun extractMetaImage(
        html: String,
        baseUrl: String,
    ): String? {
        val metaPatterns =
            listOf(
                Regex("""<meta[^>]+(?:property|name)=["']og:image(?::url|:secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']og:image(?::url|:secure_url)?["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+(?:property|name)=["']twitter:image(?::src)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']twitter:image(?::src)?["']""", RegexOption.IGNORE_CASE),
                Regex("""<link[^>]+rel=["']image_src["'][^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            )
        for (pattern in metaPatterns) {
            val raw = pattern.find(html)?.groupValues?.getOrNull(1) ?: continue
            val resolved = resolveRelativeUrl(baseUrl, decodeHtmlEntities(raw))
            val normalized = normalizeImageUrl(resolved)
            if (normalized != null && !normalized.contains("lh3.googleusercontent.com/J6_coFbogxhRI9iM864NL_liGXvsQp2AupsKei7z0cNNfDvGUmWUy20nuUhkREQyrpY4bEeIBuc")) {
                return normalized
            }
        }
        return null
    }

    private fun normalizeImageUrl(raw: String?): String? {
        val cleaned = decodeHtmlEntities(raw?.trim().orEmpty())
        if (cleaned.isEmpty()) return null
        val withScheme = if (cleaned.startsWith("//")) "https:$cleaned" else cleaned
        if (!withScheme.startsWith("http://", ignoreCase = true) && !withScheme.startsWith("https://", ignoreCase = true)) {
            return null
        }
        return withScheme
    }

    private fun resolveRelativeUrl(
        baseUrl: String,
        target: String,
    ): String? =
        runCatching {
            URI(baseUrl).resolve(target.trim()).toString()
        }.getOrNull()

    private fun decodeHtmlEntities(value: String): String =
        value
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")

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
