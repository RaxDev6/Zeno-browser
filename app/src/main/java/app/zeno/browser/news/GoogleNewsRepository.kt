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
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.ext.components
import org.xmlpull.v1.XmlPullParser

/**
 * Fetches and parses real Google News RSS feeds and persists user preferences via [Settings].
 */
object GoogleNewsRepository {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val IMAGE_TIMEOUT_MS = 8_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_HTML_PEEK_BYTES = 262_144
    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private const val NEGATIVE_CACHE_TTL_MS = 2 * 60 * 1000L
    private const val MAX_PARALLEL_TOPICS = 16
    private const val MAX_ARTICLES_PER_FEED = 12
    private const val MAX_TOTAL_ARTICLES = 60
    private const val MAX_DISK_THUMB_FILES = 160
    private const val MAX_MEMORY_CACHE_BYTES = 16 * 1024 * 1024 // 16 MB
    private const val MIN_BITMAP_WIDTH = 80
    private const val MIN_BITMAP_HEIGHT = 60
    private const val MAX_DESCRIPTION_CHARS = 160
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    private const val THUMB_CACHE_DIR = "zeno_news_thumbs"
    private const val GOOGLE_NEWS_LOGO_TOKEN =
        "lh3.googleusercontent.com/J6_coFbogxhRI9iM864NL_liGXvsQp2AupsKei7z0cNNfDvGUmWUy20nuUhkREQyrpY4bEeIBuc"

    private data class CacheEntry(
        val cacheKey: String,
        val timestampMillis: Long,
        val articles: List<GoogleNewsArticle>,
    )

    private data class NegativeCacheEntry(
        val timestampMillis: Long,
    )

    @Volatile
    private var cachedFeed: CacheEntry? = null

    private val thumbnailCache =
        object : LruCache<String, Bitmap>(MAX_MEMORY_CACHE_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    private val resolvedImageUrlCache = ConcurrentHashMap<String, String>()
    private val failedImageLookupCache = ConcurrentHashMap<String, NegativeCacheEntry>()
    private val failedImageUrlCache = ConcurrentHashMap<String, NegativeCacheEntry>()

    fun getSelectedTopicIds(context: Context): List<String> =
        parseTopics(context.components.settings.zenoGoogleNewsTopicsJson)

    fun getSelectedInterests(context: Context): List<GoogleNewsInterest> {
        val language = getSelectedLanguage(context)
        return getSelectedTopicIds(context)
            .map { GoogleNewsInterest.fromToken(it, language) }
            .distinctBy { it.id }
    }

    fun getSelectedLanguage(context: Context): NewsLanguage =
        NewsLanguage.fromCode(context.components.settings.zenoNewsLanguage)

    fun getSelectedLanguages(context: Context): List<NewsLanguage> {
        val raw = context.components.settings.zenoNewsLanguagesJson
        if (raw.isNotBlank()) {
            val codes = parseTopics(raw)
            val parsed = codes.mapNotNull { code ->
                NewsLanguage.entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
            }.distinct()
            if (parsed.isNotEmpty()) return parsed
        }
        return listOf(getSelectedLanguage(context))
    }

    fun saveSelectedLanguage(
        context: Context,
        language: NewsLanguage,
    ) {
        saveSelectedLanguages(context, listOf(language))
    }

    fun saveSelectedLanguages(
        context: Context,
        languages: List<NewsLanguage>,
    ) {
        val clean = languages.distinct().ifEmpty { listOf(NewsLanguage.ENGLISH) }
        val array = JSONArray()
        clean.forEach { array.put(it.code) }
        val settings = context.components.settings
        settings.zenoNewsLanguage = clean.first().code
        settings.zenoNewsLanguagesJson = array.toString()
        invalidateCache()
    }

    fun getCustomRegionalSources(
        context: Context,
        language: NewsLanguage = getSelectedLanguage(context),
    ): List<RegionalNewsSource> {
        val raw = context.components.settings.zenoNewsCustomRegionalSourcesJson
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val langCode = obj.optString("languageCode").trim()
                    if (!langCode.equals(language.code, ignoreCase = true)) continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val nativeName = obj.optString("nativeName").trim().ifEmpty { name }
                    val domain = RegionalNewsSource.normalizeDomain(obj.optString("siteDomain")) ?: continue
                    if (id.isNotEmpty() && name.isNotEmpty()) {
                        add(
                            RegionalNewsSource(
                                id = id,
                                name = name,
                                nativeName = nativeName,
                                languageCode = langCode,
                                siteDomain = domain,
                                isDefault = false,
                                isCustom = true,
                            ),
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAllCustomRegionalSources(
        context: Context,
        sources: List<RegionalNewsSource>,
    ) {
        val array = JSONArray()
        sources.forEach { src ->
            array.put(
                JSONObject().apply {
                    put("id", src.id)
                    put("name", src.name)
                    put("nativeName", src.nativeName)
                    put("languageCode", src.languageCode)
                    put("siteDomain", src.siteDomain)
                },
            )
        }
        context.components.settings.zenoNewsCustomRegionalSourcesJson = array.toString()
        invalidateCache()
    }

    private fun getAllCustomRegionalSourcesRaw(context: Context): List<RegionalNewsSource> {
        val raw = context.components.settings.zenoNewsCustomRegionalSourcesJson
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val nativeName = obj.optString("nativeName").trim().ifEmpty { name }
                    val langCode = obj.optString("languageCode").trim()
                    val domain = RegionalNewsSource.normalizeDomain(obj.optString("siteDomain")) ?: continue
                    if (id.isNotEmpty() && name.isNotEmpty() && langCode.isNotEmpty()) {
                        add(
                            RegionalNewsSource(
                                id = id,
                                name = name,
                                nativeName = nativeName,
                                languageCode = langCode,
                                siteDomain = domain,
                                isDefault = false,
                                isCustom = true,
                            ),
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun getAllRegionalSources(
        context: Context,
        language: NewsLanguage = getSelectedLanguage(context),
    ): List<RegionalNewsSource> =
        RegionalNewsSource.sourcesFor(language) + getCustomRegionalSources(context, language)

    fun addCustomRegionalSource(
        context: Context,
        language: NewsLanguage,
        name: String,
        rawDomain: String,
    ): RegionalNewsSource? {
        val domain = RegionalNewsSource.normalizeDomain(rawDomain) ?: return null
        val cleanName = name.trim().ifEmpty { domain.substringBefore('.') }
        val existingAll = getAllCustomRegionalSourcesRaw(context)
        val builtInDuplicate =
            RegionalNewsSource.sourcesFor(language).firstOrNull {
                it.siteDomain.equals(domain, ignoreCase = true)
            }
        if (builtInDuplicate != null) {
            val enabled = getEnabledRegionalSourceIds(context, language).toMutableSet()
            enabled.add(builtInDuplicate.id)
            saveEnabledRegionalSourceIds(context, enabled.toList())
            return builtInDuplicate
        }
        val existingCustom =
            existingAll.firstOrNull {
                it.languageCode.equals(language.code, ignoreCase = true) &&
                    it.siteDomain.equals(domain, ignoreCase = true)
            }
        if (existingCustom != null) {
            val enabled = getEnabledRegionalSourceIds(context, language).toMutableSet()
            enabled.add(existingCustom.id)
            saveEnabledRegionalSourceIds(context, enabled.toList())
            return existingCustom
        }
        val created =
            RegionalNewsSource(
                id = "custom_${language.code}_${domain.replace(".", "_")}",
                name = cleanName,
                nativeName = cleanName,
                languageCode = language.code,
                siteDomain = domain,
                isDefault = false,
                isCustom = true,
            )
        saveAllCustomRegionalSources(context, existingAll + created)
        val enabled = getEnabledRegionalSourceIds(context, language).toMutableSet()
        enabled.add(created.id)
        saveEnabledRegionalSourceIds(context, enabled.toList())
        return created
    }

    fun removeCustomRegionalSource(
        context: Context,
        language: NewsLanguage,
        sourceId: String,
    ) {
        val remaining = getAllCustomRegionalSourcesRaw(context).filterNot { it.id.equals(sourceId, ignoreCase = true) }
        saveAllCustomRegionalSources(context, remaining)
        val enabled = getEnabledRegionalSourceIds(context, language).filterNot { it.equals(sourceId, ignoreCase = true) }
        saveEnabledRegionalSourceIds(context, enabled.ifEmpty { RegionalNewsSource.defaultSourceIdsFor(language) })
    }

    /**
     * Returns enabled regional newspaper source IDs for [language].
     * For Marathi, defaults to Sakal, Lokmat, Pudhari, Punyanagari, Maharashtra Times, Loksatta, and Divya Marathi.
     */
    fun getEnabledRegionalSourceIds(
        context: Context,
        language: NewsLanguage = getSelectedLanguage(context),
    ): List<String> {
        val available = getAllRegionalSources(context, language)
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

    /**
     * Returns multi-selected provider IDs across [languages].
     * Defaults to each language's recommended providers (including Google News, Sakal, Lokmat, BBC News, The Hindu, NDTV, etc.).
     */
    fun getSelectedProviderIds(
        context: Context,
        languages: List<NewsLanguage> = getSelectedLanguages(context),
    ): List<String> {
        val activeLangs = languages.distinct().ifEmpty { listOf(NewsLanguage.ENGLISH) }
        val available =
            RegionalNewsSource.sourcesForLanguages(activeLangs) +
                activeLangs.flatMap { getCustomRegionalSources(context, it) }
        if (available.isEmpty()) return emptyList()

        val rawUnified = context.components.settings.zenoNewsSelectedProvidersJson
        val rawLegacy = context.components.settings.zenoNewsRegionalSourcesJson
        val saved =
            when {
                rawUnified.isNotBlank() -> parseTopics(rawUnified)
                rawLegacy.isNotBlank() -> parseTopics(rawLegacy)
                else -> emptyList()
            }
        val valid = saved.filter { id -> available.any { it.id.equals(id, ignoreCase = true) } }
        return valid.ifEmpty { RegionalNewsSource.defaultSourceIdsForLanguages(activeLangs) }
    }

    fun saveSelectedProviderIds(
        context: Context,
        providerIds: List<String>,
    ) {
        val clean = providerIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val array = JSONArray()
        clean.forEach { array.put(it) }
        val json = array.toString()
        val settings = context.components.settings
        settings.zenoNewsSelectedProvidersJson = json
        settings.zenoNewsRegionalSourcesJson = json
        invalidateCache()
    }

    fun saveSelectedTopicIds(
        context: Context,
        topicIds: List<String>,
    ) {
        val seenLower = mutableSetOf<String>()
        val clean =
            topicIds.mapNotNull { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val canonical = GoogleNewsTopic.fromIdOrLabel(trimmed)?.id ?: trimmed
                canonical.takeIf { seenLower.add(it.lowercase()) }
            }
        val array = JSONArray()
        clean.forEach { array.put(it) }
        context.components.settings.zenoGoogleNewsTopicsJson = array.toString()
        invalidateCache()
    }

    fun resetPersonalization(context: Context) {
        val settings = context.components.settings
        settings.zenoGoogleNewsTopicsJson = "[]"
        settings.zenoNewsSelectedProvidersJson = ""
        settings.zenoNewsRegionalSourcesJson = ""
        settings.zenoGoogleNewsSetupCompleted = false
        invalidateCache()
    }

    fun invalidateCache() {
        cachedFeed = null
    }

    internal fun parseTopics(raw: String): List<String> =
        runCatching {
            val array = JSONArray(raw)
            val seenLower = mutableSetOf<String>()
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotEmpty()) {
                        val canonical = GoogleNewsTopic.fromIdOrLabel(value)?.id ?: value
                        if (seenLower.add(canonical.lowercase())) add(canonical)
                    }
                }
            }
        }.getOrDefault(emptyList())

    /**
     * Fetches News articles for the given [adapter], [languages], and [selectedTopicIds] (or Top Stories if empty).
     * When Marathi is selected with the default News adapter, prioritizes the default/enabled Marathi newspapers
     * (Sakal, Lokmat, Pudhari, Punyanagari, Maharashtra Times, Loksatta, Divya Marathi) and Maharashtra local news.
     */
    suspend fun fetchFeed(
        adapter: NewsProviderAdapter,
        selectedTopicIds: List<String>,
        filterTopicId: String? = null,
        forceRefresh: Boolean = false,
        language: NewsLanguage = NewsLanguage.ENGLISH,
        languages: List<NewsLanguage> = listOf(language),
        enabledRegionalSourceIds: List<String> = RegionalNewsSource.defaultSourceIdsFor(language),
        customRegionalSources: List<RegionalNewsSource> = emptyList(),
    ): Result<List<GoogleNewsArticle>> =
        withContext(Dispatchers.IO) {
            val activeLanguages = languages.distinct().ifEmpty { listOf(language) }
            val langKey = activeLanguages.joinToString(",") { it.code }
            val sourcesKey = enabledRegionalSourceIds.joinToString(",")
            val customKey = customRegionalSources.joinToString(",") { it.siteDomain }
            val cacheKey = "${adapter.providerId}|$langKey|$sourcesKey|$customKey|${selectedTopicIds.joinToString(",")}|${filterTopicId.orEmpty()}"
            val now = System.currentTimeMillis()
            val existing = cachedFeed
            if (!forceRefresh && existing != null && existing.cacheKey == cacheKey && (now - existing.timestampMillis) < CACHE_TTL_MS) {
                return@withContext Result.success(existing.articles)
            }

            data class FeedTarget(
                val label: String,
                val url: String,
                val priority: Int = 0,
                val fallbackSource: String = adapter.displayName,
            )

            val allTargets = mutableListOf<FeedTarget>()

            if (adapter.providerId == BuiltInNewsProvider.NEWS.id) {
                val filterTopic = filterTopicId?.let { GoogleNewsTopic.fromIdOrLabel(it) }
                val selectedTopics =
                    selectedTopicIds.mapNotNull { token -> GoogleNewsTopic.fromIdOrLabel(token) }
                for (lang in activeLanguages) {
                    val builtInForLang = RegionalNewsSource.sourcesFor(lang)
                    val allForLang =
                        builtInForLang + customRegionalSources.filter { it.languageCode.equals(lang.code, ignoreCase = true) }
                    val chosenSources =
                        allForLang.filter { src ->
                            enabledRegionalSourceIds.any { it.equals(src.id, ignoreCase = true) }
                        }.ifEmpty { allForLang.filter { it.isDefault } }

                    when {
                        // A specific topic filter chip is active
                        filterTopicId != null -> {
                            val labelSuffix = filterTopic?.labelFor(lang) ?: filterTopicId
                            val query =
                                when {
                                    filterTopic == GoogleNewsTopic.TOP_STORIES -> null
                                    filterTopic != null -> filterTopic.queryFor(lang)
                                    else -> filterTopicId
                                }
                            chosenSources.forEach { src ->
                                val url = src.feedUrlFor(lang, query = query, topic = filterTopic)
                                allTargets += FeedTarget(
                                    label = labelSuffix,
                                    url = url,
                                    priority = if (src.isGoogleNewsAggregator) 0 else 1,
                                    fallbackSource = src.name,
                                )
                            }
                        }
                        // "For You" unified feed: combine all selected providers filtered by selected interests
                        selectedTopicIds.isNotEmpty() -> {
                            val primaryTopics = selectedTopics.take(2)
                            chosenSources.forEach { src ->
                                if (primaryTopics.isNotEmpty()) {
                                    // Give each provider its top interest RSS (direct RSS when available)
                                    val assignedTopic =
                                        if (src.isGoogleNewsAggregator) {
                                            primaryTopics.first()
                                        } else {
                                            primaryTopics.firstOrNull { src.topicRssUrls.containsKey(it.id) }
                                                ?: primaryTopics.first()
                                        }
                                    val useQuery =
                                        if (src.isGoogleNewsAggregator || !src.topicRssUrls.containsKey(assignedTopic.id)) {
                                            assignedTopic.queryFor(lang)
                                        } else {
                                            null
                                        }
                                    allTargets += FeedTarget(
                                        label = assignedTopic.labelFor(lang),
                                        url = src.feedUrlFor(lang, query = useQuery, topic = assignedTopic),
                                        priority = if (src.directRssUrl != null || src.topicRssUrls.isNotEmpty()) 2 else 1,
                                        fallbackSource = src.name,
                                    )
                                } else {
                                    // Custom free-text interests
                                    val customQuery = selectedTopicIds.first()
                                    allTargets += FeedTarget(
                                        label = customQuery,
                                        url = src.feedUrlFor(lang, query = customQuery),
                                        priority = 1,
                                        fallbackSource = src.name,
                                    )
                                }
                            }
                            // Also include up to 2 extra selected topics via Google News aggregator
                            val googleAgg = chosenSources.firstOrNull { it.isGoogleNewsAggregator }
                            if (googleAgg != null && selectedTopicIds.size > 1) {
                                selectedTopicIds.drop(1).take(2).forEach { token ->
                                    val interest = GoogleNewsInterest.fromToken(token, lang)
                                    allTargets += FeedTarget(
                                        label = interest.label,
                                        url = interest.feedUrlFor(lang),
                                        priority = 0,
                                        fallbackSource = "Google News",
                                    )
                                }
                            }
                        }
                        // No specific topics selected: unified Top Stories from all selected providers
                        else -> {
                            val topLabel =
                                when (lang) {
                                    NewsLanguage.MARATHI -> "ताज्या बातम्या"
                                    NewsLanguage.HINDI -> "प्रमुख समाचार"
                                    else -> "Top Stories"
                                }
                            chosenSources.forEach { src ->
                                allTargets += FeedTarget(
                                    label = topLabel,
                                    url = src.feedUrlFor(lang),
                                    priority = if (src.directRssUrl != null) 2 else 1,
                                    fallbackSource = src.name,
                                )
                            }
                        }
                    }
                }
            } else {
                adapter.feedTargetsFor(
                    selectedTopicIds = selectedTopicIds,
                    filterTopicId = filterTopicId,
                ).forEach { (label, url) ->
                    allTargets += FeedTarget(label = label, url = url)
                }
            }

            val targets = allTargets.distinctBy { it.url }.take(MAX_PARALLEL_TOPICS)
            val results =
                coroutineScope {
                    targets.map { target ->
                        async {
                            runCatching {
                                fetchRssFeed(target.url, target.label, target.fallbackSource)
                                    .map { article -> target.priority to article }
                            }
                        }
                    }.awaitAll()
                }

            val successful = results.mapNotNull { it.getOrNull() }
            if (successful.isEmpty()) {
                val firstError = results.firstNotNullOfOrNull { it.exceptionOrNull() }
                return@withContext Result.failure(firstError ?: IllegalStateException("Failed to fetch News"))
            }

            val seenTitles = mutableSetOf<String>()
            val merged =
                successful
                    .flatten()
                    .filter { (_, article) -> article.title.isNotBlank() && article.link.isNotBlank() }
                    .sortedWith(
                        // Prefer articles with real RSS images slightly when timestamps are close,
                        // while keeping newest articles at the top across all selected providers.
                        compareByDescending<Pair<Int, GoogleNewsArticle>> { it.second.publishedAtMillis }
                            .thenByDescending { if (it.second.imageUrl != null) 1 else 0 }
                            .thenByDescending { it.first },
                    )
                    .distinctBy { (_, article) -> canonicalLinkKey(article.link) }
                    .filter { (_, article) ->
                        val normTitle = normalizeTitleForDedup(article.title)
                        normTitle.isNotEmpty() && seenTitles.add(normTitle)
                    }
                    .map { it.second }
                    .take(MAX_TOTAL_ARTICLES)

            cachedFeed = CacheEntry(cacheKey = cacheKey, timestampMillis = now, articles = merged)
            Result.success(merged)
        }

    /**
     * Full image loading pipeline for a news card:
     * 1. Original article RSS thumbnail URL ([GoogleNewsArticle.imageUrl])
     * 2. Original article page metadata (`og:image`, `twitter:image`, `image_src`, JSON-LD)
     * 3. Google News fallback search image lookup
     * Never throws; returns `null` safely if no valid image can be loaded.
     */
    suspend fun loadArticleThumbnail(
        article: GoogleNewsArticle,
        context: Context? = null,
        targetSize: Int = 640,
    ): Bitmap? {
        val cacheKey = article.link.ifBlank { article.id }
        val now = System.currentTimeMillis()

        // 0. Check cached resolved URL first for instant reloads
        resolvedImageUrlCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let { cachedUrl ->
            loadThumbnail(cachedUrl, context, targetSize, referer = article.link)?.let { return it }
            resolvedImageUrlCache.remove(cacheKey)
        }

        // 1. First try the original article's thumbnail/image URL from RSS
        normalizeImageUrl(article.imageUrl)?.let { rssUrl ->
            if (!isTemporarilyFailedUrl(rssUrl, now)) {
                val bmp = loadThumbnail(rssUrl, context, targetSize, referer = article.link)
                if (bmp != null) {
                    resolvedImageUrlCache[cacheKey] = rssUrl
                    return bmp
                }
                markUrlFailed(rssUrl, now)
            }
        }

        // Avoid hammering network if we just failed all lookups for this article recently
        val recentFail = failedImageLookupCache[cacheKey]
        if (recentFail != null && (now - recentFail.timestampMillis) < NEGATIVE_CACHE_TTL_MS) {
            return null
        }

        return withContext(Dispatchers.IO) {
            // Check disk-cached resolved image URL (only non-empty valid URLs)
            val cacheFile = context?.let { diskCacheFile(it, "og_$cacheKey", ".txt") }
            if (cacheFile != null && cacheFile.exists()) {
                val saved = runCatching { cacheFile.readText().trim() }.getOrNull().orEmpty()
                if (saved.isNotEmpty() && !isTemporarilyFailedUrl(saved, now)) {
                    val bmp = loadThumbnail(saved, context, targetSize, referer = article.link)
                    if (bmp != null) {
                        resolvedImageUrlCache[cacheKey] = saved
                        return@withContext bmp
                    }
                    markUrlFailed(saved, now)
                }
            }

            // 2. Try extracting og:image / twitter:image / JSON-LD from the original article page
            val articleUrl = article.link.trim()
            if (articleUrl.isNotEmpty()) {
                val pageImageUrl = fetchOgImageUrl(articleUrl)
                if (pageImageUrl != null && !isTemporarilyFailedUrl(pageImageUrl, now)) {
                    val bmp = loadThumbnail(pageImageUrl, context, targetSize, referer = articleUrl)
                    if (bmp != null) {
                        persistResolvedImageUrl(cacheKey, pageImageUrl, cacheFile)
                        return@withContext bmp
                    }
                    markUrlFailed(pageImageUrl, now)
                }
            }

            // 3. Fallback: use Google News to find a suitable article image
            val fallbackCandidates = fetchGoogleNewsFallbackImages(article)
            for (candidate in fallbackCandidates) {
                if (isTemporarilyFailedUrl(candidate, now)) continue
                val bmp = loadThumbnail(candidate, context, targetSize, referer = "https://news.google.com/")
                if (bmp != null) {
                    persistResolvedImageUrl(cacheKey, candidate, cacheFile)
                    return@withContext bmp
                }
                markUrlFailed(candidate, now)
            }

            failedImageLookupCache[cacheKey] = NegativeCacheEntry(now)
            null
        }
    }

    private fun persistResolvedImageUrl(
        cacheKey: String,
        imageUrl: String,
        cacheFile: File?,
    ) {
        resolvedImageUrlCache[cacheKey] = imageUrl
        failedImageLookupCache.remove(cacheKey)
        if (cacheFile != null) {
            runCatching { cacheFile.writeText(imageUrl) }
        }
    }

    private fun isTemporarilyFailedUrl(url: String, now: Long): Boolean {
        val entry = failedImageUrlCache[url] ?: return false
        if ((now - entry.timestampMillis) < NEGATIVE_CACHE_TTL_MS) return true
        failedImageUrlCache.remove(url)
        return false
    }

    private fun markUrlFailed(url: String, now: Long) {
        failedImageUrlCache[url] = NegativeCacheEntry(now)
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

        resolvedImageUrlCache[articleUrl]?.takeIf { it.isNotEmpty() }?.let { return it }

        return withContext(Dispatchers.IO) {
            val cacheFile = context?.let { diskCacheFile(it, "og_$articleUrl", ".txt") }
            if (cacheFile != null && cacheFile.exists()) {
                val saved = runCatching { cacheFile.readText().trim() }.getOrNull().orEmpty()
                if (saved.isNotEmpty()) {
                    resolvedImageUrlCache[articleUrl] = saved
                    return@withContext saved
                }
            }

            val discovered = fetchOgImageUrl(articleUrl) ?: fetchGoogleNewsFallbackImages(article).firstOrNull()
            if (discovered != null) {
                persistResolvedImageUrl(articleUrl, discovered, cacheFile)
            }
            discovered
        }
    }

    /**
     * Loads and caches a thumbnail [Bitmap] in memory and on disk if [imageUrl] is valid.
     */
    suspend fun loadThumbnail(
        imageUrl: String,
        context: Context? = null,
        targetSize: Int = 640,
        referer: String? = null,
    ): Bitmap? {
        val cleanUrl = normalizeImageUrl(imageUrl) ?: return null
        if (isBlockedPlaceholderImage(cleanUrl)) return null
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
                    runCatching { diskFile.delete() }
                }
            }

            val bytes =
                fetchBytesWithRedirects(
                    startUrl = cleanUrl,
                    accept = "image/webp,image/avif,image/jpeg,image/png,image/*,*/*;q=0.8",
                    timeoutMs = IMAGE_TIMEOUT_MS,
                    referer = referer,
                ) ?: return@withContext null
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
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth < MIN_BITMAP_WIDTH || bounds.outHeight < MIN_BITMAP_HEIGHT) {
                null
            } else {
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > targetSize * 2 || bounds.outHeight / sampleSize > targetSize * 2) {
                    sampleSize *= 2
                }
                val decodeOpts =
                    BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            }
        } catch (_: Throwable) {
            null
        }

    private fun fetchOgImageUrl(startUrl: String): String? {
        // For Google News wrapper URLs, first try to decode or discover the original publisher article URL
        val targetUrls = buildList {
            if (startUrl.contains("news.google.com/", ignoreCase = true)) {
                decodeGoogleNewsArticleUrl(startUrl)?.let { add(it) }
            }
            add(startUrl)
        }

        for (candidateUrl in targetUrls) {
            val result =
                openWithRedirects(
                    startUrl = candidateUrl,
                    accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
                    timeoutMs = IMAGE_TIMEOUT_MS,
                ) ?: continue
            val (conn, finalUrl) = result
            val found =
                try {
                    val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
                    if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("xml")) {
                        null
                    } else {
                        val html =
                            conn.inputStream.use { stream ->
                                readUpToBytes(stream, MAX_HTML_PEEK_BYTES).toString(Charsets.UTF_8)
                            }
                        extractMetaImage(html, finalUrl)
                            ?: if (finalUrl.contains("news.google.com/", ignoreCase = true)) {
                                val publisherUrl = extractPublisherUrlFromGoogleNewsHtml(html)
                                if (publisherUrl != null && !publisherUrl.contains("news.google.com/", ignoreCase = true)) {
                                    fetchDirectPageMetaImage(publisherUrl)
                                } else {
                                    extractGoogleNewsThumbnailFromHtml(html)
                                }
                            } else {
                                null
                            }
                    }
                } catch (_: Exception) {
                    null
                } finally {
                    conn.disconnect()
                }
            if (found != null) return found
        }
        return null
    }

    private fun fetchDirectPageMetaImage(url: String): String? {
        val result =
            openWithRedirects(
                startUrl = url,
                accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
                timeoutMs = IMAGE_TIMEOUT_MS,
            ) ?: return null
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

    /**
     * Attempts to decode the embedded publisher URL from a Google News `CBMi...` RSS article token.
     */
    private fun decodeGoogleNewsArticleUrl(googleNewsUrl: String): String? =
        runCatching {
            val uri = URI(googleNewsUrl)
            val path = uri.path.orEmpty()
            val token =
                path.substringAfter("/articles/", "")
                    .substringBefore("?")
                    .substringBefore("/")
                    .trim()
            if (token.length < 16 || !token.startsWith("CBM")) return@runCatching null
            val padded = token.replace('-', '+').replace('_', '/').let {
                when (it.length % 4) {
                    2 -> "$it=="
                    3 -> "$it="
                    else -> it
                }
            }
            val decoded = String(Base64.getDecoder().decode(padded), Charsets.ISO_8859_1)
            val match = Regex("""https?://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%-]+""").find(decoded)
            val candidate = match?.value?.trim()?.takeWhile { it.code in 33..126 }
            candidate?.takeIf {
                (it.startsWith("http://") || it.startsWith("https://")) &&
                    !it.contains("news.google.com", ignoreCase = true)
            }
        }.getOrNull()

    private fun extractPublisherUrlFromGoogleNewsHtml(html: String): String? {
        val patterns =
            listOf(
                Regex("""data-n-au=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""data-url=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<link[^>]+rel=["']canonical["'][^>]+href=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""http-equiv=["']refresh["'][^>]+content=["'][^"']*url=(https?://[^"'\s>]+)""", RegexOption.IGNORE_CASE),
            )
        for (pattern in patterns) {
            val match = pattern.find(html)?.groupValues?.getOrNull(1) ?: continue
            val decoded = decodeHtmlEntities(match).trim()
            if (!decoded.contains("news.google.com", ignoreCase = true) &&
                !decoded.contains("google.com/sorry", ignoreCase = true)
            ) {
                return decoded
            }
        }
        return null
    }

    /**
     * Queries Google News search HTML as a fallback image source for an article whose original
     * thumbnail was missing or broken. Returns candidate thumbnail URLs.
     */
    private fun fetchGoogleNewsFallbackImages(article: GoogleNewsArticle): List<String> {
        val queryText =
            buildString {
                append(article.title.take(100))
                if (article.source.isNotBlank() && !article.source.equals("News", ignoreCase = true)) {
                    append(' ')
                    append(article.source)
                }
            }.trim()
        if (queryText.isEmpty()) return emptyList()

        val encoded = runCatching { URLEncoder.encode(queryText, "UTF-8") }.getOrNull() ?: return emptyList()
        val searchUrl = "https://news.google.com/search?q=$encoded&hl=en-IN&gl=IN&ceid=IN:en"
        val result =
            openWithRedirects(
                startUrl = searchUrl,
                accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
                timeoutMs = IMAGE_TIMEOUT_MS,
            ) ?: return emptyList()
        val (conn, _) = result
        return try {
            val html =
                conn.inputStream.use { stream ->
                    readUpToBytes(stream, MAX_HTML_PEEK_BYTES).toString(Charsets.UTF_8)
                }
            extractGoogleNewsThumbnailsFromHtml(html)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    private fun extractGoogleNewsThumbnailFromHtml(html: String): String? =
        extractGoogleNewsThumbnailsFromHtml(html).firstOrNull()

    private fun extractGoogleNewsThumbnailsFromHtml(html: String): List<String> {
        val candidates = mutableListOf<String>()
        val lh3Regex = Regex("""https://lh3\.googleusercontent\.com/[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
        lh3Regex.findAll(html).forEach { match ->
            val raw = decodeHtmlEntities(match.value).trimEnd(',', ';', ')')
            if (!isBlockedPlaceholderImage(raw) && !raw.contains("-w24-") && !raw.contains("-w32-") && !raw.contains("s32")) {
                normalizeImageUrl(raw)?.let { candidates.add(it) }
            }
        }
        val encryptedRegex = Regex("""https://encrypted-tbn\d+\.gstatic\.com/images\?[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
        encryptedRegex.findAll(html).forEach { match ->
            normalizeImageUrl(decodeHtmlEntities(match.value))?.let { candidates.add(it) }
        }
        return candidates.distinct().take(4)
    }

    private fun fetchBytesWithRedirects(
        startUrl: String,
        accept: String,
        timeoutMs: Int,
        referer: String? = null,
    ): ByteArray? {
        val result = openWithRedirects(startUrl, accept = accept, timeoutMs = timeoutMs, referer = referer) ?: return null
        val (conn, _) = result
        return try {
            val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
            if (contentType.startsWith("text/html")) {
                return null
            }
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
        referer: String? = null,
    ): Pair<HttpURLConnection, String>? {
        var currentUrl = startUrl
        var redirects = 0
        val refererOrigin =
            referer?.let { ref ->
                runCatching {
                    val u = URI(ref)
                    if (u.scheme != null && u.host != null) "${u.scheme}://${u.host}/" else null
                }.getOrNull()
            }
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
                        if (refererOrigin != null) {
                            setRequestProperty("Referer", refererOrigin)
                        }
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
        var insideItemImage = false
        var rawTitle = ""
        var link = ""
        var pubDate = ""
        var source = ""
        var description = ""
        var imageCandidates = mutableListOf<Pair<Int, String>>() // widthHint -> url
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
                        insideItemImage = false
                        rawTitle = ""
                        link = ""
                        pubDate = ""
                        source = ""
                        description = ""
                        imageCandidates = mutableListOf()
                    } else if (insideItem) {
                        when {
                            currentTag.equals("author", ignoreCase = true) -> insideAuthor = true
                            currentTag.equals("image", ignoreCase = true) -> insideItemImage = true
                            currentTag.equals("link", ignoreCase = true) && isAtomEntry -> {
                                val rel = parser.getAttributeValue(null, "rel")
                                val href = parser.getAttributeValue(null, "href")
                                val type = parser.getAttributeValue(null, "type").orEmpty().lowercase(Locale.US)
                                if (!href.isNullOrBlank()) {
                                    if (rel.equals("enclosure", ignoreCase = true) && type.startsWith("image/")) {
                                        normalizeImageUrl(href)?.let { url ->
                                            if (!isBlockedPlaceholderImage(url)) imageCandidates += 600 to url
                                        }
                                    } else if (rel == null || rel.equals("alternate", ignoreCase = true)) {
                                        link = href
                                    }
                                }
                            }
                            currentTag.equals("media:content", ignoreCase = true) ||
                                currentTag.equals("media:thumbnail", ignoreCase = true) ||
                                currentTag.equals("enclosure", ignoreCase = true) -> {
                                val type = parser.getAttributeValue(null, "type").orEmpty().lowercase(Locale.US)
                                val medium = parser.getAttributeValue(null, "medium").orEmpty().lowercase(Locale.US)
                                val isNonImage = type.startsWith("audio/") || type.startsWith("video/") || medium == "audio" || medium == "video"
                                val candidate = parser.getAttributeValue(null, "url")
                                val widthHint =
                                    parser.getAttributeValue(null, "width")?.toIntOrNull()
                                        ?: if (currentTag.equals("media:content", ignoreCase = true)) 800 else 300
                                if (!isNonImage) {
                                    normalizeImageUrl(candidate)?.let { url ->
                                        if (!isBlockedPlaceholderImage(url)) {
                                            imageCandidates += widthHint to url
                                        }
                                    }
                                }
                            }
                            currentTag.equals("itunes:image", ignoreCase = true) -> {
                                val candidate = parser.getAttributeValue(null, "href")
                                normalizeImageUrl(candidate)?.let { url ->
                                    if (!isBlockedPlaceholderImage(url)) {
                                        imageCandidates += 500 to url
                                    }
                                }
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideItem) {
                        val text = parser.text.orEmpty()
                        when (currentTag.lowercase(Locale.US)) {
                            "title" -> rawTitle += text
                            "link" -> if (!isAtomEntry && !insideItemImage) link += text
                            "pubdate", "published", "updated", "dc:date" -> {
                                if (pubDate.isEmpty() || currentTag.equals("published", ignoreCase = true)) {
                                    pubDate += text
                                }
                            }
                            "source" -> source += text
                            "name" -> if (insideAuthor) source += text
                            "url" -> {
                                if (insideItemImage) {
                                    normalizeImageUrl(text)?.let { url ->
                                        if (!isBlockedPlaceholderImage(url)) imageCandidates += 450 to url
                                    }
                                }
                            }
                            "news:image" -> {
                                normalizeImageUrl(text)?.let { url ->
                                    if (!isBlockedPlaceholderImage(url)) imageCandidates += 700 to url
                                }
                            }
                            "description", "summary", "content", "content:encoded" -> description += text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.orEmpty()
                    if (tag.equals("author", ignoreCase = true)) {
                        insideAuthor = false
                    }
                    if (tag.equals("image", ignoreCase = true)) {
                        insideItemImage = false
                    }
                    if ((tag.equals("item", ignoreCase = true) || tag.equals("entry", ignoreCase = true)) && insideItem) {
                        insideItem = false
                        val cleanLink = link.trim()
                        val cleanSource = source.trim().ifEmpty { extractSourceFromTitle(rawTitle) }
                        val cleanTitle = cleanHeadline(rawTitle, cleanSource)
                        val millis = parsePubDate(pubDate.trim())
                        if (description.isNotBlank()) {
                            extractImageFromHtml(description)?.let { htmlImg ->
                                imageCandidates += 400 to htmlImg
                            }
                        }
                        val bestImageUrl =
                            imageCandidates
                                .maxByOrNull { it.first }
                                ?.second
                        val cleanDesc = cleanDescription(description, cleanTitle, cleanSource)
                        if (cleanTitle.isNotBlank() && isValidArticleUrl(cleanLink)) {
                            articles +=
                                GoogleNewsArticle(
                                    id = cleanLink,
                                    title = cleanTitle,
                                    link = cleanLink,
                                    source = cleanSource.ifEmpty { fallbackSource },
                                    topicLabel = topicLabel,
                                    publishedAtMillis = millis,
                                    relativeTime = formatRelativeTime(millis),
                                    imageUrl = bestImageUrl,
                                    description = cleanDesc,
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

    private fun isValidArticleUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    private fun canonicalLinkKey(url: String): String {
        val trimmed = url.trim().lowercase(Locale.US)
        return trimmed.substringBefore('#').trimEnd('/')
    }

    private fun normalizeTitleForDedup(title: String): String =
        title
            .lowercase(Locale.US)
            .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)

    private fun cleanDescription(
        rawHtml: String,
        title: String,
        source: String,
    ): String {
        if (rawHtml.isBlank()) return ""
        val withoutTags =
            rawHtml
                .replace(Regex("""<script[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("""<style[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("""<[^>]+>"""), " ")
        val decoded =
            decodeHtmlEntities(withoutTags)
                .replace("&nbsp;", " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        if (decoded.length < 18) return ""
        // Skip Google News boilerplate where description simply repeats the title & source
        val normalizedDesc = normalizeTitleForDedup(decoded)
        val normalizedTitle = normalizeTitleForDedup(title)
        if (normalizedTitle.isNotEmpty() &&
            (normalizedDesc == normalizedTitle ||
                (source.isNotBlank() && normalizedDesc.startsWith(normalizedTitle) && decoded.length < title.length + source.length + 12))
        ) {
            return ""
        }
        return if (decoded.length > MAX_DESCRIPTION_CHARS) {
            decoded.take(MAX_DESCRIPTION_CHARS).substringBeforeLast(' ').trimEnd('.', ',', ';', ':') + "…"
        } else {
            decoded
        }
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
        val srcRegex = Regex("""<img[^>]+(?:src|data-src|data-lazy-src|data-original)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        srcRegex.findAll(html)
            .mapNotNull { normalizeImageUrl(it.groupValues.getOrNull(1)) }
            .firstOrNull { !isBlockedPlaceholderImage(it) }
            ?.let { return it }

        val srcsetRegex = Regex("""srcset=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return srcsetRegex.findAll(html)
            .mapNotNull { match ->
                val entries = match.groupValues.getOrNull(1)?.split(',').orEmpty()
                val preferred = entries.lastOrNull()?.trim() ?: entries.firstOrNull()?.trim()
                val urlPart = preferred?.substringBefore(' ')?.trim()
                normalizeImageUrl(urlPart)
            }
            .firstOrNull { !isBlockedPlaceholderImage(it) }
    }

    private fun extractMetaImage(
        html: String,
        baseUrl: String,
    ): String? {
        val metaPatterns =
            listOf(
                Regex("""<meta[^>]+(?:property|name)=["']og:image(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']og:image(?::secure_url|:url)?["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+(?:property|name)=["']twitter:image(?::src)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']twitter:image(?::src)?["']""", RegexOption.IGNORE_CASE),
                Regex("""<link[^>]+rel=["']image_src["'][^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex(""""image"\s*:\s*\[\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex(""""image"\s*:\s*\{\s*[^}]*"url"\s*:\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex(""""image"\s*:\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
            )
        for (pattern in metaPatterns) {
            val raw = pattern.find(html)?.groupValues?.getOrNull(1) ?: continue
            val resolved = resolveRelativeUrl(baseUrl, decodeHtmlEntities(raw))
            val normalized = normalizeImageUrl(resolved)
            if (normalized != null && !isBlockedPlaceholderImage(normalized)) {
                return normalized
            }
        }
        return null
    }

    private fun isBlockedPlaceholderImage(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains(GOOGLE_NEWS_LOGO_TOKEN.lowercase(Locale.US)) ||
            lower.endsWith(".svg") ||
            lower.contains(".svg?") ||
            lower.contains("1x1") ||
            lower.contains("pixel") ||
            lower.contains("spacer.gif") ||
            lower.contains("blank.gif") ||
            lower.contains("favicon") ||
            lower.contains("placeholder") ||
            lower.contains("sprite") ||
            lower.contains("default-image") ||
            lower.contains("default_image") ||
            lower.contains("no-image") ||
            lower.contains("noimage") ||
            (lower.contains("googleusercontent.com") && (lower.contains("=s32") || lower.contains("=s48") || lower.contains("=w24") || lower.contains("=w32")))
    }

    private fun normalizeImageUrl(raw: String?): String? {
        val cleaned =
            decodeHtmlEntities(raw?.trim().orEmpty())
                .replace("\\/", "/")
                .replace("\\u002F", "/")
                .replace("\\u002f", "/")
                .replace("\\u003A", ":")
                .replace("\\u003a", ":")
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
            .replace("&#038;", "&")
            .replace("&#38;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&#x2F;", "/")
            .replace("&#x2f;", "/")
            .replace("&#x3A;", ":")
            .replace("&#x3a;", ":")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")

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
